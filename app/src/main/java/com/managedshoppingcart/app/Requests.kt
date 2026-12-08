package com.managedshoppingcart.app

import java.time.Instant
import java.util.UUID

internal data class ItemRequest(val id: String, val date: String, val item: String, val status: String = "Pending") {
    fun sameSubmission(other: ItemRequest) = id == other.id && date == other.date && item == other.item
    fun cells() = listOf(id, date, item, status)
}

internal object Requests {
    val headers = listOf("Request ID", "Date Requested", "Requested Item", "Status")
    const val MAX_ROWS = 2000
    const val MAX_TEXT = 512
    fun text(raw: String): String? = raw.trim().takeIf { it.isNotEmpty() && it.length <= MAX_TEXT &&
        it.none { c -> c.isISOControl() && c != '\n' && c != '\t' } }
    fun new(raw: String): ItemRequest? = text(raw)?.let { ItemRequest(UUID.randomUUID().toString(), Instant.now().toString(), it) }
    fun parse(rows: List<List<Any?>>): List<ItemRequest> {
        require(rows.firstOrNull() == headers && rows.size <= MAX_ROWS + 1)
        val ids = mutableSetOf<String>()
        return rows.drop(1).filterNot { row -> row.all { it == null || it is String && it.isBlank() } }.map { row ->
            require(row.size == 4)
            val id = requireNotNull(ProductIdentity.valid(row[0]))
            require(ids.add(id))
            val date = row[1] as? String ?: error("Invalid request date")
            Instant.parse(date)
            val item = row[2] as? String ?: error("Invalid request")
            require(text(item) == item)
            val status = row[3] as? String ?: error("Invalid status")
            require(status == "Pending" || status == "Completed")
            ItemRequest(id, date, item, status)
        }
    }
}

internal sealed class RequestResult {
    data class Saved(val rows: List<ItemRequest>) : RequestResult()
    data class NotSent(val error: Exception?) : RequestResult()
    data class Unknown(val error: Exception?) : RequestResult()
}

internal object RequestUpdate {
    // Single writer, durable journal before any append. Never resend after an
    // ambiguous acknowledgement. Existing matching identity means confirmed.
    fun apply(request: ItemRequest, read: () -> List<ItemRequest>, journal: () -> Boolean,
              append: (ItemRequest) -> Unit): RequestResult {
        if (Requests.text(request.item) != request.item || ProductIdentity.valid(request.id) == null)
            return RequestResult.NotSent(null)
        val before = try { read() } catch (e: Exception) { return RequestResult.NotSent(e) }
        val existing = before.singleOrNull { it.id == request.id }
        if (existing != null) return if (existing.sameSubmission(request)) RequestResult.Saved(before)
            else RequestResult.NotSent(null)
        if (before.size >= Requests.MAX_ROWS || !journal()) return RequestResult.NotSent(null)
        return try {
            append(request)
            val after = read()
            if (after.singleOrNull { it.id == request.id }?.sameSubmission(request) == true)
                RequestResult.Saved(after) else RequestResult.Unknown(null)
        } catch (e: Exception) { RequestResult.Unknown(e) }
    }
}

internal object DeliverySettings {
    val fields = listOf("Delivery Address", "Delivery City", "Delivery State", "Delivery Zip")
    fun configured(rows: List<List<Any?>>): Boolean {
        val entries = rows.filter { it.firstOrNull() in fields }
        if (entries.size != fields.size || entries.map { it[0] }.toSet() != fields.toSet()) return false
        return entries.all { row ->
            val key = row[0]
            val value = row.getOrNull(1)?.toString()?.trim().orEmpty()
            value.isNotEmpty() && !value.startsWith("=") &&
                (key != "Delivery Zip" || value.matches(Regex("[0-9]{5}(-[0-9]{4})?")))
        }
    }
}
