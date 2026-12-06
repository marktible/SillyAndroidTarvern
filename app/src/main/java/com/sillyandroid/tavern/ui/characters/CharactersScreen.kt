package com.sillyandroid.tavern.ui.characters

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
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
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sillyandroid.tavern.Services
import com.sillyandroid.tavern.data.CardIO
import com.sillyandroid.tavern.data.Character
import com.sillyandroid.tavern.data.Group
import com.sillyandroid.tavern.engine.AiCreateKind
import com.sillyandroid.tavern.engine.AiCreatedItem
import com.sillyandroid.tavern.ui.components.AiCreatorSheet
import com.sillyandroid.tavern.ui.components.CharacterAvatar
import com.sillyandroid.tavern.ui.components.ConfirmDialog
import com.sillyandroid.tavern.ui.components.EmptyState
import com.sillyandroid.tavern.ui.components.GroupAvatar
import com.sillyandroid.tavern.ui.components.fileName
import com.sillyandroid.tavern.ui.components.readBytes
import com.sillyandroid.tavern.ui.components.safeFileName
import com.sillyandroid.tavern.ui.components.toast
import com.sillyandroid.tavern.ui.components.writeBytes
import com.sillyandroid.tavern.ui.theme.pressScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun CharactersScreen(
    onOpenChat: (String) -> Unit,
    onOpenOnlineImport: () -> Unit,
    onNewCharacter: () -> Unit,
    onEditCharacter: (String) -> Unit,
    onNewGroup: () -> Unit,
    onEditGroup: (String) -> Unit,
) {
    val characters by Services.repo.characters.collectAsState()
    val groups by Services.repo.groups.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var tab by remember { mutableIntStateOf(0) } // 0 = Characters, 1 = Groups
    var searchOpen by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var favOnly by remember { mutableStateOf(false) }
    var selectedTag by remember { mutableStateOf<String?>(null) }

    var showAddSheet by remember { mutableStateOf(false) }
    var showAiCreator by remember { mutableStateOf(false) }
    var menuChar by remember { mutableStateOf<Character?>(null) }
    var menuGroup by remember { mutableStateOf<Group?>(null) }
    var deleteChar by remember { mutableStateOf<Character?>(null) }
    var deleteGroup by remember { mutableStateOf<Group?>(null) }
    var exportingChar by remember { mutableStateOf<Character?>(null) }
    var exportingJsonChar by remember { mutableStateOf<Character?>(null) }

    val importCardsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                var ok = 0
                var fail = 0
                for (uri in uris) {
                    val bytes = ctx.readBytes(uri)
                    if (bytes == null) { fail++; continue }
                    val name = ctx.fileName(uri)
                    runCatching {
                        val imported = withContext(Dispatchers.IO) { CardIO.importAny(bytes, name) }
                        Services.chats.saveImported(imported.character, imported.avatarPng, imported.embeddedBook)
                    }.onSuccess { ok++ }.onFailure { fail++ }
                }
                ctx.toast(
                    when {
                        ok > 0 && fail == 0 -> if (ok == 1) "Character imported" else "$ok characters imported"
                        ok > 0 -> "$ok imported, $fail failed"
                        else -> "Could not read character card"
                    }
                )
            }
        }
    }

    val exportPngLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        val ch = exportingChar
        exportingChar = null
        if (uri != null && ch != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    val av = Services.repo.avatarFile(ch.id).takeIf { it.exists() }?.readBytes()
                    val book = ch.lorebookIds.firstOrNull()?.let { Services.repo.lorebook(it) }
                    val png = CardIO.exportPng(ch, av, book)
                    ctx.writeBytes(uri, png)
                }
                ctx.toast(if (ok) "Card exported (.png)" else "Export failed")
            }
        }
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        val ch = exportingJsonChar
        exportingJsonChar = null
        if (uri != null && ch != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    val book = ch.lorebookIds.firstOrNull()?.let { Services.repo.lorebook(it) }
                    val json = CardIO.toV2Json(ch, book, v3 = true)
                    ctx.writeBytes(uri, json.toByteArray())
                }
                ctx.toast(if (ok) "Card exported (.json)" else "Export failed")
            }
        }
    }

    val allTags = remember(characters) {
        characters.flatMap { it.tags }.map { it.trim() }.filter { it.isNotEmpty() }.distinct().sorted()
    }

    val filteredChars = remember(characters, query, favOnly, selectedTag) {
        val q = query.trim().lowercase()
        characters.filter { c ->
            (!favOnly || c.fav) &&
                (selectedTag == null || c.tags.any { it.equals(selectedTag, ignoreCase = true) }) &&
                (q.isEmpty() || c.name.lowercase().contains(q) || c.tags.any { it.lowercase().contains(q) })
        }.sortedWith(compareByDescending<Character> { it.fav }.thenBy { it.name.lowercase() })
    }

    val filteredGroups = remember(groups, query, favOnly) {
        val q = query.trim().lowercase()
        groups.filter { g ->
            (!favOnly || g.fav) && (q.isEmpty() || g.name.lowercase().contains(q))
        }.sortedWith(compareByDescending<Group> { it.fav }.thenBy { it.name.lowercase() })
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (searchOpen) {
                        OutlinedTextField(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = { Text("Search library...") },
                            singleLine = true,
                            shape = RoundedCornerShape(24.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Text("Library", style = MaterialTheme.typography.headlineSmall)
                    }
                },
                actions = {
                    IconButton(onClick = { showAiCreator = true }) {
                        Icon(Icons.Default.AutoAwesome, "Create with AI", tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(onClick = onOpenOnlineImport) {
                        Icon(Icons.Default.Public, "Browse online", tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(onClick = { favOnly = !favOnly }) {
                        Icon(
                            if (favOnly) Icons.Default.Star else Icons.Default.StarBorder,
                            "Favorites",
                            tint = if (favOnly) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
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
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddSheet = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(Icons.Default.Add, "Add")
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            SingleChoiceSegmentedButtonRow(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                SegmentedButton(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                ) { Text("Characters (${characters.size})") }
                SegmentedButton(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                ) { Text("Groups (${groups.size})") }
            }

            if (tab == 0 && allTags.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(allTags) { tag ->
                        FilterChip(
                            selected = selectedTag == tag,
                            onClick = { selectedTag = if (selectedTag == tag) null else tag },
                            label = { Text(tag) },
                        )
                    }
                }
            }

            AnimatedContent(
                targetState = tab,
                transitionSpec = {
                    val dir = if (targetState > initialState) 1 else -1
                    (slideInHorizontally(tween(220, easing = FastOutSlowInEasing)) { dir * it / 5 } + fadeIn(tween(180)))
                        .togetherWith(slideOutHorizontally(tween(180, easing = FastOutSlowInEasing)) { -dir * it / 5 } + fadeOut(tween(140)))
                },
                modifier = Modifier.weight(1f),
                label = "library_tab",
            ) { currentTab ->
                if (currentTab == 0) {
                    if (filteredChars.isEmpty()) {
                        EmptyState(
                            icon = Icons.Default.PersonAdd,
                            title = if (characters.isEmpty()) "No characters yet" else "No matches",
                            text = if (characters.isEmpty()) "Import any SillyTavern PNG/JSON card or create your own." else "Try clearing your search or filters.",
                            modifier = Modifier.fillMaxSize(),
                            action = if (characters.isEmpty()) {
                                { Button(onClick = { importCardsLauncher.launch(arrayOf("image/png", "application/json", "*/*")) }) { Text("Import Card") } }
                            } else null,
                        )
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 156.dp),
                            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 88.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(filteredChars, key = { it.id }) { c ->
                                CharacterCardTile(
                                    character = c,
                                    onClick = { scope.launch { onOpenChat(Services.chats.openCharacter(c.id)) } },
                                    onMenu = { menuChar = c },
                                    onToggleFav = { scope.launch { Services.repo.saveCharacter(c.copy(fav = !c.fav)) } },
                                    modifier = Modifier.animateItem(
                                        fadeInSpec = tween(220),
                                        fadeOutSpec = tween(160),
                                        placementSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow),
                                    ),
                                )
                            }
                        }
                    }
                } else {
                    if (filteredGroups.isEmpty()) {
                        EmptyState(
                            icon = Icons.Default.Group,
                            title = if (groups.isEmpty()) "No group chats" else "No matching groups",
                            text = "Bring multiple characters together in the same room with Natural, List, or Manual turn order.",
                            modifier = Modifier.fillMaxSize(),
                            action = if (groups.isEmpty()) {
                                { Button(onClick = onNewGroup) { Text("Create Group") } }
                            } else null,
                        )
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            items(filteredGroups, key = { it.id }) { g ->
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier
                                        .animateItem()
                                        .pressScale(0.98f)
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(18.dp))
                                        .combinedClickable(
                                            onClick = { scope.launch { onOpenChat(Services.chats.openGroup(g.id)) } },
                                            onLongClick = { menuGroup = g },
                                        ),
                                ) {
                                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                        GroupAvatar(g.memberIds, 52.dp)
                                        Spacer(Modifier.width(14.dp))
                                        Column(Modifier.weight(1f)) {
                                            Text(g.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            val memberNames = g.memberIds.mapNotNull { Services.repo.character(it)?.name }.joinToString(", ")
                                            Text(
                                                memberNames.ifBlank { "${g.memberIds.size} members" },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        IconButton(onClick = { menuGroup = g }) {
                                            Icon(Icons.Default.MoreVert, "More")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddSheet) {
        ModalBottomSheet(onDismissRequest = { showAddSheet = false }) {
            Column(Modifier.navigationBarsPadding().padding(bottom = 20.dp)) {
                Text("Add to Library", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                ActionSheetItem(Icons.Default.AutoAwesome, "Generate with AI", "Let AI create a character, lorebook, or persona for you") {
                    showAddSheet = false
                    showAiCreator = true
                }
                ActionSheetItem(Icons.Default.Public, "Browse Online / Import URL", "Chub.ai, WyvernChat, RisuRealm, custom servers & direct links") {
                    showAddSheet = false
                    onOpenOnlineImport()
                }
                ActionSheetItem(Icons.Default.Download, "Import Local Card", "PNG (V2/V3) or JSON character files from device") {
                    showAddSheet = false
                    importCardsLauncher.launch(arrayOf("image/png", "application/json", "*/*"))
                }
                ActionSheetItem(Icons.Default.PersonAdd, "Create Character", "Build a character from scratch") {
                    showAddSheet = false
                    onNewCharacter()
                }
                ActionSheetItem(Icons.Default.GroupAdd, "Create Group Chat", "Chat with multiple characters at once") {
                    showAddSheet = false
                    onNewGroup()
                }
            }
        }
    }

    if (showAiCreator) {
        AiCreatorSheet(
            initialKind = AiCreateKind.CHARACTER,
            allowKindSwitch = true,
            onDismiss = { showAiCreator = false },
            onCreated = { created ->
                scope.launch {
                    when (created) {
                        is AiCreatedItem.CreatedCharacter -> {
                            Services.repo.saveCharacter(created.character)
                            ctx.toast("Created ${created.character.name}")
                            onOpenChat(Services.chats.openCharacter(created.character.id))
                        }
                        is AiCreatedItem.CreatedLorebook -> {
                            Services.repo.saveLorebook(created.lorebook)
                            ctx.toast("Created lorebook \"${created.lorebook.name}\" (${created.lorebook.entries.size} entries)")
                        }
                        is AiCreatedItem.CreatedPersona -> {
                            Services.repo.savePersona(created.persona)
                            ctx.toast("Created persona \"${created.persona.name}\"")
                        }
                        is AiCreatedItem.CreatedLoreEntry -> Unit
                    }
                }
            },
        )
    }

    menuChar?.let { ch ->
        ModalBottomSheet(onDismissRequest = { menuChar = null }) {
            Column(Modifier.navigationBarsPadding().padding(bottom = 20.dp)) {
                Text(ch.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                ActionSheetItem(Icons.Default.ChatBubbleOutline, "Start New Chat") {
                    menuChar = null
                    scope.launch { onOpenChat(Services.chats.newCharacterChat(ch.id)) }
                }
                ActionSheetItem(Icons.Default.Edit, "Edit Character Card") {
                    menuChar = null
                    onEditCharacter(ch.id)
                }
                ActionSheetItem(Icons.Default.ContentCopy, "Duplicate") {
                    menuChar = null
                    scope.launch {
                        Services.chats.duplicateCharacter(ch)
                        ctx.toast("Duplicated ${ch.name}")
                    }
                }
                ActionSheetItem(Icons.Default.Upload, "Export Card (.png)", "SillyTavern V2/V3 PNG with embedded lorebook") {
                    menuChar = null
                    exportingChar = ch
                    exportPngLauncher.launch("${safeFileName(ch.name)}.png")
                }
                ActionSheetItem(Icons.Default.Upload, "Export Card (.json)") {
                    menuChar = null
                    exportingJsonChar = ch
                    exportJsonLauncher.launch("${safeFileName(ch.name)}.json")
                }
                ActionSheetItem(Icons.Default.Delete, "Delete Character", destructive = true) {
                    menuChar = null
                    deleteChar = ch
                }
            }
        }
    }

    menuGroup?.let { g ->
        ModalBottomSheet(onDismissRequest = { menuGroup = null }) {
            Column(Modifier.navigationBarsPadding().padding(bottom = 20.dp)) {
                Text(g.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                ActionSheetItem(Icons.Default.ChatBubbleOutline, "Start New Group Chat") {
                    menuGroup = null
                    scope.launch { onOpenChat(Services.chats.newGroupChat(g.id)) }
                }
                ActionSheetItem(Icons.Default.Edit, "Edit Group") {
                    menuGroup = null
                    onEditGroup(g.id)
                }
                ActionSheetItem(Icons.Default.Delete, "Delete Group", destructive = true) {
                    menuGroup = null
                    deleteGroup = g
                }
            }
        }
    }

    deleteChar?.let { ch ->
        ConfirmDialog(
            title = "Delete ${ch.name}?",
            text = "This removes the character and all of their chats.",
            onDismiss = { deleteChar = null },
            onConfirm = { scope.launch { Services.repo.deleteCharacter(ch.id) } },
        )
    }

    deleteGroup?.let { g ->
        ConfirmDialog(
            title = "Delete ${g.name}?",
            text = "This removes the group and its chats. Member characters are kept.",
            onDismiss = { deleteGroup = null },
            onConfirm = { scope.launch { Services.repo.deleteGroup(g.id) } },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CharacterCardTile(
    character: Character,
    onClick: () -> Unit,
    onMenu: () -> Unit,
    onToggleFav: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val starScale by animateFloatAsState(
        targetValue = if (character.fav) 1.15f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "fav_star",
    )
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier
            .pressScale(0.96f)
            .fillMaxWidth()
            .aspectRatio(0.76f)
            .clip(RoundedCornerShape(18.dp))
            .combinedClickable(onClick = onClick, onLongClick = onMenu),
    ) {
        Box(Modifier.fillMaxSize()) {
            CharacterAvatar(
                characterId = character.id,
                name = character.name,
                size = 220.dp,
                shape = RoundedCornerShape(0.dp),
                version = character.avatarVersion,
                modifier = Modifier.fillMaxSize(),
            )
            // Top bar overlay
            Row(
                Modifier.fillMaxWidth().padding(6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.42f))
                        .clickable(onClick = onToggleFav),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (character.fav) Icons.Default.Star else Icons.Default.StarBorder,
                        "Favorite",
                        tint = if (character.fav) Color(0xFFE8B86B) else Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(18.dp).scale(starScale),
                    )
                }
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.42f))
                        .clickable(onClick = onMenu),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Default.MoreVert, "Menu", tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
            // Bottom scrim + name
            Box(
                Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.82f))))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                Column {
                    Text(
                        character.name.ifBlank { "Unnamed" },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (character.tags.isNotEmpty()) {
                        Text(
                            character.tags.take(3).joinToString(" • "),
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.72f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionSheetItem(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val tint = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = tint)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = tint)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
