@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.walkthrough.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import app.walkthrough.ai.ItemDraft
import app.walkthrough.ai.RoomDraft
import app.walkthrough.ai.WorkfileDraft
import app.walkthrough.data.CardItem
import app.walkthrough.data.LocalStore
import app.walkthrough.data.Repo
import app.walkthrough.data.RoomInfo
import app.walkthrough.pdf.PdfBuilder
import app.walkthrough.pdf.PdfInput
import app.walkthrough.pdf.PdfItem
import app.walkthrough.pdf.PdfRoomSection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun WorkfileEditorScreen(
    repo: Repo,
    localStore: LocalStore,
    aid: String,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val cs = MaterialTheme.colorScheme
    val workfile by remember(aid) { repo.observeWorkfile(aid) }.collectAsState(initial = null)
    val cards by remember(aid) { repo.observeCards(aid) }.collectAsState(initial = emptyList())
    val rooms by remember(aid) { repo.observeRooms(aid) }.collectAsState(initial = emptyList())
    val assignment by remember(aid) { repo.observeAssignment(aid) }.collectAsState(initial = null)

    var paragraphs by remember { mutableStateOf<Map<String, String>?>(null) }
    var items by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var loadedFrom by remember { mutableStateOf<String?>(null) }
    var dirty by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    // Load once per generated draft; later snapshots of our own saves don't clobber edits.
    LaunchedEffect(workfile) {
        val doc = workfile ?: return@LaunchedEffect
        if (loadedFrom == doc.generatedAt || dirty) return@LaunchedEffect
        paragraphs = doc.roomParagraphs
        items = doc.itemDescriptions
        loadedFrom = doc.generatedAt
    }

    val roomList = rooms.sortedBy { it.order }
    val keptCards = cards.filter { it.kept != null }
    val missing = workfile?.missingFacts.orEmpty()

    fun draft() = WorkfileDraft(
        rooms = roomList.map { r ->
            RoomDraft(
                roomId = r.id,
                paragraph = paragraphs.orEmpty()[r.id].orEmpty(),
                items = keptCards.filter { it.roomId == r.id }.map { ItemDraft(it.id, items[it.id].orEmpty()) },
            )
        },
        missingFacts = missing,
    )

    fun save() {
        scope.launch { repo.saveWorkfile(aid, draft(), edited = true) }
        dirty = false
    }

    fun share() {
        if (dirty) save()
        sharing = true
        error = null
        scope.launch {
            try {
                val pdf = withContext(Dispatchers.IO) {
                    buildPdf(context, localStore, aid, assignment?.name, assignment?.purpose, roomList, keptCards, paragraphs.orEmpty(), items, missing)
                }
                val uri = FileProvider.getUriForFile(context, FILE_PROVIDER, pdf)
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "application/pdf"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, "Workfile — ${assignment?.name.orEmpty()}")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(send, "Share the workfile PDF"))
                repo.setAssignmentStatus(aid, "done")
            } catch (e: Exception) {
                android.util.Log.w("Walkthrough/PDF", "build failed: ${e.javaClass.simpleName}")
                error = "The PDF couldn't be built. Check storage space and try again."
            } finally {
                sharing = false
            }
        }
    }

    Scaffold(
        containerColor = cs.surface,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = { SimpleTopBar("Workfile", onBack = onBack) },
        bottomBar = {
            if (paragraphs != null) {
                Column(Modifier.background(cs.surfaceContainer).navigationBarsPadding().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    error?.let { ProblemCard(it) }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FilledTonalButton(
                            onClick = { save(); scope.launch { snackbar.showSnackbar("Edits saved") } },
                            enabled = dirty,
                            modifier = Modifier.height(56.dp),
                        ) { Text(if (dirty) "Save" else "Saved") }
                        Spacer(Modifier.width(8.dp))
                        BigButton(
                            text = if (sharing) "Building PDF…" else "Share PDF",
                            icon = Icons.Outlined.Share,
                            onClick = ::share,
                            busy = sharing,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        },
    ) { padding ->
        if (paragraphs == null) {
            Column(Modifier.padding(padding)) {
                if (workfile == null) {
                    EmptyState("No workfile yet", "End the visit to create one from your kept cards.", MaterialShapes.Sunny, Icons.Outlined.Description)
                } else {
                    LoadingState()
                }
            }
            return@Scaffold
        }
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Text(assignment?.name.orEmpty(), style = MaterialTheme.typography.headlineLarge, modifier = Modifier.padding(start = 4.dp, top = 8.dp))
            Row(Modifier.padding(start = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                NumberPill(assignment?.purpose.orEmpty().ifBlank { "Site visit" }, container = cs.primaryContainer, content = cs.onPrimaryContainer)
                DraftBadge(Modifier.padding(start = 8.dp))
            }

            workfile?.path?.let { path ->
                PathBadge(path, Modifier.padding(start = 4.dp, top = 10.dp))
                Text(workfile?.modelName.orEmpty(), style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant, modifier = Modifier.padding(start = 4.dp, top = 4.dp))
            }

            if (missing.isNotEmpty()) {
                SectionLabel("Still to confirm")
                Surface(color = cs.tertiaryContainer, contentColor = cs.onTertiaryContainer, shape = MaterialTheme.shapes.extraLarge) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        missing.forEach { fact ->
                            Row(verticalAlignment = Alignment.Top) {
                                Icon(Icons.Outlined.Flag, contentDescription = null, modifier = Modifier.size(18.dp).padding(top = 2.dp))
                                Text(fact, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 10.dp))
                            }
                        }
                    }
                }
            }

            roomList.forEachIndexed { ri, room ->
                val roomCards = cards.filter { it.roomId == room.id }.sortedBy { it.createdAt }
                val keptHere = roomCards.filter { it.kept != null }
                if (keptHere.isEmpty()) return@forEachIndexed
                val style = roomStyle(ri)
                Row(Modifier.padding(top = 32.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    ShapeBadge(style.shape, style.container, size = 48.dp) {
                        Text("${ri + 1}", style = MaterialTheme.typography.titleLarge, color = style.onContainer)
                    }
                    Text(room.name, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 14.dp))
                }
                AppTextField(
                    value = paragraphs.orEmpty()[room.id].orEmpty(),
                    onValueChange = { paragraphs = paragraphs.orEmpty() + (room.id to it); dirty = true },
                    label = "About this room",
                    singleLine = false,
                    minLines = 3,
                )
                keptHere.forEach { card ->
                    val n = objectNumber(ri, roomCards.indexOf(card))
                    Surface(color = cs.surfaceContainerLow, shape = MaterialTheme.shapes.extraLarge, modifier = Modifier.padding(top = 10.dp)) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.width(76.dp)) {
                                PhotoTile(localStore.photoFile(aid, card.photoFile), contentDescription = "Object $n", shape = MaterialTheme.shapes.large)
                                NumberPill(n, Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp), container = style.container, content = style.onContainer)
                            }
                            Box(Modifier.weight(1f)) {
                                AppTextField(
                                    value = items[card.id].orEmpty(),
                                    onValueChange = { items = items + (card.id to it); dirty = true },
                                    label = card.kept?.objectName.orEmpty().ifBlank { "Object $n" },
                                    singleLine = false,
                                    minLines = 2,
                                    container = cs.surfaceContainerHighest,
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

private val pdfDate = SimpleDateFormat("d MMM yyyy", Locale.US)

/** Blocking: call on Dispatchers.IO. Photos come from this phone's copies only. */
private suspend fun buildPdf(
    context: android.content.Context,
    localStore: LocalStore,
    aid: String,
    matterName: String?,
    purpose: String?,
    rooms: List<RoomInfo>,
    keptCards: List<CardItem>,
    paragraphs: Map<String, String>,
    items: Map<String, String>,
    missingFacts: List<String>,
): File {
    val photoDir = localStore.photosDir(aid)
    val sections = rooms.map { room ->
        PdfRoomSection(
            roomName = room.name,
            paragraph = paragraphs[room.id].orEmpty(),
            items = keptCards.filter { it.roomId == room.id }.sortedBy { it.createdAt }.map { card ->
                PdfItem(
                    photoFiles = (listOf(card.photoFile) + card.detailFiles).map { photoDir.resolve(it) },
                    description = items[card.id].orEmpty().ifBlank { card.kept?.objectName.orEmpty() },
                )
            },
        )
    }.filter { it.items.isNotEmpty() }
    val input = PdfInput(
        matterName = matterName.orEmpty().ifBlank { "Untitled matter" },
        purpose = purpose.orEmpty().ifBlank { "Appraisal site visit" },
        clientName = localStore.clientName(aid).takeIf { it.isNotBlank() },
        clientAddress = localStore.clientAddress(aid).takeIf { it.isNotBlank() },
        dateLabel = pdfDate.format(Date()),
        rooms = sections,
        missingFacts = missingFacts,
    )
    val outFile = File(File(context.cacheDir, "share").apply { mkdirs() }, "workfile_${aid.take(8)}.pdf")
    PdfBuilder.build(input, outFile)
    return outFile
}
