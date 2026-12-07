package com.example.ui

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import com.example.MainActivity
import com.example.R
import com.example.util.AppCrashHandler
import com.example.util.AppLanguageManager
import com.example.util.CrashReport

class CrashRecoveryActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguageManager.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val report = extractReport(intent)
            ?: AppCrashHandler.consumePersistedCrash(this)
            ?: CrashReport(
                exceptionClass = "UnknownError",
                message = "No diagnostic payload recorded.",
                culpritLocation = "Unknown location",
                threadName = "main",
                timestampMs = System.currentTimeMillis(),
                stackTrace = "",
                isMainThread = true
            )

        val dp = { value: Int -> (value * resources.displayMetrics.density).toInt() }

        val rootScroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#090E1A"))
            isFillViewport = true
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(36), dp(20), dp(28))
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val titleView = TextView(this).apply {
            text = getString(R.string.crash_dialog_title)
            textSize = 22f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#F87171"))
        }

        val subtitleView = TextView(this).apply {
            text = getString(R.string.crash_dialog_subtitle)
            textSize = 14f
            setTextColor(Color.parseColor("#CBD5E1"))
            setPadding(0, dp(8), 0, dp(16))
        }

        val summaryView = TextView(this).apply {
            text = buildString {
                appendLine("${getString(R.string.crash_location_label)}:")
                appendLine(report.culpritLocation)
                appendLine()
                appendLine("${getString(R.string.crash_exception_label)}: ${report.exceptionClass}")
                appendLine("${getString(R.string.crash_message_label)}: ${report.message}")
            }
            textSize = 14f
            setTextColor(Color.parseColor("#E2E8F0"))
            setBackgroundColor(Color.parseColor("#111827"))
            setPadding(dp(14), dp(14), dp(14), dp(14))
            setTextIsSelectable(true)
        }

        val traceHeader = TextView(this).apply {
            text = getString(R.string.crash_stacktrace_label)
            textSize = 13f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#22D3EE"))
            setPadding(0, dp(16), 0, dp(6))
        }

        val traceView = TextView(this).apply {
            text = report.stackTrace.ifBlank { report.message }
            textSize = 11.5f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#94A3B8"))
            setBackgroundColor(Color.parseColor("#0F172A"))
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setTextIsSelectable(true)
        }

        val buttonRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(20), 0, 0)
        }

        val copyBtn = Button(this).apply {
            text = getString(R.string.crash_action_copy)
            setOnClickListener {
                AppCrashHandler.copyReportToClipboard(this@CrashRecoveryActivity, report)
                Toast.makeText(
                    this@CrashRecoveryActivity,
                    getString(R.string.crash_copied_toast),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }

        val restartBtn = Button(this).apply {
            text = getString(R.string.crash_action_restart)
            setOnClickListener {
                AppCrashHandler.dismissActiveCrash(this@CrashRecoveryActivity)
                val relaunch = Intent(this@CrashRecoveryActivity, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                }
                startActivity(relaunch)
                finish()
            }
        }

        val btnParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
            marginEnd = dp(8)
        }
        val restartParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)

        buttonRow.addView(copyBtn, btnParams)
        buttonRow.addView(restartBtn, restartParams)

        container.addView(titleView)
        container.addView(subtitleView)
        container.addView(summaryView)
        container.addView(traceHeader)
        container.addView(traceView)
        container.addView(buttonRow)
        rootScroll.addView(container)
        setContentView(rootScroll)
    }

    private fun extractReport(intent: Intent?): CrashReport? {
        val exc = intent?.getStringExtra(EXTRA_EXCEPTION_CLASS) ?: return null
        return CrashReport(
            exceptionClass = exc,
            message = intent.getStringExtra(EXTRA_MESSAGE).orEmpty(),
            culpritLocation = intent.getStringExtra(EXTRA_CULPRIT).orEmpty(),
            threadName = intent.getStringExtra(EXTRA_THREAD).orEmpty(),
            timestampMs = intent.getLongExtra(EXTRA_TIMESTAMP, 0L),
            stackTrace = intent.getStringExtra(EXTRA_STACK_TRACE).orEmpty(),
            isMainThread = true
        )
    }

    companion object {
        private const val EXTRA_EXCEPTION_CLASS = "extra_exception_class"
        private const val EXTRA_MESSAGE = "extra_message"
        private const val EXTRA_CULPRIT = "extra_culprit"
        private const val EXTRA_THREAD = "extra_thread"
        private const val EXTRA_TIMESTAMP = "extra_timestamp"
        private const val EXTRA_STACK_TRACE = "extra_stack_trace"

        fun createIntent(context: Context, report: CrashReport): Intent {
            return Intent(context, CrashRecoveryActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                putExtra(EXTRA_EXCEPTION_CLASS, report.exceptionClass)
                putExtra(EXTRA_MESSAGE, report.message)
                putExtra(EXTRA_CULPRIT, report.culpritLocation)
                putExtra(EXTRA_THREAD, report.threadName)
                putExtra(EXTRA_TIMESTAMP, report.timestampMs)
                putExtra(EXTRA_STACK_TRACE, report.stackTrace.take(12_000))
            }
        }
    }
}
