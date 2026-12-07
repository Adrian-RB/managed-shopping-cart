package com.managedshoppingcart.app

internal sealed class QuantityResult {
    data class Saved(val snapshot: CatalogSnapshot) : QuantityResult()
    data class Changed(val snapshot: CatalogSnapshot) : QuantityResult()
    data class NotSent(val error: Exception?) : QuantityResult()
    data class Unknown(val error: Exception?) : QuantityResult()
}

internal object QuantityUpdate {
    // One process-wide serialized executor is used by all Activities. The remote
    // spreadsheet is deliberately single-editor; Sheets values.update has no CAS.
    fun apply(
        shown: ProductRow, delta: Int,
        read: () -> CatalogSnapshot,
        beforeWrite: () -> Boolean,
        write: (Int, Int) -> Unit
    ): QuantityResult {
        if (delta !in listOf(-1, 1) || shown.quantity < 0 ||
            delta == -1 && shown.quantity == 0 || delta == 1 && shown.quantity == Int.MAX_VALUE) {
            return QuantityResult.NotSent(null)
        }
        val fresh = try { read() } catch (e: Exception) { return QuantityResult.NotSent(e) }
        val match = fresh.products.singleOrNull { it.key == shown.key }
        if (match == null || match.row != shown.row || match.quantity != shown.quantity ||
            match.name != shown.name) return QuantityResult.Changed(fresh)
        val target = match.quantity + delta
        if (!beforeWrite()) return QuantityResult.NotSent(null)
        try {
            write(match.row, target)
            val confirmed = read()
            val actual = confirmed.products.singleOrNull { it.key == shown.key }
            return if (actual?.row == match.row && actual.name == match.name && actual.quantity == target)
                QuantityResult.Saved(confirmed) else QuantityResult.Unknown(null)
        } catch (e: Exception) {
            // No automatic resend or immediate retry on an uncertain mutation.
            return QuantityResult.Unknown(e)
        }
    }
}
