@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package app.walkthrough.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.outlined.DoorFront
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ImageNotSupported
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import app.walkthrough.data.CardItem
import app.walkthrough.data.LocalStore
import app.walkthrough.data.Repo
import app.walkthrough.data.RoomInfo
import kotlinx.coroutines.launch
import java.io.File

/**
 * The walk: shaped room chips across the top, a big photo grid, and a floating toolbar
 * with a cookie-shaped camera as the one primary action.
 */
@Composable
fun WalkScreen(
    repo: Repo,
    localStore: LocalStore,
    aid: String,
    onOpenCard: (String) -> Unit,
    onEndVisit: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val assignment by remember(aid) { repo.observeAssignment(aid) }.collectAsState(initial = null)
    val rooms by remember(aid) { repo.observeRooms(aid) }.collectAsState(initial = null)
    val cards by remember(aid) { repo.observeCards(aid) }.collectAsState(initial = emptyList())

    var selectedRoom by rememberSaveable { mutableStateOf<String?>(null) }
    var addingRoom by rememberSaveable { mutableStateOf(false) }
    // Saveable: the camera activity can kill our process; note and target file must survive.
    var note by rememberSaveable { mutableStateOf("") }
    var pendingPath by rememberSaveable { mutableStateOf<String?>(null) }
    var problem by rememberSaveable { mutableStateOf<String?>(null) }

    val roomList = rooms.orEmpty().sortedBy { it.order }
    LaunchedEffect(roomList.map { it.id }) {
        if (selectedRoom == null || roomList.none { it.id == selectedRoom }) selectedRoom = roomList.firstOrNull()?.id
    }
    val roomIndex = roomList.indexOfFirst { it.id == selectedRoom }
    val room = roomList.getOrNull(roomIndex)
    val roomCards = cards.filter { it.roomId == selectedRoom }.sortedBy { it.createdAt }
    val canEnd = cards.any { it.kept != null }

    // Photo + note are saved BEFORE any AI call (never lose input).
    fun saveCard(file: File) {
        val rid = selectedRoom ?: return
        scope.launch {
            try {
                val cid = repo.createCard(aid, rid, file.name, note)
                note = ""
                onOpenCard(cid)
            } catch (e: Exception) {
                android.util.Log.w("Walkthrough/UI", "createCard failed: ${e.javaClass.simpleName}")
                problem = "Couldn't file the card. The photo is safe on this phone; try again."
            }
        }
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val file = pendingPath?.let(::File)
        pendingPath = null
        if (ok && file != null && file.length() > 0) saveCard(file) else file?.delete()
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val file = localStore.newPhotoFile(aid)
            if (importPhoto(context, uri, file)) saveCard(file)
            else problem = "That image couldn't be read. Pick another or take a photo."
        }
    }

    fun addRoom(name: String, order: Int) {
        scope.launch {
            try {
                selectedRoom = repo.addRoom(aid, name, order)
            } catch (e: Exception) {
                android.util.Log.w("Walkthrough/UI", "addRoom failed: ${e.javaClass.simpleName}")
                problem = "Couldn't add the room. Try again."
            }
        }
    }

    if (addingRoom) {
        AddRoomDialog(
            onDismiss = { addingRoom = false },
            onAdd = { name ->
                addingRoom = false
                addRoom(name, (roomList.maxOfOrNull { it.order } ?: -1) + 1)
            },
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            SimpleTopBar(assignment?.name.orEmpty(), onBack = onBack) {
                TextButton(onClick = onEndVisit, enabled = canEnd) {
                    Icon(Icons.Outlined.TaskAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("End visit", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 6.dp))
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding())) {
            Column(Modifier.fillMaxSize()) {
                when {
                    rooms == null -> LoadingState()
                    roomList.isEmpty() -> FirstRoom(onAdd = { addRoom(it, 0) })
                    else -> {
                        RoomChips(roomList, cards, selectedRoom, onSelect = { selectedRoom = it }, onAdd = { addingRoom = true })
                        problem?.let { ProblemCard(it, Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) }
                        PhotoGrid(roomIndex, room, roomCards, localStore, aid, onOpenCard)
                    }
                }
            }
            if (room != null) {
                CaptureDock(
                    note = note,
                    onNote = { note = it; problem = null },
                    roomName = room.name,
                    accent = roomStyle(roomIndex),
                    onCamera = {
                        val file = localStore.newPhotoFile(aid)
                        pendingPath = file.absolutePath
                        camera.launch(FileProvider.getUriForFile(context, FILE_PROVIDER, file))
                    },
                    onGallery = { gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    onAddRoom = { addingRoom = true },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }
}

@Composable
private fun RoomChips(
    rooms: List<RoomInfo>,
    cards: List<CardItem>,
    selected: String?,
    onSelect: (String) -> Unit,
    onAdd: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    LazyRow(
        Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        itemsIndexed(rooms, key = { _, r -> r.id }) { i, r ->
            val on = r.id == selected
            val count = cards.count { it.roomId == r.id }
            val style = roomStyle(i)
            val spin by animateFloatAsState(if (on) 60f else 0f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "chip")
            Surface(
                onClick = { onSelect(r.id) },
                shape = CircleShape,
                color = if (on) style.container else cs.surfaceContainer,
                contentColor = if (on) style.onContainer else cs.onSurfaceVariant,
                modifier = Modifier.semantics { contentDescription = "Room ${r.name}, $count objects" + if (on) ", selected" else "" },
            ) {
                Row(Modifier.padding(start = 6.dp, end = 16.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    ShapeBadge(style.shape, if (on) style.accent else style.container, Modifier.rotate(spin), size = 36.dp) {
                        Text(
                            "${i + 1}",
                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = Rounded),
                            color = if (on) Color.White else style.onContainer,
                            modifier = Modifier.rotate(-spin),
                        )
                    }
                    Text(r.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, modifier = Modifier.padding(start = 10.dp))
                    if (count > 0) Text("  $count", style = MaterialTheme.typography.labelLarge.copy(fontFamily = Rounded), color = if (on) style.onContainer.copy(alpha = 0.7f) else cs.outline)
                }
            }
        }
        item {
            Surface(onClick = onAdd, shape = CircleShape, color = cs.surfaceContainerLow, contentColor = cs.primary) {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("Room", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 6.dp))
                }
            }
        }
    }
}

@Composable
private fun PhotoGrid(
    roomIndex: Int,
    room: RoomInfo?,
    cards: List<CardItem>,
    localStore: LocalStore,
    aid: String,
    onOpenCard: (String) -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    if (room == null) return
    val style = roomStyle(roomIndex)
    if (cards.isEmpty()) {
        EmptyState(
            title = "Nothing in ${room.name} yet",
            body = "Take a photo or choose one from your gallery.",
            polygon = style.shape,
            icon = Icons.Filled.PhotoCamera,
            container = style.container,
            tint = style.onContainer,
        )
        return
    }
    val kept = cards.count { it.kept != null }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(156.dp),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 200.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Row(Modifier.padding(start = 4.dp, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.Bottom) {
                Text(room.name, style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("$kept of ${cards.size} kept", style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant)
            }
        }
        itemsIndexed(cards, key = { _, card -> card.id }) { i, card ->
            ObjectTile(objectNumber(roomIndex, i), card, localStore.photoFile(aid, card.photoFile), style) { onOpenCard(card.id) }
        }
    }
}

@Composable
private fun ObjectTile(number: String, card: CardItem, photo: File, style: RoomStyle, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val title = card.kept?.objectName ?: card.suggestion?.objectName
    val describing = title == null && !card.describeFailed
    Column(
        Modifier
            .clickable(onClickLabel = "Open card", onClick = onClick)
            .semantics(mergeDescendants = true) {},
    ) {
        Box {
            PhotoTile(photo, contentDescription = "Object $number photo", aspect = 0.86f, shape = MaterialTheme.shapes.extraLarge)
            NumberPill(number, Modifier.align(Alignment.TopStart).padding(10.dp), container = style.container, content = style.onContainer)
            when {
                card.kept != null -> ShapeBadge(MaterialShapes.Cookie9Sided, cs.kept, Modifier.align(Alignment.BottomEnd).padding(10.dp), size = 36.dp) {
                    Icon(Icons.Filled.Check, contentDescription = "Kept", tint = cs.onKept, modifier = Modifier.size(18.dp))
                }
                describing -> Box(
                    Modifier.align(Alignment.BottomEnd).padding(10.dp).size(40.dp).background(cs.surfaceContainerLowest.copy(alpha = 0.9f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) { LoadingIndicator(Modifier.size(32.dp)) }
                card.describeFailed && title == null -> ShapeBadge(MaterialShapes.Cookie9Sided, cs.errorContainer, Modifier.align(Alignment.BottomEnd).padding(10.dp), size = 36.dp) {
                    Icon(Icons.Outlined.ImageNotSupported, contentDescription = "Not described", tint = cs.onErrorContainer, modifier = Modifier.size(18.dp))
                }
            }
        }
        Text(
            when {
                title != null -> title.ifBlank { "Untitled object" }
                card.describeFailed -> "Not described yet"
                else -> "Describing…"
            },
            style = MaterialTheme.typography.titleSmall,
            color = if (card.kept != null) cs.onSurface else cs.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 6.dp, end = 6.dp, top = 8.dp),
        )
    }
}

/** Note pill above a floating toolbar; the camera is the cookie-shaped FAB. */
@Composable
private fun CaptureDock(
    note: String,
    onNote: (String) -> Unit,
    roomName: String,
    accent: RoomStyle,
    onCamera: () -> Unit,
    onGallery: () -> Unit,
    onAddRoom: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Surface(shape = CircleShape, color = cs.surfaceContainerHigh, shadowElevation = 6.dp, modifier = Modifier.fillMaxWidth()) {
            TextField(
                value = note,
                onValueChange = onNote,
                singleLine = true,
                placeholder = { Text("Note for the next object", maxLines = 1) },
                leadingIcon = { Icon(Icons.Outlined.EditNote, contentDescription = null, tint = accent.accent) },
                textStyle = MaterialTheme.typography.bodyLarge,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        HorizontalFloatingToolbar(
            expanded = true,
            floatingActionButton = {
                FloatingToolbarDefaults.VibrantFloatingActionButton(
                    onClick = onCamera,
                    shape = MaterialShapes.Cookie9Sided.toShape(),
                    containerColor = cs.primary,
                    contentColor = cs.onPrimary,
                ) { Icon(Icons.Filled.PhotoCamera, contentDescription = "Photograph an object in $roomName", modifier = Modifier.size(28.dp)) }
            },
            colors = FloatingToolbarDefaults.vibrantFloatingToolbarColors(),
        ) {
            IconButton(onClick = onGallery) { Icon(Icons.Outlined.PhotoLibrary, contentDescription = "Choose from gallery for $roomName") }
            IconButton(onClick = onAddRoom) { Icon(Icons.Outlined.DoorFront, contentDescription = "Add a room") }
        }
    }
}

@Composable
private fun FirstRoom(onAdd: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    val style = roomStyle(0)
    Column(Modifier.padding(horizontal = 20.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ShapeBadge(style.shape, style.container, size = 56.dp) {
            Text("1", style = MaterialTheme.typography.titleLarge, color = style.onContainer)
        }
        Text("Add your first room", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 8.dp))
        AppTextField(value = name, onValueChange = { name = it }, label = "Room name", placeholder = "e.g. Front parlour")
        BigButton("Open this room", onClick = { onAdd(name.trim()) }, enabled = name.isNotBlank(), modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun AddRoomDialog(onDismiss: () -> Unit, onAdd: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.DoorFront, contentDescription = null) },
        title = { Text("Next room") },
        text = { AppTextField(value = name, onValueChange = { name = it }, label = "Room name", placeholder = "e.g. Library") },
        confirmButton = { TextButton(onClick = { onAdd(name.trim()) }, enabled = name.isNotBlank()) { Text("Add room") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
