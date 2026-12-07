package com.managedshoppingcart.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.AuthorizationResult
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import java.util.UUID
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val worker get() = sheetWorker
    private val prefs by lazy { getSharedPreferences("sheet_connection", MODE_PRIVATE) }
    private lateinit var status: TextView
    private lateinit var connect: Button
    private var busy = false
    private var awaitingPicker = false
    private var foreground = false
    private lateinit var images: CatalogImages
    private lateinit var adapter: CatalogAdapter
    private lateinit var list: ListView
    private var snapshot: CatalogSnapshot? = null
    private var accessToken: String? = null
    private var activeId: String? = null
    private var refreshRequested = false
    private var fresh = false
    private lateinit var retry: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Diagnostics.get(this).installCrashHook()
        if (savedInstanceState == null) Diagnostics.get(this).record(DiagnosticEvent(EventCode.APP_STARTED))
        awaitingPicker = savedInstanceState?.getBoolean("awaiting_picker") == true
        busy = awaitingPicker
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(20))
        }
        layout.addView(TextView(this).apply {
            text = getString(R.string.app_name)
            textSize = 32f
        })
        status = TextView(this).apply {
            text = getString(if (busy || savedId() != null) R.string.connection_checking else R.string.connection_needed)
            textSize = 22f
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        layout.addView(status)
        connect = Button(this).apply {
            text = getString(if (savedId() == null) R.string.connect_sheet else R.string.caregiver)
            minHeight = dp(56)
            isEnabled = !busy
            setOnClickListener {
                if (savedId() == null) authorize(true)
                else AlertDialog.Builder(this@MainActivity).setTitle(R.string.caregiver)
                    .setItems(arrayOf(getString(R.string.change_sheet),getString(R.string.diagnostics))) { _, choice ->
                        if (choice == 0) authorize(true)
                        else startActivity(Intent(this@MainActivity, DiagnosticsActivity::class.java))
                    }.setNegativeButton(android.R.string.cancel,null).show()
            }
        }
        layout.addView(connect)
        retry = Button(this).apply {
            text = getString(R.string.reload_list)
            textSize = 20f
            minHeight = dp(56)
            visibility = View.GONE
            setOnClickListener { authorize(false) }
        }
        layout.addView(retry)
        images = CatalogImages(this)
        adapter = CatalogAdapter(this, images, ::changeQuantity)
        list = ListView(this).apply {
            adapter = this@MainActivity.adapter
            itemsCanFocus = true
            descendantFocusability = android.view.ViewGroup.FOCUS_AFTER_DESCENDANTS
        }
        layout.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(layout)
        applySystemInsets(layout)
    }

    override fun onResume() {
        super.onResume()
        foreground = true
        if (!busy && savedId() != null) authorize(false)
        else if (busy && !awaitingPicker) refreshRequested = true
    }

    override fun onPause() {
        foreground = false
        accessToken = null
        fresh = false
        if (::adapter.isInitialized) snapshot?.let { adapter.submit(it, false) }
        super.onPause()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putBoolean("awaiting_picker", awaitingPicker)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        images.close()
        super.onDestroy()
    }

    private fun savedId() = SheetContract.selectedId(prefs.getString("file_id", null))

    private fun authorize(pick: Boolean) {
        if (busy || !foreground) return
        if (pick && prefs.getBoolean("pending_write",false)) {
            status.setText(R.string.update_unknown)
            retry.visibility = View.VISIBLE
            return
        }
        busy = true
        fresh = false
        accessToken = null
        connect.isEnabled = false
        retry.visibility = View.GONE
        status.setText(R.string.connection_checking)
        snapshot?.let { adapter.submit(it, false) }
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(SheetContract.SCOPE)))
            .setOptOutIncludingGrantedScopes(true)
        if (pick) {
            request.setPrompt(AuthorizationRequest.Prompt.CONSENT or AuthorizationRequest.Prompt.SELECT_ACCOUNT)
                .addResourceParameter(AuthorizationRequest.ResourceParameter.PICKER_OAUTH_TRIGGER, "true")
                .addResourceParameter(AuthorizationRequest.ResourceParameter.PICKER_MIMETYPES, SheetContract.MIME)
                .addResourceParameter(AuthorizationRequest.ResourceParameter.PICKER_ALLOW_MULTIPLE, "false")
        }
        Identity.getAuthorizationClient(this).authorize(request.build())
            .addOnSuccessListener { result ->
                if (isDestroyed || isFinishing) return@addOnSuccessListener
                if (result.hasResolution()) {
                    if (!pick || !foreground) {
                        finishFailure(EventCode.AUTH_FAILED, R.string.connection_failed)
                    } else {
                        val pending = result.pendingIntent
                        if (pending == null) {
                            finishFailure(EventCode.AUTH_FAILED, R.string.connection_failed)
                        } else {
                            awaitingPicker = true
                            try {
                                @Suppress("DEPRECATION")
                                startIntentSenderForResult(pending.intentSender, PICK_REQUEST, null, 0, 0, 0)
                            } catch (_: Exception) {
                                awaitingPicker = false
                                finishFailure(EventCode.AUTH_FAILED, R.string.connection_failed)
                            }
                        }
                    }
                } else {
                    handleResult(result, pick)
                }
            }.addOnFailureListener {
                if (!isDestroyed && !isFinishing) finishFailure(EventCode.AUTH_FAILED, R.string.connection_failed)
            }
    }

    @Deprecated("Legacy Activity result used to keep dependencies minimal")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != PICK_REQUEST) return
        awaitingPicker = false
        if (resultCode != RESULT_OK || data == null) {
            finishStatus(R.string.connection_cancelled)
            retry.visibility = if (savedId() != null) View.VISIBLE else View.GONE
            return
        }
        try {
            handleResult(Identity.getAuthorizationClient(this).getAuthorizationResultFromIntent(data), true)
        } catch (_: Exception) {
            finishFailure(EventCode.AUTH_FAILED, R.string.connection_failed)
        }
    }

    private fun handleResult(result: AuthorizationResult, pick: Boolean) {
        val token = result.accessToken
        if (token.isNullOrBlank() || result.grantedScopes.toSet() != setOf(SheetContract.SCOPE)) {
            finishFailure(EventCode.AUTH_FAILED, R.string.connection_failed)
            return
        }
        val id = if (pick) SheetContract.selectedId(result.tokenResponseParams?.getString("picked_file_ids"))
            else savedId()
        if (id == null) {
            finishFailure(EventCode.SHEET_INVALID, R.string.connection_invalid)
            return
        }
        val started = SystemClock.elapsedRealtime()
        val correlation = UUID.randomUUID()
        worker.execute {
            val outcome = runCatching { SheetConnection.load(token, id) }
            val elapsed = SystemClock.elapsedRealtime() - started
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                val loaded = outcome.getOrNull()
                if (loaded != null) {
                    if (pick && !prefs.edit().putString("file_id", id).commit()) {
                        finishFailure(EventCode.LOAD_FAILED, R.string.connection_storage, correlation, elapsed)
                    } else {
                        Diagnostics.get(this).record(DiagnosticEvent(EventCode.SHEET_CONNECTED,
                            correlation = correlation, remote = Outcome.COMMITTED, durationMs = elapsed))
                        val position = if (pick) 0 else list.firstVisiblePosition
                        val offset = if (pick) 0 else list.getChildAt(0)?.top ?: 0
                        val hadPending = prefs.getBoolean("pending_write",false)
                        val reconciled = prefs.edit().remove("pending_write").commit()
                        activeId = id
                        accessToken = if (foreground) token else null
                        snapshot = loaded
                        fresh = foreground && reconciled
                        images.refresh()
                        adapter.submit(loaded, fresh)
                        if (!reconciled) {
                            finishFailure(EventCode.UPDATE_UNKNOWN,R.string.update_unknown)
                            return@runOnUiThread
                        }
                        list.setSelectionFromTop(position, offset)
                        if (loaded.rejected > 0 || loaded.rejectedImages > 0) {
                            Diagnostics.get(this).record(DiagnosticEvent(EventCode.CATALOG_INVALID, correlation = correlation))
                            finishStatus(R.string.catalog_partial)
                            status.text = getString(R.string.catalog_partial_counts, loaded.rejected, loaded.rejectedImages)
                        } else finishStatus(if (hadPending) R.string.update_reconciled else if (loaded.products.isEmpty()) R.string.catalog_empty else R.string.catalog_ready)
                    }
                } else {
                    val error = outcome.exceptionOrNull()
                    val invalid = error is InvalidSheetException
                    finishFailure(if (invalid) EventCode.SHEET_INVALID else EventCode.LOAD_FAILED,
                        if (invalid) R.string.connection_invalid else R.string.connection_failed,
                        correlation, elapsed, (error as? SheetAccessException)?.status)
                }
            }
        }
    }

    private fun finishFailure(code: EventCode, message: Int, correlation: UUID? = null,
                              duration: Long? = null, httpStatus: Int? = null, record: Boolean = true) {
        if (record) Diagnostics.get(this).record(DiagnosticEvent(code, correlation = correlation,
            local = Outcome.PRESERVED, remote = if (code == EventCode.UPDATE_UNKNOWN) Outcome.UNKNOWN else Outcome.FAILED,
            retry = if (code == EventCode.UPDATE_UNKNOWN) Retry.UNSAFE else Retry.SAFE,
            durationMs = duration, httpStatus = httpStatus))
        fresh = false
        accessToken = null
        snapshot?.let { adapter.submit(it, false) }
        finishStatus(message)
        retry.visibility = if (savedId() != null) View.VISIBLE else View.GONE
        if (snapshot != null) status.text = getString(R.string.catalog_stale, getString(message))
    }

    private fun changeQuantity(shown: ProductRow, delta: Int) {
        val token = accessToken ?: return
        val id = activeId ?: return
        val current = snapshot ?: return
        if (busy || !foreground || !fresh || savedId() != id ||
            current.products.singleOrNull { it.key == shown.key } != shown) return
        if (delta !in listOf(-1,1) || delta < 0 && shown.quantity == 0 ||
            delta > 0 && shown.quantity == Int.MAX_VALUE) return
        busy = true
        fresh = false
        connect.isEnabled = false
        retry.visibility = View.GONE
        adapter.submit(current,true,false)
        status.setText(R.string.saving_quantity)
        val correlation = UUID.randomUUID()
        val started = SystemClock.elapsedRealtime()
        worker.execute {
            val result = QuantityUpdate.apply(shown,delta,
                read = { SheetConnection.load(token,id) },
                beforeWrite = { prefs.edit().putBoolean("pending_write",true).commit() },
                write = { row, qty -> SheetConnection.writeQuantity(token,id,row,qty) })
            val cleared = if (result is QuantityResult.Saved || result is QuantityResult.Changed)
                prefs.edit().remove("pending_write").commit() else false
            val duration = SystemClock.elapsedRealtime() - started
            val code = when (result) {
                is QuantityResult.Saved -> if (cleared) EventCode.UPDATE_SAVED else EventCode.UPDATE_UNKNOWN
                is QuantityResult.Changed -> EventCode.UPDATE_CHANGED
                is QuantityResult.NotSent -> EventCode.UPDATE_NOT_SENT
                is QuantityResult.Unknown -> EventCode.UPDATE_UNKNOWN
            }
            val error = when (result) {
                is QuantityResult.Unknown -> result.error
                is QuantityResult.NotSent -> result.error
                else -> null
            }
            Diagnostics.get(applicationContext).record(DiagnosticEvent(code,
                correlation = correlation, durationMs = duration,
                local = Outcome.PRESERVED,
                remote = when (code) {
                    EventCode.UPDATE_SAVED -> Outcome.COMMITTED
                    EventCode.UPDATE_UNKNOWN -> Outcome.UNKNOWN
                    else -> Outcome.PRESERVED
                },
                retry = if (code == EventCode.UPDATE_UNKNOWN) Retry.UNSAFE else Retry.NA,
                httpStatus = (error as? SheetAccessException)?.status))
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                when (result) {
                    is QuantityResult.Saved -> if (cleared) showUpdated(result.snapshot,R.string.quantity_saved)
                        else finishFailure(EventCode.UPDATE_UNKNOWN,R.string.update_unknown, record = false)
                    is QuantityResult.Changed -> if (cleared) showUpdated(result.snapshot,R.string.update_changed)
                        else finishFailure(EventCode.UPDATE_NOT_SENT,R.string.update_not_sent, record = false)
                    is QuantityResult.NotSent -> finishFailure(EventCode.UPDATE_NOT_SENT,R.string.update_not_sent, record = false)
                    is QuantityResult.Unknown -> finishFailure(EventCode.UPDATE_UNKNOWN,R.string.update_unknown, record = false)
                }
            }
        }
    }

    private fun showUpdated(loaded: CatalogSnapshot, message: Int) {
        val pos = list.firstVisiblePosition
        val offset = list.getChildAt(0)?.top ?: 0
        snapshot = loaded
        fresh = foreground && accessToken != null && !refreshRequested
        adapter.submit(loaded,fresh)
        list.setSelectionFromTop(pos,offset)
        finishStatus(message)
    }

    private fun finishStatus(message: Int) {
        busy = false
        status.setText(message)
        connect.setText(if (savedId() == null) R.string.connect_sheet else R.string.caregiver)
        connect.isEnabled = true
        if (refreshRequested && foreground && savedId() != null) {
            refreshRequested = false
            // Defer until the current UI result has finished; no concurrent operation.
            list.post { if (!busy && foreground) authorize(false) }
        }
    }

    companion object {
        private const val PICK_REQUEST = 201
        private val sheetWorker = Executors.newSingleThreadExecutor()
    }
}

internal fun Activity.dp(value: Int): Int = (value * resources.displayMetrics.density + 0.5f).toInt()

internal fun Activity.applySystemInsets(view: View) {
    val left = view.paddingLeft
    val top = view.paddingTop
    val right = view.paddingRight
    val bottom = view.paddingBottom
    view.setOnApplyWindowInsetsListener { v, insets ->
        @Suppress("DEPRECATION")
        v.setPadding(left + insets.systemWindowInsetLeft, top + insets.systemWindowInsetTop,
            right + insets.systemWindowInsetRight, bottom + insets.systemWindowInsetBottom)
        insets
    }
    view.requestApplyInsets()
}
