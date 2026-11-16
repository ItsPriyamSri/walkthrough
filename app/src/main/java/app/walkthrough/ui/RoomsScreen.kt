package app.walkthrough.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.ListItem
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.walkthrough.data.Repo
import kotlinx.coroutines.launch
import androidx.compose.runtime.remember

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RoomsScreen(
    repo: Repo,
    aid: String,
    onOpenRoom: (String) -> Unit,
    onEndVisit: () -> Unit,
    onBack: () -> Unit,
) {
    val rooms by repo.observeRooms(aid).collectAsState(initial = null)
    var newRoomName by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                colors = androidx.compose.material3.TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("Rooms") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
            )
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            OutlinedTextField(
                value = newRoomName,
                onValueChange = { newRoomName = it; error = null },
                label = { Text("Add room (e.g. Living room)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Button(
                onClick = {
                    val name = newRoomName.trim()
                    if (name.isEmpty()) return@Button
                    adding = true
                    scope.launch {
                        try {
                            val order = (rooms?.maxOfOrNull { it.order } ?: -1) + 1
                            repo.addRoom(aid, name, order)
                            newRoomName = ""
                        } catch (e: Exception) {
                            error = "Could not add the room."
                        } finally {
                            adding = false
                        }
                    }
                },
                enabled = !adding && newRoomName.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text(if (adding) "Adding…" else "Add room") }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }

            when (val list = rooms) {
                null -> LoadingState()
                emptyList<app.walkthrough.data.RoomInfo>() -> EmptyState(
                    title = "No rooms yet",
                    body = "Add the first room as you walk in. Rooms are how cards are grouped.",
                )
                else -> LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(list) { room ->
                        Card(
                            onClick = { onOpenRoom(room.id) },
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(16.dp)) {
                                Text(room.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Open room →",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
            Button(
                onClick = onEndVisit,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 16.dp),
            ) { Text("End visit — generate workfile") }
        }
    }
}
