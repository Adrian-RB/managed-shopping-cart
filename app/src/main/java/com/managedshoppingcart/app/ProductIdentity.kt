package com.managedshoppingcart.app

import java.util.UUID

internal object ProductIdentity {
    private val canonical = Regex("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
    fun valid(raw: Any?): String? = (raw as? String)?.takeIf(canonical::matches)
    fun key(raw: Any?): String? = valid(raw)?.let { "product:" + it }

    fun complete(rows: List<List<Any?>>): Boolean {
        if (rows.firstOrNull() != SheetContract.identityHeaders) return false
        val ids = mutableSetOf<String>()
        return rows.drop(1).all { row ->
            if (row.all { it == null || it is String && it.isBlank() }) true
            else valid(row.getOrNull(7))?.let(ids::add) == true && row.size <= 8
        }
    }

    fun unchangedCatalog(before: List<List<Any?>>, after: List<List<Any?>>): Boolean {
        fun oldColumns(rows: List<List<Any?>>) = rows.map { row ->
            (0..6).map { i -> row.getOrNull(i).takeUnless { it == "" } }
        }
        return oldColumns(before) == oldColumns(after)
    }

    // Only plan a new column when the existing exact seven-column schema has
    // no populated eighth column. Never regenerate an established identity.
    fun migration(rows: List<List<Any?>>, newId: () -> String = { UUID.randomUUID().toString() }): List<List<String>>? {
        if (rows.firstOrNull()?.map { it as? String ?: "" } != SheetContract.frequencyHeaders ||
            rows.any { it.size > 7 }) return null
        val ids = mutableSetOf<String>()
        return listOf(listOf("Product ID")) + rows.drop(1).map { row ->
            if (row.all { it == null || it is String && it.isBlank() }) listOf("")
            else {
                val id = newId()
                if (valid(id) == null || !ids.add(id)) return null
                listOf(id)
            }
        }
    }
}
