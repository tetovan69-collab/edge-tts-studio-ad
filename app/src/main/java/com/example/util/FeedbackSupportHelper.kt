package com.example.util

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import com.example.BuildConfig
import com.example.R

enum class FeedbackLaunchResult {
    OPENED_EMAIL_APP,
    COPIED_FALLBACK
}

object FeedbackSupportHelper {

    const val SUPPORT_EMAIL = "edgettsstudio@gmail.com"
    const val EMAIL_SUBJECT = "Edge TTS Studio - Feedback & Support"

    fun buildDiagnosticEmailBody(context: Context): String {
        val versionName = BuildConfig.VERSION_NAME
        val versionCode = BuildConfig.VERSION_CODE
        val manufacturer = Build.MANUFACTURER?.takeIf { it.isNotBlank() }?.replaceFirstChar { it.uppercaseChar() } ?: "Android"
        val model = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Device"
        val deviceName = if (model.startsWith(manufacturer, ignoreCase = true)) model else "$manufacturer $model"
        val androidRelease = Build.VERSION.RELEASE ?: "Unknown"
        val sdkInt = Build.VERSION.SDK_INT
        val languageCode = runCatching { AppLanguageStore(context).getLanguage().code }.getOrDefault("en")

        return buildString {
            appendLine("--- Diagnostic Details (Please keep for faster support) ---")
            appendLine("App: Edge TTS Studio v$versionName ($versionCode)")
            appendLine("Device: $deviceName")
            appendLine("Android OS: $androidRelease (API $sdkInt)")
            appendLine("App Language: $languageCode")
            appendLine("------------------------------------------------------------")
            appendLine()
            appendLine("Your message / feedback:")
            appendLine()
        }
    }

    fun buildFeedbackEmailIntent(context: Context): Intent {
        return Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:$SUPPORT_EMAIL")
            putExtra(Intent.EXTRA_SUBJECT, EMAIL_SUBJECT)
            putExtra(Intent.EXTRA_TEXT, buildDiagnosticEmailBody(context))
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    fun copyEmailToClipboard(context: Context): Boolean {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            ?: return false
        val clip = ClipData.newPlainText(SUPPORT_EMAIL, SUPPORT_EMAIL)
        clipboard.setPrimaryClip(clip)
        return true
    }

    fun openFeedbackEmailOrCopy(
        context: Context,
        onFallbackCopied: ((String) -> Unit)? = null
    ): FeedbackLaunchResult {
        val emailIntent = buildFeedbackEmailIntent(context)
        return try {
            context.startActivity(emailIntent)
            FeedbackLaunchResult.OPENED_EMAIL_APP
        } catch (_: ActivityNotFoundException) {
            handleNoEmailClientFallback(context, onFallbackCopied)
        } catch (_: SecurityException) {
            handleNoEmailClientFallback(context, onFallbackCopied)
        }
    }

    private fun handleNoEmailClientFallback(
        context: Context,
        onFallbackCopied: ((String) -> Unit)?
    ): FeedbackLaunchResult {
        copyEmailToClipboard(context)
        val message = context.getString(R.string.contact_feedback_copied_toast)
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        onFallbackCopied?.invoke(message)
        return FeedbackLaunchResult.COPIED_FALLBACK
    }
}
