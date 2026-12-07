package app.walkthrough

import com.google.firebase.FirebaseApp
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.debug.DebugAppCheckProviderFactory

/** Debug builds: debug provider. Register the logcat token in the Firebase console. */
fun installAppCheck(app: FirebaseApp = FirebaseApp.getInstance()) {
    FirebaseAppCheck.getInstance(app).installAppCheckProviderFactory(DebugAppCheckProviderFactory.getInstance())
}
