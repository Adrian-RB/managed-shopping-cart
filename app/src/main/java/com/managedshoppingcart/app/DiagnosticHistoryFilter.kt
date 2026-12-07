package com.managedshoppingcart.app

internal object DiagnosticHistoryFilter {
    fun field(report: String, key: String): String =
        report.lineSequence().firstOrNull { it.startsWith("$key: ") }?.substringAfter(": ") ?: "Unavailable"

    fun matching(reports: List<String>, severity: String?, component: String?): List<String> =
        reports.filter { (severity == null || field(it,"Severity") == severity) &&
            (component == null || field(it,"Component") == component) }

    fun counts(reports: List<String>): Map<String,Int> =
        reports.groupingBy { field(it,"Code") }.eachCount().toSortedMap()

    fun summary(report: String): String =
        field(report,"Occurred (UTC)") + " · " + field(report,"Severity") + " · " + field(report,"Code")
}
