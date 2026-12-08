package com.managedshoppingcart.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.widget.Button
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ScrollView
import android.widget.Spinner
import java.text.DateFormat
import java.util.Date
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
    private lateinit var filtersButton: Button
    private lateinit var summary: TextView
    private var filter = CatalogFilter()
    private var lastSync = 0L
    private lateinit var addItem: Button
    private lateinit var pendingItems: Button
    private var requests: List<ItemRequest> = emptyList()
    private var requestReadable = false
    private var deliveryConfigured: Boolean? = null
    private fun hasPendingMigration() = prefs.getBoolean("pending_id_migration",false)
    private fun hasPendingRequest() = prefs.contains("pending_request_id")
    private fun pendingRequest(): ItemRequest? {
        val id = prefs.getString("pending_request_id", null) ?: return null
        val date = prefs.getString("pending_request_date", null) ?: return null
        val item = prefs.getString("request_draft", null) ?: return null
        return ItemRequest(id,date,item)
    }
    private fun clearRequest(): Boolean = prefs.edit().remove("pending_request_id")
        .remove("pending_request_date").remove("request_draft").commit()
    private fun requestControls() {
        if (!::addItem.isInitialized) return
        addItem.isEnabled = !busy && fresh && requestReadable
        pendingItems.isEnabled = !busy && fresh && requestReadable
        pendingItems.text = getString(R.string.pending_items, requests.count { it.status == "Pending" })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Diagnostics.get(this).installCrashHook()
        if (savedInstanceState == null) Diagnostics.get(this).record(DiagnosticEvent(EventCode.APP_STARTED))
        awaitingPicker = savedInstanceState?.getBoolean("awaiting_picker") == true
        busy = awaitingPicker
        filter = readFilter()
        lastSync = prefs.getLong("last_sync_ms", 0L)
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
                AlertDialog.Builder(this@MainActivity).setTitle(R.string.caregiver)
                    .setItems(arrayOf(getString(R.string.change_sheet),getString(R.string.diagnostics),getString(R.string.reload_list),getString(R.string.delivery_settings),getString(R.string.prepare_product_ids))) { _, choice ->
                        when (choice) {
                            0 -> authorize(true)
                            1 -> startActivity(Intent(this@MainActivity, DiagnosticsActivity::class.java))
                            2 -> if (savedId() != null) authorize(false)
                            3 -> AlertDialog.Builder(this@MainActivity).setTitle(R.string.delivery_settings)
                                .setMessage(when(deliveryConfigured) {
                                    true -> R.string.delivery_configured
                                    false -> R.string.delivery_not_configured
                                    null -> R.string.delivery_settings_unknown
                                }).setPositiveButton(android.R.string.ok,null).show()
                            4 -> showProductIdPreparation()
                        }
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
        filtersButton = Button(this).apply {
            text = getString(R.string.filter_groceries)
            textSize = 20f
            minHeight = dp(48)
            isAllCaps = false
            isEnabled = false
            setOnClickListener { showFilters() }
        }
        val requestBar = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        addItem = Button(this).apply {
            text = getString(R.string.add_item)
            textSize = 18f
            minHeight = dp(56)
            isAllCaps = false
            isEnabled = false
            setOnClickListener { showRequestDialog() }
        }
        pendingItems = Button(this).apply {
            text = getString(R.string.pending_items,0)
            textSize = 18f
            minHeight = dp(56)
            isAllCaps = false
            isEnabled = false
            setOnClickListener { showPendingRequests() }
        }
        requestBar.addView(addItem,LinearLayout.LayoutParams(0,-2,1f))
        requestBar.addView(pendingItems,LinearLayout.LayoutParams(0,-2,1f))
        layout.addView(requestBar)
        layout.addView(filtersButton)
        summary = TextView(this).apply {
            textSize = 16f
            minLines = 2
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        layout.addView(summary)
        images = CatalogImages(this)
        adapter = CatalogAdapter(this, images, ::changeQuantity)
        list = ListView(this).apply {
            adapter = this@MainActivity.adapter
            itemsCanFocus = true
            descendantFocusability = android.view.ViewGroup.FOCUS_AFTER_DESCENDANTS
        }
        layout.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        updateSummary()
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
        requestControls()
        if (::adapter.isInitialized) snapshot?.let { submitCatalog(it, false) }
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
        if (pick && (prefs.getBoolean("pending_write",false) || hasPendingRequest() || hasPendingMigration())) {
            status.setText(if (hasPendingRequest()) R.string.request_unknown else if (hasPendingMigration()) R.string.ids_unknown else R.string.update_unknown)
            retry.visibility = View.VISIBLE
            return
        }
        busy = true
        fresh = false
        accessToken = null
        connect.isEnabled = false
        filtersButton.isEnabled = false
        requestControls()
        retry.visibility = View.GONE
        status.setText(R.string.connection_checking)
        snapshot?.let { submitCatalog(it, false) }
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
            val requestOutcome = if (outcome.isSuccess) runCatching { SheetConnection.loadRequests(token,id) } else null
            val settingOutcome = if (outcome.isSuccess) runCatching { SheetConnection.settingsConfigured(token,id) } else null
            val migrated = if (outcome.isSuccess && hasPendingMigration()) runCatching { SheetConnection.productIdsComplete(token,id) }.getOrDefault(false) else false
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
                        requestReadable = requestOutcome?.isSuccess == true
                        requests = requestOutcome?.getOrNull().orEmpty()
                        deliveryConfigured = settingOutcome?.getOrNull()
                        if (requestOutcome?.isFailure == true) Diagnostics.get(this).record(DiagnosticEvent(
                            EventCode.REQUEST_LOAD_FAILED, correlation=correlation, remote=Outcome.FAILED,
                            httpStatus=(requestOutcome.exceptionOrNull() as? SheetAccessException)?.status))
                        if (settingOutcome?.isFailure == true) Diagnostics.get(this).record(DiagnosticEvent(
                            EventCode.SETTINGS_LOAD_FAILED, correlation=correlation, remote=Outcome.FAILED,
                            httpStatus=(settingOutcome.exceptionOrNull() as? SheetAccessException)?.status))
                        if (migrated) prefs.edit().remove("pending_id_migration").commit()
                        val pending = pendingRequest()
                        if (pending != null && requestReadable &&
                            requests.singleOrNull { it.id == pending.id }?.sameSubmission(pending) == true) {
                            if (clearRequest()) Diagnostics.get(this).record(DiagnosticEvent(
                                EventCode.REQUEST_SAVED, correlation=UUID.fromString(pending.id),remote=Outcome.COMMITTED))
                        }
                        filter = filter.reconcile(loaded.products)
                        saveFilter()
                        if (reconciled) markSynced()
                        fresh = foreground && reconciled
                        images.refresh()
                        submitCatalog(loaded, fresh)
                        if (!reconciled) {
                            finishFailure(EventCode.UPDATE_UNKNOWN,R.string.update_unknown)
                            return@runOnUiThread
                        }
                        list.setSelectionFromTop(position, offset)
                        if (loaded.rejected > 0 || loaded.rejectedImages > 0) {
                            Diagnostics.get(this).record(DiagnosticEvent(EventCode.CATALOG_INVALID, correlation = correlation))
                        }
                        if (hasPendingMigration()) {
                            fresh = false
                            submitCatalog(loaded,false)
                            finishStatus(R.string.ids_unknown)
                        } else if (hasPendingRequest()) finishStatus(R.string.request_unknown)
                        else if (!requestReadable) finishStatus(R.string.request_unavailable)
                        else if (loaded.rejected > 0) finishStatus(R.string.catalog_partial)
                        else finishStatus(if (hadPending) R.string.update_reconciled else if (loaded.products.isEmpty()) R.string.catalog_empty else R.string.catalog_ready)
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
        val unknown = code in setOf(EventCode.UPDATE_UNKNOWN,EventCode.REQUEST_UNKNOWN,EventCode.IDS_UNKNOWN)
        if (record) Diagnostics.get(this).record(DiagnosticEvent(code, correlation = correlation,
            local = Outcome.PRESERVED, remote = if (unknown) Outcome.UNKNOWN else Outcome.FAILED,
            retry = if (unknown) Retry.UNSAFE else Retry.SAFE,
            durationMs = duration, httpStatus = httpStatus))
        fresh = false
        accessToken = null
        snapshot?.let { submitCatalog(it, false) }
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
        filtersButton.isEnabled = false
        requestControls()
        retry.visibility = View.GONE
        submitCatalog(current,true,false)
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
        filter = filter.reconcile(loaded.products)
        saveFilter()
        markSynced()
        fresh = foreground && accessToken != null && !refreshRequested
        submitCatalog(loaded,fresh)
        list.setSelectionFromTop(pos,offset)
        finishStatus(message)
    }

    private fun finishStatus(message: Int) {
        busy = false
        status.setText(message)
        connect.setText(if (savedId() == null) R.string.connect_sheet else R.string.caregiver)
        connect.isEnabled = true
        filtersButton.isEnabled = snapshot != null
        requestControls()
        updateSummary()
        if (refreshRequested && foreground && savedId() != null) {
            refreshRequested = false
            // Defer until the current UI result has finished; no concurrent operation.
            list.post { if (!busy && foreground) authorize(false) }
        }
    }

    private fun showProductIdPreparation() {
        if (busy || !foreground) return
        if (hasPendingMigration()) {
            AlertDialog.Builder(this).setTitle(R.string.ids_unknown)
                .setMessage(R.string.ids_unknown_detail)
                .setPositiveButton(R.string.reload_list) { _,_ -> authorize(false) }
                .setNegativeButton(android.R.string.cancel,null).show()
            return
        }
        if (!fresh || accessToken == null) {
            AlertDialog.Builder(this).setMessage(R.string.connection_checking)
                .setPositiveButton(R.string.reload_list) { _,_ -> authorize(false) }.show()
            return
        }
        AlertDialog.Builder(this).setTitle(R.string.prepare_product_ids)
            .setMessage(R.string.ids_confirm)
            .setPositiveButton(R.string.request_save) { _,_ -> prepareProductIds() }
            .setNegativeButton(android.R.string.cancel,null).show()
    }

    private fun prepareProductIds() {
        val token = accessToken ?: return
        val id = activeId ?: return
        if (busy || !fresh || !foreground || savedId() != id || hasPendingMigration() || hasPendingRequest()) return
        busy = true
        fresh = false
        connect.isEnabled = false
        filtersButton.isEnabled = false
        requestControls()
        retry.visibility = View.GONE
        snapshot?.let { submitCatalog(it,false) }
        status.setText(R.string.ids_preparing)
        val correlation = UUID.randomUUID()
        val started = SystemClock.elapsedRealtime()
        worker.execute {
            val outcome = runCatching { SheetConnection.prepareProductIds(token,id) {
                prefs.edit().putBoolean("pending_id_migration",true).commit()
            } }
            val success = outcome.getOrDefault(false) && prefs.edit().remove("pending_id_migration").commit()
            val code = if (success) EventCode.IDS_SAVED else if (hasPendingMigration())
                EventCode.IDS_UNKNOWN else EventCode.IDS_NOT_SENT
            Diagnostics.get(applicationContext).record(DiagnosticEvent(code,correlation=correlation,
                durationMs=SystemClock.elapsedRealtime()-started,local=Outcome.PRESERVED,
                remote=if(success) Outcome.COMMITTED else if(hasPendingMigration()) Outcome.UNKNOWN else Outcome.PRESERVED,
                retry=if(hasPendingMigration()) Retry.UNSAFE else Retry.NA,
                httpStatus=(outcome.exceptionOrNull() as? SheetAccessException)?.status))
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                if (success) {
                    finishStatus(R.string.ids_saved)
                    if (!busy && foreground) authorize(false)
                } else finishFailure(code,if(hasPendingMigration()) R.string.ids_unknown else R.string.ids_not_sent,record=false)
            }
        }
    }

    private fun showRequestDialog() {
        if (busy || !fresh || !requestReadable) return
        if (hasPendingRequest()) {
            AlertDialog.Builder(this).setTitle(R.string.request_unknown)
                .setMessage(getString(R.string.request_pending_detail, prefs.getString("request_draft","").orEmpty()))
                .setPositiveButton(R.string.reload_list) { _,_ -> authorize(false) }
                .setNegativeButton(android.R.string.cancel,null).show()
            return
        }
        val entry = EditText(this).apply {
            hint = getString(R.string.request_hint)
            textSize = 22f
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            filters = arrayOf(android.text.InputFilter.LengthFilter(Requests.MAX_TEXT))
            setText(prefs.getString("request_draft",""))
        }
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20),dp(12),dp(20),dp(12))
            addView(entry)
        }
        val dialog = AlertDialog.Builder(this).setTitle(R.string.request_title).setView(panel)
            .setPositiveButton(R.string.request_save,null)
            .setNegativeButton(android.R.string.cancel) { _,_ -> prefs.edit().remove("request_draft").apply() }
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val request = Requests.new(entry.text.toString())
                if (request == null) {
                    entry.error = getString(R.string.request_required)
                } else if (!busy && fresh && !hasPendingRequest()) {
                    if (!prefs.edit().putString("request_draft",request.item).commit()) {
                        entry.error = getString(R.string.connection_storage)
                    } else {
                        dialog.dismiss()
                        saveRequest(request)
                    }
                }
            }
            entry.requestFocus()
            dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        }
        dialog.show()
    }

    private fun showPendingRequests() {
        if (busy || !fresh || !requestReadable) return
        val items = requests.filter { it.status == "Pending" }.map { it.item }
        val builder = AlertDialog.Builder(this).setTitle(R.string.pending_title)
        if (items.isEmpty()) builder.setMessage(R.string.no_pending_items)
        else builder.setItems(items.toTypedArray()) { _,_ -> }
        builder.setPositiveButton(android.R.string.ok,null).show()
    }

    private fun saveRequest(request: ItemRequest) {
        val token = accessToken ?: return
        val id = activeId ?: return
        if (busy || !fresh || !foreground || savedId() != id || hasPendingRequest()) return
        busy = true
        fresh = false
        connect.isEnabled = false
        filtersButton.isEnabled = false
        requestControls()
        retry.visibility = View.GONE
        snapshot?.let { submitCatalog(it,false) }
        status.setText(R.string.request_saving)
        val started = SystemClock.elapsedRealtime()
        worker.execute {
            val setup = runCatching { SheetConnection.ensureRequests(token,id) }
            val result = if (setup.isFailure) RequestResult.NotSent(setup.exceptionOrNull() as? Exception)
            else RequestUpdate.apply(request,
                read = { SheetConnection.loadRequests(token,id) ?: throw InvalidSheetException() },
                journal = { prefs.edit().putString("pending_request_id",request.id)
                    .putString("pending_request_date",request.date).putString("request_draft",request.item).commit() },
                append = { SheetConnection.appendRequest(token,id,it) })
            val saved = result is RequestResult.Saved && clearRequest()
            val code = if (saved) EventCode.REQUEST_SAVED else if (result is RequestResult.NotSent)
                EventCode.REQUEST_NOT_SENT else EventCode.REQUEST_UNKNOWN
            val error = when(result) {
                is RequestResult.NotSent -> result.error
                is RequestResult.Unknown -> result.error
                else -> null
            }
            Diagnostics.get(applicationContext).record(DiagnosticEvent(code,
                correlation=UUID.fromString(request.id),durationMs=SystemClock.elapsedRealtime()-started,
                local=Outcome.PRESERVED,remote=when(code) {
                    EventCode.REQUEST_SAVED -> Outcome.COMMITTED
                    EventCode.REQUEST_UNKNOWN -> Outcome.UNKNOWN
                    else -> Outcome.PRESERVED
                },retry=if(code==EventCode.REQUEST_UNKNOWN) Retry.UNSAFE else Retry.NA,
                httpStatus=(error as? SheetAccessException)?.status))
            runOnUiThread {
                if (isDestroyed || isFinishing) return@runOnUiThread
                if (saved && result is RequestResult.Saved) {
                    requests = result.rows
                    fresh = foreground && accessToken != null && !refreshRequested
                    snapshot?.let { submitCatalog(it,fresh) }
                    finishStatus(R.string.request_saved)
                } else {
                    // Keep the entered draft and any durable pending identity.
                    finishFailure(code, if (code==EventCode.REQUEST_UNKNOWN) R.string.request_unknown
                        else R.string.request_not_sent,record=false)
                }
            }
        }
    }

    private fun readFilter() = CatalogFilter(
        category = prefs.getString("filter_category", null),
        frequency = prefs.getString("filter_frequency", null),
        query = prefs.getString("filter_query", "").orEmpty().take(200),
        requestedOnly = prefs.getBoolean("filter_requested", false),
        sort = runCatching { CatalogSort.valueOf(prefs.getString("filter_sort", "SHEET").orEmpty()) }
            .getOrDefault(CatalogSort.SHEET)
    )

    private fun saveFilter() {
        prefs.edit().putString("filter_category", filter.category)
            .putString("filter_frequency", filter.frequency)
            .putString("filter_query", filter.query)
            .putBoolean("filter_requested", filter.requestedOnly)
            .putString("filter_sort", filter.sort.name).apply()
    }

    private fun markSynced() {
        lastSync = System.currentTimeMillis()
        prefs.edit().putLong("last_sync_ms", lastSync).apply()
    }

    private fun updateSummary() {
        val current = snapshot
        val count = current?.let { getString(R.string.request_summary, it.totalRequested()) }
            ?: getString(R.string.request_summary_unknown)
        val time = if (lastSync > 0) DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
            .format(Date(lastSync)) else getString(R.string.sync_never)
        summary.text = getString(R.string.shopping_summary, count, time)
        filtersButton.text = getString(if (filter == CatalogFilter()) R.string.filter_groceries else R.string.filter_active)
    }

    private fun submitCatalog(full: CatalogSnapshot, current: Boolean, allowChanges: Boolean = current) {
        adapter.submit(filter.apply(full), current, allowChanges)
        updateSummary()
    }

    private fun showFilters() {
        val full = snapshot ?: return
        if (busy) return
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(12))
        }
        fun label(title: Int) = TextView(this).apply { text = getString(title); textSize = 18f }
        fun options(title: Int, choices: List<String>, selection: Int): Spinner {
            val spinner = Spinner(this).apply {
                id = View.generateViewId()
                minimumHeight = dp(48)
                contentDescription = getString(title)
                adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, choices)
                setSelection(selection.coerceIn(0, choices.lastIndex))
            }
            panel.addView(label(title).apply { labelFor = spinner.id })
            panel.addView(spinner)
            return spinner
        }
        val categories = filter.availableCategories(full.products)
        val category = options(R.string.filter_category_label,
            listOf(getString(R.string.all_categories)) + categories.map { it.ifBlank { getString(R.string.unassigned) } },
            filter.category?.let { categories.indexOf(it) + 1 } ?: 0)
        val frequencies = PurchaseFrequency.values + ""
        val frequency = options(R.string.frequency_label,
            listOf(getString(R.string.all_frequencies)) + frequencies.map { it.ifBlank { getString(R.string.unassigned) } },
            filter.frequency?.let { frequencies.indexOf(it) + 1 } ?: 0)
        val query = EditText(this).apply {
            id = View.generateViewId()
            hint = getString(R.string.search_products)
            setSingleLine(true)
            textSize = 20f
            filters = arrayOf(android.text.InputFilter.LengthFilter(200))
            setText(filter.query)
        }
        panel.addView(label(R.string.search_products).apply { labelFor = query.id })
        panel.addView(query)
        val requested = CheckBox(this).apply {
            text = getString(R.string.requested_only)
            textSize = 18f
            minHeight = dp(48)
            isChecked = filter.requestedOnly
        }
        panel.addView(requested)
        val sort = options(R.string.sort_products, listOf(getString(R.string.sort_sheet),
            getString(R.string.sort_name), getString(R.string.sort_frequency)), filter.sort.ordinal)
        fun applySelection(next: CatalogFilter) {
            filter = next
            saveFilter()
            snapshot?.let { submitCatalog(it, fresh, fresh && !busy) }
            list.setSelection(0)
        }
        val scroll = ScrollView(this).apply { addView(panel) }
        AlertDialog.Builder(this).setTitle(R.string.filter_groceries).setView(scroll)
            .setPositiveButton(R.string.apply_filters) { _, _ ->
                applySelection(CatalogFilter(
                    categories.getOrNull(category.selectedItemPosition - 1),
                    frequencies.getOrNull(frequency.selectedItemPosition - 1),
                    query.text.toString().trim(), requested.isChecked,
                    CatalogSort.entries[sort.selectedItemPosition.coerceIn(0, CatalogSort.entries.lastIndex)]
                ))
            }
            .setNeutralButton(R.string.filter_reset) { _, _ -> applySelection(CatalogFilter()) }
            .setNegativeButton(android.R.string.cancel, null).show()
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
