package com.sillyandroid.tavern.ui.chat

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sillyandroid.tavern.Services
import com.sillyandroid.tavern.api.effectiveContextSize
import com.sillyandroid.tavern.api.formatContextTokens
import com.sillyandroid.tavern.data.AuthorNote
import com.sillyandroid.tavern.data.ChatSummary
import com.sillyandroid.tavern.data.Message
import com.sillyandroid.tavern.engine.BuiltPrompt
import com.sillyandroid.tavern.engine.Tokens
import com.sillyandroid.tavern.ui.components.ConfirmDialog
import com.sillyandroid.tavern.ui.components.ContextSizeControl
import com.sillyandroid.tavern.ui.components.LabeledField
import com.sillyandroid.tavern.ui.components.OptionalSliderRow
import com.sillyandroid.tavern.ui.components.ResponseTokensControl
import com.sillyandroid.tavern.ui.components.SectionHeader
import com.sillyandroid.tavern.ui.components.SettingsCard
import com.sillyandroid.tavern.ui.components.SliderRow
import com.sillyandroid.tavern.ui.components.SwitchRow
import com.sillyandroid.tavern.ui.components.TextInputDialog
import com.sillyandroid.tavern.ui.components.toast
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
private fun SheetRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = tint)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/* ==============================================================================================
 * Message Action Sheet
 * ============================================================================================ */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessageActionSheet(
    message: Message,
    isLast: Boolean,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onCopy: () -> Unit,
    onIllustrate: () -> Unit,
    onRemoveImage: (() -> Unit)? = null,
    onRegenerate: () -> Unit,
    onContinue: () -> Unit,
    onBranch: () -> Unit,
    onToggleHide: () -> Unit,
    onDeleteSwipe: () -> Unit,
    onDelete: () -> Unit,
    onDeleteFromHere: () -> Unit,
) {
    var confirmDeleteFromHere by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
            Text(
                "${message.name} • ~${Tokens.estimate(message.text)} tokens",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
            SheetRow(Icons.Default.Edit, "Edit message", onClick = onEdit)
            SheetRow(Icons.Default.ContentCopy, "Copy text", onClick = onCopy)
            SheetRow(
                Icons.Default.Image,
                if (message.imagePath.isNotBlank()) "Regenerate scene image" else "Illustrate this message",
                "Generate an on-device image for this scene",
                onClick = onIllustrate,
            )
            if (message.imagePath.isNotBlank() && onRemoveImage != null) {
                SheetRow(Icons.Default.Delete, "Remove generated image", destructive = true, onClick = onRemoveImage)
            }
            if (isLast && !message.isUser && !message.isNarrator) {
                SheetRow(Icons.Default.Refresh, "Regenerate", onClick = onRegenerate)
            }
            if (isLast) {
                SheetRow(Icons.Default.FastForward, "Continue message", onClick = onContinue)
            }
            SheetRow(Icons.AutoMirrored.Filled.CallSplit, "Branch chat from here", "Start a new chat keeping messages up to this one", onClick = onBranch)
            SheetRow(
                if (message.hidden) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                if (message.hidden) "Include in prompt" else "Hide from prompt",
                if (message.hidden) "Currently ignored by the AI" else "Keep in chat without sending to the AI",
                onClick = onToggleHide,
            )
            if (message.swipes.size > 1) {
                SheetRow(Icons.Default.Delete, "Delete current swipe (${message.swipeId + 1}/${message.swipes.size})", destructive = true, onClick = onDeleteSwipe)
            }
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            SheetRow(Icons.Default.Delete, "Delete message", destructive = true, onClick = onDelete)
            SheetRow(Icons.Default.DeleteSweep, "Delete from here onwards", destructive = true, onClick = { confirmDeleteFromHere = true })
        }
    }

    if (confirmDeleteFromHere) {
        ConfirmDialog(
            title = "Delete messages?",
            text = "This will remove this message and every message after it.",
            onDismiss = { confirmDeleteFromHere = false },
            onConfirm = onDeleteFromHere,
        )
    }
}

/* ==============================================================================================
 * Chat Tools Sheet
 * ============================================================================================ */

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChatToolsSheet(
    state: ChatUiState,
    onDismiss: () -> Unit,
    onSummary: () -> Unit,
    onImageGenSettings: () -> Unit,
    onAuthorNote: () -> Unit,
    onChatHistory: () -> Unit,
    onNewChat: () -> Unit,
    onInspectPrompt: () -> Unit,
    onLockPersona: (String?) -> Unit,
    onUpdateScenario: (String) -> Unit,
    onRenameChat: (String) -> Unit,
    onEditEntity: () -> Unit,
    onExportJsonl: () -> Unit,
    onImportJsonl: () -> Unit,
) {
    val personas by Services.repo.personas.collectAsState()
    val meta = state.meta ?: return
    var showRename by remember { mutableStateOf(false) }
    var showScenario by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 20.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(meta.title.ifBlank { "Chat Options" }, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${state.messages.size} messages", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { showRename = true }) { Icon(Icons.Default.Edit, "Rename chat") }
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))

            val settings by Services.repo.settings.collectAsState()
            val imgCfg = settings.imageGen
            SheetRow(
                Icons.Default.Psychology,
                "Story Memory (Summarize)",
                if (meta.summary.content.isNotBlank()) "Covers ${meta.summary.summarizedUpTo} msgs • ~${Tokens.estimate(meta.summary.content)} tokens"
                else "Auto-tracks plot, relationships & scene across long chats",
                onClick = onSummary,
            )
            SheetRow(
                Icons.Default.Image,
                "Local Image Generation",
                if (imgCfg.enabled) "${imgCfg.triggerMode.label} • ${imgCfg.width}×${imgCfg.height}" else "Off — download models & configure Vulkan GPU",
                onClick = onImageGenSettings,
            )
            SheetRow(
                Icons.Default.EditNote,
                "Author's Note",
                meta.authorNote.content.ifBlank { "Inject persistent direction at any chat depth" },
                onClick = onAuthorNote,
            )
            SheetRow(
                Icons.Default.Edit,
                "Chat Scenario Override",
                meta.scenarioOverride.ifBlank { "Uses character default scenario" },
                onClick = { showScenario = true },
            )
            SheetRow(Icons.Default.History, "Past Chats", "Switch between saved chats", onClick = onChatHistory)
            SheetRow(Icons.Default.Add, "Start New Chat", onClick = onNewChat)
            SheetRow(Icons.Default.Person, if (state.group != null) "Edit Group" else "Edit Character Card", onClick = onEditEntity)
            SheetRow(Icons.Default.BugReport, "Inspect Prompt", "See exact prompt, token count & triggered lore", onClick = onInspectPrompt)

            // Persona lock for this chat
            if (personas.size > 1) {
                SectionHeader("Persona for this chat")
                FlowRow(
                    Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = meta.personaId == null,
                        onClick = { onLockPersona(null) },
                        label = { Text("Default") },
                    )
                    personas.forEach { p ->
                        FilterChip(
                            selected = meta.personaId == p.id,
                            onClick = { onLockPersona(p.id) },
                            label = { Text(p.name) },
                        )
                    }
                }
            }

            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            SheetRow(Icons.Default.Upload, "Export Chat (.jsonl)", "SillyTavern compatible chat log", onClick = onExportJsonl)
            SheetRow(Icons.Default.Download, "Import Chat (.jsonl)", "Load a SillyTavern chat file", onClick = onImportJsonl)
        }
    }

    if (showRename) {
        TextInputDialog(
            title = "Rename chat",
            initial = meta.title,
            confirmLabel = "Save",
            onDismiss = { showRename = false },
            onConfirm = { onRenameChat(it); showRename = false },
        )
    }
    if (showScenario) {
        TextInputDialog(
            title = "Scenario override",
            initial = meta.scenarioOverride,
            label = "Leave blank to use character scenario",
            singleLine = false,
            confirmLabel = "Save",
            onDismiss = { showScenario = false },
            onConfirm = { onUpdateScenario(it); showScenario = false },
        )
    }
}

/* ==============================================================================================
 * Author's Note Sheet
 * ============================================================================================ */

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AuthorNoteSheet(
    note: AuthorNote,
    onDismiss: () -> Unit,
    onSave: (AuthorNote) -> Unit,
) {
    var content by remember { mutableStateOf(note.content) }
    var position by remember { mutableIntStateOf(note.position) }
    var depth by remember { mutableIntStateOf(note.depth) }
    var interval by remember { mutableIntStateOf(note.interval) }
    var role by remember { mutableStateOf(note.role) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 20.dp)) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Author's Note", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = { onSave(AuthorNote(content, position, depth, interval, role)) }) { Text("Save") }
            }

            LabeledField(
                label = "Note content",
                value = content,
                onChange = { content = it },
                placeholder = "[Tone: moody, slow-burn. Describe sensory details.]",
                minLines = 3,
                showTokens = true,
                help = "Supports {{char}}, {{user}} and other macros.",
            )

            SectionHeader("Position")
            FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1 to "In-chat @ depth", 0 to "After Main Prompt", 2 to "Before Main Prompt").forEach { (pos, label) ->
                    FilterChip(selected = position == pos, onClick = { position = pos }, label = { Text(label) })
                }
            }

            if (position == 1) {
                SliderRow(
                    title = "Depth (messages from bottom)",
                    value = depth.toFloat(),
                    range = 0f..16f,
                    steps = 15,
                    format = { it.toInt().toString() },
                    onChange = { depth = it.toInt() },
                )
                SectionHeader("Role")
                FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("system", "user", "assistant").forEach { r ->
                        FilterChip(selected = role == r, onClick = { role = r }, label = { Text(r.replaceFirstChar { it.uppercase() }) })
                    }
                }
            }

            SliderRow(
                title = "Insertion frequency",
                value = interval.toFloat(),
                range = 0f..10f,
                steps = 9,
                format = { if (it.toInt() == 0) "Off" else "Every ${it.toInt()} msg" },
                onChange = { interval = it.toInt() },
            )
        }
    }
}

/* ==============================================================================================
 * Chat History Sheet
 * ============================================================================================ */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatHistorySheet(
    currentChatId: String,
    characterId: String?,
    groupId: String?,
    onDismiss: () -> Unit,
    onSelectChat: (String) -> Unit,
    onNewChat: () -> Unit,
    onDeleteChat: (String) -> Unit,
) {
    val allChats by Services.repo.chats.collectAsState()
    val list = remember(allChats, characterId, groupId) {
        allChats.filter { (characterId != null && it.characterId == characterId) || (groupId != null && it.groupId == groupId) }
            .sortedByDescending { it.updatedAt }
    }
    var deleteId by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Saved Chats", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = onNewChat) {
                    Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("New Chat")
                }
            }
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                items(list, key = { it.id }) { chat ->
                    val current = chat.id == currentChatId
                    val date = remember(chat.updatedAt) { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(chat.updatedAt)) }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onSelectChat(chat.id) }
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    chat.title.ifBlank { "Chat" },
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (current) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (current) {
                                    Spacer(Modifier.width(6.dp))
                                    Icon(Icons.Default.Check, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                            Text(
                                "${chat.messageCount} msgs • $date" + if (chat.lastMessage.isNotBlank()) " • ${chat.lastMessage}" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { deleteId = chat.id }) {
                            Icon(Icons.Default.Delete, "Delete", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }

    deleteId?.let { id ->
        ConfirmDialog(
            title = "Delete chat?",
            text = "All messages in this chat will be permanently deleted.",
            onDismiss = { deleteId = null },
            onConfirm = { onDeleteChat(id) },
        )
    }
}

/* ==============================================================================================
 * Prompt Inspector Sheet
 * ============================================================================================ */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PromptInspectorSheet(prompt: BuiltPrompt, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
                Text("Prompt Inspector", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(4.dp))
                val ctxLabel = if (prompt.effectiveContextSize > 0) " / ${formatContextTokens(prompt.effectiveContextSize)}" else ""
                val compactLabel = if (prompt.compactedCount > 0) " • ${prompt.compactedCount} compacted" else ""
                Text(
                    "~${prompt.totalTokens}$ctxLabel tokens • ${prompt.historyIncluded}/${prompt.historyTotal} msgs raw$compactLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (prompt.activatedLore.isNotEmpty()) {
                    Text(
                        "Activated lore: ${prompt.activatedLore.joinToString(", ")}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            LazyColumn(
                Modifier.heightIn(max = 480.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            ) {
                items(prompt.parts) { part ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(part.label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                                Text("${part.role} • ~${part.tokens}t", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                part.content,
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 12,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

/* ==============================================================================================
 * Quick Samplers Sheet (right from Chat top bar!)
 * ============================================================================================ */

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun QuickSamplersSheet(
    onDismiss: () -> Unit,
    onOpenAllPresets: () -> Unit,
    onOpenConnections: () -> Unit,
) {
    val presets by Services.repo.presets.collectAsState()
    val connections by Services.repo.connections.collectAsState()
    val settings by Services.repo.settings.collectAsState()
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var refreshingModelLimit by remember { mutableStateOf(false) }

    val activePreset = presets.firstOrNull { it.id == settings.activePresetId } ?: presets.firstOrNull() ?: return
    val activeConn = connections.firstOrNull { it.id == settings.activeConnectionId }
    val gs = activePreset.settings

    fun updateSettings(transform: (com.sillyandroid.tavern.data.GenerationSettings) -> com.sillyandroid.tavern.data.GenerationSettings) {
        scope.launch { Services.repo.savePreset(activePreset.copy(settings = transform(gs))) }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 20.dp)) {
            Text("Quick Controls", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))

            if (connections.isNotEmpty()) {
                SectionHeader("Connection")
                FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    connections.forEach { c ->
                        FilterChip(
                            selected = c.id == settings.activeConnectionId,
                            onClick = { scope.launch { Services.repo.updateSettings { it.copy(activeConnectionId = c.id) } } },
                            label = { Text(c.name.ifBlank { c.provider.label }) },
                        )
                    }
                }
            }

            if (presets.size > 1) {
                SectionHeader("Preset")
                FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.forEach { p ->
                        FilterChip(
                            selected = p.id == activePreset.id,
                            onClick = { scope.launch { Services.repo.updateSettings { it.copy(activePresetId = p.id) } } },
                            label = { Text(p.name) },
                        )
                    }
                }
            }

            SectionHeader("Essentials")
            OptionalSliderRow(
                title = "Temperature",
                value = gs.temperature,
                overridden = gs.overrideTemperature,
                range = 0f..2f,
                format = { "%.2f".format(it) },
                onChange = { v, over -> updateSettings { it.copy(temperature = v, overrideTemperature = over) } },
            )
            ResponseTokensControl(
                tokens = gs.maxTokens,
                modelMaxOutput = activeConn?.modelMaxOutputTokens ?: 0,
                onChange = { v -> updateSettings { it.copy(maxTokens = v) } },
            )
            ContextSizeControl(
                autoContext = gs.autoContextSize,
                manualTokens = gs.contextSize,
                resolvedTokens = effectiveContextSize(gs, activeConn),
                modelLabel = activeConn?.model.orEmpty(),
                canRefresh = activeConn != null && activeConn.baseUrl.isNotBlank() && activeConn.model.isNotBlank(),
                refreshing = refreshingModelLimit,
                onSetAuto = { updateSettings { it.copy(autoContextSize = true) } },
                onSetManual = { tokens -> updateSettings { it.copy(autoContextSize = false, contextSize = tokens) } },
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
                            ctx.toast("Detected ${formatContextTokens(info.contextLength)} context")
                        } else {
                            ctx.toast("Could not detect context limit for ${conn.model}")
                        }
                    }
                },
            )

            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = onOpenConnections, modifier = Modifier.weight(1f)) { Text("API Setup") }
                Button(onClick = onOpenAllPresets, modifier = Modifier.weight(1f)) { Text("All Prompts & Samplers") }
            }
        }
    }
}

/* ==============================================================================================
 * Story Memory / Context Summary Sheet
 * ============================================================================================ */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SummarySheet(
    summary: ChatSummary,
    totalVisibleMessages: Int,
    isSummarizing: Boolean,
    onDismiss: () -> Unit,
    onSave: (ChatSummary) -> Unit,
    onSummarizeNow: (fullRebuild: Boolean) -> Unit,
) {
    var content by remember(summary.content) { mutableStateOf(summary.content) }
    var frozen by remember(summary.frozen) { mutableStateOf(summary.frozen) }
    val settings by Services.repo.settings.collectAsState()
    val sumCfg = settings.extensions.summary
    val scope = rememberCoroutineScope()

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(if (sumCfg.compactHistory) "Story Memory • Auto-Compact" else "Story Memory", style = MaterialTheme.typography.titleLarge)
                    Text(
                        when {
                            summary.content.isNotBlank() && sumCfg.compactHistory ->
                                "Compacted ${summary.summarizedUpTo}/$totalVisibleMessages msgs • ${(totalVisibleMessages - summary.summarizedUpTo).coerceAtLeast(0)} raw"
                            summary.content.isNotBlank() ->
                                "Summarized up to message ${summary.summarizedUpTo}/$totalVisibleMessages"
                            else ->
                                "No memory yet • $totalVisibleMessages messages in chat (keeps last ${sumCfg.keepRecentMessages} raw)"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = {
                    onSave(summary.copy(content = content.trim(), frozen = frozen))
                    onDismiss()
                }) { Text("Save") }
            }

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = { onSummarizeNow(false) },
                    enabled = !isSummarizing && totalVisibleMessages > 0,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    if (isSummarizing) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text(if (sumCfg.compactHistory) "Compacting..." else "Summarizing...")
                    } else {
                        Icon(Icons.Default.AutoAwesome, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            when {
                                sumCfg.compactHistory && summary.content.isBlank() -> "Compact Older"
                                sumCfg.compactHistory -> "Compact New Turns"
                                summary.content.isBlank() -> "Summarize Now"
                                else -> "Update Memory"
                            }
                        )
                    }
                }
                if (summary.content.isNotBlank()) {
                    OutlinedButton(
                        onClick = { onSummarizeNow(true) },
                        enabled = !isSummarizing && totalVisibleMessages > 0,
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Icon(Icons.Default.Refresh, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Rebuild")
                    }
                }
            }

            LabeledField(
                label = "Active Memory (injected into prompt)",
                value = content,
                onChange = { content = it },
                minLines = 6,
                maxLines = 16,
                showTokens = true,
                placeholder = "Story So Far, Relationships, Key Facts & Items, Current Scene...",
                help = "You can freely edit this memory anytime to correct details or steer continuity.",
            )

            Spacer(Modifier.height(6.dp))
            SettingsCard {
                SwitchRow(
                    title = "Compact older messages from prompt",
                    subtitle = "Drop compacted turns from prompts sent to the AI (keeps them visible in chat)",
                    checked = sumCfg.compactHistory,
                    onChange = { on ->
                        scope.launch {
                            Services.repo.updateSettings { st ->
                                st.copy(extensions = st.extensions.copy(summary = st.extensions.summary.copy(compactHistory = on)))
                            }
                        }
                    },
                )
                SwitchRow(
                    title = "Freeze memory for this chat",
                    subtitle = "Keep this exact summary without auto-updating",
                    checked = frozen,
                    onChange = {
                        frozen = it
                        onSave(summary.copy(content = content.trim(), frozen = it))
                    },
                )
            }

            if (content.isNotBlank()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = {
                        content = ""
                        onSave(ChatSummary(content = "", summarizedUpTo = 0, frozen = frozen))
                    }) {
                        Icon(Icons.Default.Delete, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.error)
                        Spacer(Modifier.width(4.dp))
                        Text("Clear Memory", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}
