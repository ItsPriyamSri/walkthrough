package app.walkthrough.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.walkthrough.ai.CloudConfig
import app.walkthrough.ai.ModelProblem
import app.walkthrough.ai.ModelState
import app.walkthrough.ai.ModelStore

@Composable
fun ModelSettingsScreen(store: ModelStore, onBack: () -> Unit) {
    val state by store.state.collectAsStateWithLifecycle()
    ModelSettingsContent(state, store::download, store::cancel, onBack)
}

@Composable
internal fun ModelSettingsContent(
    state: ModelState,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onBack: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    var details by rememberSaveable { mutableStateOf(false) }
    Scaffold(
        containerColor = cs.surface,
        topBar = { SimpleTopBar("AI settings", onBack = onBack) },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 560.dp).fillMaxWidth()
                    .verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Surface(color = cs.surfaceContainerLow, shape = MaterialTheme.shapes.large) {
                    Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Surface(color = cs.primaryContainer, shape = MaterialTheme.shapes.medium) {
                                Icon(Icons.Outlined.PhoneAndroid, null, tint = cs.onPrimaryContainer, modifier = Modifier.padding(12.dp).size(24.dp))
                            }
                            Column(Modifier.weight(1f)) {
                                Text("On-device AI", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                                Text("SmolVLM · 520 MiB", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                            }
                        }
                        HorizontalDivider(color = cs.outlineVariant)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        ) {
                            if (state == ModelState.Ready) Icon(Icons.Outlined.CheckCircle, null, tint = cs.primary, modifier = Modifier.size(20.dp))
                            Text(statusTitle(state), style = MaterialTheme.typography.titleMedium)
                        }
                        when (val current = state) {
                            ModelState.Ready -> Text("Photos processed on this phone.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                            ModelState.Checking -> {
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                                TextButton(onClick = onCancel) { Text("Cancel check") }
                            }
                            is ModelState.Downloading -> {
                                val fraction = (current.downloadedBytes.toFloat() / current.totalBytes).coerceIn(0f, 1f)
                                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                                Text("${(fraction * 100).toInt()}% · ${current.downloadedBytes / MIB} / ${current.totalBytes / MIB} MiB", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                                TextButton(onClick = onCancel) { Text("Cancel download") }
                            }
                            ModelState.Cancelling -> LinearProgressIndicator(Modifier.fillMaxWidth())
                            is ModelState.Error -> {
                                Text(problemText(current.problem), color = cs.error, style = MaterialTheme.typography.bodyMedium)
                                BigButton("Retry setup", onDownload, Modifier.fillMaxWidth())
                            }
                            ModelState.Cancelled, is ModelState.Missing -> {
                                Text("One-time download. Wi-Fi recommended.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                                BigButton(
                                    if (current is ModelState.Missing && !current.interrupted) "Download · 520 MiB" else "Retry setup",
                                    onDownload, Modifier.fillMaxWidth(), icon = Icons.Outlined.Download,
                                )
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                    Icon(Icons.Outlined.Cloud, null, tint = cs.onSurfaceVariant, modifier = Modifier.padding(top = 2.dp).size(24.dp))
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Cloud fallback", style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
                        Text(
                            if (CloudConfig.enabled) "${CloudConfig.destination} · asks before use" else "Off · no provider configured",
                            style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant,
                        )
                    }
                }
                Column {
                    HorizontalDivider(color = cs.outlineVariant)
                    Surface(
                        onClick = { details = !details },
                        color = cs.surface,
                        modifier = Modifier.fillMaxWidth().semantics { stateDescription = if (details) "Expanded" else "Collapsed" },
                    ) {
                        Row(Modifier.heightIn(min = 56.dp).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Setup & privacy", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Icon(if (details) Icons.Outlined.KeyboardArrowUp else Icons.Outlined.KeyboardArrowDown, null)
                        }
                    }
                    if (details) {
                        Column(Modifier.padding(top = 4.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text("SmolVLM-500M Instruct · Q8. Downloaded from Hugging Face; files are verified before use.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                            Text("Allow 552 MiB of free storage. Keep the app open during setup; interrupted downloads can be retried.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                            Text("Speed and memory use vary by phone. Model files are excluded from backups.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                            Text("Local AI does not upload photos. Cloud fallback requires permission and is subject to your provider’s terms.", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

private const val MIB = 1024L * 1024

private fun statusTitle(state: ModelState): String = when (state) {
    ModelState.Checking -> "Checking model…"
    is ModelState.Downloading -> "Downloading…"
    ModelState.Cancelling -> "Stopping…"
    ModelState.Cancelled -> "Download cancelled"
    ModelState.Ready -> "Ready"
    is ModelState.Error -> "Setup needs attention"
    is ModelState.Missing -> if (state.interrupted) "Setup interrupted" else "Not downloaded"
}

private fun problemText(problem: ModelProblem): String = when (problem) {
    ModelProblem.NO_SPACE -> "Free up 552 MiB, then retry."
    ModelProblem.INTEGRITY -> "File verification failed. Retry the download."
    ModelProblem.NETWORK -> "Download interrupted. Check your connection and retry."
    ModelProblem.STORAGE -> "Couldn’t save the model. Check storage and retry."
    ModelProblem.BUSY -> "Another setup is running. Try again when it finishes."
}
