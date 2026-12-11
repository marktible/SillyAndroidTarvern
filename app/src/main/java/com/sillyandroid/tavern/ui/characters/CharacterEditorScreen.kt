package com.sillyandroid.tavern.ui.characters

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.sillyandroid.tavern.Services
import com.sillyandroid.tavern.data.Character
import com.sillyandroid.tavern.data.Images
import com.sillyandroid.tavern.engine.AiCreateKind
import com.sillyandroid.tavern.engine.AiCreatedItem
import com.sillyandroid.tavern.imagegen.LocalImageGenService
import com.sillyandroid.tavern.ui.components.AiCreatorSheet
import com.sillyandroid.tavern.ui.components.CharacterAvatar
import com.sillyandroid.tavern.ui.components.LabeledField
import com.sillyandroid.tavern.ui.components.SimpleTopBar
import com.sillyandroid.tavern.ui.components.SliderRow
import com.sillyandroid.tavern.ui.components.readBytes
import com.sillyandroid.tavern.ui.components.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CharacterEditorScreen(
    characterId: String?,
    onBack: () -> Unit,
    onSaved: (String) -> Unit,
) {
    val existing = remember(characterId) { characterId?.let { Services.repo.character(it) } }
    var draft by remember(characterId) { mutableStateOf(existing ?: Character()) }
    var pendingAvatar by remember { mutableStateOf<ByteArray?>(null) }
    var tagsText by remember(characterId) { mutableStateOf(draft.tags.joinToString(", ")) }
    var showAiCreator by remember { mutableStateOf(false) }
    var generatingAvatar by remember { mutableStateOf(false) }

    val lorebooks by Services.repo.lorebooks.collectAsState()
    val settings by Services.repo.settings.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    val pickAvatarLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val png = withContext(Dispatchers.IO) { ctx.readBytes(uri)?.let { Images.toPng(it) } }
                if (png != null) {
                    if (existing != null) {
                        Services.repo.saveCharacterAvatar(draft.id, png)
                        draft = Services.repo.character(draft.id) ?: draft
                    } else {
                        pendingAvatar = png
                        // write immediately so preview shows it
                        Services.repo.avatarFile(draft.id).writeBytes(png)
                        draft = draft.copy(avatarVersion = System.currentTimeMillis())
                    }
                } else {
                    ctx.toast("Could not load image")
                }
            }
        }
    }

    fun save() {
        val name = draft.name.trim()
        if (name.isEmpty()) {
            ctx.toast("Please enter a character name")
            return
        }
        val tags = tagsText.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val toSave = draft.copy(
            name = name,
            tags = tags,
            alternateGreetings = draft.alternateGreetings.map { it.trim() }.filter { it.isNotEmpty() },
        )
        scope.launch {
            Services.repo.saveCharacter(toSave)
            pendingAvatar?.let { Services.repo.saveCharacterAvatar(toSave.id, it) }
            ctx.toast("Saved ${toSave.name}")
            onSaved(toSave.id)
        }
    }

    Scaffold(
        topBar = {
            SimpleTopBar(
                title = if (existing == null) "New Character" else "Edit ${draft.name.ifBlank { "Character" }}",
                onBack = onBack,
                actions = {
                    IconButton(onClick = { showAiCreator = true }) {
                        Icon(Icons.Default.AutoAwesome, "AI Generate", tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(onClick = { draft = draft.copy(fav = !draft.fav) }) {
                        Icon(
                            if (draft.fav) Icons.Default.Star else Icons.Default.StarBorder,
                            "Favorite",
                            tint = if (draft.fav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = ::save) {
                        Icon(Icons.Default.Check, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Save")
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
            // Portrait avatar picker + Local AI Portrait Generator
            Column(
                Modifier.fillMaxWidth().padding(vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier
                        .size(124.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .clickable { pickAvatarLauncher.launch("image/*") },
                ) {
                    CharacterAvatar(
                        characterId = draft.id,
                        name = draft.name,
                        size = 124.dp,
                        shape = RoundedCornerShape(24.dp),
                        version = draft.avatarVersion,
                    )
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.6f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Default.CameraAlt, "Change avatar", tint = Color.White, modifier = Modifier.size(17.dp))
                    }
                }
                if (Services.imageGen.isReady(settings.imageGen)) {
                    OutlinedButton(
                        enabled = !generatingAvatar,
                        onClick = {
                            generatingAvatar = true
                            scope.launch {
                                runCatching {
                                    val prompt = LocalImageGenService.buildAvatarPrompt(draft)
                                    Services.imageGen.generate(prompt, widthOverride = 512, heightOverride = 512)
                                }.onSuccess { res ->
                                    generatingAvatar = false
                                    if (existing != null) {
                                        Services.repo.saveCharacterAvatar(draft.id, res.pngBytes)
                                        draft = Services.repo.character(draft.id) ?: draft
                                    } else {
                                        pendingAvatar = res.pngBytes
                                        Services.repo.avatarFile(draft.id).writeBytes(res.pngBytes)
                                        draft = draft.copy(avatarVersion = System.currentTimeMillis())
                                    }
                                    ctx.toast("Generated portrait locally (%.1fs)".format(res.elapsedMs / 1000f))
                                }.onFailure { e ->
                                    generatingAvatar = false
                                    ctx.toast("Portrait failed: ${e.message}")
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        if (generatingAvatar) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                            Text("Generating Portrait...")
                        } else {
                            Icon(Icons.Default.AutoAwesome, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Generate Local Portrait")
                        }
                    }
                }
            }

            // Core character fields
            LabeledField("Name", draft.name, { draft = draft.copy(name = it) }, singleLine = true, placeholder = "e.g., Seraphina")
            LabeledField(
                "Description",
                draft.description,
                { draft = draft.copy(description = it) },
                minLines = 4,
                showTokens = true,
                placeholder = "Who {{char}} is, appearance, backstory, mannerisms...",
            )
            LabeledField(
                "First Message (Greeting)",
                draft.firstMes,
                { draft = draft.copy(firstMes = it) },
                minLines = 3,
                showTokens = true,
                placeholder = "The opening message when starting a new chat...",
            )
            LabeledField(
                "Scenario",
                draft.scenario,
                { draft = draft.copy(scenario = it) },
                minLines = 2,
                showTokens = true,
                placeholder = "Setting and context for the conversation...",
            )
            LabeledField(
                "Personality Summary",
                draft.personality,
                { draft = draft.copy(personality = it) },
                minLines = 2,
                showTokens = true,
                placeholder = "Brief traits (optional if covered in Description)",
            )

            Spacer(Modifier.height(10.dp))

            // Progressive disclosure sections
            CollapsibleSection(
                title = "Alternate Greetings",
                subtitle = if (draft.alternateGreetings.isEmpty()) "None" else "${draft.alternateGreetings.size} alternate(s)",
            ) {
                draft.alternateGreetings.forEachIndexed { idx, g ->
                    Row(Modifier.fillMaxWidth().padding(end = 8.dp), verticalAlignment = Alignment.Top) {
                        LabeledField(
                            label = "Greeting #${idx + 2}",
                            value = g,
                            onChange = { v ->
                                val list = draft.alternateGreetings.toMutableList().also { it[idx] = v }
                                draft = draft.copy(alternateGreetings = list)
                            },
                            minLines = 2,
                            showTokens = true,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = {
                                draft = draft.copy(alternateGreetings = draft.alternateGreetings.toMutableList().also { it.removeAt(idx) })
                            },
                            modifier = Modifier.padding(top = 12.dp),
                        ) {
                            Icon(Icons.Default.Delete, "Remove", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                OutlinedButton(
                    onClick = { draft = draft.copy(alternateGreetings = draft.alternateGreetings + "") },
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    Icon(Icons.Default.Add, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add Alternate Greeting")
                }
            }

            CollapsibleSection(
                title = "Example Dialogue",
                subtitle = if (draft.mesExample.isBlank()) "Optional" else "Configured",
            ) {
                LabeledField(
                    label = "Messages Example",
                    value = draft.mesExample,
                    onChange = { draft = draft.copy(mesExample = it) },
                    minLines = 4,
                    showTokens = true,
                    placeholder = "<START>\n{{user}}: Hi!\n{{char}}: *smiles warmly* \"Welcome.\"",
                    help = "Separate example conversations with <START>.",
                )
            }

            CollapsibleSection(
                title = "Linked Lorebooks",
                subtitle = if (draft.lorebookIds.isEmpty()) "None" else "${draft.lorebookIds.size} linked",
            ) {
                if (lorebooks.isEmpty()) {
                    Text(
                        "No lorebooks yet. Create or import lorebooks in Settings -> Lorebooks.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    )
                } else {
                    FlowRow(
                        Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        lorebooks.forEach { lb ->
                            val selected = lb.id in draft.lorebookIds
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    draft = draft.copy(
                                        lorebookIds = if (selected) draft.lorebookIds - lb.id else draft.lorebookIds + lb.id
                                    )
                                },
                                label = { Text("${lb.name} (${lb.entries.size})") },
                            )
                        }
                    }
                }
            }

            CollapsibleSection(
                title = "Advanced & Prompt Overrides",
                subtitle = "System prompt, Character's Note, tags, talkativeness",
            ) {
                LabeledField(
                    "System Prompt Override",
                    draft.systemPrompt,
                    { draft = draft.copy(systemPrompt = it) },
                    minLines = 2,
                    showTokens = true,
                    help = "Use {{original}} to include your preset's Main Prompt.",
                )
                LabeledField(
                    "Post-History Instructions",
                    draft.postHistoryInstructions,
                    { draft = draft.copy(postHistoryInstructions = it) },
                    minLines = 2,
                    showTokens = true,
                )
                LabeledField(
                    "Character's Note (at depth)",
                    draft.depthPrompt.prompt,
                    { draft = draft.copy(depthPrompt = draft.depthPrompt.copy(prompt = it)) },
                    minLines = 2,
                    showTokens = true,
                )
                if (draft.depthPrompt.prompt.isNotBlank()) {
                    SliderRow(
                        title = "Character's Note depth",
                        value = draft.depthPrompt.depth.toFloat(),
                        range = 0f..16f,
                        steps = 15,
                        format = { it.toInt().toString() },
                        onChange = { draft = draft.copy(depthPrompt = draft.depthPrompt.copy(depth = it.toInt())) },
                    )
                    FlowRow(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("system", "user", "assistant").forEach { r ->
                            FilterChip(
                                selected = draft.depthPrompt.role == r,
                                onClick = { draft = draft.copy(depthPrompt = draft.depthPrompt.copy(role = r)) },
                                label = { Text(r.replaceFirstChar { it.uppercase() }) },
                            )
                        }
                    }
                }
                SliderRow(
                    title = "Group Talkativeness",
                    value = draft.talkativeness,
                    range = 0f..1f,
                    format = { "${(it * 100).toInt()}%" },
                    help = "How often {{char}} speaks in Natural group chats.",
                    onChange = { draft = draft.copy(talkativeness = it) },
                )
                LabeledField("Tags (comma separated)", tagsText, { tagsText = it }, singleLine = true, placeholder = "fantasy, companion, rpg")
                LabeledField("Creator Notes", draft.creatorNotes, { draft = draft.copy(creatorNotes = it) }, minLines = 2, help = "Not sent to the AI.")
                Row(Modifier.fillMaxWidth()) {
                    LabeledField("Creator", draft.creator, { draft = draft.copy(creator = it) }, singleLine = true, modifier = Modifier.weight(1f))
                    LabeledField("Version", draft.characterVersion, { draft = draft.copy(characterVersion = it) }, singleLine = true, modifier = Modifier.weight(1f))
                }
            }
        }
    }

    if (showAiCreator) {
        AiCreatorSheet(
            initialKind = AiCreateKind.CHARACTER,
            allowKindSwitch = false,
            onDismiss = { showAiCreator = false },
            onCreated = { created ->
                if (created is AiCreatedItem.CreatedCharacter) {
                    val g = created.character
                    draft = draft.copy(
                        name = g.name,
                        description = g.description,
                        personality = g.personality,
                        scenario = g.scenario,
                        firstMes = g.firstMes,
                        mesExample = g.mesExample,
                        alternateGreetings = g.alternateGreetings,
                        tags = g.tags,
                    )
                    tagsText = g.tags.joinToString(", ")
                    ctx.toast("Filled character with AI")
                }
            },
        )
    }
}

@Composable
private fun CollapsibleSection(
    title: String,
    subtitle: String,
    content: @Composable () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val chevronRot by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "section_chevron",
    )
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 5.dp),
    ) {
        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall)
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.Default.ExpandMore, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.rotate(chevronRot))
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
