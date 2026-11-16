package app.walkthrough.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.walkthrough.data.LocalStore
import app.walkthrough.data.Repo
import kotlinx.coroutines.launch
import androidx.compose.runtime.remember

private val PURPOSES = listOf("Estate inventory", "Insurance schedule", "Donation")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewAssignmentScreen(
    repo: Repo,
    localStore: LocalStore,
    onCreated: (String) -> Unit,
    onBack: () -> Unit,
) {
    var matter by remember { mutableStateOf("") }
    var purpose by remember { mutableStateOf(PURPOSES.first()) }
    var expanded by remember { mutableStateOf(false) }
    var clientName by remember { mutableStateOf("") }
    var clientAddress by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                colors = androidx.compose.material3.TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = { Text("New assignment") },
                navigationIcon = { TextButton(onClick = onBack) { Text("Back") } },
            )
        },
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            OutlinedTextField(
                value = matter,
                onValueChange = { matter = it; error = null },
                label = { Text("Matter name") },
                placeholder = { Text("e.g. Harpers Ferry estate — 12 Elm St") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            ExposedDropdownMenuBox(expanded = expanded, onExpandedChange = { expanded = !expanded }) {
                OutlinedTextField(
                    value = purpose,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Purpose") },
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                    modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable, true),
                )
                ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    PURPOSES.forEach { p ->
                        DropdownMenuItem(text = { Text(p) }, onClick = { purpose = p; expanded = false })
                    }
                }
            }
            OutlinedTextField(
                value = clientName,
                onValueChange = { clientName = it },
                label = { Text("Client name (optional, stays on this phone)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = clientAddress,
                onValueChange = { clientAddress = it },
                label = { Text("Client address (optional, stays on this phone)") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth(),
            )
            Text(
                "Client details never leave this device and are never sent to the model.",
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
            )
            error?.let { Text(it, color = androidx.compose.material3.MaterialTheme.colorScheme.error) }
            Button(
                onClick = {
                    if (matter.isBlank()) {
                        error = "Give the matter a name."
                        return@Button
                    }
                    saving = true
                    scope.launch {
                        try {
                            val aid = repo.createAssignment(matter, purpose)
                            if (clientName.isNotBlank() || clientAddress.isNotBlank()) {
                                localStore.setClientInfo(aid, clientName, clientAddress)
                            }
                            onCreated(aid)
                        } catch (e: Exception) {
                            error = "Could not create assignment. Check your connection and try again."
                            saving = false
                        }
                    }
                },
                enabled = !saving,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (saving) "Creating…" else "Create assignment")
            }
        }
    }
}
