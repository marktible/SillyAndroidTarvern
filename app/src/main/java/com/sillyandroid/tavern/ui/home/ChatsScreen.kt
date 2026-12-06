package com.sillyandroid.tavern.ui.home

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sillyandroid.tavern.Services
import com.sillyandroid.tavern.data.ChatMeta
import com.sillyandroid.tavern.ui.components.CharacterAvatar
import com.sillyandroid.tavern.ui.components.ConfirmDialog
import com.sillyandroid.tavern.ui.components.EmptyState
import com.sillyandroid.tavern.ui.components.GroupAvatar
import com.sillyandroid.tavern.ui.components.TextInputDialog
import com.sillyandroid.tavern.ui.theme.pressScale
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ChatsScreen(
    onOpenChat: (String) -> Unit,
    onOpenConnections: () -> Unit,
    onGoToCharacters: () -> Unit,
) {
    val chats by Services.repo.chats.collectAsState()
    val characters by Services.repo.characters.collectAsState()
    val groups by Services.repo.groups.collectAsState()
    val connections by Services.repo.connections.collectAsState()
    val scope = rememberCoroutineScope()

    var searchOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var menuChat by remember { mutableStateOf<ChatMeta?>(null) }
    var renameChat by remember { mutableStateOf<ChatMeta?>(null) }
    var deleteChat by remember { mutableStateOf<ChatMeta?>(null) }

    val sorted = remember(chats, characters, groups, query) {
        val q = query.trim().lowercase()
        chats.sortedByDescending { it.updatedAt }.filter { meta ->
            if (q.isEmpty()) true
            else {
                val cName = characters.firstOrNull { it.id == meta.characterId }?.name.orEmpty()
                val gName = groups.firstOrNull { it.id == meta.groupId }?.name.orEmpty()
                meta.title.lowercase().contains(q) || cName.lowercase().contains(q) || gName.lowercase().contains(q) || meta.lastMessage.lowercase().contains(q)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (searchOpen) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = { Text("Search chats...") },
                            singleLine = true,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Text("Tavern", style = MaterialTheme.typography.headlineSmall)
                    }
                },
                actions = {
                    IconButton(onClick = {
                        searchOpen = !searchOpen
                        if (!searchOpen) query = ""
                    }) {
                        Icon(if (searchOpen) Icons.Default.Close else Icons.Default.Search, "Search")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            if (connections.isEmpty()) {
                item(key = "connect_banner") {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .clickable(onClick = onOpenConnections),
                    ) {
                        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Bolt, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Connect an AI provider", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "Add OpenAI, Claude, Gemini, OpenRouter, DeepSeek, Ollama, or KoboldCpp to start chatting.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            // Quick-start character row when library has characters
            if (characters.isNotEmpty() && query.isBlank()) {
                item(key = "quick_chars") {
                    Column(Modifier.padding(top = 8.dp, bottom = 6.dp)) {
                        Text(
                            "CHARACTERS",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            items(characters.sortedByDescending { it.fav }.take(12), key = { it.id }) { c ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .animateItem()
                                        .pressScale(0.94f)
                                        .width(66.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable {
                                            scope.launch { onOpenChat(Services.chats.openCharacter(c.id)) }
                                        }
                                        .padding(vertical = 4.dp),
                                ) {
                                    CharacterAvatar(c.id, c.name, 54.dp, version = c.avatarVersion)
                                    Spacer(Modifier.height(4.dp))
                                    Text(c.name, style = MaterialTheme.typography.labelSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }
                }
            }

            if (sorted.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        icon = Icons.Default.ChatBubbleOutline,
                        title = if (query.isBlank()) "No chats yet" else "No matching chats",
                        text = if (query.isBlank()) "Tap a character above or browse your library to begin a story." else "Try another search term.",
                        modifier = Modifier.padding(top = 36.dp),
                        action = if (query.isBlank()) {
                            { Button(onClick = onGoToCharacters) { Text("Browse Characters") } }
                        } else null,
                    )
                }
            } else {
                item(key = "recent_header") {
                    Text(
                        "RECENT CHATS",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    )
                }
                items(sorted, key = { it.id }) { meta ->
                    val char = characters.firstOrNull { it.id == meta.characterId }
                    val group = groups.firstOrNull { it.id == meta.groupId }
                    val displayName = char?.name ?: group?.name ?: meta.title.ifBlank { "Chat" }
                    val timeLabel = remember(meta.updatedAt) { formatRelativeTime(meta.updatedAt) }

                    Row(
                        Modifier
                            .animateItem()
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = { onOpenChat(meta.id) },
                                onLongClick = { menuChat = meta },
                            )
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (group != null) {
                            GroupAvatar(group.memberIds, 52.dp)
                        } else {
                            CharacterAvatar(char?.id, displayName, 52.dp, version = char?.avatarVersion ?: 0)
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(timeLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(
                                meta.lastMessage.ifBlank { "Empty chat" },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }

    menuChat?.let { meta ->
        ModalBottomSheet(onDismissRequest = { menuChat = null }) {
            Column(Modifier.padding(bottom = 24.dp)) {
                Text(meta.title.ifBlank { "Chat" }, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                Row(
                    Modifier.fillMaxWidth().clickable { menuChat = null; renameChat = meta }.padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.Edit, null)
                    Spacer(Modifier.width(16.dp))
                    Text("Rename chat", style = MaterialTheme.typography.bodyLarge)
                }
                Row(
                    Modifier.fillMaxWidth().clickable { menuChat = null; deleteChat = meta }.padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.Delete, null, tint = MaterialTheme.colorScheme.error)
                    Spacer(Modifier.width(16.dp))
                    Text("Delete chat", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }

    renameChat?.let { meta ->
        TextInputDialog(
            title = "Rename chat",
            initial = meta.title,
            confirmLabel = "Save",
            onDismiss = { renameChat = null },
            onConfirm = { title ->
                if (title.isNotBlank()) scope.launch { Services.repo.saveChatMeta(meta.copy(title = title.trim())) }
                renameChat = null
            },
        )
    }

    deleteChat?.let { meta ->
        ConfirmDialog(
            title = "Delete chat?",
            text = "This conversation will be permanently removed.",
            onDismiss = { deleteChat = null },
            onConfirm = { scope.launch { Services.repo.deleteChat(meta.id) } },
        )
    }
}

private fun formatRelativeTime(ts: Long): String {
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { timeInMillis = ts }
    return when {
        now.get(Calendar.YEAR) == then.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR) ->
            SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ts))
        now.get(Calendar.YEAR) == then.get(Calendar.YEAR) ->
            SimpleDateFormat("MMM d", Locale.getDefault()).format(Date(ts))
        else -> SimpleDateFormat("yyyy/MM/dd", Locale.getDefault()).format(Date(ts))
    }
}
