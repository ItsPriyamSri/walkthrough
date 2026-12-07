@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package app.walkthrough.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import app.walkthrough.data.LocalStore
import app.walkthrough.data.Repo
import kotlinx.coroutines.launch

private val PURPOSES = listOf("Estate inventory", "Insurance schedule", "Donation")

@Composable
fun NewAssignmentScreen(
    repo: Repo,
    localStore: LocalStore,
    onCreated: (String) -> Unit,
    onBack: () -> Unit,
) {
    var matter by rememberSaveable { mutableStateOf("") }
    var purpose by rememberSaveable { mutableStateOf(PURPOSES.first()) }
    var clientName by rememberSaveable { mutableStateOf("") }
    var clientAddress by rememberSaveable { mutableStateOf("") }
    var showClient by rememberSaveable { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current
    var saving by rememberSaveable { mutableStateOf(false) }
    var error by rememberSaveable { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme

    Scaffold(containerColor = cs.surface, topBar = { SimpleTopBar("New visit", onBack = onBack) }) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            AppTextField(
                value = matter,
                onValueChange = { matter = it; error = null },
                label = "Matter name",
                placeholder = "e.g. Whitcombe estate",
            )

            SectionLabel("Purpose")
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                PURPOSES.forEachIndexed { i, p ->
                    PurposeOption(p, selected = purpose == p, shape = segmentShape(i, PURPOSES.size, outer = 20.dp)) {
                        purpose = p
                        focusManager.clearFocus()
                    }
                }
            }

            Surface(
                onClick = { showClient = !showClient }, color = cs.surface,
                modifier = Modifier.fillMaxWidth().padding(top = 16.dp).semantics {
                    stateDescription = if (showClient) "Expanded" else "Collapsed"
                },
            ) {
                Row(Modifier.heightIn(min = 56.dp).padding(horizontal = 4.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Client details (optional)", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Icon(if (showClient) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown, null)
                }
            }
            if (showClient) Surface(color = cs.surfaceContainerLow, shape = MaterialTheme.shapes.extraLarge) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.padding(start = 4.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Lock, contentDescription = null, tint = cs.primary, modifier = Modifier.padding(end = 10.dp))
                        Text(
                            "Optional · PDF header only. Stored on this phone.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.onSurfaceVariant,
                        )
                    }
                    AppTextField(value = clientName, onValueChange = { clientName = it }, label = "Client name", container = cs.surfaceContainerHighest)
                    AppTextField(
                        value = clientAddress, onValueChange = { clientAddress = it }, label = "Street address",
                        singleLine = false, minLines = 2, container = cs.surfaceContainerHighest,
                    )
                }
            }

            error?.let { ProblemCard(it, Modifier.padding(top = 16.dp)) }
            BigButton(
                text = "Start visit",
                busy = saving,
                enabled = matter.isNotBlank(),
                modifier = Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 24.dp),
                onClick = {
                    saving = true
                    scope.launch {
                        try {
                            val aid = repo.createAssignment(matter, purpose)
                            localStore.setClientInfo(aid, clientName, clientAddress)
                            onCreated(aid)
                        } catch (e: Exception) {
                            android.util.Log.w("Walkthrough/UI", "createAssignment failed: ${e.javaClass.simpleName}")
                            error = "Couldn't create the visit. Check you're signed in and try again."
                        } finally {
                            saving = false
                        }
                    }
                },
            )
        }
    }
}

@Composable
private fun PurposeOption(title: String, selected: Boolean, shape: androidx.compose.ui.graphics.Shape, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val style = purposeStyle(title)
    val spin by animateFloatAsState(if (selected) 45f else 0f, MaterialTheme.motionScheme.defaultSpatialSpec(), label = "spin")
    Surface(
        shape = shape,
        color = if (selected) style.container else cs.surfaceContainer,
        contentColor = if (selected) style.onContainer else cs.onSurface,
        border = if (selected) BorderStroke(2.dp, style.onContainer.copy(alpha = 0.18f)) else null,
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            ShapeBadge(style.polygon, style.container, Modifier.rotate(spin), size = 36.dp) {
                Icon(style.icon, contentDescription = null, tint = style.onContainer, modifier = Modifier.rotate(-spin))
            }
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
            if (selected) Icon(Icons.Filled.CheckCircle, contentDescription = null)
        }
    }
}
