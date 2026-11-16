package app.walkthrough.ai

import com.google.firebase.remoteconfig.FirebaseRemoteConfig
import com.google.firebase.remoteconfig.FirebaseRemoteConfigSettings
import kotlinx.coroutines.tasks.await

/** Compiled-in default; Remote Config `cloud_model_name` overrides at runtime. */
const val DEFAULT_CLOUD_MODEL = "gemini-3.8-flash"

/**
 * Cloud model choice (logged in docs/BUILD_LOG.md):
 *  - gemini-3.8-flash: stable, TEXT+IMAGE input, structured JSON output,
 *    free tier ("Free of charge") per https://ai.google.dev/gemini-api/docs/pricing,
 *    "Used to improve our products: Yes" (unpaid tier) — hence the in-app disclosure.
 */
object CloudConfig {

    fun remoteConfig(): FirebaseRemoteConfig {
        val config = FirebaseRemoteConfig.getInstance()
        config.setConfigSettingsAsync(
            FirebaseRemoteConfigSettings.Builder()
                .setMinimumFetchIntervalInSeconds(3600)
                .build()
        )
        config.setDefaultsAsync(mapOf("cloud_model_name" to DEFAULT_CLOUD_MODEL))
        return config
    }

    /** Fetch + activate. Safe to call at app start; failure keeps compiled default. */
    suspend fun fetchAndActivate() {
        try {
            remoteConfig().fetchAndActivate().await()
        } catch (e: Exception) {
            // Keep compiled-in default. Log class only.
            android.util.Log.w("Walkthrough", "Remote Config fetch failed: ${e.javaClass.simpleName}")
        }
    }

    suspend fun cloudModelName(): String =
        remoteConfig().getString("cloud_model_name").ifBlank { DEFAULT_CLOUD_MODEL }
}
