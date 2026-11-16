package app.walkthrough.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.walkthrough.ai.Prompts
import app.walkthrough.ai.WorkfileResult
import app.walkthrough.ai.WorkfileWriter
import app.walkthrough.data.Repo
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EndOfVisitScreen(
    repo: Repo,
    aid: String,
    onDone: () -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val cards by repo.observeCards(aid).collectAsState(initial = null)
    val rooms by repo.observeRooms(aid).collectAsState(initial = null)
    val assignment by repo.observeAssignment(aid).collectAsState(initial = null)
    var generating by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val writer = remember { WorkfileWriter() }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                colors = androidx.compose.material3.TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("End of visit") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
            )
        },
    ) { padding ->
        val cardList = cards
        val purpose = assignment?.purpose ?: "Appraisal site visit"
        if (cardList == null || rooms == null) {
            Column(Modifier.fillMaxSize().padding(padding)) { LoadingState() }
            return@Scaffold
        }
        val kept = cardList.filter { it.kept != null }
        val photoCount = cardList.size

        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Ready to draft the workfile?", style = MaterialTheme.typography.headlineSmall)
            Text(
                "${kept.size} kept card${if (kept.size == 1) "" else "s"} will be sent as text. " +
                    "$photoCount photo${if (photoCount == 1) "" else "s"} will NOT be sent again. " +
                    "Client details are not included.",
                style = MaterialTheme.typography.bodyLarge,
            )
            if (kept.isEmpty()) {
                Text(
                    "No kept cards yet. Open a room and Keep at least one card.",
                    color = MaterialTheme.colorScheme.error,
                )
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Button(
                onClick = {
                    if (kept.isEmpty()) return@Button
                    generating = true
                    error = null
                    scope.launch {
                        val roomPrompts = rooms.orEmpty().map { Prompts.RoomPrompt(it.id, it.name) }
                        val cardPrompts = kept.map { c ->
                            val k = c.kept!!
                            Prompts.CardPrompt(
                                cardId = c.id,
                                roomId = c.roomId,
                                objectName = k.objectName,
                                materials = k.materials,
                                marks = k.marks,
                                condition = k.condition,
                                appraiserNote = c.appraiserNote,
                            )
                        }
                        when (val result = writer.write(
                            purpose = purpose,
                            rooms = roomPrompts,
                            cards = cardPrompts,
                        )) {
                            is WorkfileResult.Success -> {
                                try {
                                    repo.saveWorkfile(aid, result.draft, edited = false)
                                    repo.setAssignmentStatus(aid, "drafted")
                                    onDone()
                                } catch (e: Exception) {
                                    error = "Draft generated but could not be saved. Check connection and tap Generate again."
                                }
                            }
                            is WorkfileResult.Failure -> {
                                error = "Workfile generation failed (${result.errorClass}). Nothing was sent twice; try again."
                            }
                        }
                        generating = false
                    }
                },
                enabled = !generating && kept.isNotEmpty(),
            ) {
                if (generating) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text("Generate workfile")
                }
            }
        }
    }
}
