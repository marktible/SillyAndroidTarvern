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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Psychology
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sillyandroid.tavern.Services
import com.sillyandroid.tavern.api.effectiveContextSize
import com.sillyandroid.tavern.api.formatContextTokens
import com.sillyandroid.tavern.data.AppJson
import com.sillyandroid.tavern.data.ExtensionSettings
import com.sillyandroid.tavern.data.PromptExtension
import com.sillyandroid.tavern.data.QuickReply
import com.sillyandroid.tavern.data.RegexScript
import com.sillyandroid.tavern.data.SummarySettings
import com.sillyandroid.tavern.data.SummaryStyle
import com.sillyandroid.tavern.data.newId
import com.sillyandroid.tavern.engine.ContextSummarizer
import com.sillyandroid.tavern.ui.components.LabeledField
import com.sillyandroid.tavern.ui.components.SectionHeader
import com.sillyandroid.tavern.ui.components.SimpleTopBar
import com.sillyandroid.tavern.ui.components.SliderRow
import com.sillyandroid.tavern.ui.components.SwitchRow
import com.sillyandroid.tavern.ui.components.TextInputDialog
import com.sillyandroid.tavern.ui.components.readBytes
import com.sillyandroid.tavern.ui.components.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExtensionsScreen(onBack: () -> Unit) {
    val settings by Services.repo.settings.collectAsState()
    val connections by Services.repo.connections.collectAsState()
    val presets by Services.repo.presets.collectAsState()
    val ext = settings.extensions
    val sum = ext.summary
    val activeConn = connections.firstOrNull { it.id == settings.activeConnectionId }
    val activePreset = presets.firstOrNull { it.id == settings.activePresetId } ?: presets.firstOrNull()
    val resolvedCtx = activePreset?.let { effectiveContextSize(it.settings, activeConn) } ?: 16384
    val resolvedTrigger = ContextSummarizer.effectiveCompactThreshold(sum, resolvedCtx)
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current

    var expandSummary by remember { mutableStateOf(true) }
    var expandQuickReplies by remember { mutableStateOf(false) }
    var expandRegex by remember { mutableStateOf(false) }
    var expandPromptExts by remember { mutableStateOf(false) }

    var editingQr by remember { mutableStateOf<QuickReply?>(null) }
    var isNewQr by remember { mutableStateOf(false) }
    var editingRegex by remember { mutableStateOf<RegexScript?>(null) }
    var isNewRegex by remember { mutableStateOf(false) }
    var editingPromptExt by remember { mutableStateOf<PromptExtension?>(null) }
    var isNewPromptExt by remember { mutableStateOf(false) }
    var editingCompactCap by remember { mutableStateOf(false) }
    var editingMemoryLength by remember { mutableStateOf(false) }

    fun updateExt(transform: (ExtensionSettings) -> ExtensionSettings) {
        scope.launch { Services.repo.updateSettings { it.copy(extensions = transform(it.extensions)) } }
    }

    fun updateSummary(transform: (SummarySettings) -> SummarySettings) {
        updateExt { it.copy(summary = transform(it.summary)) }
    }

    val importExtLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    runCatching {
                        val bytes = ctx.readBytes(uri) ?: error("Cannot read file")
                        AppJson.decodeFromString(PromptExtension.serializer(), String(bytes, Charsets.UTF_8))
                            .copy(id = newId(), builtin = false)
                    }
                }
                res.onSuccess { imported ->
                    updateExt { it.copy(promptExtensions = it.promptExtensions + imported) }
                    ctx.toast("Imported extension \"${imported.name}\"")
                }.onFailure { ctx.toast("Invalid extension JSON: ${it.message}") }
            }
        }
    }

    Scaffold(
        topBar = {
            SimpleTopBar(
                title = "Extensions",
                onBack = onBack,
                actions = {
                    IconButton(onClick = { importExtLauncher.launch(arrayOf("application/json", "*/*")) }) {
                        Icon(Icons.Default.Download, "Import extension JSON")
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
                .padding(horizontal = 12.dp)
                .padding(top = 6.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            /* ---------------------------------------------------------- 1. Smart Context Summarization & Auto-Compact */
            val summarySubtitle = when {
                !sum.enabled -> "Disabled"
                sum.compactHistory && sum.autoSummarize -> {
                    val trig = if (resolvedTrigger < Int.MAX_VALUE) "@ ${formatContextTokens(resolvedTrigger)}" else "manual"
                    "Auto-Compact $trig • Keep last ${sum.keepRecentMessages} raw"
                }
                sum.autoSummarize -> "${sum.style.label} • Overlay summary"
                else -> "${sum.style.label} • Manual only"
            }
            ExtensionModuleCard(
                icon = Icons.Default.Psychology,
                title = "Auto-Compact & Story Memory",
                subtitle = summarySubtitle,
                checked = sum.enabled,
                expanded = expandSummary,
                onCheckedChange = { on -> updateSummary { it.copy(enabled = on) } },
                onToggleExpand = { expandSummary = !expandSummary },
            ) {
                SwitchRow(
                    title = "Auto-Compact older messages",
                    subtitle = "Replace compacted turns with Story Memory in prompts (messages stay visible in chat)",
                    checked = sum.compactHistory,
                    onChange = { on -> updateSummary { it.copy(compactHistory = on) } },
                )

                SectionHeader("Memory Style")
                FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SummaryStyle.entries.forEach { st ->
                        FilterChip(
                            selected = sum.style == st,
                            onClick = { updateSummary { it.copy(style = st) } },
                            label = { Text(st.label) },
                        )
                    }
                }
                Text(
                    sum.style.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )

                SwitchRow(
                    title = "Auto-run in background",
                    subtitle = "Compacts older turns automatically once context reaches your threshold",
                    checked = sum.autoSummarize,
                    onChange = { on -> updateSummary { it.copy(autoSummarize = on) } },
                )

                SliderRow(
                    title = "Keep recent messages raw",
                    value = sum.keepRecentMessages.toFloat(),
                    range = 0f..24f,
                    steps = 23,
                    format = { "${it.toInt()} msgs" },
                    help = "Preserves the active scene untouched while compacting older messages into memory",
                    onChange = { v -> updateSummary { it.copy(keepRecentMessages = v.toInt()) } },
                )

                if (sum.autoSummarize) {
                    SliderRow(
                        title = "Compact at context usage",
                        value = sum.contextThresholdPercent.toFloat(),
                        range = 40f..95f,
                        format = { "${it.toInt()}%" },
                        help = if (resolvedTrigger < Int.MAX_VALUE) {
                            "With ${formatContextTokens(resolvedCtx)} context, compacts at ~${"%,d".format(resolvedTrigger)} tokens"
                        } else "Percentage of your active model's context limit",
                        onChange = { v -> updateSummary { it.copy(contextThresholdPercent = v.toInt()) } },
                    )

                    Row(
                        Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "OPTIONAL TOKEN CAP",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.clickable { editingCompactCap = true },
                        ) {
                            Text(
                                if (sum.maxContextTokensBeforeCompact <= 0) "No cap" else formatContextTokens(sum.maxContextTokensBeforeCompact),
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                    FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            0 to "No cap (% only)",
                            16_000 to "16K",
                            32_000 to "32K",
                            64_000 to "64K",
                            128_000 to "128K",
                            256_000 to "256K",
                            512_000 to "512K",
                            1_048_576 to "1M",
                        ).forEach { (cap, label) ->
                            FilterChip(
                                selected = sum.maxContextTokensBeforeCompact == cap,
                                onClick = { updateSummary { it.copy(maxContextTokensBeforeCompact = cap) } },
                                label = { Text(label) },
                            )
                        }
                    }
                    Text(
                        "Default is No cap (follows % of your model's full context). Pick a cap or tap the badge to enter a custom limit.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                    )

                    SliderRow(
                        title = "Or also every N messages",
                        value = sum.everyNMessages.toFloat(),
                        range = 0f..40f,
                        format = { if (it.toInt() == 0) "Off" else "${it.toInt()} msgs" },
                        help = "Leave Off to compact purely by context length (best for prompt caching)",
                        onChange = { v -> updateSummary { it.copy(everyNMessages = v.toInt()) } },
                    )
                }

                Row(
                    Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "TARGET MEMORY LENGTH",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (sum.maxWords <= 0) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.clickable { editingMemoryLength = true },
                    ) {
                        Text(
                            if (sum.maxWords <= 0) "Auto" else "~${sum.maxWords}w (~${(sum.maxWords * 1.35f).toInt()}t)",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (sum.maxWords <= 0) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
                FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        0 to "Auto",
                        200 to "200w",
                        400 to "400w",
                        800 to "800w",
                        1500 to "1500w",
                        3000 to "3000w",
                    ).forEach { (words, label) ->
                        FilterChip(
                            selected = sum.maxWords == words,
                            onClick = { updateSummary { it.copy(maxWords = words) } },
                            label = { Text(label) },
                        )
                    }
                }
                Text(
                    if (sum.maxWords <= 0) {
                        val maxAuto = ContextSummarizer.resolvedTargetWords(sum, compactedMessageCount = 300, contextSize = resolvedCtx)
                        "Scales automatically with story length (~200w for short chats up to ~${maxAuto}w for long campaigns)."
                    } else {
                        "Target ~${sum.maxWords} words (~${(sum.maxWords * 1.35f).toInt()} tokens) • Tap badge for custom length (80–4,000w)."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )

                if (connections.size > 1) {
                    SectionHeader("Summarizer API Connection")
                    FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = sum.connectionId == null,
                            onClick = { updateSummary { it.copy(connectionId = null) } },
                            label = { Text("Same as chat") },
                        )
                        connections.forEach { c ->
                            FilterChip(
                                selected = sum.connectionId == c.id,
                                onClick = { updateSummary { it.copy(connectionId = c.id) } },
                                label = { Text(c.name.ifBlank { c.provider.label }) },
                            )
                        }
                    }
                }

                SectionHeader("Injection Position")
                FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "After Main Prompt", 1 to "In-chat @ depth", 2 to "Before Main Prompt").forEach { (pos, label) ->
                        FilterChip(selected = sum.position == pos, onClick = { updateSummary { it.copy(position = pos) } }, label = { Text(label) })
                    }
                }
                if (sum.position == 1) {
                    SliderRow("Injection Depth", sum.depth.toFloat(), 0f..16f, steps = 15, format = { it.toInt().toString() }, onChange = { v -> updateSummary { it.copy(depth = v.toInt()) } })
                }

                SwitchRow(
                    title = "Scan memory for Lorebook keywords",
                    subtitle = "Let World Info entries trigger from keywords in Story Memory",
                    checked = sum.scanForWorldInfo,
                    onChange = { on -> updateSummary { it.copy(scanForWorldInfo = on) } },
                )

                LabeledField(
                    label = "Custom Summarization Prompt (optional)",
                    value = sum.customPrompt,
                    onChange = { v -> updateSummary { it.copy(customPrompt = v) } },
                    minLines = 2,
                    placeholder = "Leave blank to use built-in ${sum.style.label} prompt",
                )
            }

            /* ---------------------------------------------------------- 2. Quick Replies */
            ExtensionModuleCard(
                icon = Icons.Default.Bolt,
                title = "Quick Replies",
                subtitle = if (ext.quickRepliesEnabled) "${ext.quickReplies.count { it.enabled }} active bar buttons" else "1-tap prompts & OOC nudges above chat composer",
                checked = ext.quickRepliesEnabled,
                expanded = expandQuickReplies,
                onCheckedChange = { on -> updateExt { it.copy(quickRepliesEnabled = on) } },
                onToggleExpand = { expandQuickReplies = !expandQuickReplies },
            ) {
                ext.quickReplies.forEach { qr ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { isNewQr = false; editingQr = qr }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(qr.label.ifBlank { "Untitled" }, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                (if (qr.autoSend) "Auto-send • " else "Insert • ") + qr.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Switch(
                            checked = qr.enabled,
                            onCheckedChange = { on ->
                                updateExt { s -> s.copy(quickReplies = s.quickReplies.map { if (it.id == qr.id) it.copy(enabled = on) else it }) }
                            },
                        )
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                }
                OutlinedButton(
                    onClick = { isNewQr = true; editingQr = QuickReply() },
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                ) {
                    Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add Quick Reply")
                }
            }

            /* ---------------------------------------------------------- 3. Regex Scripts */
            ExtensionModuleCard(
                icon = Icons.Default.Code,
                title = "Regex Scripts",
                subtitle = if (ext.regexEnabled) "${ext.regexScripts.count { it.enabled }} active find/replace rules" else "Auto-clean or transform AI replies & user messages",
                checked = ext.regexEnabled,
                expanded = expandRegex,
                onCheckedChange = { on -> updateExt { it.copy(regexEnabled = on) } },
                onToggleExpand = { expandRegex = !expandRegex },
            ) {
                if (ext.regexScripts.isEmpty()) {
                    Text(
                        "No regex rules yet. Use regex scripts to strip unwanted phrases, fix formatting, or replace words automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                } else {
                    ext.regexScripts.forEach { rx ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable { isNewRegex = false; editingRegex = rx }
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(rx.name.ifBlank { rx.pattern }, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "/${rx.pattern}/ -> \"${rx.replacement}\"",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Switch(
                                checked = rx.enabled,
                                onCheckedChange = { on ->
                                    updateExt { s -> s.copy(regexScripts = s.regexScripts.map { if (it.id == rx.id) it.copy(enabled = on) else it }) }
                                },
                            )
                        }
                        HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    }
                }
                OutlinedButton(
                    onClick = { isNewRegex = true; editingRegex = RegexScript() },
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                ) {
                    Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add Regex Rule")
                }
            }

            /* ---------------------------------------------------------- 4. Roleplay Prompt Modules */
            val activeModules = ext.promptExtensions.count { it.enabled }
            ExtensionModuleCard(
                icon = Icons.Default.Extension,
                title = "Roleplay Modules",
                subtitle = if (activeModules > 0) "$activeModules module(s) active" else "Immersion guard, scene tracker & custom extensions",
                checked = activeModules > 0,
                showSwitch = false,
                expanded = expandPromptExts,
                onCheckedChange = {},
                onToggleExpand = { expandPromptExts = !expandPromptExts },
            ) {
                ext.promptExtensions.forEach { mod ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { isNewPromptExt = false; editingPromptExt = mod }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(mod.name.ifBlank { "Custom Module" }, style = MaterialTheme.typography.bodyMedium)
                            if (mod.description.isNotBlank()) {
                                Text(mod.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            checked = mod.enabled,
                            onCheckedChange = { on ->
                                updateExt { s -> s.copy(promptExtensions = s.promptExtensions.map { if (it.id == mod.id) it.copy(enabled = on) else it }) }
                            },
                        )
                    }
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                }
                OutlinedButton(
                    onClick = { isNewPromptExt = true; editingPromptExt = PromptExtension(enabled = true) },
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                ) {
                    Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Create Custom Module")
                }
            }
        }
    }

    /* ---------------------------------------------------------- Editor Sheets */

    if (editingCompactCap) {
        TextInputDialog(
            title = "Max Tokens Before Compact (0 = No cap)",
            initial = sum.maxContextTokensBeforeCompact.toString(),
            keyboardType = KeyboardType.Number,
            onDismiss = { editingCompactCap = false },
            onConfirm = { txt ->
                val v = txt.replace(",", "").trim().toIntOrNull()
                if (v != null) {
                    updateSummary { it.copy(maxContextTokensBeforeCompact = if (v <= 0) 0 else v.coerceIn(2_048, 2_097_152)) }
                }
                editingCompactCap = false
            },
        )
    }

    if (editingMemoryLength) {
        TextInputDialog(
            title = "Target Memory Length in words (0 = Auto)",
            initial = sum.maxWords.toString(),
            keyboardType = KeyboardType.Number,
            onDismiss = { editingMemoryLength = false },
            onConfirm = { txt ->
                val v = txt.replace(",", "").trim().toIntOrNull()
                if (v != null) {
                    updateSummary { it.copy(maxWords = if (v <= 0) 0 else v.coerceIn(80, 4000)) }
                }
                editingMemoryLength = false
            },
        )
    }

    editingQr?.let { initial ->
        var label by remember(initial) { mutableStateOf(initial.label) }
        var msg by remember(initial) { mutableStateOf(initial.message) }
        var autoSend by remember(initial) { mutableStateOf(initial.autoSend) }
        ModalBottomSheet(onDismissRequest = { editingQr = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (isNewQr) "New Quick Reply" else "Edit Quick Reply", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    if (!isNewQr) {
                        IconButton(onClick = {
                            updateExt { s -> s.copy(quickReplies = s.quickReplies.filterNot { it.id == initial.id }) }
                            editingQr = null
                        }) { Icon(Icons.Default.Delete, "Delete", tint = MaterialTheme.colorScheme.error) }
                    }
                    TextButton(onClick = {
                        val updated = initial.copy(label = label.trim().ifBlank { "Quick" }, message = msg, autoSend = autoSend)
                        updateExt { s -> s.copy(quickReplies = if (isNewQr) s.quickReplies + updated else s.quickReplies.map { if (it.id == updated.id) updated else it }) }
                        editingQr = null
                    }) { Icon(Icons.Default.Check, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Save") }
                }
                LabeledField("Button Label", label, { label = it }, singleLine = true, placeholder = "e.g., Plot Twist")
                LabeledField("Message / Prompt", msg, { msg = it }, minLines = 3, placeholder = "[OOC: ...]")
                SwitchRow("Send immediately on tap", autoSend, "Off = inserts text into the chat box so you can edit first") { autoSend = it }
            }
        }
    }

    editingRegex?.let { initial ->
        var name by remember(initial) { mutableStateOf(initial.name) }
        var pattern by remember(initial) { mutableStateOf(initial.pattern) }
        var replacement by remember(initial) { mutableStateOf(initial.replacement) }
        var ignoreCase by remember(initial) { mutableStateOf(initial.ignoreCase) }
        var applyAi by remember(initial) { mutableStateOf(initial.applyToAi) }
        var applyUser by remember(initial) { mutableStateOf(initial.applyToUser) }
        ModalBottomSheet(onDismissRequest = { editingRegex = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (isNewRegex) "New Regex Rule" else "Edit Regex Rule", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    if (!isNewRegex) {
                        IconButton(onClick = {
                            updateExt { s -> s.copy(regexScripts = s.regexScripts.filterNot { it.id == initial.id }) }
                            editingRegex = null
                        }) { Icon(Icons.Default.Delete, "Delete", tint = MaterialTheme.colorScheme.error) }
                    }
                    TextButton(onClick = {
                        val updated = initial.copy(
                            name = name.trim().ifBlank { pattern.take(24) },
                            pattern = pattern,
                            replacement = replacement,
                            ignoreCase = ignoreCase,
                            applyToAi = applyAi,
                            applyToUser = applyUser,
                        )
                        updateExt { s -> s.copy(regexScripts = if (isNewRegex) s.regexScripts + updated else s.regexScripts.map { if (it.id == updated.id) updated else it }) }
                        editingRegex = null
                    }) { Icon(Icons.Default.Check, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Save") }
                }
                LabeledField("Rule Name", name, { name = it }, singleLine = true, placeholder = "e.g., Strip OOC prefix")
                LabeledField("Find Regex Pattern", pattern, { pattern = it }, singleLine = true, placeholder = "^OOC:\\s*")
                LabeledField("Replace With", replacement, { replacement = it }, singleLine = true, placeholder = "(leave blank to remove)")
                SwitchRow("Case insensitive", ignoreCase) { ignoreCase = it }
                SwitchRow("Apply to AI replies", applyAi) { applyAi = it }
                SwitchRow("Apply to your messages", applyUser) { applyUser = it }
            }
        }
    }

    editingPromptExt?.let { initial ->
        var name by remember(initial) { mutableStateOf(initial.name) }
        var desc by remember(initial) { mutableStateOf(initial.description) }
        var prompt by remember(initial) { mutableStateOf(initial.prompt) }
        var pos by remember(initial) { mutableIntStateOf(initial.position) }
        var depth by remember(initial) { mutableIntStateOf(initial.depth) }
        ModalBottomSheet(onDismissRequest = { editingPromptExt = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp)) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (isNewPromptExt) "New Module" else "Edit Module", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    if (!isNewPromptExt && !initial.builtin) {
                        IconButton(onClick = {
                            updateExt { s -> s.copy(promptExtensions = s.promptExtensions.filterNot { it.id == initial.id }) }
                            editingPromptExt = null
                        }) { Icon(Icons.Default.Delete, "Delete", tint = MaterialTheme.colorScheme.error) }
                    }
                    TextButton(onClick = {
                        val updated = initial.copy(name = name.trim().ifBlank { "Custom Module" }, description = desc.trim(), prompt = prompt, position = pos, depth = depth)
                        updateExt { s -> s.copy(promptExtensions = if (isNewPromptExt) s.promptExtensions + updated else s.promptExtensions.map { if (it.id == updated.id) updated else it }) }
                        editingPromptExt = null
                    }) { Icon(Icons.Default.Check, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("Save") }
                }
                LabeledField("Name", name, { name = it }, singleLine = true)
                LabeledField("Description", desc, { desc = it }, singleLine = true)
                LabeledField("Prompt Injection", prompt, { prompt = it }, minLines = 4, showTokens = true, help = "Supports {{char}}, {{user}} and all macros.")
                SectionHeader("Position")
                FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "After Main Prompt", 1 to "In-chat @ depth", 2 to "Post-history").forEach { (p, lbl) ->
                        FilterChip(selected = pos == p, onClick = { pos = p }, label = { Text(lbl) })
                    }
                }
                if (pos == 1) {
                    SliderRow("Depth", depth.toFloat(), 0f..16f, steps = 15, format = { it.toInt().toString() }, onChange = { depth = it.toInt() })
                }
            }
        }
    }
}

@Composable
private fun ExtensionModuleCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    expanded: Boolean,
    showSwitch: Boolean = true,
    onCheckedChange: (Boolean) -> Unit,
    onToggleExpand: () -> Unit,
    content: @Composable () -> Unit,
) {
    val rot by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "ext_chevron",
    )
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggleExpand)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = if (checked) 0.18f else 0.08f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, null, tint = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp))
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (showSwitch) {
                    Switch(checked = checked, onCheckedChange = onCheckedChange)
                    Spacer(Modifier.width(4.dp))
                }
                Icon(Icons.Default.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.rotate(rot))
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut(),
            ) {
                Column(Modifier.padding(bottom = 12.dp)) {
                    HorizontalDivider(Modifier.padding(horizontal = 14.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                    content()
                }
            }
        }
    }
}
