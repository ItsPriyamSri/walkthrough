@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.walkthrough.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Undo
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ContainedLoadingIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import app.walkthrough.ai.CardDescriber
import app.walkthrough.ai.CardSuggestion
import app.walkthrough.ai.DescribeResult
import app.walkthrough.ai.CloudConfig
import app.walkthrough.ai.ModelRouter
import app.walkthrough.ai.friendlyAiError
import app.walkthrough.data.BitmapUtil
import app.walkthrough.data.LocalStore
import app.walkthrough.data.Repo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

@Composable
fun CardEditorScreen(
    repo: Repo,
    localStore: LocalStore,
    aid: String,
    cid: String,
    router: ModelRouter,
    onAiSettings: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val cs = MaterialTheme.colorScheme
    val cards by remember(aid) { repo.observeCards(aid) }.collectAsState(initial = null)
    val rooms by remember(aid) { repo.observeRooms(aid) }.collectAsState(initial = emptyList())
    val card = cards?.firstOrNull { it.id == cid }

    val room = rooms.firstOrNull { it.id == card?.roomId }
    val number = remember(card, cards, rooms) {
        val r = rooms.sortedBy { it.order }.indexOfFirst { it.id == card?.roomId }
        val i = cards.orEmpty().filter { it.roomId == card?.roomId }.sortedBy { it.createdAt }.indexOfFirst { it.id == cid }
        if (r >= 0 && i >= 0) objectNumber(r, i) else "—"
    }

    var note by rememberSaveable(cid) { mutableStateOf<String?>(null) }
    var objName by rememberSaveable(cid) { mutableStateOf("") }
    var materials by rememberSaveable(cid) { mutableStateOf("") }
    var marks by rememberSaveable(cid) { mutableStateOf("") }
    var condition by rememberSaveable(cid) { mutableStateOf("") }
    var notVisible by remember(cid) { mutableStateOf<List<String>>(emptyList()) }

    // Fill from what the appraiser kept, else the model's draft. Refill when a new draft lands;
    // otherwise keep the appraiser's in-progress edits.
    var filled by remember(cid) { mutableStateOf(false) }
    var filledSuggestion by remember(cid) { mutableStateOf<CardSuggestion?>(null) }
    LaunchedEffect(card) {
        val k = card ?: return@LaunchedEffect
        val fresh = when {
            !filled -> k.kept ?: k.suggestion
            k.suggestion != filledSuggestion -> k.suggestion
            else -> return@LaunchedEffect
        }
        if (note == null) note = k.appraiserNote
        objName = fresh?.objectName.orEmpty()
        materials = fresh?.materials.orEmpty()
        marks = fresh?.marks.orEmpty()
        condition = fresh?.condition.orEmpty()
        notVisible = fresh?.notVisible.orEmpty()
        filledSuggestion = k.suggestion
        filled = true
    }

    var describing by remember { mutableStateOf(false) }
    var describeError by remember { mutableStateOf<String?>(null) }
    var pendingDescribe by remember { mutableStateOf<File?>(null) }
    val describer = remember(router) { CardDescriber(router) }

    fun runDescribe(photo: File, cloudOnly: Boolean = false) {
        if (describing) return
        describing = true
        describeError = null
        scope.launch {
            try {
                val bitmap = withContext(Dispatchers.IO) { BitmapUtil.loadForModel(photo, 1024) }
                if (bitmap == null) {
                    describeError = "This photo couldn't be read. Fill the card by hand."
                    return@launch
                }
                val result = try {
                    describer.describe(bitmap, note ?: card?.appraiserNote,
                        cloudAllowed = localStore.disclosureShown(aid, CloudConfig.consentId), cloudOnly = cloudOnly)
                } finally {
                    bitmap.recycle()
                }
                when (result) {
                    is DescribeResult.Success -> repo.saveSuggestion(aid, cid, result.suggestion, result.path, result.modelName)
                    is DescribeResult.NeedsConsent -> pendingDescribe = photo
                    is DescribeResult.Failure -> {
                        describeError = friendlyAiError(result.errorClass, result.message) + " The photo and note are safe."
                        repo.markDescribeFailed(aid, cid)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                describeError = "Couldn't finish or save the description. The photo and note are safe; retry."
            } finally {
                describing = false
            }
        }
    }

    fun requestDescribe(photo: File) = runDescribe(photo)

    // Describe once, automatically, if this card has never been described.
    LaunchedEffect(card?.id) {
        val k = card ?: return@LaunchedEffect
        if (k.suggestion == null && !k.describeFailed && !describing) requestDescribe(localStore.photoFile(aid, k.photoFile))
    }

    // Detail photos: camera or gallery, attached locally, never sent unless chosen below.
    var pendingDetail by rememberSaveable { mutableStateOf<String?>(null) }
    val detailCamera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val f = pendingDetail?.let(::File)
        pendingDetail = null
        if (ok && f != null && f.length() > 0) scope.launch { repo.addDetailFile(aid, cid, f.name) } else f?.delete()
    }
    val detailGallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val f = localStore.newDetailFile(aid)
            if (importPhoto(context, uri, f)) repo.addDetailFile(aid, cid, f.name)
            else snackbar.showSnackbar("That image couldn't be read.")
        }
    }

    pendingDescribe?.let { photo ->
        AlertDialog(
            onDismissRequest = {
                pendingDescribe = null
                describeError = "Cloud upload cancelled. Fill the card by hand or try the local model later."
            },
            icon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null) },
            title = { Text("Use cloud fallback?") },
            text = { Text(CloudConfig.disclosure(photo = true), style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.verticalScroll(rememberScrollState())) },
            confirmButton = {
                TextButton(onClick = {
                    pendingDescribe = null
                    scope.launch {
                        localStore.markDisclosureShown(aid, CloudConfig.consentId)
                        runDescribe(photo, cloudOnly = true)
                    }
                }) { Text("Allow for this visit") }
            },
            dismissButton = {
                TextButton(onClick = {
                    pendingDescribe = null
                    describeError = "Not described. Fill the card by hand, or describe it later."
                }) { Text("Fill by hand") }
            },
        )
    }

    val edited = CardSuggestion(
        objectName = objName.trim(),
        materials = materials.trim().ifEmpty { null },
        marks = marks.trim().ifEmpty { null },
        condition = condition.trim().ifEmpty { null },
        notVisible = notVisible.filter { it.isNotBlank() },
    )
    val isKept = card?.kept != null
    val keptMatches = card?.kept == edited && (note ?: "") == card.appraiserNote
    val roomIndex = rooms.sortedBy { it.order }.indexOfFirst { it.id == card?.roomId }
    val style = roomStyle(roomIndex.coerceAtLeast(0))

    Scaffold(
        containerColor = cs.surface,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = { SimpleTopBar(room?.name ?: "Card", onBack = onBack) },
        bottomBar = {
            if (card != null) {
                Row(
                    Modifier.fillMaxWidth().background(cs.surfaceContainer).navigationBarsPadding().padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (isKept) {
                        FilledTonalButton(onClick = { scope.launch { repo.unkeepCard(aid, cid) } }, modifier = Modifier.height(56.dp)) {
                            Icon(Icons.Outlined.Undo, contentDescription = null, modifier = Modifier.size(18.dp))
                            Text("Draft", modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                    BigButton(
                        text = when { !isKept -> "Keep card"; keptMatches -> "Kept"; else -> "Keep changes" },
                        icon = Icons.Filled.Check,
                        enabled = edited.objectName.isNotBlank() && !(isKept && keptMatches),
                        modifier = Modifier.weight(1f),
                        onClick = {
                            scope.launch {
                                repo.keepCard(aid, cid, edited)
                                repo.updateCardNote(aid, cid, note.orEmpty())
                                snackbar.showSnackbar("Kept $number")
                            }
                        },
                    )
                }
            }
        },
    ) { padding ->
        if (card == null) {
            Column(Modifier.padding(padding)) {
                if (cards == null) LoadingState()
                else EmptyState("Card not found", "It may have been removed. Go back to the room.", MaterialShapes.Cookie9Sided, Icons.Outlined.VisibilityOff)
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
            // Photo hero with state overlays
            Box(Modifier.padding(top = 4.dp)) {
                PhotoTile(localStore.photoFile(aid, card.photoFile), contentDescription = "Photo of object $number", aspect = 4f / 3f)
                NumberPill(number, Modifier.align(Alignment.TopStart).padding(14.dp), container = style.container, content = style.onContainer)
                Row(Modifier.align(Alignment.TopEnd).padding(14.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PathBadge(card.path)
                }
                val pop by animateFloatAsState(if (isKept) 1f else 0f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "kept")
                if (pop > 0.01f) {
                    ShapeBadge(
                        MaterialShapes.Cookie9Sided, cs.kept,
                        Modifier.align(Alignment.BottomEnd).padding(14.dp).graphicsLayer { scaleX = pop; scaleY = pop; rotationZ = (1f - pop) * -90f },
                        size = 64.dp,
                    ) {
                        Icon(Icons.Filled.Check, contentDescription = "Kept", tint = cs.onKept, modifier = Modifier.size(30.dp))
                    }
                }
                if (describing) {
                    Column(
                        Modifier.align(Alignment.Center).background(cs.surfaceContainerLowest.copy(alpha = 0.92f), MaterialTheme.shapes.extraLarge).padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        ContainedLoadingIndicator(Modifier.size(64.dp))
                        Text("Reading the photo", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 10.dp))
                    }
                }
            }
            card.modelName?.let { model ->
                Text(
                    model,
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                    modifier = Modifier.padding(start = 6.dp, top = 8.dp),
                )
            }

            if (!describing && (describeError != null || (card.describeFailed && card.suggestion == null))) {
                ProblemCard(
                    describeError ?: "Not described yet. The photo and note are safe.",
                    Modifier.padding(top = 12.dp),
                ) {
                    TextButton(onClick = { requestDescribe(localStore.photoFile(aid, card.photoFile)) }, colors = androidx.compose.material3.ButtonDefaults.textButtonColors(contentColor = cs.onErrorContainer)) { Text("Retry", style = MaterialTheme.typography.labelLarge.copy(textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline)) }
                    TextButton(onClick = onAiSettings) { Text("AI settings") }
                }
            }

            SectionLabel("Your note")
            AppTextField(
                value = note.orEmpty(),
                onValueChange = { note = it },
                label = "Note",
                singleLine = false,
                placeholder = "Details not shown in the photo",
            )

            val badgeSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
            SectionLabel("Description") {
                AnimatedContent(isKept, transitionSpec = { scaleIn(badgeSpec) + fadeIn() togetherWith fadeOut() }, label = "state") { k ->
                    if (k) KeptBadge() else DraftBadge()
                }
            }
            val draft = !isKept
            val fieldBg = if (draft) cs.tertiaryContainer.copy(alpha = 0.35f) else cs.surfaceContainerHigh
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                AppTextField(objName, { objName = it }, "Object", drafted = draft, container = fieldBg, shape = segmentShape(0, 4, 24.dp, 6.dp))
                AppTextField(materials, { materials = it }, "Materials", drafted = draft, singleLine = false, container = fieldBg, shape = segmentShape(1, 4, 24.dp, 6.dp))
                AppTextField(marks, { marks = it }, "Marks, exactly as seen", drafted = draft, singleLine = false, container = fieldBg, shape = segmentShape(2, 4, 24.dp, 6.dp))
                AppTextField(condition, { condition = it }, "Condition", drafted = draft, singleLine = false, container = fieldBg, shape = segmentShape(3, 4, 24.dp, 6.dp))
            }

            if (notVisible.isNotEmpty()) {
                MissingFacts(notVisible) { i -> notVisible = notVisible.toMutableList().also { it.removeAt(i) } }
            }

            SectionLabel("Detail photos")
            Row(
                Modifier.padding(top = 12.dp).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                card.detailFiles.forEach { name ->
                    DetailThumb(localStore.photoFile(aid, name)) { requestDescribe(it) }
                }
                AddTile(Icons.Outlined.PhotoCamera, "Photograph a detail", style.container, style.onContainer) {
                    val f = localStore.newDetailFile(aid)
                    pendingDetail = f.absolutePath
                    detailCamera.launch(FileProvider.getUriForFile(context, FILE_PROVIDER, f))
                }
                AddTile(Icons.Outlined.PhotoLibrary, "Add a detail from the gallery", cs.surfaceContainerHigh, cs.onSurfaceVariant) {
                    detailGallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
            }
            Spacer(Modifier.height(32.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MissingFacts(facts: List<String>, onRemove: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    SectionLabel("To confirm")
    Surface(color = cs.tertiaryContainer, contentColor = cs.onTertiaryContainer, shape = MaterialTheme.shapes.extraLarge) {
        Column(Modifier.padding(16.dp)) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                facts.forEachIndexed { i, fact ->
                    InputChip(
                        selected = false,
                        onClick = { onRemove(i) },
                        label = { Text(fact) },
                        trailingIcon = { Icon(Icons.Filled.Close, contentDescription = "Remove: $fact", modifier = Modifier.size(18.dp)) },
                        shape = CircleShape,
                        colors = InputChipDefaults.inputChipColors(containerColor = cs.surfaceContainerLowest),
                        border = null,
                    )
                }
            }
        }
    }
}

@Composable
private fun DetailThumb(file: File, onDescribe: (File) -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Box {
        PhotoTile(
            file,
            contentDescription = "Detail photo. Double tap for options.",
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.size(88.dp).clickable(role = Role.Button) { menu = true },
        )
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            DropdownMenuItem(
                text = { Text("Describe this photo instead") },
                leadingIcon = { Icon(Icons.Filled.AutoAwesome, contentDescription = null) },
                onClick = { menu = false; onDescribe(file) },
            )
        }
    }
}

@Composable
private fun AddTile(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, container: androidx.compose.ui.graphics.Color, tint: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    Box(
        Modifier
            .size(80.dp)
            .background(container, MaterialShapes.Cookie9Sided.toShape())
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = label, tint = tint) }
}
