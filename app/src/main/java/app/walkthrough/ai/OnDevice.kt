package app.walkthrough.ai

import com.google.firebase.Firebase
import com.google.firebase.ai.OnDeviceConfig
import com.google.firebase.ai.OnDeviceModelStatus
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.InferenceMode
import com.google.firebase.ai.type.PublicPreviewAPI

/**
 * Reads the on-device model status for the current phone.
 * Never throws — returns null when the check itself fails.
 */
@OptIn(PublicPreviewAPI::class)
object OnDevice {
    suspend fun status(): OnDeviceModelStatus? = try {
        val model = Firebase.ai(backend = GenerativeBackend.googleAI())
            .generativeModel(
                modelName = DEFAULT_CLOUD_MODEL,
                onDeviceConfig = OnDeviceConfig(mode = InferenceMode.PREFER_ON_DEVICE, maxOutputTokens = 256),
            )
        model.onDeviceExtension?.checkStatus()
    } catch (e: Exception) {
        null
    }
}
