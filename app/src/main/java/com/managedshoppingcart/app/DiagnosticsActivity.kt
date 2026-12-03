package com.managedshoppingcart.app

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class DiagnosticsActivity : Activity() {
    private lateinit var reportView: TextView
    private val history get() = Diagnostics.get(this)
    private val exportRequest = 41
    private val clipboardLimit = 128 * 1024

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        root.addView(TextView(this).apply {
            text = getString(R.string.diagnostics)
            textSize = 26f
        })
        fun addButton(label: Int, action: () -> Unit) {
            root.addView(Button(this).apply {
                text = getString(label)
                minHeight = dp(48)
                setOnClickListener { action() }
            })
        }
        addButton(R.string.copy_report) { copy() }
        addButton(R.string.export_report) { export() }
        addButton(R.string.clear_history) {
            AlertDialog.Builder(this).setMessage(R.string.clear_confirmation)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok) { _, _ ->
                    if (history.clear()) message(R.string.cleared)
                    else failure(EventCode.CLEAR_FAILED)
                    refresh()
                }.show()
        }
        reportView = TextView(this).apply {
            textSize = 16f
            setTextIsSelectable(true)
        }
        root.addView(ScrollView(this).apply { addView(reportView) },
            LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        applySystemInsets(root)
        refresh()
    }

    private fun bundle(): String {
        val reports = history.reports()
        return if (reports.isEmpty()) getString(R.string.no_records)
        else reports.joinToString("\n\n---\n\n")
    }
    private fun refresh() {
        try {
            val all = bundle()
            reportView.text = if (all.length <= clipboardLimit) all
            else all.take(clipboardLimit) + "\nDisplay truncated; export for complete available history."
        } catch (_: Exception) {
            reportView.setText(R.string.operation_failed)
        }
    }
    private fun message(id: Int) = Toast.makeText(this, id, Toast.LENGTH_LONG).show()
    private fun failure(code: EventCode) {
        history.record(DiagnosticEvent(code, local = Outcome.UNKNOWN))
        AlertDialog.Builder(this).setMessage(code.description + "\n" + code.next)
            .setPositiveButton(android.R.string.ok, null).show()
    }
    private fun copy() {
        try {
            val all = bundle()
            if (all.toByteArray(Charsets.UTF_8).size > clipboardLimit) {
                AlertDialog.Builder(this).setMessage("History is too large to copy. Use Export diagnostics.")
                    .setPositiveButton(android.R.string.ok, null).show()
                return
            }
            val clipboard = getSystemService(ClipboardManager::class.java)
                ?: throw IllegalStateException()
            clipboard.setPrimaryClip(ClipData.newPlainText("Managed Shopping Cart diagnostics", all))
            message(R.string.copied)
        } catch (_: Exception) { failure(EventCode.COPY_FAILED) }
    }
    @Suppress("DEPRECATION")
    private fun export() {
        try {
            startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "text/plain"
                putExtra(Intent.EXTRA_TITLE, "shopping-cart-diagnostics.txt")
            }, exportRequest)
        } catch (_: Exception) { failure(EventCode.EXPORT_FAILED) }
    }
    @Deprecated("Activity result handled for native foundation")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != exportRequest || resultCode != RESULT_OK) return
        try {
            val uri = data?.data ?: throw IllegalStateException()
            val stream = contentResolver.openOutputStream(uri, "wt") ?: throw IllegalStateException()
            stream.bufferedWriter(Charsets.UTF_8).use { it.write(bundle()) }
            message(R.string.exported)
        } catch (_: Exception) { failure(EventCode.EXPORT_FAILED) }
    }
}
