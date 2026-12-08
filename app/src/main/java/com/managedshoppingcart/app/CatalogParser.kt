package com.managedshoppingcart.app

import java.net.URI
import java.math.BigDecimal

internal data class ProductRow(val row: Int, val name: String, val key: String, val quantity: Int, val image: String?, val category: String = "", val delivery: String = "", val frequency: String = "")
internal data class CatalogSnapshot(val products: List<ProductRow>, val rejected: Int, val rejectedImages: Int)

internal object CatalogParser {
    private val productPath = Regex("/ip/(?:[^/]+/)?([0-9]{1,20})/?")
    fun productKey(raw: String): String? = try {
        val uri = URI(raw.trim())
        val host = uri.host?.lowercase()
        val match = productPath.matchEntire(uri.rawPath ?: "")
        if (uri.scheme.equals("https", true) && host in setOf("walmart.com", "www.walmart.com") &&
            uri.userInfo == null && uri.port == -1 && match != null) {
            "https://www.walmart.com/ip/" + match.groupValues[1].trimStart('0').ifEmpty { "0" }
        } else null
    } catch (_: Exception) { null }

    // Product links are data only, never fetched or opened by the app. Keep
    // Walmart canonical IDs; retain other HTTPS retailer paths and queries.
    fun retailerKey(raw: String): String? {
        productKey(raw)?.let { return it }
        return try {
            val uri = URI(raw.trim())
            val host = uri.host?.lowercase() ?: return null
            if (!uri.scheme.equals("https", true) || uri.userInfo != null ||
                uri.port != -1 || !host.contains('.') || host.matches(Regex("[0-9.]+")) ||
                host.endsWith(".local") || host.endsWith(".localhost") ||
                host == "walmart.com" || host.endsWith(".walmart.com") ||
                uri.rawPath.isNullOrBlank() || uri.rawPath == "/" || raw.length > 4096) null
            else "https://" + host + uri.rawPath + (uri.rawQuery?.let { "?" + it } ?: "")
        } catch (_: Exception) { null }
    }

    fun authorizedImage(raw: String): String? = try {
        val uri = URI(raw.trim())
        val host = uri.host?.lowercase() ?: ""
        // Explicit caregiver-provided authorized source only; no automated Walmart retrieval.
        if (uri.scheme.equals("https", true) && host.contains('.') && uri.userInfo == null &&
            uri.port == -1 && uri.fragment == null && uri.rawPath?.isNotEmpty() == true &&
            !host.matches(Regex("[0-9.]+")) && !host.endsWith(".local") &&
            // A manually supplied public image URL is not webpage scraping.
            ((!host.contains("walmart") && !host.contains("wal-mart") && !host.contains("wmtstatic")) ||
                host == "walmartimages.com" || host.endsWith(".walmartimages.com")) &&
            raw.length <= 2048) uri.toASCIIString() else null
    } catch (_: Exception) { null }

    fun quantity(value: Any?): Int? {
        if (value == null || value is String && value.isBlank()) return 0
        if (value !is String && value !is Number) return null
        return try {
            BigDecimal(value.toString().trim()).intValueExact().takeIf { it >= 0 }
        } catch (_: Exception) { null }
    }

    fun parse(rows: List<List<Any?>>): CatalogSnapshot {
        require(rows.isNotEmpty() && SheetContract.validHeaders(rows.first().map { it as? String ?: "" }))
        val headers = rows.first().map { it as? String ?: "" }
        val modern = SheetContract.modernHeaders(headers)
        val identified = headers == SheetContract.identityHeaders
        val candidates = mutableListOf<ProductRow>()
        val counts = mutableMapOf<String, Int>()
        var rejected = 0
        var rejectedImages = 0
        rows.drop(1).forEachIndexed { index, cells ->
            if (cells.all { it == null || it is String && it.isBlank() }) return@forEachIndexed
            val name = (cells.getOrNull(0) as? String)?.trim()?.takeIf { it.isNotEmpty() && it.length <= 512 }
            val key = if (identified) ProductIdentity.key(cells.getOrNull(7))
            else (cells.getOrNull(if (modern) 3 else 1) as? String)?.let {
                if (modern) retailerKey(it) else productKey(it)
            }
            if (key != null) counts[key] = (counts[key] ?: 0) + 1
            val qty = quantity(cells.getOrNull(2))
            if (name == null || key == null || qty == null || cells.size > rows.first().size) {
                rejected++
            } else {
                val rawImage = cells.getOrNull(if (modern) 4 else 3)
                val image = (rawImage as? String)?.let(::authorizedImage)
                if (rawImage != null && rawImage != "" && image == null) rejectedImages++
                val category = if (modern) (cells.getOrNull(1) as? String).orEmpty().trim().take(128) else ""
                val delivery = if (modern) (cells.getOrNull(5) as? String).orEmpty().trim().take(128) else ""
                val frequency = if (modern) PurchaseFrequency.normalize(cells.getOrNull(6) as? String) else ""
                candidates.add(ProductRow(index + 2, name, key, qty, image, category, delivery, frequency))
            }
        }
        val unique = candidates.filter { counts[it.key] == 1 }
        return CatalogSnapshot(unique, rejected + candidates.size - unique.size, rejectedImages)
    }
}
