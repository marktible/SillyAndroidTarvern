package com.sillyandroid.tavern.ui.characters

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.sillyandroid.tavern.Services
import com.sillyandroid.tavern.data.ActivationStrategy
import com.sillyandroid.tavern.data.Group
import com.sillyandroid.tavern.ui.components.CharacterAvatar
import com.sillyandroid.tavern.ui.components.LabeledField
import com.sillyandroid.tavern.ui.components.SectionHeader
import com.sillyandroid.tavern.ui.components.SettingsCard
import com.sillyandroid.tavern.ui.components.SimpleTopBar
import com.sillyandroid.tavern.ui.components.SwitchRow
import com.sillyandroid.tavern.ui.components.toast
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun GroupEditorScreen(
    groupId: String?,
    onBack: () -> Unit,
    onSaved: (String) -> Unit,
) {
    val existing = remember(groupId) { groupId?.let { Services.repo.group(it) } }
    var draft by remember(groupId) { mutableStateOf(existing ?: Group()) }
    val characters by Services.repo.characters.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    fun save() {
        val name = draft.name.trim().ifBlank {
            draft.memberIds.mapNotNull { Services.repo.character(it)?.name }.take(3).joinToString(", ")
        }
        if (name.isBlank()) {
            ctx.toast("Enter a group name")
            return
        }
        if (draft.memberIds.isEmpty()) {
            ctx.toast("Select at least one character")
            return
        }
        val toSave = draft.copy(name = name)
        scope.launch {
            Services.repo.saveGroup(toSave)
            ctx.toast("Saved ${toSave.name}")
            onSaved(toSave.id)
        }
    }

    Scaffold(
        topBar = {
            SimpleTopBar(
                title = if (existing == null) "New Group Chat" else "Edit Group",
                onBack = onBack,
                actions = {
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
                .padding(bottom = 32.dp),
        ) {
            LabeledField(
                label = "Group Name",
                value = draft.name,
                onChange = { draft = draft.copy(name = it) },
                singleLine = true,
                placeholder = "e.g., Tavern Party",
            )

            SectionHeader("Reply Order")
            FlowRow(
                Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                listOf(
                    ActivationStrategy.NATURAL to "Natural (mentions & talkativeness)",
                    ActivationStrategy.LIST to "List order",
                    ActivationStrategy.MANUAL to "Manual",
                ).forEach { (st, label) ->
                    FilterChip(
                        selected = draft.strategy == st,
                        onClick = { draft = draft.copy(strategy = st) },
                        label = { Text(label) },
                    )
                }
            }

            Spacer(Modifier.height(8.dp))
            SettingsCard {
                SwitchRow(
                    title = "Allow self-responses",
                    subtitle = "Let the same character reply twice in a row",
                    checked = draft.allowSelfResponses,
                    onChange = { draft = draft.copy(allowSelfResponses = it) },
                )
            }

            SectionHeader("Members (${draft.memberIds.size} selected)")
            SettingsCard {
                if (characters.isEmpty()) {
                    Text(
                        "Create or import characters first.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                } else {
                    characters.sortedBy { it.name.lowercase() }.forEach { c ->
                        val selected = c.id in draft.memberIds
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    draft = draft.copy(
                                        memberIds = if (selected) draft.memberIds - c.id else draft.memberIds + c.id
                                    )
                                }
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CharacterAvatar(c.id, c.name, 40.dp, version = c.avatarVersion)
                            Spacer(Modifier.width(12.dp))
                            Text(c.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            Checkbox(checked = selected, onCheckedChange = { checked ->
                                draft = draft.copy(memberIds = if (checked) draft.memberIds + c.id else draft.memberIds - c.id)
                            })
                        }
                    }
                }
            }
        }
    }
}
