@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.walkthrough.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.walkthrough.ai.CloudConfig
import app.walkthrough.ai.ModelRouter
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import kotlinx.coroutines.CancellationException
import app.walkthrough.ai.Prompts
import app.walkthrough.ai.WorkfileResult
import app.walkthrough.ai.WorkfileWriter
import app.walkthrough.ai.friendlyAiError
import app.walkthrough.data.Repo
import kotlinx.coroutines.launch

@Composable
fun EndOfVisitScreen(
    repo: Repo,
    router: ModelRouter,
    aid: String,
    onDone: () -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme
    val cards by remember(aid) { repo.observeCards(aid) }.collectAsState(initial = null)
    val rooms by remember(aid) { repo.observeRooms(aid) }.collectAsState(initial = null)
    val assignment by remember(aid) { repo.observeAssignment(aid) }.collectAsState(initial = null)
    val existing by remember(aid) { repo.observeWorkfile(aid) }.collectAsState(initial = null)
    var generating by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val writer = remember(router) { WorkfileWriter(router) }
    var pendingCloud by remember { mutableStateOf(false) }

    val cardList = cards
    val roomList = rooms?.sortedBy { it.order }
    val kept = cardList.orEmpty().filter { it.kept != null }
    val drafts = cardList.orEmpty().size - kept.size

    fun generate(cloudOnly: Boolean = false) {
        if (kept.isEmpty() || roomList == null || generating) return
        generating = true
        error = null
        scope.launch {
            try {
                val result = writer.write(
                    purpose = assignment?.purpose ?: "Appraisal site visit",
                    rooms = roomList.map { Prompts.RoomPrompt(it.id, it.name) },
                    cards = kept.map { k ->
                        val s = k.kept!!
                        Prompts.CardPrompt(k.id, k.roomId, s.objectName, s.materials, s.marks, s.condition, k.appraiserNote)
                    },
                    cloudAllowed = cloudOnly,
                    cloudOnly = cloudOnly,
                )
                when (result) {
                    is WorkfileResult.Success -> {
                        repo.saveWorkfile(aid, result.draft, edited = false, path = result.path, modelName = result.modelName)
                        repo.setAssignmentStatus(aid, "drafted")
                        onDone()
                    }
                    is WorkfileResult.NeedsConsent -> pendingCloud = true
                    is WorkfileResult.Failure -> error = friendlyAiError(result.errorClass, result.message) + " Nothing was lost; try again."
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "Couldn't finish or save the workfile. Your kept cards are safe; retry."
            } finally {
                generating = false
            }
        }
    }

    if (pendingCloud) {
        AlertDialog(
            onDismissRequest = { pendingCloud = false },
            title = { Text("Use cloud fallback?") },
            text = { Text(CloudConfig.disclosure(photo = false), modifier = Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton(onClick = { pendingCloud = false; generate(cloudOnly = true) }) { Text("Send text and write") }
            },
            dismissButton = { TextButton(onClick = { pendingCloud = false }) { Text("Keep local") } },
        )
    }

    Scaffold(
        containerColor = cs.surface,
        topBar = { SimpleTopBar("End of visit", onBack = onBack) },
        bottomBar = {
            if (cardList != null) {
                Column(Modifier.navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    error?.let { ProblemCard(it) }
                    if (generating) LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                    BigButton(
                        text = when {
                            generating -> "Writing…"
                            existing?.edited == true -> "Replace edited draft"
                            existing != null -> "Rewrite workfile"
                            else -> "Create workfile"
                        },
                        icon = Icons.Outlined.Edit,
                        onClick = { generate() },
                        enabled = kept.isNotEmpty(),
                        busy = generating,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        },
    ) { padding ->
        if (cardList == null || roomList == null) {
            Column(Modifier.padding(padding)) { LoadingState() }
            return@Scaffold
        }
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Text(assignment?.name.orEmpty(), style = MaterialTheme.typography.headlineLarge, modifier = Modifier.padding(start = 4.dp, top = 8.dp))
            Text(
                "Built from kept text. Photos stay on your phone.",
                style = MaterialTheme.typography.bodyLarge,
                color = cs.onSurfaceVariant,
                modifier = Modifier.padding(start = 4.dp, top = 6.dp, bottom = 20.dp),
            )

            Surface(color = cs.surfaceContainerLow, shape = MaterialTheme.shapes.large) {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("${kept.size} kept card${if (kept.size == 1) "" else "s"}", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "${roomList.size} room${if (roomList.size == 1) "" else "s"}" + if (drafts > 0) " · $drafts drafts excluded" else "",
                        style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                    )
                }
            }
            if (kept.isEmpty()) {
                ProblemCard("Keep at least one card to create a workfile.", Modifier.padding(top = 16.dp))
            }

            SectionLabel("By room")
            Column(Modifier.padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                roomList.forEachIndexed { i, r ->
                    val inRoom = cardList.filter { it.roomId == r.id }
                    val style = roomStyle(i)
                    Surface(color = cs.surfaceContainer, shape = segmentShape(i, roomList.size, outer = 28.dp)) {
                        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            ShapeBadge(style.shape, style.container, size = 40.dp) {
                                Text("${i + 1}", style = MaterialTheme.typography.labelLarge.copy(fontFamily = Rounded), color = style.onContainer)
                            }
                            Text(r.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(start = 14.dp))
                            Text("${inRoom.count { it.kept != null }} of ${inRoom.size} kept", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
