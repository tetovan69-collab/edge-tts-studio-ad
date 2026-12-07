package com.example

import android.animation.ObjectAnimator
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.core.animation.doOnEnd
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.StudioApp
import com.example.util.AppCrashHandler
import com.example.util.AppLanguageManager
import com.example.util.CrashReport
import com.example.viewmodel.StartupViewModel

class MainActivity : ComponentActivity() {

    private val startupViewModel: StartupViewModel by viewModels()

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLanguageManager.wrapContext(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = runCatching { installSplashScreen() }.getOrNull()
        super.onCreate(savedInstanceState)

        AppCrashHandler.install(this)

        try {
            splashScreen?.setKeepOnScreenCondition {
                !startupViewModel.state.value.isReady
            }
            splashScreen?.setOnExitAnimationListener { splashScreenViewProvider ->
                runCatching {
                    val fadeOut = ObjectAnimator.ofFloat(
                        splashScreenViewProvider.view,
                        View.ALPHA,
                        1f,
                        0f
                    ).apply {
                        interpolator = DecelerateInterpolator()
                        duration = 280L
                        doOnEnd { splashScreenViewProvider.remove() }
                    }
                    fadeOut.start()
                }.onFailure {
                    splashScreenViewProvider.remove()
                }
            }

            runCatching { enableEdgeToEdge() }
            setContent {
                val startupState = startupViewModel.state.collectAsStateWithLifecycle().value
                StudioApp(startupState = startupState)
            }
        } catch (t: Throwable) {
            val report = AppCrashHandler.recordThrowable(this, t, persist = false)
            renderInlineCrashFallback(report)
        }
    }

    private fun renderInlineCrashFallback(report: CrashReport) {
        val dp = { v: Int -> (v * resources.displayMetrics.density).toInt() }
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#090E1A"))
            isFillViewport = true
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(40), dp(20), dp(28))
        }
        box.addView(TextView(this).apply {
            text = runCatching { getString(R.string.crash_dialog_title) }.getOrDefault("Startup Error")
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.parseColor("#F87171"))
        })
        box.addView(TextView(this).apply {
            text = "${report.culpritLocation}\n${report.exceptionClass}: ${report.message}\n\n${report.stackTrace}"
            textSize = 12f
            typeface = Typeface.MONOSPACE
            setTextColor(Color.parseColor("#E2E8F0"))
            setPadding(0, dp(14), 0, dp(18))
            setTextIsSelectable(true)
        })
        box.addView(Button(this).apply {
            text = runCatching { getString(R.string.crash_action_copy) }.getOrDefault("Copy Error")
            setOnClickListener {
                AppCrashHandler.copyReportToClipboard(this@MainActivity, report)
                Toast.makeText(
                    this@MainActivity,
                    runCatching { getString(R.string.crash_copied_toast) }.getOrDefault("Copied"),
                    Toast.LENGTH_SHORT
                ).show()
            }
        })
        box.addView(Button(this).apply {
            text = runCatching { getString(R.string.crash_action_restart) }.getOrDefault("Restart")
            setOnClickListener {
                startActivity(Intent(this@MainActivity, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                })
                finish()
            }
        })
        scroll.addView(box)
        setContentView(scroll)
    }
}
