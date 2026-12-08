package com.managedshoppingcart.app

import org.junit.Assert.*
import org.junit.Test

class RequestsTest {
    private val item = ItemRequest("00000000-0000-4000-8000-000000000001","2026-01-01T00:00:00Z","Example item")
    @Test fun validTextAndRawPayload() {
        assertNull(Requests.new("  "))
        assertNull(Requests.new("a".repeat(513)))
        assertEquals("Example",Requests.new(" Example ")!!.item)
        assertEquals("=not a formula",Requests.new("=not a formula")!!.cells()[2])
        assertEquals(listOf(item),Requests.parse(listOf(Requests.headers,item.cells())))
        assertTrue(Requests.parse(listOf(Requests.headers)).isEmpty())
    }
    @Test fun duplicateAndMalformedRequestIdsRejected() {
        for (rows in listOf(listOf(Requests.headers,item.cells(),item.cells()),
            listOf(Requests.headers,listOf(item.id,item.date,item.item,"Unknown")),
            listOf(Requests.headers,listOf("bad",item.date,item.item,"Pending")))) {
            assertTrue(runCatching { Requests.parse(rows) }.isFailure)
        }
    }
    @Test fun appendOnceAndConfirm() {
        var rows = emptyList<ItemRequest>()
        var writes = 0
        val first = RequestUpdate.apply(item,{rows},{true}) { writes++; rows = listOf(it) }
        assertTrue(first is RequestResult.Saved)
        assertTrue(RequestUpdate.apply(item,{rows},{error("no journal")}) { error("no append") } is RequestResult.Saved)
        assertEquals(1,writes)
    }
    @Test fun journalFailureAndUnknownDoNotReplay() {
        assertTrue(RequestUpdate.apply(item,{emptyList()},{false}) { error("no append") } is RequestResult.NotSent)
        var writes = 0
        assertTrue(RequestUpdate.apply(item,{emptyList()},{true}) { writes++; throw java.io.IOException() } is RequestResult.Unknown)
        assertEquals(1,writes)
        assertTrue(RequestUpdate.apply(item,{emptyList()},{true}) { } is RequestResult.Unknown)
    }
    @Test fun settingsValidatedWithoutInferringAvailability() {
        val rows = listOf(listOf("Delivery Address","Example"),listOf("Delivery City","Example"),
            listOf("Delivery State","UT"),listOf("Delivery Zip","00000"))
        assertTrue(DeliverySettings.configured(rows))
        assertFalse(DeliverySettings.configured(rows.dropLast(1)))
        assertFalse(DeliverySettings.configured(rows + rows.first().let { listOf(it) }))
    }
}
