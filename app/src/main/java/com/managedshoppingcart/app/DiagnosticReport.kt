package com.managedshoppingcart.app

import java.time.Instant
import java.util.UUID

internal enum class Component { APP, AUTH, CATALOG, SHEETS, IMAGE, STORAGE, SUPPORT }
internal enum class Operation { STARTUP, AUTHORIZE, LOAD, UPDATE, FETCH_IMAGE, CACHE, COPY, EXPORT, CLEAR, CRASH }
internal enum class Severity(val label: String) {
    INFO("Information"), WARN("Warning"), ERROR("Error"), CRITICAL("Critical"), FATAL("Fatal")
}
internal enum class Outcome(val label: String) {
    COMMITTED("Committed"), PRESERVED("Preserved"), FAILED("Failed"), PARTIAL("Partial"),
    UNKNOWN("Unknown"), NA("Not applicable")
}
internal enum class Retry(val label: String) {
    SAFE("Safe"), UNSAFE("Not safe until reconciled"), UNKNOWN("Unknown"), NA("Not applicable")
}
internal enum class EventCode(
    val component: Component, val operation: Operation, val severity: Severity,
    val description: String, val expected: String, val actual: String, val next: String
) {
    APP_STARTED(Component.APP, Operation.STARTUP, Severity.INFO, "Application started.",
        "Initialize application.", "Application initialized.", "No action required."),
    APP_CRASH(Component.APP, Operation.CRASH, Severity.FATAL, "Application stopped unexpectedly; cause is not established.",
        "Continue safely.", "An uncaught exception was observed.", "Reopen the app; verify the current list before changing quantities."),
    SHEET_CONNECTED(Component.SHEETS, Operation.LOAD, Severity.INFO, "Spreadsheet access verified.",
        "Confirm the selected spreadsheet is editable and has the expected headers.", "Access and headers verified.", "No action required."),
    SHEET_INVALID(Component.SHEETS, Operation.LOAD, Severity.ERROR, "The selected spreadsheet cannot be used.",
        "Select an editable Google spreadsheet with the Catalog headers.", "The file or header contract did not match.", "Ask your caregiver to check the spreadsheet and select it again."),
    AUTH_FAILED(Component.AUTH, Operation.AUTHORIZE, Severity.ERROR, "Google authorization failed.",
        "Authorize the selected spreadsheet.", "Authorization was not confirmed.", "Ask your caregiver to reconnect the spreadsheet."),
    LOAD_FAILED(Component.SHEETS, Operation.LOAD, Severity.ERROR, "The current grocery list could not be loaded.",
        "Load the current spreadsheet.", "Fresh data was not confirmed.", "Check the connection and reopen the app."),
    UPDATE_SAVED(Component.SHEETS, Operation.UPDATE, Severity.INFO, "Quantity saved and confirmed.",
        "Save one requested change.", "Fresh spreadsheet value confirmed.", "No action required."),
    UPDATE_CHANGED(Component.SHEETS, Operation.UPDATE, Severity.WARN, "The spreadsheet changed before the update.",
        "Verify the displayed product and quantity.", "No change sent; latest list loaded.", "Check the current product and quantity before tapping again."),
    UPDATE_NOT_SENT(Component.SHEETS, Operation.UPDATE, Severity.ERROR, "The quantity change was not sent.",
        "Verify current data before updating.", "No mutation was attempted.", "Reload the list before trying again."),
    UPDATE_UNKNOWN(Component.SHEETS, Operation.UPDATE, Severity.ERROR, "The quantity change could not be confirmed.",
        "Save the requested quantity.", "Remote outcome is unknown.", "Reload the current quantity before trying again."),
    REQUEST_SAVED(Component.SHEETS, Operation.UPDATE, Severity.INFO, "Item request saved and confirmed.",
        "Save one new item request.", "Authoritative request identity confirmed.", "No action required."),
    REQUEST_NOT_SENT(Component.SHEETS, Operation.UPDATE, Severity.ERROR, "Item request was not sent.",
        "Prepare and save one item request.", "No request append attempted.", "Reload the list; your draft is retained."),
    REQUEST_UNKNOWN(Component.SHEETS, Operation.UPDATE, Severity.ERROR, "Item request could not be confirmed.",
        "Save and confirm one item request.", "Remote outcome unknown.", "Reload and ask caregiver to reconcile; do not resubmit."),
    REQUEST_LOAD_FAILED(Component.SHEETS, Operation.LOAD, Severity.ERROR, "Item requests could not be read.",
        "Load request status.", "Request status unavailable.", "Ask your caregiver to check the Requests tab and reload."),
    SETTINGS_LOAD_FAILED(Component.SHEETS, Operation.LOAD, Severity.WARN, "Delivery settings could not be read.",
        "Read caregiver configuration.", "Delivery configuration unavailable.", "Ask your caregiver to check Settings."),
    IDS_SAVED(Component.SHEETS, Operation.UPDATE, Severity.INFO, "Product identities prepared or verified.",
        "Preserve catalog data and verify permanent identities.", "Identity column confirmed.", "Reload the grocery list."),
    IDS_NOT_SENT(Component.SHEETS, Operation.UPDATE, Severity.ERROR, "Product identities were not prepared.",
        "Prepare an unused H column in the exact seven-column catalog.", "No identity write confirmed.", "Caregiver: check headers and empty column H."),
    IDS_UNKNOWN(Component.SHEETS, Operation.UPDATE, Severity.ERROR, "Product identity migration outcome is unknown.",
        "Prepare and confirm permanent IDs.", "Remote outcome unknown.", "Reload and have caregiver inspect column H; do not repeat."),
    CATALOG_INVALID(Component.CATALOG, Operation.LOAD, Severity.WARN, "Some catalog entries or images were rejected.",
        "Load valid unique products.", "Invalid or duplicate entries omitted; unavailable images use placeholders.", "Ask your caregiver to check the Catalog tab."),
    IMAGE_FAILED(Component.IMAGE, Operation.FETCH_IMAGE, Severity.WARN, "A product photograph could not be loaded.",
        "Display the product photograph.", "Photograph unavailable.", "The product name remains available."),
    COPY_FAILED(Component.SUPPORT, Operation.COPY, Severity.ERROR, "Diagnostics could not be copied.",
        "Copy diagnostics.", "Clipboard completion not confirmed.", "Use Export diagnostics instead."),
    EXPORT_FAILED(Component.SUPPORT, Operation.EXPORT, Severity.ERROR, "Diagnostics could not be exported.",
        "Write the selected document.", "Export completion not confirmed.", "Choose a different destination or use Copy diagnostics."),
    CLEAR_FAILED(Component.SUPPORT, Operation.CLEAR, Severity.ERROR, "Some diagnostic records could not be cleared.",
        "Clear local diagnostic history.", "Complete removal not confirmed.", "Try clearing again.")
}

internal data class DiagnosticEvent(
    val code: EventCode,
    val occurred: Instant = Instant.now(),
    val occurrence: UUID = UUID.randomUUID(),
    val correlation: UUID? = null,
    val local: Outcome = Outcome.NA,
    val remote: Outcome = Outcome.NA,
    val retry: Retry = Retry.NA,
    val httpStatus: Int? = null,
    val durationMs: Long? = null,
    val exceptionType: String? = null
) {
    fun render(version: String, variant: String, source: String, api: Int): String = """
        APPLICATION ERROR REPORT
        Contract version: 1
        Application: Managed Shopping Cart
        Version/build: $version
        Variant: $variant
        Source revision: $source

        ENVIRONMENT
        Occurred (UTC): $occurred
        Environment: Android API $api; network state unavailable

        ERROR
        Code: ${code.name}
        Occurrence ID: $occurrence
        Correlation ID: ${correlation ?: "Not applicable"}
        Severity: ${code.severity.label}
        Component: ${code.component.name}
        Operation: ${code.operation.name}

        HUMAN-READABLE DESCRIPTION
        ${code.description}

        EXPECTED BEHAVIOR
        ${code.expected}

        ACTUAL BEHAVIOR
        ${code.actual}

        DATA STATUS
        Local: ${local.label}
        Remote: ${remote.label}

        TECHNICAL DETAILS
        HTTP status: ${httpStatus?.takeIf { it in 100..599 } ?: "Unavailable or not applicable"}
        Exception type: ${exceptionType?.takeIf { it in SAFE_EXCEPTION_TYPES } ?: "Unavailable or redacted"}
        Duration (ms): ${durationMs?.takeIf { it >= 0 } ?: "Unavailable or not applicable"}
        Original messages, cause chain, stack frames and response payload: withheld for privacy

        OPERATION HISTORY
        Individual event; other bounded events available in local history.

        RECOVERY
        Retry: ${retry.label}
        Retry count: Unavailable or not applicable
        Next action: ${code.next}

        PRIVACY
        Raw exception text, stack traces, URLs, account data, spreadsheet IDs and private payloads are excluded.
        END APPLICATION ERROR REPORT
    """.trimIndent()

    companion object {
        private val SAFE_EXCEPTION_TYPES = setOf(
            "java.io.IOException", "java.net.SocketTimeoutException", "java.net.UnknownHostException",
            "java.lang.SecurityException", "java.lang.IllegalStateException", "java.lang.NullPointerException",
            "java.lang.IllegalArgumentException", "java.io.FileNotFoundException"
        )
    }
}

internal data class RecordMeta(val key: String, val modifiedMs: Long, val bytes: Long)

internal object Retention {
    const val MAX_COUNT = 500
    const val MAX_BYTES = 10L * 1024 * 1024
    const val MAX_AGE_MS = 30L * 24 * 60 * 60 * 1000
    fun retained(records: List<RecordMeta>, now: Long): List<RecordMeta> {
        var bytes = 0L
        return records.filter { it.modifiedMs >= now - MAX_AGE_MS && it.bytes >= 0 }
            .sortedWith(compareByDescending<RecordMeta> { it.modifiedMs }.thenByDescending { it.key })
            .take(MAX_COUNT)
            .takeWhile {
                if (it.bytes > MAX_BYTES - bytes) false else {
                    bytes += it.bytes
                    true
                }
            }
    }
}
