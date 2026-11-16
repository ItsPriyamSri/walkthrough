package app.walkthrough

import android.app.Application
import app.walkthrough.data.LocalStore
import app.walkthrough.data.Repo
import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory

class WalkthroughApp : Application() {

    lateinit var repo: Repo
        private set
    lateinit var localStore: LocalStore
        private set

    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) {
            // Debug App Check provider — debug builds only; never in release.
            FirebaseAppCheck.getInstance().installAppCheckProviderFactory(
                DebugAppCheckProviderFactory.getInstance()
            )
        }
        FirebaseApp.initializeApp(this)
        repo = Repo()
        localStore = LocalStore(this)
    }
}
