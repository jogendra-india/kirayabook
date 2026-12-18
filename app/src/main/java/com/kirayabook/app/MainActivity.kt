package com.kirayabook.app

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.kirayabook.app.notify.Daily
import com.kirayabook.app.ui.KirayaRoot
import com.kirayabook.app.ui.LanguageScreen
import com.kirayabook.app.ui.LocalHindi
import com.kirayabook.app.ui.LockScreen
import com.kirayabook.app.ui.theme.KirayaTheme
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {
    private val locked = mutableStateOf(true)
    private var stoppedAt = 0L

    /** Set when the morning notification opened the app (S14). */
    val openRequest = mutableStateOf<String?>(null)

    /** Secure window for screens that show ID numbers (spec: FLAG_SECURE). */
    val secureScreens = mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) locked.value = savedInstanceState.getBoolean("locked", true)
        openRequest.value = intent?.getStringExtra(Daily.EXTRA_OPEN)
        val c = container
        setContent {
            KirayaTheme {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val settings by c.settings.collectAsStateWithLifecycle()
                    val s = settings ?: return@Surface
                    val needLock = s.lockOn && locked.value && canLock()
                    val secure = needLock || secureScreens.value > 0
                    LaunchedEffect(secure) {
                        if (secure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    }
                    LaunchedEffect(needLock) { if (needLock) authenticate() }
                    CompositionLocalProvider(LocalHindi provides s.isHindi) {
                        when {
                            !s.languageChosen -> LanguageScreen(phoneHindi = isPhoneHindi()) { lang -> setLanguage(lang) }
                            needLock -> LockScreen(onUnlock = { authenticate() })
                            else -> KirayaRoot(
                                activity = this@MainActivity,
                                onLanguage = { lang -> setLanguage(lang) },
                                onLockTurnedOn = { locked.value = false },
                            )
                        }
                    }
                }
            }
        }
    }

    private fun isPhoneHindi(): Boolean =
        resources.configuration.locales[0]?.language == "hi"

    fun setLanguage(lang: String) {
        lifecycleScope.launch {
            container.settingsStore.setLanguage(lang)
            Daily.createChannel(applicationContext, lang)
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(lang))
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        intent.getStringExtra(Daily.EXTRA_OPEN)?.let { openRequest.value = it }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("locked", locked.value)
    }

    override fun onStart() {
        super.onStart()
        if (stoppedAt > 0 && SystemClock.elapsedRealtime() - stoppedAt > RELOCK_AFTER_MS && !isChangingConfigurations) {
            locked.value = true
        }
        // Every app open adds charges whose period has started (spec F2).
        lifecycleScope.launch { container.repo.refresh() }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) stoppedAt = SystemClock.elapsedRealtime()
    }

    fun canLock(): Boolean =
        BiometricManager.from(this).canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS

    private fun authenticate() {
        if (!canLock()) {
            locked.value = false
            return
        }
        val prompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    locked.value = false
                }
            },
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(getString(R.string.lock_title))
            .setSubtitle(getString(R.string.lock_prompt))
            .setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
            .build()
        prompt.authenticate(info)
    }

    companion object {
        private const val RELOCK_AFTER_MS = 5 * 60 * 1000L
    }
}
