package com.managedshoppingcart.app

internal object PurchaseFrequency {
    val values = listOf("Every Order", "Frequently", "Occasionally", "Rarely")
    fun normalize(raw: String?): String = values.firstOrNull { it.equals(raw?.trim(), ignoreCase = true) }.orEmpty()
    fun rank(value: String): Int = values.indexOf(value).let { if (it < 0) values.size else it }
}
internal enum class CatalogSort { SHEET, NAME, FREQUENCY }
internal data class CatalogFilter(
    val category: String? = null,
    val frequency: String? = null,
    val query: String = "",
    val requestedOnly: Boolean = false,
    val sort: CatalogSort = CatalogSort.SHEET
) {
    fun hasRestrictions() = category != null || frequency != null || requestedOnly
    fun clearRestrictions() = CatalogFilter(query=query)
    fun availableCategories(products: List<ProductRow>): List<String> =
        products.map { it.category }.distinct().sortedWith(compareBy<String> { it.isBlank() }.thenBy(String.CASE_INSENSITIVE_ORDER) { it })
    fun reconcile(products: List<ProductRow>): CatalogFilter = copy(
        category = category?.takeIf { selected -> products.any { it.category == selected } },
        frequency = frequency?.takeIf { it == "" || it in PurchaseFrequency.values }
    )
    fun apply(snapshot: CatalogSnapshot): CatalogSnapshot {
        val matching = snapshot.products.filter {
            (category == null || it.category == category) &&
            (frequency == null || it.frequency == frequency) &&
            (!requestedOnly || it.quantity > 0) &&
            it.name.contains(query.trim(), ignoreCase = true)
        }
        val ordered = when (sort) {
            CatalogSort.SHEET -> matching
            CatalogSort.NAME -> matching.sortedWith(compareBy<ProductRow, String>(String.CASE_INSENSITIVE_ORDER) { it.name })
            CatalogSort.FREQUENCY -> matching.sortedBy { PurchaseFrequency.rank(it.frequency) }
        }
        return snapshot.copy(products = ordered)
    }
}
internal fun CatalogSnapshot.totalRequested(): Long = products.sumOf { it.quantity.toLong() }
