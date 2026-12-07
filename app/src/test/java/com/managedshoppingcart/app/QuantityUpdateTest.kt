package com.managedshoppingcart.app
import org.junit.Assert.*
import org.junit.Test

class QuantityUpdateTest {
    private val item = ProductRow(2,"Sample","https://www.walmart.com/ip/1",2,null)
    private fun snap(row: ProductRow? = item) = CatalogSnapshot(listOfNotNull(row),0,0)
    @Test fun successiveConfirmedTaps() {
        var current = item
        val writes = mutableListOf<Int>()
        repeat(3) {
            val result = QuantityUpdate.apply(current,1,{snap(current)},{true}) { row, qty ->
                assertEquals(2,row)
                writes.add(qty)
                current = current.copy(quantity=qty)
            }
            assertTrue(result is QuantityResult.Saved)
        }
        assertEquals(listOf(3,4,5),writes)
    }
    @Test fun floorAndOverflowNeverReadOrWrite() {
        for ((row,delta) in listOf(item.copy(quantity=0) to -1,item.copy(quantity=Int.MAX_VALUE) to 1,item to 2)) {
            assertTrue(QuantityUpdate.apply(row,delta,{error("read")},{error("journal")}) { _,_ -> error("write") } is QuantityResult.NotSent)
        }
    }
    @Test fun movedRemovedOrChangedItemNeverWritten() {
        for (fresh in listOf(snap(null),snap(item.copy(row=3)),snap(item.copy(quantity=3)),snap(item.copy(name="Other")))) {
            val result = QuantityUpdate.apply(item,1,{fresh},{error("journal")}) { _,_ -> error("write") }
            assertTrue(result is QuantityResult.Changed)
        }
    }
    @Test fun beforeWriteFailuresDoNotSend() {
        assertTrue(QuantityUpdate.apply(item,-1,{throw java.io.IOException()},{true}) { _,_ -> error("write") } is QuantityResult.NotSent)
        assertTrue(QuantityUpdate.apply(item,-1,{snap()},{false}) { _,_ -> error("write") } is QuantityResult.NotSent)
    }
    @Test fun ambiguousResponseNeverResent() {
        var attempts = 0
        val result = QuantityUpdate.apply(item,1,{snap()},{true}) { _,_ ->
            attempts++
            throw java.io.IOException()
        }
        assertTrue(result is QuantityResult.Unknown)
        assertEquals(1,attempts)
    }
    @Test fun successfulResponseWithWrongReadbackIsUnknown() {
        var reads = 0
        val result = QuantityUpdate.apply(item,1,{reads++;snap()},{true}) { _,_ -> }
        assertTrue(result is QuantityResult.Unknown)
        assertEquals(2,reads)
    }
    @Test fun confirmedDecrement() {
        var current = item.copy(quantity=1)
        val result = QuantityUpdate.apply(current,-1,{snap(current)},{true}) { _,q -> current=current.copy(quantity=q) }
        assertTrue(result is QuantityResult.Saved)
        assertEquals(0,current.quantity)
    }
}
