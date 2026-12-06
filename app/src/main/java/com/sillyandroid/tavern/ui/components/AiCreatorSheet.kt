package com.sillyandroid.tavern.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Casino
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sillyandroid.tavern.data.Lorebook
import com.sillyandroid.tavern.engine.AiCreateKind
import com.sillyandroid.tavern.engine.AiCreatedItem
import com.sillyandroid.tavern.engine.AiCreator
import com.sillyandroid.tavern.ui.theme.TypingIndicator
import kotlinx.coroutines.launch

private fun quickIdeas(kind: AiCreateKind): List<String> = when (kind) {
    AiCreateKind.CHARACTER -> listOf(
        "Cozy tavern keeper with a secret",
        "Sarcastic cyberpunk netrunner",
        "Fallen noble seeking redemption",
        "Playful forest spirit",
    )
    AiCreateKind.LOREBOOK -> listOf(
        "Magic academy & rival houses",
        "Cyberpunk megacity gangs",
        "Sky-island airship guilds",
        "Dark gothic cursed kingdom",
    )
    AiCreateKind.LORE_ENTRY -> listOf(
        "A mysterious hidden tavern",
        "An ancient forbidden artifact",
        "A rival secret faction",
        "A local legend or rumor",
    )
    AiCreateKind.PERSONA -> listOf(
        "Traveling bard & cartographer",
        "Street-smart starship mechanic",
        "Quiet occult detective",
        "Runaway apprentice mage",
    )
}

/**
 * Reusable AI Creator bottom sheet: lets the user prompt the AI OR tap Auto-Generate
 * to create a Character, Lorebook, Lore Entry, or Persona.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AiCreatorSheet(
    initialKind: AiCreateKind = AiCreateKind.CHARACTER,
    allowKindSwitch: Boolean = false,
    targetLorebook: Lorebook? = null,
    onDismiss: () -> Unit,
    onCreated: (AiCreatedItem) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var kind by remember(initialKind) { mutableStateOf(initialKind) }
    var prompt by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<AiCreatedItem?>(null) }

    fun generate(useIdea: String) {
        if (loading) return
        loading = true
        error = null
        preview = null
        scope.launch {
            runCatching {
                when (kind) {
                    AiCreateKind.CHARACTER -> AiCreatedItem.CreatedCharacter(AiCreator.generateCharacter(useIdea))
                    AiCreateKind.LOREBOOK -> AiCreatedItem.CreatedLorebook(AiCreator.generateLorebook(useIdea))
                    AiCreateKind.LORE_ENTRY -> {
                        val book = targetLorebook ?: Lorebook(name = "World")
                        AiCreatedItem.CreatedLoreEntry(AiCreator.generateLoreEntry(book, useIdea))
                    }
                    AiCreateKind.PERSONA -> AiCreatedItem.CreatedPersona(AiCreator.generatePersona(useIdea))
                }
            }.onSuccess { item ->
                loading = false
                preview = item
            }.onFailure { e ->
                loading = false
                error = e.message ?: "Generation failed"
            }
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (allowKindSwitch) "Create with AI" else "AI Generate ${kind.label}",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        "Describe an idea or tap Auto-Generate to let AI invent everything.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (allowKindSwitch) {
                Spacer(Modifier.height(12.dp))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(AiCreateKind.CHARACTER, AiCreateKind.LOREBOOK, AiCreateKind.PERSONA).forEach { k ->
                        FilterChip(
                            selected = kind == k,
                            onClick = { kind = k; preview = null; error = null },
                            label = { Text(k.label) },
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it },
                label = { Text("Your idea (optional)") },
                placeholder = { Text("Leave blank for a surprise, or describe traits, world, vibe...") },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                quickIdeas(kind).forEach { chip ->
                    AssistChip(
                        onClick = { prompt = chip },
                        label = { Text(chip, style = MaterialTheme.typography.labelSmall) },
                    )
                }
            }

            error?.let { err ->
                Spacer(Modifier.height(8.dp))
                Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }

            Spacer(Modifier.height(14.dp))
            AnimatedContent(targetState = Triple(loading, preview, prompt.isNotBlank()), label = "ai_create_state") { (isLoading, item, hasPrompt) ->
                when {
                    isLoading -> {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                TypingIndicator()
                                Spacer(Modifier.width(12.dp))
                                Text("Crafting your ${kind.label.lowercase()}...", style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                    item != null -> {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            AiPreviewCard(item)
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                                OutlinedButton(
                                    onClick = { generate(prompt) },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(14.dp),
                                ) {
                                    Icon(Icons.Default.Refresh, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Retry")
                                }
                                Button(
                                    onClick = { onCreated(item); onDismiss() },
                                    modifier = Modifier.weight(1.3f),
                                    shape = RoundedCornerShape(14.dp),
                                ) {
                                    Icon(Icons.Default.Check, null, Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Save & Use")
                                }
                            }
                        }
                    }
                    else -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = { generate("") },
                                modifier = Modifier.weight(1f).height(48.dp),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(Icons.Default.Casino, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Auto-Generate")
                            }
                            Button(
                                onClick = { generate(prompt) },
                                enabled = hasPrompt,
                                modifier = Modifier.weight(1f).height(48.dp),
                                shape = RoundedCornerShape(14.dp),
                            ) {
                                Icon(Icons.Default.AutoAwesome, null, Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("From Prompt")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AiPreviewCard(item: AiCreatedItem) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            when (item) {
                is AiCreatedItem.CreatedCharacter -> {
                    val c = item.character
                    Text(c.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                    if (c.tags.isNotEmpty()) {
                        Text(c.tags.joinToString(" • "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (c.description.isNotBlank()) {
                        Text(c.description, style = MaterialTheme.typography.bodySmall, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    }
                    if (c.firstMes.isNotBlank()) {
                        Text("Greeting: ${c.firstMes}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                }
                is AiCreatedItem.CreatedLorebook -> {
                    val lb = item.lorebook
                    Text("${lb.name} (${lb.entries.size} entries)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                    if (lb.description.isNotBlank()) {
                        Text(lb.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    lb.entries.take(4).forEach { e ->
                        Text("• ${e.comment}: ${e.content}", style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    if (lb.entries.size > 4) {
                        Text("+ ${lb.entries.size - 4} more entries", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
                is AiCreatedItem.CreatedLoreEntry -> {
                    val e = item.entry
                    Text(e.comment, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                    if (e.key.isNotEmpty()) {
                        Text("Keywords: ${e.key.joinToString(", ")}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(e.content, style = MaterialTheme.typography.bodySmall, maxLines = 5, overflow = TextOverflow.Ellipsis)
                }
                is AiCreatedItem.CreatedPersona -> {
                    val p = item.persona
                    Text(p.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                    Text(p.description, style = MaterialTheme.typography.bodySmall, maxLines = 5, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
