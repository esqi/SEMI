package id.aktiadi.semi

import androidx.compose.ui.window.ComposeUIViewController
import id.aktiadi.semi.core.data.firebase.FirebaseInitializer
import id.aktiadi.semi.core.ui.platform.DeepLinkHandler
import org.koin.core.context.startKoin
import platform.UIKit.UIViewController

private var koinStarted = false

@Suppress("FunctionNaming")
fun MainViewController(): UIViewController = ComposeUIViewController {
    SemiApp()
}

fun initSemiIos() {
    FirebaseInitializer.configureIfNeeded()
    if (!koinStarted) {
        startKoin {
            modules(semiKoinModules())
        }
        koinStarted = true
    }
}

fun onDeepLink(url: String) {
    DeepLinkHandler.handleUrl(url)
}
