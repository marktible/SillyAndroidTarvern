package com.sillyandroid.tavern.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sillyandroid.tavern.Services
import com.sillyandroid.tavern.api.effectiveContextSize
import com.sillyandroid.tavern.api.formatContextTokens
import com.sillyandroid.tavern.data.CardIO
import com.sillyandroid.tavern.data.GenerationPreset
import com.sillyandroid.tavern.data.GenerationSettings
import com.sillyandroid.tavern.data.PromptItem
import com.sillyandroid.tavern.data.defaultPromptOrder
import com.sillyandroid.tavern.data.newId
import com.sillyandroid.tavern.ui.components.ConfirmDialog
import com.sillyandroid.tavern.ui.components.ContextSizeControl
import com.sillyandroid.tavern.ui.components.LabeledField
import com.sillyandroid.tavern.ui.components.OptionalSliderRow
import com.sillyandroid.tavern.ui.components.ResponseTokensControl
import com.sillyandroid.tavern.ui.components.SectionHeader
import com.sillyandroid.tavern.ui.components.SettingsCard
import com.sillyandroid.tavern.ui.components.SimpleTopBar
import com.sillyandroid.tavern.ui.components.SliderRow
import com.sillyandroid.tavern.ui.components.SwitchRow
import com.sillyandroid.tavern.ui.components.TextInputDialog
import com.sillyandroid.tavern.ui.components.fileName
import com.sillyandroid.tavern.ui.components.readBytes
import com.sillyandroid.tavern.ui.components.safeFileName
import com.sillyandroid.tavern.ui.components.toast
import com.sillyandroid.tavern.ui.components.writeBytes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PresetsScreen(
    onBack: () -> Unit,
    onOpenOnlineImport: () -> Unit,
) {
    val presets by Services.repo.presets.collectAsState()
    val connections by Services.repo.connections.collectAsState()
    val settings by Services.repo.settings.collectAsState()
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current

    val active = presets.firstOrNull { it.id == settings.activePresetId } ?: presets.firstOrNull() ?: GenerationPreset()
    val activeConn = connections.firstOrNull { it.id == settings.activeConnectionId }
    val gs = active.settings

    var showMoreSamplers by remember { mutableStateOf(false) }
    var refreshingModelLimit by remember { mutableStateOf(false) }
    var showUtilityPrompts by remember { mutableStateOf(false) }
    var editingPrompt by remember { mutableStateOf<PromptItem?>(null) }
    var addingCustomPrompt by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }

    val importPresetLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    runCatching {
                        val bytes = ctx.readBytes(uri) ?: error("Cannot read file")
                        val p = CardIO.importPreset(String(bytes, Charsets.UTF_8), ctx.fileName(uri) ?: "Preset")
                        Services.repo.savePreset(p)
                        Services.repo.updateSettings { it.copy(activePresetId = p.id) }
                        p
                    }
                }
                res.onSuccess { ctx.toast("Imported preset \"${it.name}\"") }
                    .onFailure { ctx.toast("Import failed: ${it.message}") }
            }
        }
    }

    val exportPresetLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) { ctx.writeBytes(uri, CardIO.exportPreset(active).toByteArray()) }
                ctx.toast(if (ok) "Exported ${active.name}" else "Export failed")
            }
        }
    }

    fun updateGs(transform: (GenerationSettings) -> GenerationSettings) {
        scope.launch { Services.repo.savePreset(active.copy(settings = transform(gs))) }
    }

    Scaffold(
        topBar = {
            SimpleTopBar(
                title = "Generation & Prompts",
                onBack = onBack,
                actions = {
                    IconButton(onClick = { showMenu = true }) { Icon(Icons.Default.MoreVert, "Preset options") }
                    DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                        DropdownMenuItem(
                            text = { Text("Import Preset (.json)") },
                            leadingIcon = { Icon(Icons.Default.Download, null) },
                            onClick = { showMenu = false; importPresetLauncher.launch(arrayOf("application/json", "*/*")) },
                        )
                        DropdownMenuItem(
                            text = { Text("Import from URL") },
                            leadingIcon = { Icon(Icons.Default.Public, null) },
                            onClick = { showMenu = false; onOpenOnlineImport() },
                        )
                        DropdownMenuItem(
                            text = { Text("Export Preset (.json)") },
                            leadingIcon = { Icon(Icons.Default.Upload, null) },
                            onClick = { showMenu = false; exportPresetLauncher.launch("${safeFileName(active.name)}.json") },
                        )
                        DropdownMenuItem(
                            text = { Text("Duplicate Preset") },
                            leadingIcon = { Icon(Icons.Default.ContentCopy, null) },
                            onClick = {
                                showMenu = false
                                scope.launch {
                                    val copy = active.copy(id = newId(), name = "${active.name} (copy)")
                                    Services.repo.savePreset(copy)
                                    Services.repo.updateSettings { it.copy(activePresetId = copy.id) }
                                    ctx.toast("Duplicated preset")
                                }
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Rename Preset") },
                            leadingIcon = { Icon(Icons.Default.Edit, null) },
                            onClick = { showMenu = false; showRenameDialog = true },
                        )
                        if (presets.size > 1) {
                            DropdownMenuItem(
                                text = { Text("Delete Preset", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = { Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error) },
                                onClick = { showMenu = false; showDeleteConfirm = true },
                            )
                        }
                    }
                },
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 36.dp),
        ) {
            // Preset selector chips
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(presets, key = { it.id }) { p ->
                    FilterChip(
                        selected = p.id == active.id,
                        onClick = { scope.launch { Services.repo.updateSettings { it.copy(activePresetId = p.id) } } },
                        label = { Text(p.name) },
                    )
                }
                item {
                    FilterChip(
                        selected = false,
                        onClick = {
                            scope.launch {
                                val np = GenerationPreset(name = "Preset ${presets.size + 1}")
                                Services.repo.savePreset(np)
                                Services.repo.updateSettings { it.copy(activePresetId = np.id) }
                            }
                        },
                        label = { Text("+ New") },
                    )
                }
            }

            SectionHeader("Essentials")
            SettingsCard {
                OptionalSliderRow(
                    title = "Temperature",
                    value = gs.temperature,
                    overridden = gs.overrideTemperature,
                    range = 0f..2f,
                    format = { "%.2f".format(it) },
                    help = if (gs.overrideTemperature) "Higher = more creative & varied" else "Not sent — using model's default",
                    onChange = { v, over -> updateGs { it.copy(temperature = v, overrideTemperature = over) } },
                )
                ResponseTokensControl(
                    tokens = gs.maxTokens,
                    modelMaxOutput = activeConn?.modelMaxOutputTokens ?: 0,
                    onChange = { v -> updateGs { it.copy(maxTokens = v) } },
                )
                ContextSizeControl(
                    autoContext = gs.autoContextSize,
                    manualTokens = gs.contextSize,
                    resolvedTokens = effectiveContextSize(gs, activeConn),
                    modelLabel = activeConn?.model.orEmpty(),
                    canRefresh = activeConn != null && activeConn.baseUrl.isNotBlank() && activeConn.model.isNotBlank(),
                    refreshing = refreshingModelLimit,
                    onSetAuto = { updateGs { it.copy(autoContextSize = true) } },
                    onSetManual = { tokens -> updateGs { it.copy(autoContextSize = false, contextSize = tokens) } },
                    onRefreshModelLimit = {
                        val conn = activeConn ?: return@ContextSizeControl
                        refreshingModelLimit = true
                        scope.launch {
                            val info = Services.llm.fetchModelInfo(conn)
                            refreshingModelLimit = false
                            if (info?.contextLength != null) {
                                Services.repo.saveConnection(
                                    conn.copy(
                                        modelContextLength = info.contextLength,
                                        modelMaxOutputTokens = info.maxOutputTokens ?: conn.modelMaxOutputTokens,
                                        supportedParameters = info.supportedParameters.ifEmpty { conn.supportedParameters },
                                    )
                                )
                                ctx.toast("Detected ${formatContextTokens(info.contextLength)} context for ${conn.model}")
                            } else {
                                ctx.toast("Could not detect context limit for ${conn.model}")
                            }
                        }
                    },
                )
                SwitchRow("Stream responses", gs.stream, "Show tokens live as they are generated") { b -> updateGs { it.copy(stream = b) } }
            }

            // More samplers (progressive disclosure)
            Spacer(Modifier.height(12.dp))
            ExpandableSettingsCard(
                title = "More Samplers",
                subtitle = "Top-P, Top-K, Min-P, penalties (leave on Model default to avoid overriding)",
                expanded = showMoreSamplers,
                onToggle = { showMoreSamplers = !showMoreSamplers },
            ) {
                OptionalSliderRow(
                    title = "Top P",
                    value = gs.topP,
                    overridden = gs.overrideTopP,
                    range = 0f..1f,
                    format = { "%.2f".format(it) },
                    help = if (gs.overrideTopP) "Nucleus sampling cutoff" else "Not sent — model default",
                    onChange = { v, over -> updateGs { it.copy(topP = v, overrideTopP = over) } },
                )
                OptionalSliderRow(
                    title = "Top K",
                    value = gs.topK.toFloat(),
                    overridden = gs.overrideTopK,
                    range = 0f..200f,
                    format = { if (it.toInt() == 0) "Off" else it.toInt().toString() },
                    help = if (gs.overrideTopK) "Limits next token to top K candidates" else "Not sent — model default",
                    onChange = { v, over -> updateGs { it.copy(topK = v.toInt(), overrideTopK = over && v.toInt() > 0) } },
                )
                OptionalSliderRow(
                    title = "Min P",
                    value = gs.minP,
                    overridden = gs.overrideMinP,
                    range = 0f..1f,
                    format = { if (it < 0.005f) "Off" else "%.2f".format(it) },
                    help = if (gs.overrideMinP) "Filters low-probability tokens relative to top choice" else "Not sent — model default",
                    onChange = { v, over -> updateGs { it.copy(minP = v, overrideMinP = over && v >= 0.005f) } },
                )
                SliderRow("Frequency Penalty", gs.frequencyPenalty, -2f..2f, format = { if (it == 0f) "Default" else "%.2f".format(it) }, onChange = { v -> updateGs { it.copy(frequencyPenalty = v) } })
                SliderRow("Presence Penalty", gs.presencePenalty, -2f..2f, format = { if (it == 0f) "Default" else "%.2f".format(it) }, onChange = { v -> updateGs { it.copy(presencePenalty = v) } })
                SliderRow("Repetition Penalty", gs.repetitionPenalty, 1f..1.5f, format = { if (it <= 1.001f) "Default" else "%.2f".format(it) }, onChange = { v -> updateGs { it.copy(repetitionPenalty = v) } })
                LabeledField(
                    label = "Seed (-1 for random)",
                    value = gs.seed.toString(),
                    onChange = { s -> s.toIntOrNull()?.let { v -> updateGs { it.copy(seed = v) } } },
                    singleLine = true,
                )
                LabeledField(
                    label = "Stop Strings (one per line)",
                    value = gs.stopStrings.joinToString("\n"),
                    onChange = { txt -> updateGs { it.copy(stopStrings = txt.lines().filter { it.isNotEmpty() }) } },
                    minLines = 2,
                )
            }

            // Prompt Manager (SillyTavern style!)
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 20.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("PROMPT ORDER", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                TextButton(onClick = { updateGs { it.copy(prompts = defaultPromptOrder()) }; ctx.toast("Prompt order reset") }) {
                    Icon(Icons.Default.Restore, null, Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Reset")
                }
            }
            SettingsCard {
                gs.prompts.forEachIndexed { idx, item ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !item.marker) { editingPrompt = item }
                            .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                item.name,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (item.enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            val sub = when {
                                item.marker -> "Dynamic slot"
                                item.injectionPosition == 1 -> "In-chat @ depth ${item.injectionDepth} • ${item.role}"
                                item.content.isBlank() -> "Empty • tap to edit"
                                else -> "${item.role} • ${item.content.replace('\n', ' ')}"
                            }
                            Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        IconButton(
                            onClick = {
                                if (idx > 0) {
                                    val list = gs.prompts.toMutableList()
                                    val cur = list.removeAt(idx)
                                    list.add(idx - 1, cur)
                                    updateGs { it.copy(prompts = list) }
                                }
                            },
                            enabled = idx > 0,
                            modifier = Modifier.size(32.dp),
                        ) { Icon(Icons.Default.ArrowUpward, "Move up", Modifier.size(16.dp)) }
                        IconButton(
                            onClick = {
                                if (idx < gs.prompts.lastIndex) {
                                    val list = gs.prompts.toMutableList()
                                    val cur = list.removeAt(idx)
                                    list.add(idx + 1, cur)
                                    updateGs { it.copy(prompts = list) }
                                }
                            },
                            enabled = idx < gs.prompts.lastIndex,
                            modifier = Modifier.size(32.dp),
                        ) { Icon(Icons.Default.ArrowDownward, "Move down", Modifier.size(16.dp)) }
                        Switch(
                            checked = item.enabled,
                            onCheckedChange = { on ->
                                updateGs { s -> s.copy(prompts = s.prompts.map { if (it.identifier == item.identifier) it.copy(enabled = on) else it }) }
                            },
                        )
                    }
                    if (idx < gs.prompts.lastIndex) {
                        HorizontalDivider(Modifier.padding(horizontal = 14.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    }
                }
                OutlinedButton(
                    onClick = { addingCustomPrompt = true },
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                ) {
                    Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add Custom Prompt")
                }
            }

            // Utility prompts & behaviour
            Spacer(Modifier.height(12.dp))
            ExpandableSettingsCard(
                title = "Utility Prompts & Prefill",
                subtitle = "Card overrides, prefill, continue, impersonation & group nudges",
                expanded = showUtilityPrompts,
                onToggle = { showUtilityPrompts = !showUtilityPrompts },
            ) {
                SwitchRow("Prefer character system prompt", gs.preferCharacterPrompt, "Allow a card's system prompt to override Main Prompt") { b -> updateGs { it.copy(preferCharacterPrompt = b) } }
                SwitchRow("Prefer character post-history", gs.preferCharacterJailbreak) { b -> updateGs { it.copy(preferCharacterJailbreak = b) } }
                SwitchRow("Squash consecutive system messages", gs.squashSystemMessages, "Merge adjacent system prompts into one block") { b -> updateGs { it.copy(squashSystemMessages = b) } }
                SwitchRow("Pin example dialogues", gs.pinExamples, "Keep examples even when context fills up") { b -> updateGs { it.copy(pinExamples = b) } }
                SwitchRow("Continue prefill", gs.continuePrefill, "Prefill last assistant turn when continuing (Claude / local)") { b -> updateGs { it.copy(continuePrefill = b) } }
                LabeledField("Assistant Prefill", gs.assistantPrefill, { v -> updateGs { it.copy(assistantPrefill = v) } }, minLines = 2)
                LabeledField("New Chat Prompt", gs.newChatPrompt, { v -> updateGs { it.copy(newChatPrompt = v) } }, singleLine = true)
                LabeledField("New Group Chat Prompt", gs.newGroupChatPrompt, { v -> updateGs { it.copy(newGroupChatPrompt = v) } }, singleLine = true)
                LabeledField("Continue Nudge Prompt", gs.continueNudgePrompt, { v -> updateGs { it.copy(continueNudgePrompt = v) } }, minLines = 2)
                LabeledField("Impersonation Prompt", gs.impersonationPrompt, { v -> updateGs { it.copy(impersonationPrompt = v) } }, minLines = 2)
                LabeledField("Group Nudge Prompt", gs.groupNudgePrompt, { v -> updateGs { it.copy(groupNudgePrompt = v) } }, singleLine = true)
                LabeledField("Send If Empty", gs.sendIfEmpty, { v -> updateGs { it.copy(sendIfEmpty = v) } }, singleLine = true, help = "Optional user turn sent when tapping Send with an empty box.")
            }
        }
    }

    editingPrompt?.let { p ->
        PromptItemEditorSheet(
            item = p,
            onDismiss = { editingPrompt = null },
            onSave = { updated ->
                updateGs { s -> s.copy(prompts = s.prompts.map { if (it.identifier == updated.identifier) updated else it }) }
                editingPrompt = null
            },
            onDelete = if (p.custom) {
                {
                    updateGs { s -> s.copy(prompts = s.prompts.filterNot { it.identifier == p.identifier }) }
                    editingPrompt = null
                }
            } else null,
        )
    }

    if (addingCustomPrompt) {
        val fresh = remember { PromptItem(identifier = "custom_${newId()}", name = "Custom Prompt", custom = true) }
        PromptItemEditorSheet(
            item = fresh,
            onDismiss = { addingCustomPrompt = false },
            onSave = { created ->
                updateGs { s -> s.copy(prompts = s.prompts + created) }
                addingCustomPrompt = false
            },
            onDelete = null,
        )
    }

    if (showRenameDialog) {
        TextInputDialog(
            title = "Rename preset",
            initial = active.name,
            confirmLabel = "Save",
            onDismiss = { showRenameDialog = false },
            onConfirm = { name ->
                if (name.isNotBlank()) scope.launch { Services.repo.savePreset(active.copy(name = name.trim())) }
                showRenameDialog = false
            },
        )
    }

    if (showDeleteConfirm) {
        ConfirmDialog(
            title = "Delete preset?",
            text = "Delete \"${active.name}\"?",
            onDismiss = { showDeleteConfirm = false },
            onConfirm = { scope.launch { Services.repo.deletePreset(active.id) } },
        )
    }
}

@Composable
private fun ExpandableSettingsCard(
    title: String,
    subtitle: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable () -> Unit,
) {
    val rot by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "expand_chevron",
    )
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
    ) {
        Column {
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.Default.ExpandMore, null, modifier = Modifier.rotate(rot))
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut(),
            ) {
                Column(Modifier.padding(bottom = 12.dp)) { content() }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PromptItemEditorSheet(
    item: PromptItem,
    onDismiss: () -> Unit,
    onSave: (PromptItem) -> Unit,
    onDelete: (() -> Unit)?,
) {
    var name by remember { mutableStateOf(item.name) }
    var role by remember { mutableStateOf(item.role) }
    var content by remember { mutableStateOf(item.content) }
    var pos by remember { mutableIntStateOf(item.injectionPosition) }
    var depth by remember { mutableIntStateOf(item.injectionDepth) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (item.custom) "Custom Prompt" else item.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                if (onDelete != null) {
                    IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, "Delete", tint = MaterialTheme.colorScheme.error) }
                }
                TextButton(onClick = {
                    onSave(item.copy(name = name.trim().ifBlank { item.name }, role = role, content = content, injectionPosition = pos, injectionDepth = depth))
                }) {
                    Icon(Icons.Default.Check, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Save")
                }
            }

            if (item.custom) {
                LabeledField("Name", name, { name = it }, singleLine = true)
            }

            SectionHeader("Role")
            FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("system", "user", "assistant").forEach { r ->
                    FilterChip(selected = role == r, onClick = { role = r }, label = { Text(r.replaceFirstChar { it.uppercase() }) })
                }
            }

            SectionHeader("Position")
            FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = pos == 0, onClick = { pos = 0 }, label = { Text("Relative (in order)") })
                FilterChip(selected = pos == 1, onClick = { pos = 1 }, label = { Text("In-chat @ depth") })
            }

            if (pos == 1) {
                SliderRow("Depth", depth.toFloat(), 0f..16f, steps = 15, format = { it.toInt().toString() }, onChange = { depth = it.toInt() })
            }

            LabeledField(
                label = "Prompt Content",
                value = content,
                onChange = { content = it },
                minLines = 5,
                showTokens = true,
                help = "Supports {{char}}, {{user}}, {{persona}}, {{scenario}} and all macros.",
            )
        }
    }
}
