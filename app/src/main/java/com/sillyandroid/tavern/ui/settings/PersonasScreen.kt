package com.sillyandroid.tavern.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sillyandroid.tavern.Services
import com.sillyandroid.tavern.data.Images
import com.sillyandroid.tavern.data.Persona
import com.sillyandroid.tavern.engine.AiCreateKind
import com.sillyandroid.tavern.engine.AiCreatedItem
import com.sillyandroid.tavern.ui.components.AiCreatorSheet
import com.sillyandroid.tavern.ui.components.ConfirmDialog
import com.sillyandroid.tavern.ui.components.LabeledField
import com.sillyandroid.tavern.ui.components.PersonaAvatar
import com.sillyandroid.tavern.ui.components.SectionHeader
import com.sillyandroid.tavern.ui.components.SimpleTopBar
import com.sillyandroid.tavern.ui.components.SliderRow
import com.sillyandroid.tavern.ui.components.readBytes
import com.sillyandroid.tavern.ui.components.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PersonasScreen(onBack: () -> Unit) {
    val personas by Services.repo.personas.collectAsState()
    val settings by Services.repo.settings.collectAsState()
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current

    var editing by remember { mutableStateOf<Persona?>(null) }
    var deleting by remember { mutableStateOf<Persona?>(null) }
    var showAiCreator by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            SimpleTopBar(
                title = "Personas",
                onBack = onBack,
                actions = {
                    IconButton(onClick = { showAiCreator = true }) {
                        Icon(Icons.Default.AutoAwesome, "AI generate persona", tint = MaterialTheme.colorScheme.primary)
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { editing = Persona(name = "") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) { Icon(Icons.Default.Add, "New persona") }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 88.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(personas, key = { it.id }) { p ->
                val isDefault = p.id == settings.defaultPersonaId || (settings.defaultPersonaId == null && p == personas.firstOrNull())
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = if (isDefault) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f) else MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable {
                            scope.launch { Services.repo.updateSettings { it.copy(defaultPersonaId = p.id) } }
                        },
                ) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(
                            selected = isDefault,
                            onClick = { scope.launch { Services.repo.updateSettings { it.copy(defaultPersonaId = p.id) } } },
                        )
                        PersonaAvatar(p.id, p.name, 44.dp, version = p.avatarVersion)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(p.name.ifBlank { "User" }, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                p.description.ifBlank { "No description" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = { editing = p }) { Icon(Icons.Default.Edit, "Edit") }
                        if (personas.size > 1) {
                            IconButton(onClick = { deleting = p }) { Icon(Icons.Default.Delete, "Delete") }
                        }
                    }
                }
            }
        }
    }

    if (showAiCreator) {
        AiCreatorSheet(
            initialKind = AiCreateKind.PERSONA,
            allowKindSwitch = false,
            onDismiss = { showAiCreator = false },
            onCreated = { created ->
                if (created is AiCreatedItem.CreatedPersona) {
                    scope.launch {
                        Services.repo.savePersona(created.persona)
                        ctx.toast("Created persona \"${created.persona.name}\"")
                    }
                }
            },
        )
    }

    editing?.let { initial ->
        PersonaEditorSheet(
            initial = initial,
            onDismiss = { editing = null },
            onSave = { saved, pendingAvatar ->
                scope.launch {
                    Services.repo.savePersona(saved)
                    pendingAvatar?.let { Services.repo.savePersonaAvatar(saved.id, it) }
                }
                editing = null
            },
        )
    }

    deleting?.let { p ->
        ConfirmDialog(
            title = "Delete persona?",
            text = "Remove \"${p.name}\"?",
            onDismiss = { deleting = null },
            onConfirm = {
                scope.launch {
                    Services.repo.deletePersona(p.id)
                    if (settings.defaultPersonaId == p.id) {
                        Services.repo.updateSettings { it.copy(defaultPersonaId = Services.repo.personas.value.firstOrNull()?.id) }
                    }
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PersonaEditorSheet(
    initial: Persona,
    onDismiss: () -> Unit,
    onSave: (Persona, ByteArray?) -> Unit,
) {
    var draft by remember(initial) { mutableStateOf(initial) }
    var pendingAvatar by remember { mutableStateOf<ByteArray?>(null) }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    val pickAvatar = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val png = withContext(Dispatchers.IO) { ctx.readBytes(uri)?.let { Images.toPng(it) } }
                if (png != null) {
                    pendingAvatar = png
                    Services.repo.personaAvatarFile(draft.id).writeBytes(png)
                    draft = draft.copy(avatarVersion = System.currentTimeMillis())
                } else ctx.toast("Could not load image")
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Persona", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    val name = draft.name.trim()
                    if (name.isEmpty()) ctx.toast("Enter a persona name")
                    else onSave(draft.copy(name = name), pendingAvatar)
                }) {
                    Icon(Icons.Default.Check, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Save")
                }
            }

            Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(88.dp).clip(CircleShape).clickable { pickAvatar.launch("image/*") }) {
                    PersonaAvatar(draft.id, draft.name.ifBlank { "U" }, 88.dp, version = draft.avatarVersion)
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.6f)),
                        contentAlignment = Alignment.Center,
                    ) { Icon(Icons.Default.CameraAlt, "Change avatar", tint = Color.White, modifier = Modifier.size(15.dp)) }
                }
            }

            LabeledField("Name ({{user}})", draft.name, { draft = draft.copy(name = it) }, singleLine = true, placeholder = "e.g., Alex")
            LabeledField(
                "Description",
                draft.description,
                { draft = draft.copy(description = it) },
                minLines = 3,
                showTokens = true,
                placeholder = "Appearance, background, personality of your persona...",
            )

            SectionHeader("Injection Position")
            FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    0 to "In Prompt",
                    1 to "Top of Author's Note",
                    2 to "Bottom of Author's Note",
                    4 to "At Depth",
                    9 to "Don't Inject",
                ).forEach { (pos, label) ->
                    FilterChip(selected = draft.position == pos, onClick = { draft = draft.copy(position = pos) }, label = { Text(label) })
                }
            }

            if (draft.position == 4) {
                SliderRow("Depth", draft.depth.toFloat(), 0f..16f, steps = 15, format = { it.toInt().toString() }, onChange = { draft = draft.copy(depth = it.toInt()) })
                SectionHeader("Role")
                FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("system", "user", "assistant").forEach { r ->
                        FilterChip(selected = draft.role == r, onClick = { draft = draft.copy(role = r) }, label = { Text(r.replaceFirstChar { it.uppercase() }) })
                    }
                }
            }
        }
    }
}
