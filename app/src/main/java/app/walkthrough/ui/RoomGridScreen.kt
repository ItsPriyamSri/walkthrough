package app.walkthrough.ui

import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import app.walkthrough.data.LocalStore
import app.walkthrough.data.Repo
import kotlinx.coroutines.launch
import androidx.compose.runtime.remember

private const val FILE_PROVIDER = "app.walkthrough.fileprovider"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoomGridScreen(
    repo: Repo,
    localStore: LocalStore,
    aid: String,
    rid: String,
    onOpenCard: (String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val cards by repo.observeCards(aid, rid).collectAsState(initial = null)
    var note by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var pendingFile by remember { mutableStateOf<java.io.File?>(null) }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture(),
    ) { success ->
        val file = pendingFile
        pendingFile = null
        if (success && file != null) {
            // Photo + note saved BEFORE any AI call (hard rule 8).
            scope.launch {
                try {
                    val cid = repo.createCard(aid, rid, file.name, note)
                    note = ""
                    onOpenCard(cid)
                } catch (e: Exception) {
                    error = "Could not save the card. The photo is safe on disk; try again."
                }
            }
        }
    }

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                colors = androidx.compose.material3.TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("Room") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Rooms") } },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = note,
                onValueChange = { note = it; error = null },
                label = { Text("Note for this object (optional)") },
                placeholder = { Text("e.g. 'underside unmarked, 12 in. tall'") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = {
                    val file = localStore.newPhotoFile(aid)
                    val uri = FileProvider.getUriForFile(context, FILE_PROVIDER, file)
                    pendingFile = file
                    cameraLauncher.launch(uri)
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Capture object") }
            error?.let { Text(it, color = androidx.compose.material3.MaterialTheme.colorScheme.error) }

            when (val list = cards) {
                null -> LoadingState()
                emptyList<app.walkthrough.data.CardItem>() -> EmptyState(
                    title = "No objects yet",
                    body = "Capture the first object. The note is saved with the photo before any AI runs.",
                )
                else -> LazyVerticalGrid(
                    columns = GridCells.Adaptive(150.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(list.sortedByDescending { it.createdAt }) { card ->
                        val photo = localStore.photoFile(aid, card.photoFile)
                        Card(
                            onClick = { onOpenCard(card.id) },
                            colors = CardDefaults.cardColors(containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surface),
                            shape = RoundedCornerShape(20.dp),
                        ) {
                            AsyncImage(
                                model = photo,
                                contentDescription = "Object photo. Double tap to open the card.",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(140.dp)
                                    .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)),
                            )
                            Column(Modifier.padding(10.dp)) {
                                Text(
                                    card.suggestion?.objectName?.takeIf { it.isNotBlank() } ?: "Untitled object",
                                    maxLines = 1,
                                    style = androidx.compose.material3.MaterialTheme.typography.titleSmall,
                                )
                                if (card.appraiserNote.isNotBlank()) {
                                    Text(
                                        card.appraiserNote,
                                        maxLines = 1,
                                        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                                        color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                androidx.compose.foundation.layout.Row(Modifier.padding(top = 4.dp)) {
                                    PathChip(card.path)
                                    if (card.kept != null) {
                                        androidx.compose.foundation.layout.Spacer(Modifier.width(6.dp))
                                        KeptBadge(card)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
