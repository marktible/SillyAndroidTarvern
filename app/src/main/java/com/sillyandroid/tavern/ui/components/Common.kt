package com.sillyandroid.tavern.ui.components

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TopAppBarScrollBehavior
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.sillyandroid.tavern.Services
import com.sillyandroid.tavern.api.formatContextTokens
import com.sillyandroid.tavern.engine.Tokens
import java.io.File

/* ------------------------------------------------------------------ avatars */

private fun nameColors(name: String): Pair<Color, Color> {
    val hue = ((name.hashCode() and 0x7fffffff) % 360).toFloat()
    return Color.hsv(hue, 0.45f, 0.62f) to Color.hsv((hue + 40) % 360, 0.6f, 0.32f)
}

@Composable
fun Avatar(
    file: File?,
    name: String,
    size: Dp,
    modifier: Modifier = Modifier,
    shape: Shape = CircleShape,
    version: Long = 0,
) {
    Box(modifier.size(size).clip(shape), contentAlignment = Alignment.Center) {
        if (file != null && file.exists()) {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current).data(file).memoryCacheKey("${file.path}:$version:${file.lastModified()}").crossfade(true).build(),
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            val (a, b) = nameColors(name)
            Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(a, b))), contentAlignment = Alignment.Center) {
                Text(
                    name.trim().take(1).uppercase().ifEmpty { "?" },
                    color = Color.White,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold,
                    fontSize = (size.value * 0.42f).sp,
                )
            }
        }
    }
}

@Composable
fun CharacterAvatar(characterId: String?, name: String, size: Dp, modifier: Modifier = Modifier, shape: Shape = CircleShape, version: Long = 0) {
    Avatar(characterId?.let { Services.repo.avatarFile(it) }, name, size, modifier, shape, version)
}

@Composable
fun PersonaAvatar(personaId: String?, name: String, size: Dp, modifier: Modifier = Modifier, version: Long = 0) {
    Avatar(personaId?.let { Services.repo.personaAvatarFile(it) }, name, size, modifier, CircleShape, version)
}

/** 2x2 collage of member avatars. */
@Composable
fun GroupAvatar(memberIds: List<String>, size: Dp, modifier: Modifier = Modifier, shape: Shape = CircleShape) {
    val repo = Services.repo
    val members = memberIds.take(4).mapNotNull { repo.character(it) }
    Box(modifier.size(size).clip(shape).background(MaterialTheme.colorScheme.surfaceVariant)) {
        when (members.size) {
            0 -> Avatar(null, "G", size)
            1 -> CharacterAvatar(members[0].id, members[0].name, size, shape = RoundedCornerShape(0.dp), version = members[0].avatarVersion)
            else -> Column {
                val half = size / 2
                members.chunked(2).forEach { row ->
                    Row {
                        row.forEach { m ->
                            CharacterAvatar(m.id, m.name, if (members.size == 2) size / 2 else half, shape = RoundedCornerShape(0.dp), version = m.avatarVersion,
                                modifier = if (members.size == 2) Modifier.size(half, size) else Modifier)
                        }
                    }
                }
            }
        }
    }
}

/* ------------------------------------------------------------------ app bar */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SimpleTopBar(
    title: String,
    onBack: (() -> Unit)?,
    actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {},
    scrollBehavior: TopAppBarScrollBehavior? = null,
) {
    TopAppBar(
        title = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        navigationIcon = {
            if (onBack != null) IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
        },
        actions = actions,
        scrollBehavior = scrollBehavior,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    )
}

/* ------------------------------------------------------------------ settings rows */

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        letterSpacing = 1.2.sp,
        modifier = modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 6.dp),
    )
}

@Composable
fun SettingsCard(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth().padding(horizontal = 12.dp),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) { Column { content() } }
}

@Composable
fun SettingsItem(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = if (onClick != null) ({ Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }) else null,
) {
    Row(
        Modifier.fillMaxWidth().let { if (onClick != null) it.clickable(onClick = onClick) else it }.padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Box(
                Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(21.dp)) }
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        trailing?.invoke()
    }
}

@Composable
fun SwitchRow(title: String, checked: Boolean, subtitle: String? = null, onChange: (Boolean) -> Unit) {
    SettingsItem(title = title, subtitle = subtitle, onClick = { onChange(!checked) }, trailing = {
        Switch(checked = checked, onCheckedChange = onChange)
    })
}

@Composable
fun SliderRow(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    steps: Int = 0,
    format: (Float) -> String = { "%.2f".format(it) },
    help: String? = null,
) {
    var editing by remember { mutableStateOf(false) }
    var local by remember(value) { mutableFloatStateOf(value) }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                if (help != null) Text(help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.clickable { editing = true },
            ) {
                Text(format(local), style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
            }
        }
        Slider(
            value = local.coerceIn(range),
            onValueChange = { local = it },
            onValueChangeFinished = { onChange(local) },
            valueRange = range,
            steps = steps,
        )
    }
    if (editing) {
        TextInputDialog(
            title = title,
            initial = format(local),
            keyboardType = KeyboardType.Decimal,
            onDismiss = { editing = false },
            onConfirm = { s -> s.replace(',', '.').toFloatOrNull()?.let { onChange(it); local = it }; editing = false },
        )
    }
}

/**
 * Slider for an optional API sampler (temperature, top_p, top_k, min_p).
 * When [overridden] is false, the parameter is omitted from API requests so the model's
 * own default is used; dragging the slider or typing a number automatically enables override.
 */
@Composable
fun OptionalSliderRow(
    title: String,
    value: Float,
    overridden: Boolean,
    range: ClosedFloatingPointRange<Float>,
    onChange: (value: Float, overridden: Boolean) -> Unit,
    steps: Int = 0,
    format: (Float) -> String = { "%.2f".format(it) },
    help: String? = null,
) {
    var editing by remember { mutableStateOf(false) }
    var local by remember(value) { mutableFloatStateOf(value) }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                if (help != null) Text(help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (overridden) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.clickable { onChange(local, false) },
                ) {
                    Text(
                        "Default",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (overridden) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.clickable { editing = true },
            ) {
                Text(
                    if (overridden) format(local) else "Model default",
                    style = MaterialTheme.typography.labelLarge,
                    color = if (overridden) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
        Slider(
            value = local.coerceIn(range),
            onValueChange = { local = it },
            onValueChangeFinished = { onChange(local, true) },
            valueRange = range,
            steps = steps,
        )
    }
    if (editing) {
        TextInputDialog(
            title = title,
            initial = format(local),
            keyboardType = KeyboardType.Decimal,
            onDismiss = { editing = false },
            onConfirm = { s ->
                s.replace(',', '.').toFloatOrNull()?.let { v ->
                    val clamped = v.coerceIn(range)
                    local = clamped
                    onChange(clamped, true)
                }
                editing = false
            },
        )
    }
}

private val ContextSizePresets = listOf(
    8_192 to "8K",
    16_384 to "16K",
    32_768 to "32K",
    65_536 to "64K",
    131_072 to "128K",
    200_000 to "200K",
    524_288 to "512K",
    1_048_576 to "1M",
    2_097_152 to "2M",
)

/** Clean context-length picker supporting Auto (fetched from model) and manual sizes up to 2M tokens. */
@Composable
fun ContextSizeControl(
    autoContext: Boolean,
    manualTokens: Int,
    resolvedTokens: Int,
    modelLabel: String,
    canRefresh: Boolean = false,
    refreshing: Boolean = false,
    onSetAuto: () -> Unit,
    onSetManual: (Int) -> Unit,
    onRefreshModelLimit: (() -> Unit)? = null,
) {
    var editing by remember { mutableStateOf(false) }
    Column(Modifier.padding(vertical = 8.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text("Context Size", style = MaterialTheme.typography.bodyLarge)
                Text(
                    if (autoContext) {
                        val who = modelLabel.ifBlank { "active model" }
                        "Auto from $who • ${"%,d".format(resolvedTokens)} tokens"
                    } else {
                        "Manual limit (2K – 2M tokens)"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (autoContext && canRefresh && onRefreshModelLimit != null) {
                IconButton(onClick = onRefreshModelLimit, enabled = !refreshing, modifier = Modifier.size(32.dp)) {
                    if (refreshing) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    else Icon(Icons.Default.Refresh, "Fetch model context limit", Modifier.size(18.dp))
                }
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = if (autoContext) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.clickable { editing = true },
            ) {
                Text(
                    if (autoContext) "Auto • ${formatContextTokens(resolvedTokens)}" else formatContextTokens(manualTokens),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (autoContext) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item {
                FilterChip(
                    selected = autoContext,
                    onClick = onSetAuto,
                    label = { Text("Auto") },
                )
            }
            items(ContextSizePresets) { (tokens, label) ->
                FilterChip(
                    selected = !autoContext && manualTokens == tokens,
                    onClick = { onSetManual(tokens) },
                    label = { Text(label) },
                )
            }
        }
    }
    if (editing) {
        TextInputDialog(
            title = "Custom Context Size (tokens)",
            initial = (if (autoContext) resolvedTokens else manualTokens).toString(),
            keyboardType = KeyboardType.Number,
            onDismiss = { editing = false },
            onConfirm = { txt ->
                txt.replace(",", "").trim().toIntOrNull()?.let { v ->
                    onSetManual(v.coerceIn(2048, 2_097_152))
                }
                editing = false
            },
        )
    }
}

private val ResponseTokenPresets = listOf(
    400 to "400",
    1_024 to "1K",
    2_048 to "2K",
    4_096 to "4K",
    8_192 to "8K",
    16_384 to "16K",
    32_768 to "32K",
    65_536 to "64K",
    131_072 to "128K",
)

/** Clean max response length picker supporting presets up to 128K tokens + exact numeric input. */
@Composable
fun ResponseTokensControl(
    tokens: Int,
    modelMaxOutput: Int = 0,
    onChange: (Int) -> Unit,
) {
    var editing by remember { mutableStateOf(false) }
    Column(Modifier.padding(vertical = 8.dp)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text("Max Response Tokens", style = MaterialTheme.typography.bodyLarge)
                Text(
                    if (modelMaxOutput > 0) "Up to 128K • Model max: ${"%,d".format(modelMaxOutput)}"
                    else "Up to 128K tokens (tap badge for exact value)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.clickable { editing = true },
            ) {
                Text(
                    if (tokens >= 1000) formatContextTokens(tokens) else tokens.toString(),
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(ResponseTokenPresets) { (value, label) ->
                FilterChip(
                    selected = tokens == value,
                    onClick = { onChange(value) },
                    label = { Text(label) },
                )
            }
        }
    }
    if (editing) {
        TextInputDialog(
            title = "Max Response Tokens (64 – 131,072)",
            initial = tokens.toString(),
            keyboardType = KeyboardType.Number,
            onDismiss = { editing = false },
            onConfirm = { txt ->
                txt.replace(",", "").trim().toIntOrNull()?.let { v ->
                    onChange(v.coerceIn(64, 131_072))
                }
                editing = false
            },
        )
    }
}

/** Multi-line text field with an optional token counter (like SillyTavern's editor). */
@Composable
fun LabeledField(
    label: String,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String? = null,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 12,
    showTokens: Boolean = false,
    help: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        OutlinedTextField(
            value = value,
            onValueChange = onChange,
            label = { Text(label) },
            placeholder = placeholder?.let { { Text(it, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)) } },
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
            shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
            modifier = Modifier.fillMaxWidth(),
        )
        if (help != null || (showTokens && value.isNotEmpty())) {
            Row(Modifier.fillMaxWidth().padding(top = 2.dp, start = 4.dp, end = 4.dp)) {
                Text(help ?: "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                if (showTokens && value.isNotEmpty()) Text("~${Tokens.estimate(value)} tokens", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/* ------------------------------------------------------------------ dialogs */

@Composable
fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String = "Delete",
    destructive: Boolean = true,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(onClick = { onConfirm(); onDismiss() }) {
                Text(confirmLabel, color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun TextInputDialog(
    title: String,
    initial: String = "",
    label: String? = null,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    confirmLabel: String = "OK",
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    var text by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = text, onValueChange = { text = it },
                label = label?.let { { Text(it) } },
                singleLine = singleLine, maxLines = if (singleLine) 1 else 10,
                keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(text) }) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun EmptyState(icon: ImageVector, title: String, text: String, modifier: Modifier = Modifier, action: @Composable (() -> Unit)? = null) {
    Column(
        modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(84.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center,
        ) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(40.dp)) }
        Spacer(Modifier.height(18.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(6.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (action != null) { Spacer(Modifier.height(18.dp)); action() }
    }
}

val ScreenPadding = PaddingValues(bottom = 32.dp)

/* ------------------------------------------------------------------ misc helpers */

fun Context.toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()

fun Context.readBytes(uri: Uri): ByteArray? = runCatching { contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()

fun Context.fileName(uri: Uri): String? = runCatching {
    contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
    }
}.getOrNull() ?: uri.lastPathSegment

fun Context.writeBytes(uri: Uri, bytes: ByteArray): Boolean = runCatching {
    contentResolver.openOutputStream(uri, "wt")?.use { it.write(bytes) } != null
}.getOrDefault(false)

fun safeFileName(name: String) = name.replace(Regex("[\\\\/:*?\"<>|]"), "_").trim().ifEmpty { "untitled" }
