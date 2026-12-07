@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package app.walkthrough.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.VolunteerActivism
import androidx.compose.material.icons.outlined.Weekend
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import app.walkthrough.data.Assignment
import app.walkthrough.data.Repo
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class PurposeStyle(val polygon: RoundedPolygon, val icon: ImageVector, val container: Color, val onContainer: Color)

@Composable
fun purposeStyle(purpose: String): PurposeStyle {
    val cs = MaterialTheme.colorScheme
    return when (purpose) {
        "Insurance schedule" -> PurposeStyle(MaterialShapes.Clover4Leaf, Icons.Outlined.Shield, cs.secondaryContainer, cs.onSecondaryContainer)
        "Donation" -> PurposeStyle(MaterialShapes.Sunny, Icons.Outlined.VolunteerActivism, cs.tertiaryContainer, cs.onTertiaryContainer)
        else -> PurposeStyle(MaterialShapes.Cookie9Sided, Icons.Outlined.Home, cs.primaryContainer, cs.onPrimaryContainer)
    }
}

@Composable
fun AssignmentsScreen(
    repo: Repo,
    onOpen: (String) -> Unit,
    onNew: () -> Unit,
    onSignOut: () -> Unit,
    onAiSettings: () -> Unit,
) {
    val assignments by remember { repo.observeAssignments() }.collectAsState(initial = null)
    var menu by remember { mutableStateOf(false) }
    val scroll = TopAppBarDefaults.pinnedScrollBehavior()
    val cs = MaterialTheme.colorScheme

    Scaffold(
        modifier = Modifier.nestedScroll(scroll.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = { Text("Visits", style = MaterialTheme.typography.titleLarge) },
                actions = {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = "More") }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("AI settings") }, onClick = {
                            menu = false
                            onAiSettings()
                        })
                        DropdownMenuItem(text = { Text("Sign out") }, onClick = {
                            menu = false
                            com.google.firebase.auth.FirebaseAuth.getInstance().signOut()
                            onSignOut()
                        })
                    }
                },
                scrollBehavior = scroll,
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onNew,
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("New visit", style = MaterialTheme.typography.titleMedium) },
                containerColor = cs.primary,
                contentColor = cs.onPrimary,
                shape = MaterialTheme.shapes.large,
            )
        },
    ) { padding ->
        when (val list = assignments) {
            null -> Column(Modifier.padding(padding)) { LoadingState() }
            emptyList<Assignment>() -> Column(Modifier.padding(padding)) {
                EmptyState(
                    title = "Your visits",
                    body = "Start a visit to add rooms and photograph objects.",
                    polygon = MaterialShapes.Cookie9Sided,
                    icon = Icons.Outlined.Weekend,
                )
            }
            else -> LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = padding.calculateTopPadding() + 8.dp, bottom = 120.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                itemsIndexed(list, key = { _, a -> a.id }) { i, a ->
                    AssignmentRow(a, segmentShape(i, list.size, outer = 28.dp)) { onOpen(a.id) }
                }
            }
        }
    }
}

private val dateFormat = SimpleDateFormat("d MMM yyyy", Locale.US)

@Composable
private fun AssignmentRow(a: Assignment, shape: androidx.compose.ui.graphics.Shape, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val style = purposeStyle(a.purpose)
    val date = remember(a.createdAt) { if (a.createdAt > 0) dateFormat.format(Date(a.createdAt)) else "Today" }
    Surface(onClick = onClick, shape = shape, color = cs.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            ShapeIcon(style.polygon, style.container, style.onContainer, style.icon, size = 40.dp)
            Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                Text(a.name.ifBlank { "Untitled visit" }, style = MaterialTheme.typography.titleMedium)
                Text("${a.purpose}  ·  $date", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
            }
            val (label, bg, fg) = when (a.status) {
                "drafted" -> Triple("Drafted", cs.tertiaryContainer, cs.onTertiaryContainer)
                "done" -> Triple("Shared", cs.surfaceContainerHighest, cs.onSurfaceVariant)
                else -> Triple("On site", cs.primaryContainer, cs.onPrimaryContainer)
            }
            NumberPill(label, container = bg, content = fg)
        }
    }
}
