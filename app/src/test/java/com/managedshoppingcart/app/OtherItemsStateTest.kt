package com.managedshoppingcart.app
import org.junit.Assert.*
import org.junit.Test
class OtherItemsStateTest {
    private val a=ItemRequest("a","2026-12-01T00:00:00Z","Milk")
    private val b=ItemRequest("b","2026-12-02T00:00:00Z","Bread")
    @Test fun immediateAndConfirmedWithoutDuplicate() {
        assertEquals(listOf(OtherItemStatus.SAVING,OtherItemStatus.REQUESTED),OtherItemsState.rows(listOf(a),b,true).map { it.state })
        assertEquals(listOf("b","a"),OtherItemsState.rows(listOf(a,b),b,true).map { it.id })
        assertEquals(listOf(OtherItemStatus.REQUESTED,OtherItemStatus.REQUESTED),OtherItemsState.rows(listOf(a,b),b,false).map { it.state })
        assertEquals(listOf(OtherItemStatus.UNKNOWN),OtherItemsState.rows(emptyList(),b,false).map { it.state })
        assertTrue(OtherItemsState.rows(listOf(b.copy(status="Completed")),b,false).isEmpty())
    }
}
