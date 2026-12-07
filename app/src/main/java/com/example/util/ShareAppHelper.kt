package com.example.util

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.example.R

object ShareAppHelper {

    const val SHARE_SUBJECT = "Edge TTS Studio"
    const val TELEGRAM_CHANNEL_URL = "https://t.me/EdgeTTSStudio"
    const val CHOOSER_TITLE = "Share Edge TTS Studio"

    fun buildShareMessage(
        context: Context,
        language: AppLanguage = AppLanguageStore(context).getLanguage()
    ): String {
        val localizedContext = AppLanguageManager.wrapContext(context, language)
        return localizedContext.getString(R.string.share_app_message)
    }

    fun buildSendIntent(
        context: Context,
        language: AppLanguage = AppLanguageStore(context).getLanguage()
    ): Intent {
        return Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, SHARE_SUBJECT)
            putExtra(Intent.EXTRA_TEXT, buildShareMessage(context, language))
        }
    }

    fun buildChooserIntent(
        context: Context,
        language: AppLanguage = AppLanguageStore(context).getLanguage()
    ): Intent {
        val sendIntent = buildSendIntent(context, language)
        val localizedContext = AppLanguageManager.wrapContext(context, language)
        val chooserTitle = localizedContext.getString(R.string.share_app_chooser_title)
        return Intent.createChooser(sendIntent, chooserTitle).apply {
            if (context.findActivity() == null) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    fun shareApp(
        context: Context,
        language: AppLanguage = AppLanguageStore(context).getLanguage()
    ): Boolean {
        val activity = context.findActivity()
        val launchContext = activity ?: context
        val chooserIntent = buildChooserIntent(launchContext, language)
        return try {
            launchContext.startActivity(chooserIntent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    fun buildTelegramChannelIntent(context: Context? = null): Intent {
        return Intent(Intent.ACTION_VIEW, Uri.parse(TELEGRAM_CHANNEL_URL)).apply {
            if (context?.findActivity() == null) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }

    fun openTelegramChannel(
        context: Context,
        language: AppLanguage = AppLanguageStore(context).getLanguage(),
        onFallbackCopied: ((String) -> Unit)? = null
    ): Boolean {
        val activity = context.findActivity()
        val launchContext = activity ?: context
        val viewIntent = buildTelegramChannelIntent(launchContext)
        return try {
            launchContext.startActivity(viewIntent)
            true
        } catch (_: ActivityNotFoundException) {
            copyChannelUrlFallback(context, language, onFallbackCopied)
            false
        } catch (_: SecurityException) {
            copyChannelUrlFallback(context, language, onFallbackCopied)
            false
        } catch (_: Exception) {
            copyChannelUrlFallback(context, language, onFallbackCopied)
            false
        }
    }

    private fun copyChannelUrlFallback(
        context: Context,
        language: AppLanguage,
        onFallbackCopied: ((String) -> Unit)?
    ) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(TELEGRAM_CHANNEL_URL, TELEGRAM_CHANNEL_URL))
        val localizedContext = AppLanguageManager.wrapContext(context, language)
        val msg = localizedContext.getString(R.string.telegram_channel_open_failed_copied)
        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
        onFallbackCopied?.invoke(msg)
    }
}
