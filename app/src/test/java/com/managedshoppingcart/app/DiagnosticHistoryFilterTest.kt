package com.managedshoppingcart.app

import org.junit.Assert.*
import org.junit.Test

class DiagnosticHistoryFilterTest {
    private fun report(code: EventCode) = DiagnosticEvent(code).render("test","debug","test",35)

    @Test fun filterAndCount() {
        val records = listOf(report(EventCode.UPDATE_UNKNOWN),report(EventCode.UPDATE_SAVED),report(EventCode.UPDATE_UNKNOWN),report(EventCode.AUTH_FAILED))
        assertEquals(2,DiagnosticHistoryFilter.matching(records,"Error","SHEETS").size)
        assertEquals(3,DiagnosticHistoryFilter.matching(records,null,"SHEETS").size)
        assertEquals(4,DiagnosticHistoryFilter.matching(records,null,null).size)
        assertEquals(2,DiagnosticHistoryFilter.counts(records)["UPDATE_UNKNOWN"])
        assertTrue(DiagnosticHistoryFilter.summary(records.first()).contains("UPDATE_UNKNOWN"))
    }

    @Test fun malformedFields() {
        assertEquals("Unavailable",DiagnosticHistoryFilter.field("unrecognized","Code"))
        assertTrue(DiagnosticHistoryFilter.matching(listOf("unrecognized"),"Error",null).isEmpty())
    }
}
