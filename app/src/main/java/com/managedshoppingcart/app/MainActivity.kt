package com.managedshoppingcart.app

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Diagnostics.get(this).installCrashHook()
        if (savedInstanceState == null) Diagnostics.get(this).record(DiagnosticEvent(EventCode.APP_STARTED))
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(20))
        }
        layout.addView(TextView(this).apply {
            text = getString(R.string.app_name)
            textSize = 32f
        })
        layout.addView(TextView(this).apply {
            text = getString(R.string.setup_pending)
            textSize = 22f
        })
        layout.addView(Button(this).apply {
            text = getString(R.string.diagnostics)
            minHeight = dp(56)
            setOnClickListener { startActivity(Intent(this@MainActivity, DiagnosticsActivity::class.java)) }
        })
        setContentView(layout)
        applySystemInsets(layout)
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
