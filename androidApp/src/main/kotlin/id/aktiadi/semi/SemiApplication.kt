package id.aktiadi.semi

import android.app.Application
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin

class SemiApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        configureSemiAndroid(this)
        startKoin {
            androidContext(this@SemiApplication)
            modules(semiKoinModules())
        }
    }
}
