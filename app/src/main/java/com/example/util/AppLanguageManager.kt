package com.example.util

import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.content.res.Configuration
import android.content.res.Resources
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSavedStateRegistryOwner
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import java.util.Locale

enum class AppLanguage(
    val code: String,
    val isRtl: Boolean
) {
    ENGLISH(code = "en", isRtl = false),
    ARABIC(code = "ar", isRtl = true);

    fun toggled(): AppLanguage = if (this == ENGLISH) ARABIC else ENGLISH

    companion object {
        fun fromCode(code: String?): AppLanguage =
            entries.firstOrNull { it.code.equals(code?.trim(), ignoreCase = true) } ?: ENGLISH
    }
}

class AppLanguageStore(context: Context) {

    private val prefs = (context.applicationContext ?: context)
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getLanguage(): AppLanguage {
        return runCatching {
            AppLanguage.fromCode(prefs.getString(KEY_APP_LANGUAGE, AppLanguage.ENGLISH.code))
        }.getOrDefault(AppLanguage.ENGLISH)
    }

    fun setLanguage(language: AppLanguage) {
        prefs.edit()
            .putString(KEY_APP_LANGUAGE, language.code)
            .commit()
    }

    fun clearForTesting() {
        prefs.edit().clear().commit()
    }

    companion object {
        private const val PREFS_NAME = "edge_tts_app_prefs"
        private const val KEY_APP_LANGUAGE = "app_language_code"
    }
}

val LocalAppLanguage = staticCompositionLocalOf { AppLanguage.ENGLISH }

private class LocalizedActivityContextWrapper(
    base: Context,
    private val localizedConfigContext: Context
) : ContextWrapper(base) {
    override fun getResources(): Resources = localizedConfigContext.resources
    override fun getAssets(): AssetManager = localizedConfigContext.assets
}

object AppLanguageManager {

    fun wrapContext(base: Context, language: AppLanguage? = null): Context {
        return runCatching {
            val resolvedLanguage = language ?: AppLanguageStore(base).getLanguage()
            val locale = Locale.forLanguageTag(resolvedLanguage.code)
            Locale.setDefault(locale)
            val config = Configuration(base.resources.configuration).apply {
                setLocale(locale)
                setLayoutDirection(locale)
            }
            base.createConfigurationContext(config)
        }.getOrElse { base }
    }

    fun wrapComposeContext(base: Context, language: AppLanguage): Context {
        return runCatching {
            val localizedConfigContext = wrapContext(base, language)
            if (localizedConfigContext === base) {
                base
            } else {
                LocalizedActivityContextWrapper(base, localizedConfigContext)
            }
        }.getOrElse { base }
    }
}

@Composable
fun AppLocaleProvider(
    language: AppLanguage,
    content: @Composable () -> Unit
) {
    val baseContext = LocalContext.current
    val localizedContext = remember(baseContext, language) {
        AppLanguageManager.wrapComposeContext(baseContext, language)
    }
    val layoutDirection = if (language.isRtl) LayoutDirection.Rtl else LayoutDirection.Ltr

    val activity = remember(baseContext) { baseContext.findActivity() }
    val registryOwner = LocalActivityResultRegistryOwner.current
        ?: (activity as? ActivityResultRegistryOwner)
    val backPressedOwner = LocalOnBackPressedDispatcherOwner.current
        ?: (activity as? OnBackPressedDispatcherOwner)
    val lifecycleOwner = LocalLifecycleOwner.current
    val savedStateOwner = LocalSavedStateRegistryOwner.current
    val viewModelStoreOwner = LocalViewModelStoreOwner.current

    val providedValues = buildList<ProvidedValue<*>> {
        add(LocalAppLanguage provides language)
        add(LocalContext provides localizedContext)
        add(LocalConfiguration provides localizedContext.resources.configuration)
        add(LocalLayoutDirection provides layoutDirection)
        add(LocalLifecycleOwner provides lifecycleOwner)
        add(LocalSavedStateRegistryOwner provides savedStateOwner)
        if (registryOwner != null) {
            add(LocalActivityResultRegistryOwner provides registryOwner)
        }
        if (backPressedOwner != null) {
            add(LocalOnBackPressedDispatcherOwner provides backPressedOwner)
        }
        if (viewModelStoreOwner != null) {
            add(LocalViewModelStoreOwner provides viewModelStoreOwner)
        }
    }

    CompositionLocalProvider(
        values = providedValues.toTypedArray(),
        content = content
    )
}
