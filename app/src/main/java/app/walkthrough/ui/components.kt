@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)

package app.walkthrough.ui

import android.content.Context
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.RoundedPolygon
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

const val FILE_PROVIDER = "app.walkthrough.fileprovider"

/** Collection number: room . object, e.g. 2.07. */
fun objectNumber(roomIndex: Int, itemIndex: Int): String = "%d.%02d".format(roomIndex + 1, itemIndex + 1)

// ---------- chrome ----------

@Composable
fun BackButton(onBack: () -> Unit) {
    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back") }
}

@Composable
fun SimpleTopBar(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {},
) {
    TopAppBar(
        title = { Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1) },
        navigationIcon = { if (onBack != null) BackButton(onBack) },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
    )
}

// ---------- shapes ----------

/** An icon set inside a MaterialShapes polygon: the expressive badge used for rooms, purposes, states. */
@Composable
fun ShapeBadge(
    polygon: RoundedPolygon,
    container: Color,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    content: @Composable () -> Unit,
) {
    Box(
        modifier.size(size).clip(polygon.toShape()).background(container),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
fun ShapeIcon(polygon: RoundedPolygon, container: Color, tint: Color, icon: ImageVector, size: Dp = 48.dp, modifier: Modifier = Modifier) {
    ShapeBadge(polygon, container, modifier, size) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.46f))
    }
}

/** Corner shape for item [index] of [count] in a segmented M3 Expressive list. */
fun segmentShape(index: Int, count: Int, outer: Dp = 24.dp, inner: Dp = 6.dp): Shape {
    val top = if (index == 0) outer else inner
    val bottom = if (index == count - 1) outer else inner
    return RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
}

// ---------- labels & badges ----------

@Composable
fun NumberPill(number: String, modifier: Modifier = Modifier, container: Color = MaterialTheme.colorScheme.secondaryContainer, content: Color = MaterialTheme.colorScheme.onSecondaryContainer) {
    Text(
        number,
        style = MaterialTheme.typography.labelLarge.copy(fontFamily = Rounded),
        color = content,
        modifier = modifier.background(container, CircleShape).padding(horizontal = 10.dp, vertical = 3.dp),
    )
}

@Composable
private fun Badge(icon: ImageVector, label: String, container: Color, content: Color, modifier: Modifier = Modifier) {
    Row(
        modifier.background(container, CircleShape).padding(start = 8.dp, end = 10.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(14.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = content, modifier = Modifier.padding(start = 5.dp))
    }
}

@Composable
fun PathBadge(path: String?, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    when (path) {
        "ON_DEVICE" -> Badge(Icons.Outlined.PhoneAndroid, "On-device", cs.primaryContainer, cs.onPrimaryContainer, modifier)
        "IN_CLOUD" -> Badge(Icons.Outlined.Cloud, "Cloud", cs.primaryContainer, cs.onPrimaryContainer, modifier)
    }
}

@Composable
fun DraftBadge(modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Badge(Icons.Filled.AutoAwesome, "AI draft", cs.tertiaryContainer, cs.onTertiaryContainer, modifier)
}

@Composable
fun KeptBadge(modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Badge(Icons.Filled.Check, "Kept", cs.kept, cs.onKept, modifier)
}

// ---------- photos ----------

@Composable
fun PhotoTile(file: File, contentDescription: String, modifier: Modifier = Modifier, aspect: Float = 1f, shape: Shape = MaterialTheme.shapes.extraLarge) {
    AsyncImage(
        model = file,
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(aspect)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
    )
}

// ---------- buttons ----------

/** Primary action: expressive button whose corners morph on press. */
@Composable
fun BigButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    busy: Boolean = false,
    icon: ImageVector? = null,
    tonal: Boolean = false,
) {
    val inner: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {
        if (busy) {
            LoadingIndicator(Modifier.size(24.dp), color = if (tonal) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onPrimary)
            Spacer(Modifier.size(8.dp))
        } else if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.size(8.dp))
        }
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
    val m = modifier.heightIn(min = 56.dp)
    val pad = PaddingValues(horizontal = 24.dp, vertical = 12.dp)
    if (tonal) {
        FilledTonalButton(onClick, modifier = m, enabled = enabled && !busy, shapes = ButtonDefaults.shapes(), contentPadding = pad, content = inner)
    } else {
        Button(onClick, modifier = m, enabled = enabled && !busy, shapes = ButtonDefaults.shapes(), contentPadding = pad, content = inner)
    }
}

// ---------- fields ----------

@Composable
fun AppTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    minLines: Int = 1,
    placeholder: String? = null,
    drafted: Boolean = false,
    container: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    shape: Shape = MaterialTheme.shapes.large,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: androidx.compose.foundation.text.KeyboardOptions = androidx.compose.foundation.text.KeyboardOptions.Default,
    keyboardActions: androidx.compose.foundation.text.KeyboardActions = androidx.compose.foundation.text.KeyboardActions.Default,
    enabled: Boolean = true,
) {
    val cs = MaterialTheme.colorScheme
    TextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        singleLine = singleLine,
        minLines = minLines,
        visualTransformation = visualTransformation,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        textStyle = MaterialTheme.typography.bodyLarge.copy(color = if (drafted) cs.onSurfaceVariant else cs.onSurface),
        shape = shape,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = container, unfocusedContainerColor = container, disabledContainerColor = container,
            focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            disabledIndicatorColor = Color.Transparent,
        ),
        modifier = modifier.fillMaxWidth(),
    )
}

// ---------- states ----------

@Composable
fun LoadingState(label: String = "Opening") {
    Column(Modifier.fillMaxWidth().padding(56.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        LoadingIndicator(Modifier.size(56.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp))
    }
}

@Composable
fun EmptyState(
    title: String,
    body: String,
    polygon: RoundedPolygon,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    container: Color = MaterialTheme.colorScheme.primaryContainer,
    tint: Color = MaterialTheme.colorScheme.onPrimaryContainer,
) {
    Column(modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        ShapeIcon(polygon, container, tint, icon, size = 112.dp)
        Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 24.dp))
        Text(
            body,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
    }
}

/** Names the problem and the recovery. */
@Composable
fun ProblemCard(text: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    val cs = MaterialTheme.colorScheme
    Surface(color = cs.errorContainer, contentColor = cs.onErrorContainer, shape = MaterialTheme.shapes.large, modifier = modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Outlined.ErrorOutline, contentDescription = null, modifier = Modifier.size(22.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).padding(horizontal = 12.dp))
            action?.invoke()
        }
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, trailing: (@Composable () -> Unit)? = null) {
    Row(modifier.fillMaxWidth().padding(top = 28.dp, bottom = 10.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        trailing?.invoke()
    }
}

// ---------- photo import ----------

/** Copy a picked gallery image into app-private storage. Returns false if unreadable. */
suspend fun importPhoto(context: Context, uri: Uri, dest: File): Boolean = withContext(Dispatchers.IO) {
    try {
        context.contentResolver.openInputStream(uri)?.use { input ->
            dest.outputStream().use { input.copyTo(it) }
        } ?: return@withContext false
        dest.length() > 0
    } catch (e: Exception) {
        android.util.Log.w("Walkthrough/UI", "import failed: ${e.javaClass.simpleName}")
        dest.delete()
        false
    }
}
