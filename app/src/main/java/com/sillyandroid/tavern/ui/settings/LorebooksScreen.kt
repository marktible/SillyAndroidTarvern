package com.sillyandroid.tavern.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sillyandroid.tavern.Services
import com.sillyandroid.tavern.data.CardIO
import com.sillyandroid.tavern.data.Lorebook
import com.sillyandroid.tavern.data.WiLogic
import com.sillyandroid.tavern.data.WiPosition
import com.sillyandroid.tavern.data.WorldEntry
import com.sillyandroid.tavern.data.WorldInfoSettings
import com.sillyandroid.tavern.engine.AiCreateKind
import com.sillyandroid.tavern.engine.AiCreatedItem
import com.sillyandroid.tavern.ui.components.AiCreatorSheet
import com.sillyandroid.tavern.ui.components.ConfirmDialog
import com.sillyandroid.tavern.ui.components.EmptyState
import com.sillyandroid.tavern.ui.components.LabeledField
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
fun LorebooksScreen(
    onBack: () -> Unit,
    onEditLorebook: (String) -> Unit,
    onOpenOnlineImport: () -> Unit,
) {
    val lorebooks by Services.repo.lorebooks.collectAsState()
    val settings by Services.repo.settings.collectAsState()
    val wi = settings.worldInfo
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var showCreateDialog by remember { mutableStateOf(false) }
    var showAiCreator by remember { mutableStateOf(false) }
    var showScanSettings by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<Lorebook?>(null) }
    var exporting by remember { mutableStateOf<Lorebook?>(null) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    runCatching {
                        val bytes = ctx.readBytes(uri) ?: error("Cannot read file")
                        val lb = CardIO.importLorebook(String(bytes, Charsets.UTF_8), ctx.fileName(uri) ?: "Lorebook")
                        Services.repo.saveLorebook(lb)
                        lb
                    }
                }
                res.onSuccess { ctx.toast("Imported \"${it.name}\" (${it.entries.size} entries)") }
                    .onFailure { ctx.toast("Import failed: ${it.message}") }
            }
        }
    }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val lb = exporting
        exporting = null
        if (uri != null && lb != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) { ctx.writeBytes(uri, CardIO.exportLorebook(lb).toByteArray()) }
                ctx.toast(if (ok) "Exported ${lb.name}" else "Export failed")
            }
        }
    }

    fun updateWi(transform: (WorldInfoSettings) -> WorldInfoSettings) {
        scope.launch { Services.repo.updateSettings { it.copy(worldInfo = transform(it.worldInfo)) } }
    }

    Scaffold(
        topBar = {
            SimpleTopBar(
                title = "Lorebooks",
                onBack = onBack,
                actions = {
                    IconButton(onClick = { showAiCreator = true }) {
                        Icon(Icons.Default.AutoAwesome, "AI generate lorebook", tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(onClick = onOpenOnlineImport) {
                        Icon(Icons.Default.Public, "Browse lorebooks online", tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) }) {
                        Icon(Icons.Default.Download, "Import lorebook file")
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showCreateDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { Icon(Icons.Default.Add, "New lorebook") }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item(key = "scan_settings") {
                Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                    Column {
                        Row(
                            Modifier.fillMaxWidth().clickable { showScanSettings = !showScanSettings }.padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("Scan & Activation Settings", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Depth ${wi.scanDepth} • Budget ${wi.budgetPercent}% • Recursion ${if (wi.recursive) "On" else "Off"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Icon(if (showScanSettings) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
                        }
                        AnimatedVisibility(showScanSettings) {
                            Column(Modifier.padding(bottom = 12.dp)) {
                                SliderRow("Scan Depth (messages)", wi.scanDepth.toFloat(), 0f..16f, steps = 15, format = { it.toInt().toString() }, onChange = { v -> updateWi { it.copy(scanDepth = v.toInt()) } })
                                SliderRow("Context Budget", wi.budgetPercent.toFloat(), 5f..80f, format = { "${it.toInt()}%" }, onChange = { v -> updateWi { it.copy(budgetPercent = v.toInt()) } })
                                SwitchRow("Recursive scanning", wi.recursive, "Let activated entries trigger other entries") { b -> updateWi { it.copy(recursive = b) } }
                                SwitchRow("Case sensitive", wi.caseSensitive) { b -> updateWi { it.copy(caseSensitive = b) } }
                                SwitchRow("Match whole words", wi.matchWholeWords) { b -> updateWi { it.copy(matchWholeWords = b) } }
                                SwitchRow("Include speaker names", wi.includeNames) { b -> updateWi { it.copy(includeNames = b) } }
                            }
                        }
                    }
                }
            }

            if (lorebooks.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        icon = Icons.Default.AutoStories,
                        title = "No lorebooks yet",
                        text = "World Info dynamically injects lore when keywords appear in chat. Import any SillyTavern JSON lorebook or create your own.",
                        modifier = Modifier.padding(top = 36.dp),
                        action = {
                            Button(onClick = { importLauncher.launch(arrayOf("application/json", "*/*")) }) {
                                Text("Import Lorebook (.json)")
                            }
                        },
                    )
                }
            } else {
                items(lorebooks, key = { it.id }) { lb ->
                    val globalOn = lb.id in wi.activeGlobalIds
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { onEditLorebook(lb.id) },
                    ) {
                        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(lb.name.ifBlank { "Untitled" }, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (globalOn) {
                                        Spacer(Modifier.width(6.dp))
                                        Icon(Icons.Default.Public, "Active globally", Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary)
                                    }
                                }
                                Text(
                                    "${lb.entries.count { !it.disable }}/${lb.entries.size} entries active" + if (globalOn) " • Global" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = globalOn,
                                onCheckedChange = { on ->
                                    updateWi { s -> s.copy(activeGlobalIds = if (on) s.activeGlobalIds + lb.id else s.activeGlobalIds - lb.id) }
                                },
                            )
                            IconButton(onClick = {
                                exporting = lb
                                exportLauncher.launch("${safeFileName(lb.name)}.json")
                            }) { Icon(Icons.Default.Upload, "Export") }
                            IconButton(onClick = { deleting = lb }) { Icon(Icons.Default.Delete, "Delete") }
                        }
                    }
                }
            }
        }
    }

    if (showAiCreator) {
        AiCreatorSheet(
            initialKind = AiCreateKind.LOREBOOK,
            allowKindSwitch = false,
            onDismiss = { showAiCreator = false },
            onCreated = { created ->
                if (created is AiCreatedItem.CreatedLorebook) {
                    scope.launch {
                        Services.repo.saveLorebook(created.lorebook)
                        ctx.toast("Created \"${created.lorebook.name}\"")
                        onEditLorebook(created.lorebook.id)
                    }
                }
            },
        )
    }

    if (showCreateDialog) {
        TextInputDialog(
            title = "New Lorebook",
            label = "Name",
            confirmLabel = "Create",
            onDismiss = { showCreateDialog = false },
            onConfirm = { name ->
                if (name.isNotBlank()) {
                    scope.launch {
                        val lb = Lorebook(name = name.trim())
                        Services.repo.saveLorebook(lb)
                        onEditLorebook(lb.id)
                    }
                }
                showCreateDialog = false
            },
        )
    }

    deleting?.let { lb ->
        ConfirmDialog(
            title = "Delete lorebook?",
            text = "Delete \"${lb.name}\" and all ${lb.entries.size} entries?",
            onDismiss = { deleting = null },
            onConfirm = { scope.launch { Services.repo.deleteLorebook(lb.id) } },
        )
    }
}

/* ==============================================================================================
 * Lorebook Editor Screen (entries list + entry editor bottom sheet)
 * ============================================================================================ */

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LorebookEditorScreen(
    lorebookId: String,
    onBack: () -> Unit,
) {
    val all by Services.repo.lorebooks.collectAsState()
    val book = all.firstOrNull { it.id == lorebookId }
    val scope = rememberCoroutineScope()

    var search by remember { mutableStateOf("") }
    var editingEntry by remember { mutableStateOf<WorldEntry?>(null) }
    var isNewEntry by remember { mutableStateOf(false) }
    var showAiEntry by remember { mutableStateOf(false) }
    val ctx = LocalContext.current

    if (book == null) {
        Scaffold(topBar = { SimpleTopBar("Lorebook", onBack = onBack) }) { p ->
            Text("Lorebook not found", Modifier.padding(p).padding(20.dp))
        }
        return
    }

    fun saveBook(updated: Lorebook) {
        scope.launch { Services.repo.saveLorebook(updated) }
    }

    val filtered = remember(book.entries, search) {
        val q = search.trim().lowercase()
        if (q.isEmpty()) book.entries
        else book.entries.filter { e ->
            e.comment.lowercase().contains(q) || e.content.lowercase().contains(q) || e.key.any { it.lowercase().contains(q) }
        }
    }

    Scaffold(
        topBar = {
            SimpleTopBar(
                title = book.name.ifBlank { "Lorebook" },
                onBack = onBack,
                actions = {
                    IconButton(onClick = { showAiEntry = true }) {
                        Icon(Icons.Default.AutoAwesome, "AI add lore entry", tint = MaterialTheme.colorScheme.primary)
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    val nextUid = (book.entries.maxOfOrNull { it.uid } ?: -1) + 1
                    isNewEntry = true
                    editingEntry = WorldEntry(uid = nextUid)
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { Icon(Icons.Default.Add, "Add entry") }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (book.entries.size > 4) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Search ${book.entries.size} entries...") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp),
                )
            }

            if (filtered.isEmpty()) {
                EmptyState(
                    icon = Icons.Default.AutoStories,
                    title = if (book.entries.isEmpty()) "No entries yet" else "No matching entries",
                    text = "Add lore entries with trigger keywords or mark them Constant to always inject.",
                    modifier = Modifier.weight(1f),
                )
            } else {
                LazyColumn(
                    Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 88.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(filtered, key = { it.uid }) { entry ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    isNewEntry = false
                                    editingEntry = entry
                                },
                        ) {
                            Row(Modifier.padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    val heading = entry.comment.ifBlank { entry.key.joinToString(", ").ifBlank { "Entry #${entry.uid}" } }
                                    Text(
                                        heading,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (entry.disable) MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f) else MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val badge = if (entry.constant) "Constant" else entry.key.joinToString(", ").ifBlank { "No keywords" }
                                    Text(
                                        "$badge • Order ${entry.order}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (entry.constant) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (entry.content.isNotBlank()) {
                                        Text(
                                            entry.content.replace('\n', ' '),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Switch(
                                    checked = !entry.disable,
                                    onCheckedChange = { enabled ->
                                        saveBook(book.copy(entries = book.entries.map { if (it.uid == entry.uid) it.copy(disable = !enabled) else it }))
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAiEntry) {
        AiCreatorSheet(
            initialKind = AiCreateKind.LORE_ENTRY,
            allowKindSwitch = false,
            targetLorebook = book,
            onDismiss = { showAiEntry = false },
            onCreated = { created ->
                if (created is AiCreatedItem.CreatedLoreEntry) {
                    saveBook(book.copy(entries = book.entries + created.entry))
                    ctx.toast("Added \"${created.entry.comment}\"")
                }
            },
        )
    }

    editingEntry?.let { entry ->
        WorldEntryEditorSheet(
            entry = entry,
            isNew = isNewEntry,
            onDismiss = { editingEntry = null },
            onSave = { updated ->
                val list = if (isNewEntry) book.entries + updated else book.entries.map { if (it.uid == updated.uid) updated else it }
                saveBook(book.copy(entries = list))
                editingEntry = null
            },
            onDelete = if (!isNewEntry) {
                {
                    saveBook(book.copy(entries = book.entries.filterNot { it.uid == entry.uid }))
                    editingEntry = null
                }
            } else null,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun WorldEntryEditorSheet(
    entry: WorldEntry,
    isNew: Boolean,
    onDismiss: () -> Unit,
    onSave: (WorldEntry) -> Unit,
    onDelete: (() -> Unit)?,
) {
    var draft by remember(entry) { mutableStateOf(entry) }
    var keysText by remember(entry) { mutableStateOf(entry.key.joinToString(", ")) }
    var secKeysText by remember(entry) { mutableStateOf(entry.keysecondary.joinToString(", ")) }
    var showAdvanced by remember { mutableStateOf(false) }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (isNew) "New Entry" else "Edit Entry", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                if (onDelete != null) {
                    IconButton(onClick = onDelete) { Icon(Icons.Default.Delete, "Delete", tint = MaterialTheme.colorScheme.error) }
                }
                TextButton(onClick = {
                    val keys = keysText.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                    val sec = secKeysText.split(',').map { it.trim() }.filter { it.isNotEmpty() }
                    onSave(draft.copy(key = keys, keysecondary = sec))
                }) {
                    Icon(Icons.Default.Check, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Save")
                }
            }

            LabeledField("Title / Memo", draft.comment, { draft = draft.copy(comment = it) }, singleLine = true, placeholder = "e.g., Kingdom of Eldoria")
            LabeledField(
                "Primary Keywords (comma separated)",
                keysText,
                { keysText = it },
                singleLine = true,
                placeholder = "eldoria, capital, /regex/i",
                help = "Supports /regex/i patterns.",
            )
            LabeledField("Content", draft.content, { draft = draft.copy(content = it) }, minLines = 4, showTokens = true)

            SettingsCard(Modifier.padding(top = 8.dp)) {
                SwitchRow("Constant (always active)", draft.constant, "Inject regardless of keywords") { draft = draft.copy(constant = it) }
                SwitchRow("Enabled", !draft.disable) { draft = draft.copy(disable = !it) }
            }

            SectionHeader("Position")
            FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    WiPosition.BEFORE_CHAR to "Before Char",
                    WiPosition.AFTER_CHAR to "After Char",
                    WiPosition.AT_DEPTH to "At Depth",
                    WiPosition.AN_TOP to "AN Top",
                    WiPosition.AN_BOTTOM to "AN Bottom",
                ).forEach { (pos, label) ->
                    FilterChip(selected = draft.position == pos, onClick = { draft = draft.copy(position = pos) }, label = { Text(label) })
                }
            }

            if (draft.position == WiPosition.AT_DEPTH) {
                SliderRow("Depth", draft.depth.toFloat(), 0f..16f, steps = 15, format = { it.toInt().toString() }, onChange = { draft = draft.copy(depth = it.toInt()) })
                FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "System", 1 to "User", 2 to "Assistant").forEach { (r, label) ->
                        FilterChip(selected = (draft.role ?: 0) == r, onClick = { draft = draft.copy(role = r) }, label = { Text(label) })
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
            Row(
                Modifier.fillMaxWidth().clickable { showAdvanced = !showAdvanced }.padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Advanced (secondary keys, order, probability)", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Icon(if (showAdvanced) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null)
            }
            AnimatedVisibility(showAdvanced) {
                Column {
                    LabeledField("Secondary Keywords (optional)", secKeysText, { secKeysText = it }, singleLine = true)
                    FlowRow(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            WiLogic.AND_ANY to "AND ANY",
                            WiLogic.AND_ALL to "AND ALL",
                            WiLogic.NOT_ANY to "NOT ANY",
                            WiLogic.NOT_ALL to "NOT ALL",
                        ).forEach { (lg, label) ->
                            FilterChip(selected = draft.selectiveLogic == lg, onClick = { draft = draft.copy(selectiveLogic = lg) }, label = { Text(label) })
                        }
                    }
                    SliderRow("Insertion Order", draft.order.toFloat(), 0f..500f, format = { it.toInt().toString() }, onChange = { draft = draft.copy(order = it.toInt()) })
                    SliderRow("Trigger Probability", draft.probability.toFloat(), 0f..100f, format = { "${it.toInt()}%" }, onChange = { draft = draft.copy(probability = it.toInt(), useProbability = it.toInt() < 100) })
                    SettingsCard {
                        SwitchRow("Exclude from recursion", draft.excludeRecursion) { draft = draft.copy(excludeRecursion = it) }
                        SwitchRow("Prevent further recursion", draft.preventRecursion) { draft = draft.copy(preventRecursion = it) }
                    }
                }
            }
        }
    }
}
