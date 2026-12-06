package com.sillyandroid.tavern.ui.settings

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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sillyandroid.tavern.Services
import com.sillyandroid.tavern.api.ModelInfo
import com.sillyandroid.tavern.api.formatContextTokens
import com.sillyandroid.tavern.api.inferModelContextLength
import com.sillyandroid.tavern.data.ConnectionProfile
import com.sillyandroid.tavern.data.Provider
import com.sillyandroid.tavern.ui.components.ConfirmDialog
import com.sillyandroid.tavern.ui.components.EmptyState
import com.sillyandroid.tavern.ui.components.LabeledField
import com.sillyandroid.tavern.ui.components.SectionHeader
import com.sillyandroid.tavern.ui.components.SettingsCard
import com.sillyandroid.tavern.ui.components.SimpleTopBar
import com.sillyandroid.tavern.ui.components.SwitchRow
import com.sillyandroid.tavern.ui.components.toast
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectionsScreen(onBack: () -> Unit) {
    val connections by Services.repo.connections.collectAsState()
    val settings by Services.repo.settings.collectAsState()
    val scope = rememberCoroutineScope()

    var editing by remember { mutableStateOf<ConnectionProfile?>(null) }
    var deleting by remember { mutableStateOf<ConnectionProfile?>(null) }

    Scaffold(
        topBar = { SimpleTopBar("API Connections", onBack = onBack) },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { editing = ConnectionProfile() },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { Icon(Icons.Default.Add, "Add connection") }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        if (connections.isEmpty()) {
            EmptyState(
                icon = Icons.Default.Bolt,
                title = "No API connected",
                text = "Add OpenAI, Claude, Gemini, OpenRouter, DeepSeek, Ollama, KoboldCpp, or any OpenAI-compatible server.",
                modifier = Modifier.fillMaxSize().padding(padding),
                action = { Button(onClick = { editing = ConnectionProfile() }) { Text("Add Connection") } },
            )
        } else {
            LazyColumn(
                Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(connections, key = { it.id }) { conn ->
                    val active = conn.id == settings.activeConnectionId
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (active) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f) else MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable {
                                scope.launch { Services.repo.updateSettings { it.copy(activeConnectionId = conn.id) } }
                            },
                    ) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(
                                selected = active,
                                onClick = { scope.launch { Services.repo.updateSettings { it.copy(activeConnectionId = conn.id) } } },
                            )
                            Spacer(Modifier.width(6.dp))
                            Column(Modifier.weight(1f)) {
                                Text(conn.name.ifBlank { conn.provider.label }, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val ctxBadge = (conn.modelContextLength.takeIf { it > 0 } ?: inferModelContextLength(conn.model))
                                    ?.let { " • ${formatContextTokens(it)}" } ?: ""
                                Text(
                                    "${conn.provider.label} • ${conn.model.ifBlank { "No model" }}$ctxBadge",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(onClick = { editing = conn }) { Icon(Icons.Default.Edit, "Edit") }
                            IconButton(onClick = { deleting = conn }) { Icon(Icons.Default.Delete, "Delete") }
                        }
                    }
                }
            }
        }
    }

    editing?.let { initial ->
        ConnectionEditorSheet(
            initial = initial,
            onDismiss = { editing = null },
            onSave = { saved ->
                scope.launch {
                    Services.repo.saveConnection(saved)
                    Services.repo.updateSettings { it.copy(activeConnectionId = saved.id) }
                }
                editing = null
            },
        )
    }

    deleting?.let { conn ->
        ConfirmDialog(
            title = "Delete connection?",
            text = "Remove \"${conn.name.ifBlank { conn.provider.label }}\"?",
            onDismiss = { deleting = null },
            onConfirm = { scope.launch { Services.repo.deleteConnection(conn.id) } },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ConnectionEditorSheet(
    initial: ConnectionProfile,
    onDismiss: () -> Unit,
    onSave: (ConnectionProfile) -> Unit,
) {
    var draft by remember(initial) { mutableStateOf(initial) }
    var showKey by remember { mutableStateOf(false) }
    var fetchedModels by remember { mutableStateOf<List<ModelInfo>>(emptyList()) }
    var loadingModels by remember { mutableStateOf(false) }
    var showModelPicker by remember { mutableStateOf(false) }
    var statusMsg by remember { mutableStateOf<String?>(null) }

    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    fun applyModelInfo(info: ModelInfo) {
        draft = draft.copy(
            model = info.id,
            modelContextLength = info.contextLength ?: inferModelContextLength(info.id) ?: 0,
            modelMaxOutputTokens = info.maxOutputTokens ?: 0,
            supportedParameters = info.supportedParameters,
        )
    }

    fun fetchModels() {
        if (draft.baseUrl.isBlank()) {
            statusMsg = "Enter a Base URL first"
            return
        }
        loadingModels = true
        statusMsg = null
        scope.launch {
            runCatching { Services.llm.listModelsWithInfo(draft) }
                .onSuccess { list ->
                    loadingModels = false
                    fetchedModels = list
                    if (list.isEmpty()) statusMsg = "Connected, but server returned 0 models. Type model ID manually."
                    else {
                        list.firstOrNull { it.id.equals(draft.model, ignoreCase = true) }?.let { applyModelInfo(it) }
                        statusMsg = "Connected! Found ${list.size} models."
                        showModelPicker = true
                    }
                }
                .onFailure { e ->
                    loadingModels = false
                    statusMsg = e.message ?: "Connection failed"
                }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("API Connection", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    if (draft.baseUrl.isBlank()) {
                        ctx.toast("Base URL is required")
                    } else {
                        val resolvedCtx = draft.modelContextLength.takeIf { it > 0 } ?: inferModelContextLength(draft.model) ?: 0
                        onSave(
                            draft.copy(
                                name = draft.name.trim().ifBlank { draft.provider.label },
                                modelContextLength = resolvedCtx,
                            )
                        )
                    }
                }) {
                    Icon(Icons.Default.Check, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Save")
                }
            }

            SectionHeader("Provider")
            FlowRow(
                Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Provider.entries.forEach { prov ->
                    FilterChip(
                        selected = draft.provider == prov,
                        onClick = {
                            draft = draft.copy(
                                provider = prov,
                                baseUrl = prov.defaultUrl.ifBlank { draft.baseUrl },
                                model = prov.defaultModel.ifBlank { draft.model },
                                extendedSamplers = prov.extendedSamplers,
                            )
                        },
                        label = { Text(prov.label) },
                    )
                }
            }

            Spacer(Modifier.height(6.dp))
            LabeledField("Profile Name", draft.name, { draft = draft.copy(name = it) }, singleLine = true, placeholder = draft.provider.label)
            LabeledField("Base URL", draft.baseUrl, { draft = draft.copy(baseUrl = it) }, singleLine = true, placeholder = "https://api.openai.com/v1")

            // API key field with reveal toggle
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                OutlinedTextField(
                    value = draft.apiKey,
                    onValueChange = { draft = draft.copy(apiKey = it) },
                    label = { Text(if (draft.provider.needsKey) "API Key" else "API Key (optional)") },
                    singleLine = true,
                    visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showKey = !showKey }) {
                            Icon(if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility, "Toggle visibility")
                        }
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // Model field + fetch models button
            val detectedCtx = draft.modelContextLength.takeIf { it > 0 } ?: inferModelContextLength(draft.model)
            LabeledField(
                label = "Model ID",
                value = draft.model,
                onChange = { m ->
                    val matched = fetchedModels.firstOrNull { it.id.equals(m.trim(), ignoreCase = true) }
                    draft = if (matched != null) {
                        draft.copy(
                            model = m,
                            modelContextLength = matched.contextLength ?: inferModelContextLength(m) ?: 0,
                            modelMaxOutputTokens = matched.maxOutputTokens ?: 0,
                            supportedParameters = matched.supportedParameters,
                        )
                    } else {
                        draft.copy(
                            model = m,
                            modelContextLength = inferModelContextLength(m) ?: 0,
                            modelMaxOutputTokens = 0,
                            supportedParameters = emptyList(),
                        )
                    }
                },
                singleLine = true,
                placeholder = draft.provider.defaultModel.ifBlank { "e.g. deepseek/deepseek-chat" },
                help = detectedCtx?.let { "Detected context limit: ${"%,d".format(it)} tokens (${formatContextTokens(it)})" },
            )

            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(onClick = ::fetchModels, enabled = !loadingModels) {
                    if (loadingModels) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.CloudDownload, null, Modifier.size(18.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                    Text("Test & Fetch Models")
                }
                if (fetchedModels.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    TextButton(onClick = { showModelPicker = true }) { Text("Pick (${fetchedModels.size})") }
                }
            }

            statusMsg?.let { msg ->
                Text(
                    msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (msg.startsWith("Connected")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
            }

            SectionHeader("Capabilities")
            SettingsCard {
                SwitchRow(
                    title = "Request reasoning / thinking",
                    subtitle = "Enable extended thinking on supported models (Claude, OpenRouter, o-series, Gemini)",
                    checked = draft.requestReasoning,
                    onChange = { draft = draft.copy(requestReasoning = it) },
                )
                if (draft.requestReasoning) {
                    FlowRow(
                        Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf("auto", "low", "medium", "high").forEach { eff ->
                            FilterChip(
                                selected = draft.reasoningEffort == eff,
                                onClick = { draft = draft.copy(reasoningEffort = eff) },
                                label = { Text(eff.replaceFirstChar { it.uppercase() }) },
                            )
                        }
                    }
                }
                SwitchRow(
                    title = "Extended samplers",
                    subtitle = "Send top_k, min_p, and repetition_penalty (OpenRouter, KoboldCpp, Ollama, LM Studio)",
                    checked = draft.extendedSamplers,
                    onChange = { draft = draft.copy(extendedSamplers = it) },
                )
            }

            Spacer(Modifier.height(6.dp))
            LabeledField(
                label = "Custom Headers (optional)",
                value = draft.customHeaders,
                onChange = { draft = draft.copy(customHeaders = it) },
                minLines = 2,
                placeholder = "X-Custom-Header: value",
            )
        }
    }

    if (showModelPicker) {
        var search by remember { mutableStateOf("") }
        val filtered = remember(fetchedModels, search) {
            val q = search.trim().lowercase()
            if (q.isEmpty()) fetchedModels else fetchedModels.filter { it.id.lowercase().contains(q) }
        }
        AlertDialog(
            onDismissRequest = { showModelPicker = false },
            title = { Text("Select Model (${filtered.size})") },
            text = {
                Column {
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        placeholder = { Text("Filter models...") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(Modifier.heightIn(max = 360.dp)) {
                        items(filtered, key = { it.id }) { m ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        applyModelInfo(m)
                                        showModelPicker = false
                                    }
                                    .padding(vertical = 10.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(m.id, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                m.contextLength?.let { ctxLen ->
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    ) {
                                        Text(
                                            formatContextTokens(ctxLen),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                                if (m.id == draft.model) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showModelPicker = false }) { Text("Close") } },
        )
    }
}
