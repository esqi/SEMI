package id.aktiadi.semi

import android.app.Application
import id.aktiadi.semi.core.data.firebase.FirebaseEnvironment

/**
 * Thin Android bootstrap hook so `:androidApp` does not depend on `:core:data-firebase` directly.
 */
fun configureSemiAndroid(application: Application) {
    FirebaseEnvironment.configure(application.applicationInfo)
}
