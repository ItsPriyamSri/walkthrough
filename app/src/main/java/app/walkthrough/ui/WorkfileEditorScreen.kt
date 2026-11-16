package app.walkthrough.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import app.walkthrough.data.LocalStore
import app.walkthrough.data.Repo
import app.walkthrough.pdf.PdfBuilder
import app.walkthrough.pdf.PdfInput
import app.walkthrough.pdf.PdfItem
import app.walkthrough.pdf.PdfRoomSection
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import androidx.compose.runtime.remember

private const val FILE_PROVIDER = "app.walkthrough.fileprovider"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WorkfileEditorScreen(
    repo: Repo,
    localStore: LocalStore,
    aid: String,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val workfile by repo.observeWorkfile(aid).collectAsState(initial = null)
    val cards by repo.observeCards(aid).collectAsState(initial = emptyList())
    val rooms by repo.observeRooms(aid).collectAsState(initial = emptyList())
    val assignment by repo.observeAssignment(aid).collectAsState(initial = null)

    var paragraphs by remember { mutableStateOf<Map<String, String>?>(null) }
    var items by remember { mutableStateOf<Map<String, String>?>(null) }
    var initializedFor by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(workfile) {
        val doc = workfile ?: return@LaunchedEffect
        if (initializedFor == doc.generatedAt) return@LaunchedEffect
        paragraphs = doc.roomParagraphs
        items = doc.itemDescriptions
        initializedFor = doc.generatedAt
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                colors = androidx.compose.material3.TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("Workfile") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
            )
        },
    ) { padding ->
        val doc = workfile
        if (doc == null && paragraphs == null) {
            Column(Modifier.fillMaxSize().padding(padding)) {
                EmptyState(
                    title = "No workfile yet",
                    body = "Generate it from the End of visit screen. Kept cards become text; photos are not resent.",
                )
            }
            return@Scaffold
        }

        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val wf = doc ?: app.walkthrough.data.WorkfileDoc()
            if (wf.missingFacts.isNotEmpty()) {
                Text("Facts still missing", style = MaterialTheme.typography.titleMedium)
                wf.missingFacts.forEach { Text("• $it") }
            }

            // Rooms in walk order, kept cards mapped to item descriptions
            val pMap = paragraphs.orEmpty()
            val iMap = items.orEmpty()
            val keptCards = cards.filter { it.kept != null }

            rooms.sortedBy { it.order }.forEach { room ->
                Text(room.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
                OutlinedTextField(
                    value = pMap[room.id].orEmpty(),
                    onValueChange = { paragraphs = pMap + (room.id to it) },
                    label = { Text("Room paragraph") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                keptCards.filter { it.roomId == room.id }.forEach { card ->
                    OutlinedTextField(
                        value = iMap[card.id].orEmpty(),
                        onValueChange = { items = iMap + (card.id to it) },
                        label = { Text("Item — ${card.kept?.objectName.orEmpty()}") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            Button(
                onClick = {
                    saving = true
                    error = null
                    scope.launch {
                        try {
                            repo.saveWorkfile(
                                aid,
                                app.walkthrough.ai.WorkfileDraft(
                                    rooms = rooms.map { r ->
                                        app.walkthrough.ai.RoomDraft(
                                            roomId = r.id,
                                            paragraph = pMap[r.id].orEmpty(),
                                            items = keptCards.filter { it.roomId == r.id }.map { c ->
                                                app.walkthrough.ai.ItemDraft(
                                                    cardId = c.id,
                                                    description = iMap[c.id].orEmpty(),
                                                )
                                            },
                                        )
                                    },
                                    missingFacts = wf.missingFacts,
                                ),
                                edited = true,
                            )
                        } catch (e: Exception) {
                            error = "Could not save edits."
                        } finally {
                            saving = false
                        }
                    }
                },
                enabled = !saving,
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (saving) "Saving…" else "Save edits") }

            Button(
                onClick = {
                    sharing = true
                    error = null
                    scope.launch {
                        try {
                            val pdfFile = buildPdf(
                                context = context,
                                repo = repo,
                                localStore = localStore,
                                aid = aid,
                                matterName = assignment?.name.orEmpty().ifBlank { "Untitled matter" },
                                purpose = assignment?.purpose.orEmpty().ifBlank { "Appraisal site visit" },
                                rooms = rooms,
                                keptCards = keptCards,
                                paragraphs = pMap,
                                items = iMap,
                                missingFacts = wf.missingFacts,
                            )
                            val uri = FileProvider.getUriForFile(
                                context, FILE_PROVIDER, pdfFile,
                            )
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "application/pdf"
                                putExtra(Intent.EXTRA_STREAM, uri)
                                putExtra(Intent.EXTRA_SUBJECT, "Walkthrough — ${assignment?.name.orEmpty()}")
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(intent, "Share workfile PDF"))
                            repo.setAssignmentStatus(aid, "done")
                        } catch (e: Exception) {
                            error = "Could not build/share the PDF: ${e.javaClass.simpleName}"
                        } finally {
                            sharing = false
                        }
                    }
                },
                enabled = !sharing,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (sharing) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text("Build PDF & share")
                }
            }
            Column(Modifier.padding(bottom = 24.dp)) {}
        }
    }
}

private suspend fun buildPdf(
    context: android.content.Context,
    repo: Repo,
    localStore: LocalStore,
    aid: String,
    matterName: String,
    purpose: String,
    rooms: List<app.walkthrough.data.RoomInfo>,
    keptCards: List<app.walkthrough.data.CardItem>,
    paragraphs: Map<String, String>,
    items: Map<String, String>,
    missingFacts: List<String>,
): File {
    val photoDir = localStore.photosDir(aid)
    val sections = rooms.sortedBy { it.order }.map { room ->
        PdfRoomSection(
            roomName = room.name,
            paragraph = paragraphs[room.id].orEmpty(),
            items = keptCards.filter { it.roomId == room.id }.map { card ->
                PdfItem(
                    photoFiles = (listOf(card.photoFile) + card.detailFiles).map { photoDir.resolve(it) },
                    description = items[card.id].orEmpty().ifBlank { card.kept?.objectName.orEmpty() },
                )
            },
        )
    }
    val input = PdfInput(
        matterName = matterName,
        purpose = purpose,
        clientName = localStore.clientName(aid).takeIf { it.isNotBlank() },
        clientAddress = localStore.clientAddress(aid).takeIf { it.isNotBlank() },
        dateLabel = SimpleDateFormat("d MMM yyyy", Locale.US).format(Date()),
        rooms = sections,
        missingFacts = missingFacts,
    )
    val outDir = File(context.cacheDir, "share").apply { mkdirs() }
    val outFile = File(outDir, "workfile_${aid.take(8)}.pdf")
    PdfBuilder.build(input, outFile)
    return outFile
}
