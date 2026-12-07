package com.managedshoppingcart.app

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class DiagnosticReportTest {
    @Test fun unknownRemoteOutcomeIsNotClaimedSaved() {
        val event = DiagnosticEvent(EventCode.UPDATE_UNKNOWN, occurred = Instant.EPOCH,
            local = Outcome.PRESERVED, remote = Outcome.UNKNOWN, retry = Retry.UNSAFE,
            exceptionType = "secret-token@example.invalid", httpStatus = 999)
        val report = event.render("test", "debug", "Unavailable", 35)
        assertTrue(report.contains("Remote: Unknown"))
        assertTrue(report.contains("Retry: Not safe until reconciled"))
        assertFalse(report.contains("secret-token"))
        assertFalse(report.contains("999"))
        assertTrue(report.contains("Contract version: 1"))
    }

    @Test fun retentionDropsOldAndExcessRecords() {
        val now = Retention.MAX_AGE_MS + 5000
        val records = (1..501).map { RecordMeta("r$it", now - it, 1) } +
            RecordMeta("old", now - Retention.MAX_AGE_MS - 1, 1)
        val result = Retention.retained(records, now)
        assertEquals(500, result.size)
        assertFalse(result.any { it.key == "old" || it.key == "r501" })
    }

    @Test fun retentionNeverExceedsByteBound() {
        val records = listOf(RecordMeta("new", 2, Retention.MAX_BYTES),
            RecordMeta("old", 1, 1))
        assertEquals(listOf("new"), Retention.retained(records, 2).map { it.key })
    }

    @Test fun statusAndTimingAreRetainedWhenValid() {
        val report = DiagnosticEvent(EventCode.LOAD_FAILED, httpStatus = 503, durationMs = 120,
            exceptionType = "java.io.IOException").render("test", "debug", "Unavailable", 35)
        assertTrue(report.contains("HTTP status: 503"))
        assertTrue(report.contains("Duration (ms): 120"))
        assertTrue(report.contains("Exception type: java.io.IOException"))
    }
}
