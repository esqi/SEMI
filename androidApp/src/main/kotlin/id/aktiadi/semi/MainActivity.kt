package id.aktiadi.semi

import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import id.aktiadi.semi.core.model.ThemeMode
import id.aktiadi.semi.core.ui.platform.DeepLinkHandler
import id.aktiadi.semi.core.ui.platform.ThemeController
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        applyEdgeToEdge(ThemeController.themeMode.value)
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                ThemeController.themeMode.drop(1).collect(::applyEdgeToEdge)
            }
        }
        forwardDeepLink(intent)
        setContent {
            SemiApp()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        // Re-apply edge-to-edge bar icon contrast when uiMode toggles dark/light without recreating Activity.
        applyEdgeToEdge(ThemeController.themeMode.value)
    }

    private fun applyEdgeToEdge(mode: ThemeMode) {
        val lightNavScrim = Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
        val darkNavScrim = Color.argb(0x80, 0x1b, 0x1b, 0x1b)
        val statusBarStyle = when (mode) {
            ThemeMode.AUTO -> SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT)
            ThemeMode.LIGHT -> SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
            ThemeMode.DARK -> SystemBarStyle.dark(Color.TRANSPARENT)
        }
        val navBarStyle = when (mode) {
            ThemeMode.AUTO -> SystemBarStyle.auto(lightNavScrim, darkNavScrim)
            ThemeMode.LIGHT -> SystemBarStyle.light(lightNavScrim, darkNavScrim)
            ThemeMode.DARK -> SystemBarStyle.dark(darkNavScrim)
        }
        enableEdgeToEdge(statusBarStyle = statusBarStyle, navigationBarStyle = navBarStyle)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        forwardDeepLink(intent)
    }

    private fun forwardDeepLink(intent: Intent?) {
        val data = intent?.dataString ?: return
        DeepLinkHandler.handleUrl(data)
    }
}
