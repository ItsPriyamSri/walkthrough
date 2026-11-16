package app.walkthrough.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import app.walkthrough.ai.CardDescriber
import app.walkthrough.ai.CardSuggestion
import app.walkthrough.ai.DescribeResult
import app.walkthrough.ai.OnDevice
import app.walkthrough.data.BitmapUtil
import app.walkthrough.data.LocalStore
import app.walkthrough.data.Repo
import com.google.firebase.ai.OnDeviceModelStatus
import kotlinx.coroutines.launch

private const val FILE_PROVIDER = "app.walkthrough.fileprovider"

private const val DISCLOSURE =
    "This phone has no on-device model ready, so the photo goes to Google's cloud model " +
        "(Gemini, free tier) to write descriptions. Walkthrough does not store photos in the cloud. " +
        "On the free tier, Google uses submitted content to improve its products, and human reviewers " +
        "may read it. Don't photograph anything you wouldn't want reviewed. " +
        "For client work, use a paid Gemini tier."

@OptIn(com.google.firebase.ai.type.PublicPreviewAPI::class, ExperimentalMaterial3Api::class)
@Composable
fun CardEditorScreen(
    repo: Repo,
    localStore: LocalStore,
    aid: String,
    cid: String,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cards by repo.observeCards(aid).collectAsState(initial = emptyList())
    val card by remember(cards) { derivedStateOf { cards.firstOrNull { it.id == cid } } }

    var noteDraft by remember(card?.id) { mutableStateOf<String?>(null) }
    var objName by remember(card?.id) { mutableStateOf<String?>(null) }
    var materials by remember(card?.id) { mutableStateOf<String?>(null) }
    var marks by remember(card?.id) { mutableStateOf<String?>(null) }
    var condition by remember(card?.id) { mutableStateOf<String?>(null) }
    var notVisible by remember(card?.id) { mutableStateOf<List<String>?>(null) }
    var initializedFor by remember { mutableStateOf<String?>(null) }

    // Initialize editable fields once the card (with any saved suggestion) arrives.
    LaunchedEffect(card) {
        val c = card ?: return@LaunchedEffect
        if (initializedFor == c.id) return@LaunchedEffect
        noteDraft = c.appraiserNote
        objName = c.suggestion?.objectName.orEmpty()
        materials = c.suggestion?.materials.orEmpty()
        marks = c.suggestion?.marks.orEmpty()
        condition = c.suggestion?.condition.orEmpty()
        notVisible = c.suggestion?.notVisible.orEmpty()
        initializedFor = c.id
    }

    var describeBusy by remember { mutableStateOf(false) }
    var describeError by remember { mutableStateOf<String?>(null) }
    var showDisclosure by remember { mutableStateOf(false) }
    var pendingDescribePhoto by remember { mutableStateOf<java.io.File?>(null) }

    val describer = remember { CardDescriber() }

    fun runDescribe(photo: java.io.File) {
        val bitmap = BitmapUtil.loadForModel(photo, 1024)
        if (bitmap == null) {
            describeError = "Could not read the photo."
            return
        }
        describeBusy = true
        describeError = null
        scope.launch {
            when (val result = describer.describe(bitmap, card?.appraiserNote)) {
                is DescribeResult.Success -> {
                    try {
                        repo.saveSuggestion(aid, cid, result.suggestion, result.path, result.modelName)
                    } catch (e: Exception) {
                        describeError = "Described, but could not save. Tap Retry."
                    }
                }
                is DescribeResult.Failure -> {
                    describeError = "Describe failed (${result.errorClass}). The photo and note are safe. Tap Retry."
                    repo.markDescribeFailed(aid, cid)
                }
            }
            describeBusy = false
        }
    }

    fun requestDescribe(photo: java.io.File) {
        scope.launch {
            val alreadyShown = localStore.disclosureShown(aid)
            val status = OnDevice.status()
            if (!alreadyShown && status != OnDeviceModelStatus.AVAILABLE) {
                pendingDescribePhoto = photo
                showDisclosure = true
            } else {
                runDescribe(photo)
            }
        }
    }

    // Auto-describe once if the card was never described.
    LaunchedEffect(card?.id) {
        val c = card ?: return@LaunchedEffect
        if (c.suggestion == null && !c.describeFailed && !describeBusy) {
            requestDescribe(localStore.photoFile(aid, c.photoFile))
        }
    }

    // Detail photo capture
    var pendingDetailFile by remember { mutableStateOf<java.io.File?>(null) }
    val detailLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val file = pendingDetailFile
        pendingDetailFile = null
        if (success && file != null) {
            scope.launch {
                try {
                    repo.addDetailFile(aid, cid, file.name)
                } catch (e: Exception) {
                    describeError = "Could not attach the detail photo."
                }
            }
        }
    }

    if (showDisclosure) {
        AlertDialog(
            onDismissRequest = { showDisclosure = false; pendingDescribePhoto = null },
            title = { Text("Cloud description") },
            text = { Text(DISCLOSURE) },
            confirmButton = {
                TextButton(onClick = {
                    showDisclosure = false
                    val photo = pendingDescribePhoto
                    pendingDescribePhoto = null
                    scope.launch { localStore.markDisclosureShown(aid) }
                    if (photo != null) runDescribe(photo)
                }) { Text("Continue") }
            },
            dismissButton = {
                TextButton(onClick = { showDisclosure = false; pendingDescribePhoto = null }) { Text("Cancel") }
            },
        )
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                colors = androidx.compose.material3.TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("Card") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
            )
        },
    ) { padding ->
        val c = card
        if (c == null) {
            Column(Modifier.fillMaxSize().padding(padding)) { LoadingState() }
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
            // Photo (main or chosen)
            val photo = localStore.photoFile(aid, c.photoFile)
            AsyncImage(
                model = photo,
                contentDescription = "Object photo for this card",
                modifier = Modifier.fillMaxWidth().height(280.dp),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                PathChip(c.path)
                c.modelName?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }

            // Appraiser note — verbatim, distinct style
            OutlinedTextField(
                value = noteDraft.orEmpty(),
                onValueChange = { noteDraft = it },
                label = { Text("Your note (verbatim, saved as-is)") },
                minLines = 1,
                maxLines = 3,
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(
                onClick = {
                    scope.launch { repo.updateCardNote(aid, cid, noteDraft.orEmpty()) }
                },
            ) { Text("Save note") }

            // Describe status
            if (describeBusy) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text(" Describing…", style = MaterialTheme.typography.bodyMedium)
                }
            } else if (describeError != null) {
                Text(describeError!!, color = MaterialTheme.colorScheme.error)
                Button(onClick = { requestDescribe(photo) }) { Text("Retry describe") }
            }

            // Editable suggestion fields
            OutlinedTextField(
                value = objName.orEmpty(),
                onValueChange = { objName = it },
                label = { Text("Object") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = materials.orEmpty(),
                onValueChange = { materials = it },
                label = { Text("Materials") },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = marks.orEmpty(),
                onValueChange = { marks = it },
                label = { Text("Marks (exactly as seen)") },
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = condition.orEmpty(),
                onValueChange = { condition = it },
                label = { Text("Condition") },
                modifier = Modifier.fillMaxWidth(),
            )

            // Missing facts (from notVisible)
            if (!notVisible.isNullOrEmpty()) {
                Text("Facts not determinable from the photo", style = MaterialTheme.typography.titleSmall)
                notVisible.orEmpty().forEachIndexed { index, fact ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("• $fact", modifier = Modifier.weight(1f))
                        TextButton(onClick = {
                            notVisible = notVisible.orEmpty().toMutableList().also { it.removeAt(index) }
                        }) { Text("Remove") }
                    }
                }
            }

            // Keep / Unkeep
            val edited = CardSuggestion(
                objectName = objName.orEmpty().trim(),
                materials = materials.orEmpty().trim().takeIf { it.isNotEmpty() },
                marks = marks.orEmpty().trim().takeIf { it.isNotEmpty() },
                condition = condition.orEmpty().trim().takeIf { it.isNotEmpty() },
                notVisible = notVisible.orEmpty().filter { it.isNotBlank() },
            )
            Row {
                Button(
                    onClick = {
                        scope.launch {
                            repo.keepCard(aid, cid, edited)
                            repo.updateCardNote(aid, cid, noteDraft.orEmpty())
                        }
                    },
                    enabled = edited.objectName.isNotBlank(),
                    modifier = Modifier.weight(1f),
                ) { Text(if (c.kept != null) "Keep (update)" else "Keep") }
                if (c.kept != null) {
                    OutlinedButton(
                        onClick = { scope.launch { repo.unkeepCard(aid, cid) } },
                        modifier = Modifier.padding(start = 8.dp),
                    ) { Text("Unkeep") }
                }
            }

            // Detail photos — local only, attach + optional re-describe
            Text("Detail photos (marks, chips — stay on this phone)", style = MaterialTheme.typography.titleSmall)
            Row {
                OutlinedButton(onClick = {
                    val file = localStore.newDetailFile(aid)
                    val uri = FileProvider.getUriForFile(context, FILE_PROVIDER, file)
                    pendingDetailFile = file
                    detailLauncher.launch(uri)
                }) { Text("Add detail photo") }
            }
            if (c.detailFiles.isNotEmpty()) {
                Column {
                    c.detailFiles.forEach { name ->
                        val file = localStore.photoFile(aid, name)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                        ) {
                            AsyncImage(
                                model = file,
                                contentDescription = "Detail photo",
                                modifier = Modifier.size(64.dp),
                            )
                            TextButton(onClick = { requestDescribe(file) }) {
                                Text("Describe this photo instead")
                            }
                        }
                    }
                }
            }
            Column(Modifier.padding(bottom = 24.dp)) {}
        }
    }
}
