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
import android.widget.ImageButton
import android.app.Dialog
import android.graphics.Color
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.inputmethod.InputMethodManager
import android.content.Context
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
    private lateinit var connect: ImageButton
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
    private lateinit var search: EditText
    private lateinit var clearSearch: Button
    private lateinit var emptyResults: TextView
    private var otherDialog: Dialog? = null
    private var otherEntry: EditText? = null
    private var otherAdd: Button? = null
    private var otherClear: Button? = null
    private var otherMessage: TextView? = null
    private var otherList: ListView? = null
    private var otherRowsAdapter: ArrayAdapter<String>? = null
    private var renderedOtherRows: List<String>? = null
    private var submittingRequest: ItemRequest? = null
    private var warning = false
    private var statusMessage = R.string.connection_needed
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
        otherAdd?.isEnabled = !busy && fresh && requestReadable && !hasPendingRequest() &&
            Requests.text(otherEntry?.text?.toString().orEmpty()) != null
        otherEntry?.isEnabled = !busy && !hasPendingRequest()
        otherClear?.isEnabled = !busy && !hasPendingRequest() && otherEntry?.text?.isNotEmpty() == true
        renderOtherItems()
    }
    private fun button(label: Int, height: Int = 52) = Button(this).apply {
        text=getString(label); textSize=20f; minHeight=dp(height); isAllCaps=false
    }
    private fun EditText.watch(change: (String) -> Unit) {
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) { change(s?.toString().orEmpty()) }
            override fun afterTextChanged(s: Editable?) = Unit
        })
    }
    private fun hideKeyboard(view: View) {
        (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(view.windowToken,0)
    }
    private fun setStatus(message: Int) {
        statusMessage=message
        when(message) {
            R.string.connection_checking,R.string.saving_quantity,R.string.request_saving,R.string.ids_preparing -> Unit
            R.string.catalog_ready,R.string.quantity_saved,R.string.request_saved,R.string.ids_saved -> warning=false
            else -> warning=true
        }
        status.setText(message)
        status.visibility=if(warning) View.VISIBLE else View.GONE
        if(!warning) retry.visibility=View.GONE
        renderOtherItems()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Diagnostics.get(this).installCrashHook()
        if (savedInstanceState == null) Diagnostics.get(this).record(DiagnosticEvent(EventCode.APP_STARTED))
        awaitingPicker = savedInstanceState?.getBoolean("awaiting_picker") == true
        busy = awaitingPicker
        filter = readFilter().copy(query = savedInstanceState?.getString("search_query").orEmpty())
        lastSync = prefs.getLong("last_sync_ms", 0L)
        val layout = LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL
            setPadding(dp(8),dp(4),dp(8),dp(4))
            isFocusableInTouchMode=true
        }
        val header=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL }
        header.addView(TextView(this).apply { text=getString(R.string.app_name); textSize=26f },
            LinearLayout.LayoutParams(0,-2,1f))
        connect=ImageButton(this).apply {
            setImageResource(R.drawable.ic_settings)
            contentDescription=getString(R.string.settings_title)
            setPadding(dp(14),dp(14),dp(14),dp(14))
            scaleType=android.widget.ImageView.ScaleType.FIT_CENTER
            isEnabled=!busy
            setOnClickListener { showSettings() }
        }
        header.addView(connect,LinearLayout.LayoutParams(dp(52),dp(52)))
        layout.addView(header)
        val searchRow=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL; gravity=Gravity.CENTER_VERTICAL }
        search=EditText(this).apply {
            hint=getString(R.string.search_products); contentDescription=hint
            textSize=24f; minHeight=dp(60); setSingleLine(true)
            inputType=android.text.InputType.TYPE_CLASS_TEXT
            imeOptions=android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            filters=arrayOf(android.text.InputFilter.LengthFilter(200))
            setText(filter.query)
        }
        clearSearch=button(R.string.clear_search,60).apply {
            isEnabled=filter.query.isNotEmpty()
            setOnClickListener { search.setText("") }
        }
        searchRow.addView(search,LinearLayout.LayoutParams(0,-2,1f))
        searchRow.addView(clearSearch)
        layout.addView(searchRow)
        val nav=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
        filtersButton=button(R.string.filter_groceries).apply { isEnabled=false; setOnClickListener { showFilters() } }
        nav.addView(filtersButton,LinearLayout.LayoutParams(0,-2,1f))
        nav.addView(button(R.string.other_items).apply { setOnClickListener { showOtherItems() } },LinearLayout.LayoutParams(0,-2,1f))
        layout.addView(nav)
        summary=TextView(this).apply { textSize=16f; setSingleLine(true); ellipsize=android.text.TextUtils.TruncateAt.END }
        layout.addView(summary)
        status=TextView(this).apply { textSize=20f; accessibilityLiveRegion=View.ACCESSIBILITY_LIVE_REGION_POLITE }
        layout.addView(status)
        retry=button(R.string.reload_list).apply {
            visibility=View.GONE; setOnClickListener { if(savedId()==null) showSettings() else authorize(false) }
        }
        layout.addView(retry)
        emptyResults=TextView(this).apply {
            textSize=22f; gravity=Gravity.CENTER; setPadding(dp(8),dp(12),dp(8),dp(12)); visibility=View.GONE
        }
        layout.addView(emptyResults)
        images = CatalogImages(this)
        adapter = CatalogAdapter(this, images, ::changeQuantity)
        list = ListView(this).apply {
            adapter = this@MainActivity.adapter
            itemsCanFocus = true
            descendantFocusability = android.view.ViewGroup.FOCUS_AFTER_DESCENDANTS
        }
        layout.addView(list, LinearLayout.LayoutParams(-1, 0, 1f))
        search.watch { query ->
            filter=filter.copy(query=query)
            clearSearch.isEnabled=query.isNotEmpty()
            snapshot?.let { submitCatalog(it,fresh,fresh && !busy) }
            list.setSelection(0)
        }
        search.setOnEditorActionListener { _, action, _ ->
            if(action==android.view.inputmethod.EditorInfo.IME_ACTION_DONE) {
                hideKeyboard(search); search.clearFocus(); true
            } else false
        }
        updateSummary()
        setContentView(layout)
        applySystemInsets(layout)
        layout.requestFocus()
        setStatus(if(savedId()==null) R.string.connection_needed else R.string.connection_checking)
        if(savedInstanceState?.getBoolean("other_open")==true) showOtherItems()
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
        outState.putString("search_query",filter.query)
        outState.putBoolean("other_open",otherDialog?.isShowing==true)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        otherDialog?.dismiss()
        images.close()
        super.onDestroy()
    }

    private fun savedId() = SheetContract.selectedId(prefs.getString("file_id", null))

    private fun authorize(pick: Boolean) {
        if (busy || !foreground) return
        if (pick && (prefs.getBoolean("pending_write",false) || hasPendingRequest() || hasPendingMigration())) {
            setStatus(if (hasPendingRequest()) R.string.request_unknown else if (hasPendingMigration()) R.string.ids_unknown else R.string.update_unknown)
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
        setStatus(R.string.connection_checking)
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
                            if(clearRequest()) {
                                otherEntry?.setText("")
                                Diagnostics.get(this).record(DiagnosticEvent(EventCode.REQUEST_SAVED,correlation=UUID.fromString(pending.id),remote=Outcome.COMMITTED))
                            }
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
        if (snapshot != null) {
            status.text = getString(R.string.catalog_stale,getString(message)); status.visibility=View.VISIBLE
        }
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
        setStatus(R.string.saving_quantity)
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
        setStatus(message)
        if(message in listOf(R.string.request_unknown,R.string.ids_unknown,R.string.update_unknown)) retry.visibility=if(savedId()!=null) View.VISIBLE else View.GONE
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
        setStatus(R.string.ids_preparing)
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

    private fun showSettings() {
        if(busy) return
        val panel=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(12),dp(8),dp(12),dp(8)) }
        panel.addView(TextView(this).apply { text=getString(R.string.caregiver); textSize=24f })
        panel.addView(TextView(this).apply { text=status.text; textSize=18f })
        val sync=if(lastSync>0) DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.SHORT).format(Date(lastSync))
            else getString(R.string.sync_never)
        panel.addView(TextView(this).apply { text=getString(R.string.sync_detail,sync); textSize=18f })
        panel.addView(TextView(this).apply { text= snapshot?.let { getString(R.string.request_summary,it.totalRequested()) } ?: getString(R.string.request_summary_unknown); textSize=18f })
        val dialog=AlertDialog.Builder(this).setTitle(R.string.settings_title)
            .setView(ScrollView(this).apply { addView(panel) }).setPositiveButton(R.string.back_to_groceries,null).create()
        fun option(label: Int,action: () -> Unit) {
            panel.addView(button(label,56).apply { setOnClickListener { dialog.dismiss(); action() } })
        }
        option(if(savedId()==null) R.string.connect_sheet else R.string.change_sheet) { authorize(true) }
        option(R.string.reload_list) { authorize(savedId()==null) }
        option(R.string.diagnostics) { startActivity(Intent(this,DiagnosticsActivity::class.java)) }
        option(R.string.delivery_settings) {
            AlertDialog.Builder(this).setTitle(R.string.delivery_settings).setMessage(when(deliveryConfigured) {
                true -> R.string.delivery_configured
                false -> R.string.delivery_not_configured
                null -> R.string.delivery_settings_unknown
            }).setPositiveButton(android.R.string.ok,null).show()
        }
        option(R.string.prepare_product_ids) { showProductIdPreparation() }
        dialog.show()
    }

    private fun showOtherItems() {
        if(otherDialog?.isShowing==true) return
        hideKeyboard(search)
        val dialog=Dialog(this,android.R.style.Theme_Material_Light_NoActionBar)
        val panel=LinearLayout(this).apply {
            orientation=LinearLayout.VERTICAL; setPadding(dp(12),dp(8),dp(12),dp(8)); isFocusableInTouchMode=true
        }
        panel.addView(TextView(this).apply { text=getString(R.string.other_items); textSize=28f })
        panel.addView(button(R.string.back_to_groceries,56).apply { setOnClickListener { dialog.dismiss() } })
        val entry=EditText(this).apply {
            hint=getString(R.string.request_hint); contentDescription=hint; textSize=24f; minHeight=dp(64)
            inputType=android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            setSingleLine(true); filters=arrayOf(android.text.InputFilter.LengthFilter(Requests.MAX_TEXT))
            setText(prefs.getString("request_draft",""))
        }
        otherEntry=entry
        panel.addView(entry)
        val actions=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
        val add=button(R.string.add_item,64).apply {
            setTextColor(Color.WHITE)
            backgroundTintList=android.content.res.ColorStateList(
                arrayOf(intArrayOf(-android.R.attr.state_enabled),intArrayOf()),intArrayOf(Color.DKGRAY,Color.rgb(0,102,51)))
            setOnClickListener { submitOtherItem() }
        }
        otherAdd=add
        val clear=button(R.string.clear_text,64).apply {
            setOnClickListener {
                if(!busy && !hasPendingRequest()) { prefs.edit().remove("request_draft").apply(); entry.setText("") }
            }
        }
        otherClear=clear
        actions.addView(add,LinearLayout.LayoutParams(0,-2,2f))
        actions.addView(clear,LinearLayout.LayoutParams(0,-2,1f))
        panel.addView(actions)
        val message=TextView(this).apply { textSize=18f; minLines=2; accessibilityLiveRegion=View.ACCESSIBILITY_LIVE_REGION_POLITE }
        otherMessage=message
        panel.addView(message)
        panel.addView(TextView(this).apply { text=getString(R.string.pending_title); textSize=22f })
        val rowAdapter=object : ArrayAdapter<String>(this,android.R.layout.simple_list_item_1, mutableListOf<String>()) {
            override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup): View =
                super.getView(position,convertView,parent).apply {
                    if(this is TextView) { textSize=22f; minHeight=dp(68); setPadding(dp(8),dp(12),dp(8),dp(12)) }
                }
        }
        otherRowsAdapter=rowAdapter
        renderedOtherRows=null
        val rows=ListView(this).apply { adapter=rowAdapter }
        otherList=rows
        panel.addView(rows,LinearLayout.LayoutParams(-1,0,1f))
        entry.watch {
            if(!busy && !hasPendingRequest()) { prefs.edit().putString("request_draft",it).apply(); requestControls() }
        }
        otherDialog=dialog
        dialog.setOnDismissListener {
            hideKeyboard(entry)
            otherDialog=null; otherEntry=null; otherAdd=null; otherClear=null; otherMessage=null; otherList=null
            otherRowsAdapter=null; renderedOtherRows=null
        }
        dialog.setContentView(panel)
        dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
            android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        dialog.show()
        dialog.window?.setLayout(-1,-1)
        applySystemInsets(panel)
        panel.requestFocus()
        requestControls()
    }

    private fun renderOtherItems() {
        val adapter=otherRowsAdapter ?: return
        val rows=OtherItemsState.rows(requests,submittingRequest ?: pendingRequest(),submittingRequest!=null)
        otherMessage?.text=getString(when {
            submittingRequest!=null -> R.string.request_saving
            hasPendingRequest() -> R.string.request_unknown
            !requestReadable && busy -> R.string.connection_checking
            !requestReadable -> R.string.other_unavailable
            statusMessage==R.string.request_not_sent -> R.string.request_not_sent
            !fresh && !busy -> R.string.other_reload
            statusMessage==R.string.request_saved -> R.string.request_saved
            else -> R.string.other_prompt
        })
        val labels=rows.map { row ->
            val state=getString(when(row.state) {
                OtherItemStatus.SAVING -> R.string.other_saving
                OtherItemStatus.UNKNOWN -> R.string.other_unknown
                OtherItemStatus.REQUESTED -> R.string.other_requested
            })
            row.item + "\n" + state
        }.ifEmpty { listOf(getString(if(requestReadable) R.string.no_pending_items else R.string.other_list_unavailable)) }
        if(renderedOtherRows!=labels) {
            renderedOtherRows=labels
            adapter.setNotifyOnChange(false)
            adapter.clear()
            adapter.addAll(labels)
            adapter.notifyDataSetChanged()
            if(submittingRequest!=null) otherList?.setSelection(0)
        }
    }

    private fun submitOtherItem() {
        val entry=otherEntry ?: return
        if(busy || !fresh || !requestReadable || !foreground || accessToken==null || savedId()!=activeId || hasPendingRequest()) return
        val request=Requests.new(entry.text.toString())
        if(request==null) { entry.error=getString(R.string.request_required); return }
        if(!prefs.edit().putString("request_draft",request.item).commit()) {
            entry.error=getString(R.string.connection_storage); return
        }
        hideKeyboard(entry)
        submittingRequest=request
        saveRequest(request)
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
        setStatus(R.string.request_saving)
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
                submittingRequest=null
                if (saved && result is RequestResult.Saved) {
                    requests = result.rows
                    otherEntry?.setText("")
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
        query = "",
        requestedOnly = prefs.getBoolean("filter_requested", false),
        sort = runCatching { CatalogSort.valueOf(prefs.getString("filter_sort", "SHEET").orEmpty()) }
            .getOrDefault(CatalogSort.SHEET)
    )

    private fun saveFilter() {
        prefs.edit().putString("filter_category", filter.category)
            .putString("filter_frequency", filter.frequency)
            .remove("filter_query")
            .putBoolean("filter_requested", filter.requestedOnly)
            .putString("filter_sort", filter.sort.name).apply()
    }

    private fun markSynced() {
        lastSync = System.currentTimeMillis()
        prefs.edit().putLong("last_sync_ms", lastSync).apply()
    }

    private fun updateSummary() {
        val restricted=filter.hasRestrictions()
        summary.text=getString(R.string.filters_active_notice)
        summary.visibility=if(restricted) View.VISIBLE else View.GONE
        filtersButton.setText(if(restricted) R.string.filter_active else R.string.filter_groceries)
        val current=snapshot
        val empty=current!=null && filter.apply(current).products.isEmpty()
        emptyResults.setText(if(filter.query.isNotBlank() || restricted) R.string.no_matching_products else R.string.catalog_empty)
        emptyResults.visibility=if(empty) View.VISIBLE else View.GONE
    }

    private fun submitCatalog(full: CatalogSnapshot, current: Boolean, allowChanges: Boolean = current) {
        adapter.submit(filter.apply(full),current,allowChanges)
        updateSummary()
    }

    private fun showFilters() {
        val full = snapshot ?: return
        if (busy) return
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(12))
        }
        fun label(title: Int) = TextView(this).apply { text = getString(title); textSize = 20f }
        fun options(title: Int, choices: List<String>, selection: Int): Spinner {
            val spinner = Spinner(this).apply {
                id = View.generateViewId()
                minimumHeight = dp(48)
                contentDescription = getString(title)
                adapter = object : ArrayAdapter<String>(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, choices) {
                    override fun getView(position: Int, convertView: View?, parent: android.view.ViewGroup): View =
                        super.getView(position,convertView,parent).apply { if(this is TextView) { textSize=20f; minHeight=dp(52) } }
                    override fun getDropDownView(position: Int, convertView: View?, parent: android.view.ViewGroup): View =
                        super.getDropDownView(position,convertView,parent).apply { if(this is TextView) { textSize=20f; minHeight=dp(56) } }
                }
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
        val requested = CheckBox(this).apply {
            text = getString(R.string.requested_only)
            textSize = 20f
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
        val scroll=ScrollView(this).apply { addView(panel) }
        val dialog=AlertDialog.Builder(this).setTitle(R.string.sort_filter_title).setView(scroll).create()
        panel.addView(button(R.string.apply_filters,56).apply {
            setOnClickListener {
                applySelection(CatalogFilter(
                    categories.getOrNull(category.selectedItemPosition - 1),
                    frequencies.getOrNull(frequency.selectedItemPosition - 1),
                    filter.query, requested.isChecked,
                    CatalogSort.entries[sort.selectedItemPosition.coerceIn(0, CatalogSort.entries.lastIndex)]
                ))
                dialog.dismiss()
            }
        })
        panel.addView(button(R.string.filter_reset,56).apply {
            setOnClickListener { applySelection(filter.clearRestrictions()); dialog.dismiss() }
        })
        panel.addView(button(android.R.string.cancel,56).apply { setOnClickListener { dialog.dismiss() } })
        dialog.show()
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
