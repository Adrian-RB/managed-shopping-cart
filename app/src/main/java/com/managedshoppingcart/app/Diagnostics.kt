package com.managedshoppingcart.app

import android.content.Context
import android.os.Build
import android.util.AtomicFile
import java.io.File
import java.nio.charset.StandardCharsets

internal class Diagnostics private constructor(context: Context) {
    private val dir = File(context.applicationContext.noBackupFilesDir, "diagnostics")
    private val recordPattern = Regex("[0-9a-f-]{36}\\.txt")
    private val maxRecordBytes = 16 * 1024
    private var crashHookInstalled = false

    @Synchronized
    fun record(event: DiagnosticEvent): Boolean = try {
        check(dir.isDirectory || dir.mkdirs())
        val report = event.render(
            BuildConfig.VERSION_NAME + " / " + BuildConfig.VERSION_CODE,
            BuildConfig.BUILD_TYPE, BuildConfig.SOURCE_REVISION, Build.VERSION.SDK_INT
        ).toByteArray(StandardCharsets.UTF_8)
        check(report.size <= maxRecordBytes)
        val atomic = AtomicFile(File(dir, event.occurrence.toString() + ".txt"))
        val output = atomic.startWrite()
        try {
            output.write(report)
            atomic.finishWrite(output)
        } catch (e: Exception) {
            atomic.failWrite(output)
            throw e
        }
        prune()
        true
    } catch (_: Exception) {
        false // No recursive reporter or unsafe exception log.
    }

    private fun files(): List<File> =
        dir.listFiles()?.filter { it.isFile && recordPattern.matches(it.name) } ?: emptyList()

    private fun prune(): List<File> {
        val files = files()
        val keep = Retention.retained(files.map { RecordMeta(it.name, it.lastModified(), it.length()) },
            System.currentTimeMillis()).map { it.key }.toSet()
        files.filter { it.name !in keep }.forEach { AtomicFile(it).delete() }
        return files.filter { it.name in keep }.sortedByDescending { it.lastModified() }
    }

    @Synchronized
    fun reports(): List<String> = prune().mapNotNull { file ->
        try {
            if (file.length() > maxRecordBytes) null
            else AtomicFile(file).readFully().takeIf { it.size <= maxRecordBytes }?.toString(StandardCharsets.UTF_8)
        } catch (_: Exception) { null }
    }

    @Synchronized
    fun clear(): Boolean = try {
        files().forEach { AtomicFile(it).delete() }
        files().isEmpty()
    } catch (_: Exception) { false }

    @Synchronized
    fun installCrashHook() {
        if (crashHookInstalled) return
        val previous = Thread.getDefaultUncaughtExceptionHandler() ?: return
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                record(DiagnosticEvent(EventCode.APP_CRASH, local = Outcome.UNKNOWN, remote = Outcome.UNKNOWN,
                    retry = Retry.UNSAFE, exceptionType = error.javaClass.name))
            } catch (_: Throwable) {
                // Best effort only; always preserve platform crash handling.
            } finally {
                previous.uncaughtException(thread, error)
            }
        }
        crashHookInstalled = true
    }

    companion object {
        @Volatile private var instance: Diagnostics? = null
        fun get(context: Context): Diagnostics = instance ?: synchronized(this) {
            instance ?: Diagnostics(context).also { instance = it }
        }
    }
}
