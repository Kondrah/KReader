package com.kreader

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.kreader.data.settings.AppSettings
import com.kreader.data.settings.ThemeMode
import com.kreader.navigation.AppNavHost
import com.kreader.ui.theme.KReaderTheme
import com.kreader.ui.theme.LocalReaderColors
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private val container: AppContainer get() = (application as KReaderApp).container

    @Volatile
    private var volumeKeysTurn = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) handleIntent(intent)

        lifecycleScope.launch {
            container.settings.settings.collect { volumeKeysTurn = it.volumeKeysTurn }
        }

        setContent {
            val settings: AppSettings? by container.settings.settings.collectAsStateWithLifecycle(initialValue = null)
            val s = settings
            val systemDark = isSystemInDarkTheme()
            val dark = when (s?.theme) {
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> systemDark
                else -> false
            }
            LaunchedEffect(dark) {
                val style = if (dark) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }
            KReaderTheme(dark = dark, highContrast = s?.highContrast == true) {
                if (s == null) {
                    // Settings load in a few milliseconds; show plain paper meanwhile (no theme flash).
                    Box(Modifier.fillMaxSize().background(LocalReaderColors.current.paper))
                } else {
                    // Root surface: sets paper background and ink as the default content color everywhere.
                    Surface(color = LocalReaderColors.current.paper, contentColor = LocalReaderColors.current.ink) {
                        AppNavHost(container = container, settings = s, isDark = dark)
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW) {
            intent.data?.let { container.pendingOpen.value = it }
        }
    }

    /** Volume keys turn pages while reading (optional, see Settings). */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (volumeKeysTurn && container.readerActive.value) {
            val key = when (event.keyCode) {
                KeyEvent.KEYCODE_VOLUME_DOWN -> PageKey.NEXT
                KeyEvent.KEYCODE_VOLUME_UP -> PageKey.PREVIOUS
                else -> null
            }
            if (key != null) {
                if (event.action == KeyEvent.ACTION_DOWN) container.pageKeys.tryEmit(key)
                return true
            }
        }
        // Keyboard / page-turner remotes.
        if (container.readerActive.value && event.action == KeyEvent.ACTION_DOWN) {
            val key = when (event.keyCode) {
                KeyEvent.KEYCODE_PAGE_DOWN, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_SPACE -> PageKey.NEXT
                KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_DPAD_LEFT -> PageKey.PREVIOUS
                else -> null
            }
            if (key != null) {
                container.pageKeys.tryEmit(key)
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }
}
