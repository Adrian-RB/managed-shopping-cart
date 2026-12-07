package com.managedshoppingcart.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import android.util.AtomicFile
import android.util.LruCache
import android.widget.ImageView
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.lang.ref.WeakReference
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.Executors
import javax.net.ssl.HttpsURLConnection

internal class CatalogImages(context: Context) {
    private val directory = File(context.cacheDir, "catalog-images")
    private val diagnostics = Diagnostics.get(context)
    private val worker = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val memory = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val failed = mutableSetOf<String>()
    private var closed = false
    @Volatile private var generation = 0
    private val pending = mutableMapOf<String, MutableList<Pair<WeakReference<ImageView>, Any>>>()

    fun refresh() { failed.clear(); pending.clear(); generation++ }

    fun bind(view: ImageView, url: String?, online: Boolean) {
        val identity = Any()
        view.tag = identity
        view.setImageResource(android.R.drawable.ic_menu_gallery)
        if (url == null || closed) return
        memory.get(url)?.let { view.setImageBitmap(it); return }
        if (url in failed) return
        val target = WeakReference(view) to identity
        pending[url]?.let { targets ->
            targets.removeAll { it.first.get() == null || it.first.get() === view }
            targets.add(target)
            return
        }
        if (pending.size >= 32) return
        pending[url] = mutableListOf(target)
        val version = generation
        worker.execute {
            if (version != generation || Thread.currentThread().isInterrupted) return@execute
            val result = try {
                val key = MessageDigest.getInstance("SHA-256").digest(url.toByteArray(Charsets.UTF_8))
                    .joinToString("") { "%02x".format(it.toInt() and 255) }
                val file = File(directory, "$key.img")
                var bitmap = if (file.isFile && file.length() in 1..MAX_BYTES.toLong())
                    decode(file.readBytes()) else null
                if (bitmap == null && file.exists()) AtomicFile(file).delete()
                if (bitmap == null && online && !Thread.currentThread().isInterrupted) {
                    val data = fetch(url)
                    bitmap = decode(data)
                    if (bitmap != null && (directory.isDirectory || directory.mkdirs())) {
                        val atomic = AtomicFile(file)
                        val out = atomic.startWrite()
                        try { out.write(data); atomic.finishWrite(out) }
                        catch (e: Exception) { atomic.failWrite(out); throw e }
                        prune()
                    }
                }
                if (bitmap != null) file.setLastModified(System.currentTimeMillis())
                bitmap
            } catch (_: Exception) { null }
            main.post {
                if (closed || version != generation) return@post
                val targets = pending.remove(url).orEmpty()
                if (result == null) {
                    if (online && failed.add(url)) diagnostics.record(DiagnosticEvent(EventCode.IMAGE_FAILED))
                } else {
                    memory.put(url, result)
                    targets.forEach { (ref, marker) ->
                        ref.get()?.let { if (it.tag === marker) it.setImageBitmap(result) }
                    }
                }
            }
        }
    }

    private fun fetch(raw: String): ByteArray {
        require(CatalogParser.authorizedImage(raw) == raw)
        val url = URL(raw)
        // Caregiver-provided public HTTPS only, no redirect or authorization header.
        require(InetAddress.getAllByName(url.host).all {
            !it.isAnyLocalAddress && !it.isLoopbackAddress && !it.isLinkLocalAddress &&
                !it.isSiteLocalAddress && !it.isMulticastAddress
        })
        val connection = url.openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 10000
            connection.readTimeout = 10000
            require(connection.responseCode == 200)
            require(connection.contentType?.substringBefore(';') in setOf("image/jpeg","image/png","image/webp"))
            require(connection.contentLengthLong <= MAX_BYTES)
            return connection.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val n = input.read(buffer)
                    if (n < 0) break
                    require(out.size() + n <= MAX_BYTES)
                    out.write(buffer, 0, n)
                }
                out.toByteArray()
            }
        } finally { connection.disconnect() }
    }

    private fun decode(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth !in 1..8192 || bounds.outHeight !in 1..8192) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 768) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size,
            BitmapFactory.Options().apply { inSampleSize = sample })
    }

    private fun prune() {
        var total = 0L
        directory.listFiles()?.filter { it.isFile && it.name.matches(Regex("[0-9a-f]{64}\\.img")) }
            ?.sortedByDescending { it.lastModified() }?.forEachIndexed { index, file ->
                total += file.length()
                if (index >= 100 || total > 32L * 1024 * 1024) AtomicFile(file).delete()
            }
    }

    fun close() { closed = true; generation++; pending.clear(); worker.shutdownNow(); memory.evictAll() }
    companion object { private const val MAX_BYTES = 2 * 1024 * 1024 }
}
