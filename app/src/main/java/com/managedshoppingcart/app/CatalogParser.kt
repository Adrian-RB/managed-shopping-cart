package com.managedshoppingcart.app

import java.net.URI
import java.math.BigDecimal

internal data class ProductRow(val row: Int, val name: String, val key: String, val quantity: Int, val image: String?)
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

    fun authorizedImage(raw: String): String? = try {
        val uri = URI(raw.trim())
        val host = uri.host?.lowercase() ?: ""
        // Explicit caregiver-provided authorized source only; no automated Walmart retrieval.
        if (uri.scheme.equals("https", true) && host.contains('.') && uri.userInfo == null &&
            uri.port == -1 && uri.fragment == null && uri.rawPath?.isNotEmpty() == true &&
            !host.matches(Regex("[0-9.]+")) && !host.endsWith(".local") &&
            !host.contains("walmart") && !host.contains("wal-mart") && !host.contains("wmtstatic") &&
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
        val candidates = mutableListOf<ProductRow>()
        val counts = mutableMapOf<String, Int>()
        var rejected = 0
        var rejectedImages = 0
        rows.drop(1).forEachIndexed { index, cells ->
            if (cells.all { it == null || it is String && it.isBlank() }) return@forEachIndexed
            val name = (cells.getOrNull(0) as? String)?.trim()?.takeIf { it.isNotEmpty() && it.length <= 512 }
            val key = (cells.getOrNull(1) as? String)?.let(::productKey)
            if (key != null) counts[key] = (counts[key] ?: 0) + 1
            val qty = quantity(cells.getOrNull(2))
            if (name == null || key == null || qty == null || cells.size > rows.first().size) {
                rejected++
            } else {
                val rawImage = cells.getOrNull(3)
                val image = (rawImage as? String)?.let(::authorizedImage)
                if (rawImage != null && rawImage != "" && image == null) rejectedImages++
                candidates.add(ProductRow(index + 2, name, key, qty, image))
            }
        }
        val unique = candidates.filter { counts[it.key] == 1 }
        return CatalogSnapshot(unique, rejected + candidates.size - unique.size, rejectedImages)
    }
}
