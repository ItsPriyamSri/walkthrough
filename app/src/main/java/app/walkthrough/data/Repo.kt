package app.walkthrough.data

import app.walkthrough.ai.CardSuggestion
import app.walkthrough.ai.WorkfileDraft
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import java.util.UUID

/**
 * Firestore access, always under users/{uid}/. Photos never go through here.
 * Offline persistence is on by default on Android.
 */
class Repo {

    private val db = FirebaseFirestore.getInstance()

    private fun uid(): String =
        com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid
            ?: throw IllegalStateException("Not signed in")

    private fun userDoc() = db.collection("users").document(uid())
    private fun assignments() = userDoc().collection("assignments")
    private fun rooms(aid: String) = assignments().document(aid).collection("rooms")
    private fun cards(aid: String) = assignments().document(aid).collection("cards")
    private fun workfile(aid: String) = assignments().document(aid).collection("workfile").document("current")

    // --- assignments ---

    fun observeAssignments(): Flow<List<Assignment>> = callbackFlow {
        val reg: ListenerRegistration = assignments()
            .orderBy("createdAt", com.google.firebase.firestore.Query.Direction.DESCENDING)
            .addSnapshotListener { snap, err ->
                if (snap != null) {
                    trySend(snap.documents.map { it.toAssignment() })
                }
            }
        awaitClose { reg.remove() }
    }

    suspend fun createAssignment(name: String, purpose: String): String {
        val id = UUID.randomUUID().toString()
        assignments().document(id).set(
            mapOf(
                "name" to name.trim(),
                "purpose" to purpose,
                "createdAt" to FieldValue.serverTimestamp(),
                "status" to "walking",
            )
        ).await()
        return id
    }

    suspend fun setAssignmentStatus(aid: String, status: String) {
        assignments().document(aid).set(mapOf("status" to status), SetOptions.merge()).await()
    }

    fun observeAssignment(aid: String): Flow<Assignment?> = callbackFlow {
        val reg = assignments().document(aid).addSnapshotListener { snap, _ ->
            trySend(if (snap != null && snap.exists()) snap.toAssignment() else null)
        }
        awaitClose { reg.remove() }
    }

    // --- rooms ---

    fun observeRooms(aid: String): Flow<List<RoomInfo>> = callbackFlow {
        val reg = rooms(aid).orderBy("order")
            .addSnapshotListener { snap, _ ->
                if (snap != null) trySend(snap.documents.map { it.toRoom(aid) })
            }
        awaitClose { reg.remove() }
    }

    suspend fun addRoom(aid: String, name: String, order: Int): String {
        val id = UUID.randomUUID().toString()
        rooms(aid).document(id).set(
            mapOf(
                "name" to name.trim(),
                "order" to order,
                "createdAt" to FieldValue.serverTimestamp(),
            )
        ).await()
        return id
    }

    // --- cards ---

    fun observeCards(aid: String, roomId: String? = null): Flow<List<CardItem>> = callbackFlow {
        var q: com.google.firebase.firestore.Query = cards(aid)
        if (roomId != null) q = q.whereEqualTo("roomId", roomId)
        val reg = q.addSnapshotListener { snap, _ ->
            if (snap != null) trySend(snap.documents.map { it.toCard(aid) })
        }
        awaitClose { reg.remove() }
    }

    suspend fun createCard(
        aid: String,
        roomId: String,
        photoFile: String,
        appraiserNote: String,
    ): String {
        val id = UUID.randomUUID().toString()
        cards(aid).document(id).set(
            mapOf(
                "roomId" to roomId,
                "createdAt" to FieldValue.serverTimestamp(),
                "photoFile" to photoFile,
                "detailFiles" to emptyList<String>(),
                "appraiserNote" to appraiserNote.trim(),
                "describeFailed" to false,
            )
        ).await()
        return id
    }

    suspend fun updateCardNote(aid: String, cid: String, note: String) {
        cards(aid).document(cid).set(mapOf("appraiserNote" to note.trim()), SetOptions.merge()).await()
    }

    suspend fun saveSuggestion(
        aid: String,
        cid: String,
        suggestion: CardSuggestion,
        path: String,
        modelName: String,
    ) {
        cards(aid).document(cid).set(
            mapOf(
                "suggestion" to cardSuggestionToMap(suggestion),
                "path" to path,
                "modelName" to modelName,
                "describeFailed" to false,
            ),
            SetOptions.merge(),
        ).await()
    }

    suspend fun markDescribeFailed(aid: String, cid: String) {
        cards(aid).document(cid).set(mapOf("describeFailed" to true), SetOptions.merge()).await()
    }

    suspend fun keepCard(aid: String, cid: String, kept: CardSuggestion) {
        cards(aid).document(cid).set(
            mapOf("kept" to cardSuggestionToMap(kept)),
            SetOptions.merge(),
        ).await()
    }

    suspend fun unkeepCard(aid: String, cid: String) {
        cards(aid).document(cid).set(
            mapOf("kept" to FieldValue.delete()),
            SetOptions.merge(),
        ).await()
    }

    suspend fun addDetailFile(aid: String, cid: String, fileName: String) {
        cards(aid).document(cid).set(
            mapOf("detailFiles" to FieldValue.arrayUnion(fileName)),
            SetOptions.merge(),
        ).await()
    }

    // --- workfile ---

    suspend fun saveWorkfile(aid: String, draft: WorkfileDraft, edited: Boolean) {
        workfile(aid).set(
            mapOf(
                "generatedAt" to java.time.Instant.now().toString(),
                "roomParagraphs" to draft.rooms.associate { it.roomId to it.paragraph },
                "itemDescriptions" to draft.rooms.flatMap { it.items }.associate { it.cardId to it.description },
                "missingFacts" to draft.missingFacts,
                "edited" to edited,
            ),
            SetOptions.merge(),
        ).await()
    }

    fun observeWorkfile(aid: String): Flow<WorkfileDoc?> = callbackFlow {
        val reg = workfile(aid).addSnapshotListener { snap, _ ->
            if (snap != null && snap.exists()) {
                trySend(
                    WorkfileDoc(
                        generatedAt = snap.getString("generatedAt").orEmpty(),
                        roomParagraphs = (snap.get("roomParagraphs") as? Map<String, String>).orEmpty(),
                        itemDescriptions = (snap.get("itemDescriptions") as? Map<String, String>).orEmpty(),
                        missingFacts = (snap.get("missingFacts") as? List<String>).orEmpty(),
                        edited = snap.getBoolean("edited") ?: false,
                    )
                )
            } else {
                trySend(null)
            }
        }
        awaitClose { reg.remove() }
    }

    // --- mapping ---

    private fun com.google.firebase.firestore.DocumentSnapshot.toAssignment() = Assignment(
        id = id,
        name = getString("name").orEmpty(),
        purpose = getString("purpose").orEmpty(),
        createdAt = (getTimestamp("createdAt")?.toDate()?.time ?: 0L),
        status = getString("status").orEmpty(),
    )

    private fun com.google.firebase.firestore.DocumentSnapshot.toRoom(aid: String) = RoomInfo(
        id = id,
        assignmentId = aid,
        name = getString("name").orEmpty(),
        order = (getLong("order") ?: 0L).toInt(),
        createdAt = (getTimestamp("createdAt")?.toDate()?.time ?: 0L),
    )

    private fun com.google.firebase.firestore.DocumentSnapshot.toCard(aid: String) = CardItem(
        id = id,
        assignmentId = aid,
        roomId = getString("roomId").orEmpty(),
        createdAt = (getTimestamp("createdAt")?.toDate()?.time ?: 0L),
        photoFile = getString("photoFile").orEmpty(),
        detailFiles = (get("detailFiles") as? List<String>).orEmpty(),
        appraiserNote = getString("appraiserNote").orEmpty(),
        suggestion = mapToCardSuggestion(get("suggestion")),
        kept = mapToCardSuggestion(get("kept")),
        path = getString("path"),
        modelName = getString("modelName"),
        describeFailed = getBoolean("describeFailed") ?: false,
    )

    private fun cardSuggestionToMap(s: CardSuggestion): Map<String, Any?> = mapOf(
        "objectName" to s.objectName,
        "materials" to s.materials,
        "marks" to s.marks,
        "condition" to s.condition,
        "notVisible" to s.notVisible,
    )

    private fun mapToCardSuggestion(any: Any?): CardSuggestion? {
        val m = any as? Map<*, *> ?: return null
        return CardSuggestion(
            objectName = m["objectName"] as? String ?: "",
            materials = m["materials"] as? String,
            marks = m["marks"] as? String,
            condition = m["condition"] as? String,
            notVisible = (m["notVisible"] as? List<*>)?.filterIsInstance<String>().orEmpty(),
        )
    }
}
