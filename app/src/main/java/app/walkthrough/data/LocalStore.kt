package app.walkthrough.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import java.io.File

private val Context.dataStore by preferencesDataStore(name = "walkthrough_local")

/**
 * Device-local-only storage. Photos stay in filesDir/photos/{assignmentId}/…;
 * client name/address stay in DataStore keyed by assignment id. Neither ever
 * goes to Firestore or any prompt.
 */
class LocalStore(private val context: Context) {

    fun photosDir(assignmentId: String): File =
        File(context.filesDir, "photos/$assignmentId").apply { mkdirs() }

    fun newPhotoFile(assignmentId: String): File =
        File(photosDir(assignmentId), "${java.util.UUID.randomUUID()}.jpg")

    fun newDetailFile(assignmentId: String): File =
        File(photosDir(assignmentId), "detail_${java.util.UUID.randomUUID()}.jpg")

    fun photoFile(assignmentId: String, name: String): File = File(photosDir(assignmentId), name)

    // --- client identity (local only) ---

    private fun nameKey(aid: String) = stringPreferencesKey("client_name_$aid")
    private fun addressKey(aid: String) = stringPreferencesKey("client_address_$aid")

    suspend fun clientName(aid: String): String =
        context.dataStore.data.catch { emit(emptyPreferences()) }.first()[nameKey(aid)].orEmpty()

    suspend fun clientAddress(aid: String): String =
        context.dataStore.data.catch { emit(emptyPreferences()) }.first()[addressKey(aid)].orEmpty()

    suspend fun setClientInfo(aid: String, name: String, address: String) {
        context.dataStore.edit { prefs ->
            if (name.isBlank()) prefs.remove(nameKey(aid)) else prefs[nameKey(aid)] = name.trim()
            if (address.isBlank()) prefs.remove(addressKey(aid)) else prefs[addressKey(aid)] = address.trim()
        }
    }

    // --- per-visit disclosure flag (once per assignment) ---

    private fun disclosureKey(aid: String) = stringPreferencesKey("cloud_photo_consent_v2_$aid")

    suspend fun disclosureShown(aid: String, provider: String): Boolean =
        context.dataStore.data.catch { emit(emptyPreferences()) }.first()[disclosureKey(aid)] == provider

    suspend fun markDisclosureShown(aid: String, provider: String) {
        context.dataStore.edit { it[disclosureKey(aid)] = provider }
    }
}
