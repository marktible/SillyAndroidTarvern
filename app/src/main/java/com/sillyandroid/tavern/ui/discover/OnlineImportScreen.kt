package com.sillyandroid.tavern.ui.discover

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.sillyandroid.tavern.Services
import com.sillyandroid.tavern.api.BuiltinServer
import com.sillyandroid.tavern.api.OnlineImportResult
import com.sillyandroid.tavern.api.OnlineItem
import com.sillyandroid.tavern.api.OnlineNamespace
import com.sillyandroid.tavern.api.OnlineSort
import com.sillyandroid.tavern.data.CustomCatalogServer
import com.sillyandroid.tavern.ui.components.EmptyState
import com.sillyandroid.tavern.ui.components.SimpleTopBar
import com.sillyandroid.tavern.ui.theme.ShimmerCatalogCard
import com.sillyandroid.tavern.ui.theme.pressScale
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun OnlineImportScreen(
    initialTab: String = "characters",
    onBack: () -> Unit,
    onOpenChat: (String) -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val settings by Services.repo.settings.collectAsState()
    val customServers = settings.customCatalogServers

    // Active server selection (toggleable chips)
    var selectedServerId by remember { mutableStateOf(BuiltinServer.CHUB.id) }
    var showAddServerDialog by remember { mutableStateOf(false) }
    var showUrlImportSheet by remember { mutableStateOf(false) }

    // Direct URL importer state
    var urlInput by remember { mutableStateOf("") }
    var importingUrl by remember { mutableStateOf(false) }

    // Catalog browser state
    var namespace by remember(initialTab) {
        mutableStateOf(if (initialTab == "lorebooks") OnlineNamespace.LOREBOOKS else OnlineNamespace.CHARACTERS)
    }
    var searchInput by remember { mutableStateOf("") }
    var activeQuery by remember { mutableStateOf("") }
    var sort by remember { mutableStateOf(OnlineSort.TRENDING) }
    var includeNsfw by remember { mutableStateOf(false) }
    var page by remember { mutableIntStateOf(1) }
    var items by remember { mutableStateOf<List<OnlineItem>>(emptyList()) }
    var loadingList by remember { mutableStateOf(false) }
    var listError by remember { mutableStateOf<String?>(null) }
    var hasMore by remember { mutableStateOf(true) }

    var importingPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var importedPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var previewItem by remember { mutableStateOf<OnlineItem?>(null) }

    val selectedBuiltin = BuiltinServer.entries.firstOrNull { it.id == selectedServerId }
    val selectedCustom = customServers.firstOrNull { it.id == selectedServerId }
    val supportsLorebooks = selectedBuiltin?.supportsLorebooks ?: true

    LaunchedEffect(selectedServerId) {
        if (!supportsLorebooks && namespace == OnlineNamespace.LOREBOOKS) {
            namespace = OnlineNamespace.CHARACTERS
        }
    }

    suspend fun saveResult(result: OnlineImportResult) {
        when (result) {
            is OnlineImportResult.Card -> {
                val saved = Services.chats.saveImported(result.imported.character, result.imported.avatarPng, result.imported.embeddedBook)
                val extra = if (result.imported.embeddedBook != null && result.imported.embeddedBook.entries.isNotEmpty()) " (+ lorebook)" else ""
                val res = snackbar.showSnackbar(
                    message = "Imported ${saved.name}$extra",
                    actionLabel = "Chat",
                    duration = SnackbarDuration.Short,
                )
                if (res == SnackbarResult.ActionPerformed) {
                    onOpenChat(Services.chats.openCharacter(saved.id))
                }
            }
            is OnlineImportResult.Book -> {
                Services.repo.saveLorebook(result.lorebook)
                snackbar.showSnackbar("Imported lorebook \"${result.lorebook.name}\" (${result.lorebook.entries.size} entries)")
            }
            is OnlineImportResult.Preset -> {
                Services.repo.savePreset(result.preset)
                Services.repo.updateSettings { it.copy(activePresetId = result.preset.id) }
                snackbar.showSnackbar("Imported & activated preset \"${result.preset.name}\"")
            }
        }
    }

    fun runUrlImport() {
        val u = urlInput.trim()
        if (u.isEmpty() || importingUrl) return
        importingUrl = true
        scope.launch {
            runCatching { Services.online.importFromUrl(u) }
                .onSuccess { res ->
                    importingUrl = false
                    urlInput = ""
                    showUrlImportSheet = false
                    saveResult(res)
                }
                .onFailure { e ->
                    importingUrl = false
                    snackbar.showSnackbar(e.message ?: "Import failed")
                }
        }
    }

    fun loadCatalog(reset: Boolean) {
        val nextPage = if (reset) 1 else page + 1
        loadingList = true
        listError = null
        if (reset) items = emptyList()
        scope.launch {
            runCatching {
                Services.online.search(
                    serverId = selectedServerId,
                    customServers = customServers,
                    query = activeQuery,
                    namespace = namespace,
                    sort = sort,
                    nsfw = includeNsfw,
                    page = nextPage,
                )
            }.onSuccess { fetched ->
                loadingList = false
                page = nextPage
                items = if (reset) fetched else (items + fetched).distinctBy { it.fullPath }
                hasMore = fetched.size >= 18 && selectedCustom?.url?.endsWith(".json", true) != true
            }.onFailure { e ->
                loadingList = false
                listError = e.message ?: "Could not load catalog from server"
            }
        }
    }

    fun importCatalogItem(item: OnlineItem) {
        if (item.fullPath in importingPaths) return
        importingPaths = importingPaths + item.fullPath
        scope.launch {
            runCatching { Services.online.downloadItem(item) }
                .onSuccess { res ->
                    importingPaths = importingPaths - item.fullPath
                    importedPaths = importedPaths + item.fullPath
                    previewItem = null
                    saveResult(res)
                }
                .onFailure { e ->
                    importingPaths = importingPaths - item.fullPath
                    snackbar.showSnackbar("Failed to import ${item.name}: ${e.message}")
                }
        }
    }

    LaunchedEffect(selectedServerId, namespace, sort, includeNsfw, activeQuery, customServers.size) {
        loadCatalog(reset = true)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            SimpleTopBar(
                title = "Browse Online",
                onBack = onBack,
                actions = {
                    TextButton(onClick = { showUrlImportSheet = true }) {
                        Icon(Icons.Default.Link, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("URL")
                    }
                },
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // Server selector row (toggle easily between built-in servers or add your own!)
            item(key = "server_picker") {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        items(BuiltinServer.entries) { srv ->
                            FilterChip(
                                selected = selectedServerId == srv.id,
                                onClick = { selectedServerId = srv.id },
                                label = { Text(srv.label) },
                                leadingIcon = if (selectedServerId == srv.id) {
                                    { Icon(Icons.Default.Check, null, Modifier.size(16.dp)) }
                                } else null,
                            )
                        }
                        items(customServers, key = { it.id }) { srv ->
                            FilterChip(
                                selected = selectedServerId == srv.id,
                                onClick = { selectedServerId = srv.id },
                                label = { Text(srv.name.ifBlank { "Custom" }) },
                                trailingIcon = {
                                    Icon(
                                        Icons.Default.Close,
                                        "Remove server",
                                        Modifier.size(16.dp).clickable {
                                            scope.launch {
                                                Services.repo.updateSettings { s ->
                                                    s.copy(customCatalogServers = s.customCatalogServers.filterNot { it.id == srv.id })
                                                }
                                                if (selectedServerId == srv.id) selectedServerId = BuiltinServer.CHUB.id
                                            }
                                        },
                                    )
                                },
                            )
                        }
                        item(key = "add_server") {
                            AssistChip(
                                onClick = { showAddServerDialog = true },
                                label = { Text("Add Server") },
                                leadingIcon = { Icon(Icons.Default.Add, null, Modifier.size(16.dp)) },
                            )
                        }
                    }

                    if (supportsLorebooks) {
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                            OnlineNamespace.entries.forEachIndexed { idx, ns ->
                                SegmentedButton(
                                    selected = namespace == ns,
                                    onClick = { namespace = ns },
                                    shape = SegmentedButtonDefaults.itemShape(idx, OnlineNamespace.entries.size),
                                ) { Text(ns.label) }
                            }
                        }
                    }

                    OutlinedTextField(
                        value = searchInput,
                        onValueChange = { searchInput = it },
                        placeholder = {
                            val srvName = selectedBuiltin?.label ?: selectedCustom?.name ?: "server"
                            Text("Search ${namespace.label.lowercase()} on $srvName...")
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        leadingIcon = { Icon(Icons.Default.Search, null) },
                        trailingIcon = {
                            if (searchInput.isNotEmpty()) {
                                IconButton(onClick = { searchInput = ""; activeQuery = "" }) {
                                    Icon(Icons.Default.Close, "Clear")
                                }
                            }
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { activeQuery = searchInput.trim() }),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(OnlineSort.entries) { s ->
                            FilterChip(
                                selected = sort == s,
                                onClick = { sort = s },
                                label = { Text(s.label) },
                            )
                        }
                        item {
                            FilterChip(
                                selected = includeNsfw,
                                onClick = { includeNsfw = !includeNsfw },
                                label = { Text("NSFW") },
                            )
                        }
                    }
                }
            }

            // Loading / Error / Results
            if (loadingList && items.isEmpty()) {
                items(6, key = { "shimmer_$it" }) {
                    ShimmerCatalogCard()
                }
            } else if (listError != null && items.isEmpty()) {
                item(key = "error") {
                    EmptyState(
                        icon = Icons.Default.Public,
                        title = "Couldn't reach server",
                        text = listError!!,
                        action = {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(onClick = { loadCatalog(reset = true) }) { Text("Retry") }
                                if (selectedServerId == BuiltinServer.CHUB.id) {
                                    Button(onClick = { selectedServerId = BuiltinServer.WYVERN.id }) { Text("Try WyvernChat") }
                                }
                            }
                        },
                    )
                }
            } else if (items.isEmpty()) {
                item(key = "empty") {
                    EmptyState(
                        icon = Icons.Default.Search,
                        title = "No results found",
                        text = "Try different keywords, switch servers above, or import a direct URL.",
                    )
                }
            } else {
                items(items, key = { it.fullPath }) { item ->
                    val busy = item.fullPath in importingPaths
                    val done = item.fullPath in importedPaths
                    OnlineItemRow(
                        item = item,
                        importing = busy,
                        imported = done,
                        onClick = { previewItem = item },
                        onImport = { importCatalogItem(item) },
                        modifier = Modifier.animateItem(),
                    )
                }

                if (hasMore) {
                    item(key = "load_more") {
                        Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                            if (loadingList) CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 2.5.dp)
                            else OutlinedButton(onClick = { loadCatalog(reset = false) }) { Text("Load more") }
                        }
                    }
                }
            }
        }
    }

    // Paste URL modal sheet
    if (showUrlImportSheet) {
        ModalBottomSheet(onDismissRequest = { showUrlImportSheet = false }) {
            Column(
                Modifier
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Link, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Text("Import from URL", style = MaterialTheme.typography.titleLarge)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Paste a link from Chub.ai, Pygmalion, RisuRealm, AICharacterCards, JanitorAI, GitHub, or any direct .png / .json (cards, lorebooks, presets).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    placeholder = { Text("https://...") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    trailingIcon = {
                        if (urlInput.isNotEmpty()) {
                            IconButton(onClick = { urlInput = "" }) { Icon(Icons.Default.Close, "Clear") }
                        } else {
                            IconButton(onClick = {
                                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val clip = cm.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
                                if (clip.isNotBlank()) urlInput = clip.trim()
                            }) { Icon(Icons.Default.ContentPaste, "Paste") }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { runUrlImport() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = ::runUrlImport,
                    enabled = urlInput.isNotBlank() && !importingUrl,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    if (importingUrl) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text("Importing...")
                    } else {
                        Icon(Icons.Default.Download, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import")
                    }
                }
            }
        }
    }

    // Add Custom Server Dialog
    if (showAddServerDialog) {
        var name by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddServerDialog = false },
            title = { Text("Add Custom Server") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Add a Chub/Wyvern-compatible API base URL or a JSON catalog feed URL (including GitHub links).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Server Name") },
                        placeholder = { Text("e.g., My Catalog") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("Server / Feed URL") },
                        placeholder = { Text("https://example.com/catalog.json") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = url.isNotBlank(),
                    onClick = {
                        val srv = CustomCatalogServer(
                            name = name.trim().ifBlank { url.removePrefix("https://").removePrefix("http://").substringBefore('/') },
                            url = url.trim(),
                        )
                        scope.launch {
                            Services.repo.updateSettings { s -> s.copy(customCatalogServers = s.customCatalogServers + srv) }
                            selectedServerId = srv.id
                        }
                        showAddServerDialog = false
                    },
                ) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { showAddServerDialog = false }) { Text("Cancel") } },
        )
    }

    // Item Preview Sheet
    previewItem?.let { item ->
        val busy = item.fullPath in importingPaths
        val done = item.fullPath in importedPaths
        ModalBottomSheet(onDismissRequest = { previewItem = null }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                        if (item.avatarUrl.isNotBlank()) {
                            AsyncImage(
                                model = item.avatarUrl,
                                contentDescription = item.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(item.name, style = MaterialTheme.typography.titleLarge)
                        if (item.creator.isNotBlank()) {
                            Text("by @${item.creator}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            buildString {
                                if (item.tokens > 0) append("${item.tokens} ${if (item.namespace == OnlineNamespace.LOREBOOKS && item.sourceId == BuiltinServer.WYVERN.id) "entries" else "tokens"} • ")
                                if (item.starCount > 0) append("${item.starCount} ★")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (item.tagline.isNotBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Text(item.tagline, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                }
                if (item.description.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(item.description.trim(), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (item.topics.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        item.topics.take(12).forEach { tag ->
                            AssistChip(onClick = {}, label = { Text(tag, style = MaterialTheme.typography.labelSmall) })
                        }
                    }
                }

                Spacer(Modifier.height(16.dp))
                Button(
                    onClick = { importCatalogItem(item) },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    if (busy) {
                        CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                        Spacer(Modifier.width(8.dp))
                        Text("Importing...")
                    } else if (done) {
                        Icon(Icons.Default.Check, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import Again")
                    } else {
                        Icon(Icons.Default.Download, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import ${if (item.namespace == OnlineNamespace.LOREBOOKS) "Lorebook" else "Character"}")
                    }
                }
            }
        }
    }
}

@Composable
private fun OnlineItemRow(
    item: OnlineItem,
    importing: Boolean,
    imported: Boolean,
    onClick: () -> Unit,
    onImport: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier
            .pressScale(0.98f)
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(60.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                if (item.avatarUrl.isNotBlank()) {
                    AsyncImage(
                        model = item.avatarUrl,
                        contentDescription = item.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    Text(item.name.take(1).uppercase(), style = MaterialTheme.typography.titleLarge)
                }
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(item.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val summary = item.tagline.ifBlank { item.description }.replace('\n', ' ')
                if (summary.isNotBlank()) {
                    Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (item.creator.isNotBlank()) {
                        Text("@${item.creator}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.width(8.dp))
                    }
                    if (item.starCount > 0) {
                        Icon(Icons.Default.Star, null, Modifier.size(12.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(2.dp))
                        Text("${item.starCount}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (item.tokens > 0) {
                        val unit = if (item.namespace == OnlineNamespace.LOREBOOKS && item.sourceId == BuiltinServer.WYVERN.id) " entries" else "t"
                        Text(" • ${item.tokens}$unit", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Spacer(Modifier.width(6.dp))
            FilledTonalIconButton(onClick = onImport, enabled = !importing) {
                val btnState = when {
                    importing -> 1
                    imported -> 2
                    else -> 0
                }
                AnimatedContent(
                    targetState = btnState,
                    transitionSpec = {
                        (scaleIn(spring(dampingRatio = Spring.DampingRatioMediumBouncy), initialScale = 0.6f) + fadeIn(tween(150)))
                            .togetherWith(scaleOut(tween(100), targetScale = 0.6f) + fadeOut(tween(100)))
                    },
                    label = "import_btn",
                ) { st ->
                    when (st) {
                        1 -> CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                        2 -> Icon(Icons.Default.Check, "Imported", tint = MaterialTheme.colorScheme.primary)
                        else -> Icon(Icons.Default.Download, "Import")
                    }
                }
            }
        }
    }
}
