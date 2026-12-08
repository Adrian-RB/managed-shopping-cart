package com.managedshoppingcart.app
internal enum class OtherItemStatus { SAVING, UNKNOWN, REQUESTED }
internal data class OtherItemRow(val id: String,val item: String,val state: OtherItemStatus)
internal object OtherItemsState {
    fun rows(confirmed: List<ItemRequest>,outstanding: ItemRequest?,saving: Boolean): List<OtherItemRow> {
        val pending=confirmed.filter { it.status=="Pending" }.sortedByDescending { it.date }
        val found=outstanding?.let { item -> confirmed.any { it.sameSubmission(item) } } ?: false
        val result=pending.map { OtherItemRow(it.id,it.item,OtherItemStatus.REQUESTED) }
        return if(outstanding!=null && !found)
            listOf(OtherItemRow(outstanding.id,outstanding.item,if(saving) OtherItemStatus.SAVING else OtherItemStatus.UNKNOWN))+result
            else result
    }
}
