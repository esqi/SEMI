package id.aktiadi.semi.core.ui.platform

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

@Composable
actual fun rememberShareTextAction(): (text: String) -> Unit {
    val context = LocalContext.current
    return remember(context) {
        { text ->
            val activity = context.findShareActivity()
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, text)
            }
            val chooser = Intent.createChooser(sendIntent, "Share invite").apply {
                if (activity == null) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            try {
                (activity ?: context).startActivity(chooser)
            } catch (_: ActivityNotFoundException) {
                // No share target available on device.
            }
        }
    }
}

private tailrec fun Context.findShareActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findShareActivity()
    else -> null
}
