package com.sillyandroid.tavern.ui.discover

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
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
import com.sillyandroid.tavern.api.OnlineSearchOptions
import com.sillyandroid.tavern.api.OnlineSort
import com.sillyandroid.tavern.data.CustomCatalogServer
import com.sillyandroid.tavern.ui.components.EmptyState
import com.sillyandroid.tavern.ui.components.SimpleTopBar
import com.sillyandroid.tavern.ui.theme.ShimmerCatalogCard
import com.sillyandroid.tavern.ui.theme.pressScale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val QUICK_TAGS = listOf(
    "Fantasy", "Sci-Fi", "Anime", "RPG", "Romance", "Adventure",
    "Slice of Life", "Mystery", "OC", "Female", "Male", "Helper",
)

private enum class TokenFilter(val label: String, val min: Int, val max: Int) {
    ANY("Any Size", 0, 0),
    COMPACT("≤ 1K", 0, 1000),
    DETAILED("1K+", 1000, 0),
    DEEP("2K+", 2000, 0),
}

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

    // Active server selection (defaults to unified "All Sources" search!)
    var selectedServerId by remember { mutableStateOf(BuiltinServer.ALL.id) }
    var showAddServerDialog by remember { mutableStateOf(false) }
    var showUrlImportSheet by remember { mutableStateOf(false) }
    var showFiltersPanel by remember { mutableStateOf(false) }

    // Direct URL importer state
    var urlInput by remember { mutableStateOf("") }
    var importingUrl by remember { mutableStateOf(false) }

    // Catalog browser state
    var namespace by remember(initialTab) {
        mutableStateOf(
            when (initialTab) {
                "lorebooks" -> OnlineNamespace.LOREBOOKS
                "presets" -> OnlineNamespace.PRESETS
                else -> OnlineNamespace.CHARACTERS
            }
        )
    }
    var searchInput by remember { mutableStateOf("") }
    var activeQuery by remember { mutableStateOf("") }
    var recentQueries by remember { mutableStateOf<List<String>>(emptyList()) }
    var sort by remember { mutableStateOf(OnlineSort.TRENDING) }
    var includeNsfw by remember { mutableStateOf(false) }
    var selectedTags by remember { mutableStateOf<Set<String>>(emptySet()) }
    var excludeTagsInput by remember { mutableStateOf("") }
    var tokenFilter by remember { mutableStateOf(TokenFilter.ANY) }

    var page by remember { mutableIntStateOf(1) }
    var items by remember { mutableStateOf<List<OnlineItem>>(emptyList()) }
    var warnings by remember { mutableStateOf<List<String>>(emptyList()) }
    var loadingList by remember { mutableStateOf(false) }
    var listError by remember { mutableStateOf<String?>(null) }
    var hasMore by remember { mutableStateOf(true) }

    var importingPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var importedPaths by remember { mutableStateOf<Set<String>>(emptySet()) }
    var previewItem by remember { mutableStateOf<OnlineItem?>(null) }

    val selectedBuiltin = BuiltinServer.entries.firstOrNull { it.id == selectedServerId }
    val selectedCustom = customServers.firstOrNull { it.id == selectedServerId }
    val availableNamespaces = remember(selectedServerId) {
        selectedBuiltin?.supportedNamespaces?.toList()
            ?: listOf(OnlineNamespace.CHARACTERS, OnlineNamespace.LOREBOOKS)
    }

    val excludeTagList = remember(excludeTagsInput) {
        excludeTagsInput.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    }
    val activeFilterCount = selectedTags.size + excludeTagList.size +
        (if (tokenFilter != TokenFilter.ANY) 1 else 0) +
        (if (includeNsfw) 1 else 0)

    LaunchedEffect(selectedServerId) {
        if (namespace !in availableNamespaces && availableNamespaces.isNotEmpty()) {
            namespace = availableNamespaces.first()
        }
    }

    // Live debounced search as the user types
    LaunchedEffect(searchInput) {
        val trimmed = searchInput.trim()
        if (trimmed == activeQuery) return@LaunchedEffect
        delay(450)
        activeQuery = trimmed
        if (trimmed.length >= 2) {
            recentQueries = (listOf(trimmed) + recentQueries.filterNot { it.equals(trimmed, ignoreCase = true) }).take(6)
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
        if (reset) {
            items = emptyList()
            warnings = emptyList()
        }
        val opts = OnlineSearchOptions(
            query = activeQuery,
            namespace = namespace,
            sort = sort,
            nsfw = includeNsfw,
            includeTags = selectedTags.toList(),
            excludeTags = excludeTagList,
            minTokens = tokenFilter.min,
            maxTokens = tokenFilter.max,
            page = nextPage,
        )
        scope.launch {
            runCatching {
                Services.online.searchCatalog(
                    serverId = selectedServerId,
                    customServers = customServers,
                    options = opts,
                )
            }.onSuccess { result ->
                loadingList = false
                page = nextPage
                items = if (reset) result.items else (items + result.items).distinctBy { it.fullPath }
                warnings = result.warnings
                hasMore = result.hasMore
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

    LaunchedEffect(
        selectedServerId,
        namespace,
        sort,
        includeNsfw,
        activeQuery,
        selectedTags,
        excludeTagList,
        tokenFilter,
        customServers.size,
    ) {
        loadCatalog(reset = true)
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            SimpleTopBar(
                title = "Browse Online",
                onBack = onBack,
                actions = {
                    IconButton(onClick = { showFiltersPanel = !showFiltersPanel }) {
                        BadgedBox(
                            badge = {
                                if (activeFilterCount > 0) {
                                    Badge { Text("$activeFilterCount") }
                                }
                            }
                        ) {
                            Icon(
                                Icons.Default.Tune,
                                "Search Filters",
                                tint = if (showFiltersPanel || activeFilterCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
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
            // Server selector + Search + Filters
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
                                                if (selectedServerId == srv.id) selectedServerId = BuiltinServer.ALL.id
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

                    if (availableNamespaces.size > 1) {
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                            availableNamespaces.forEachIndexed { idx, ns ->
                                SegmentedButton(
                                    selected = namespace == ns,
                                    onClick = { namespace = ns },
                                    shape = SegmentedButtonDefaults.itemShape(idx, availableNamespaces.size),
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
                        keyboardActions = KeyboardActions(onSearch = {
                            val t = searchInput.trim()
                            activeQuery = t
                            if (t.length >= 2) {
                                recentQueries = (listOf(t) + recentQueries.filterNot { it.equals(t, ignoreCase = true) }).take(6)
                            }
                        }),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    // Recent search history chips when input is empty
                    if (searchInput.isBlank() && recentQueries.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(recentQueries) { q ->
                                AssistChip(
                                    onClick = { searchInput = q; activeQuery = q },
                                    label = { Text(q, style = MaterialTheme.typography.labelSmall) },
                                    leadingIcon = { Icon(Icons.Default.History, null, Modifier.size(14.dp)) },
                                )
                            }
                        }
                    }

                    // Sort + NSFW row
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

                    // Expandable Advanced Filters Drawer (Tags, Exclude Tags, Token Length)
                    AnimatedVisibility(
                        visible = showFiltersPanel,
                        enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                        exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut(),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Text("Tags & Filters", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                    if (activeFilterCount > 0) {
                                        TextButton(onClick = {
                                            selectedTags = emptySet()
                                            excludeTagsInput = ""
                                            tokenFilter = TokenFilter.ANY
                                            includeNsfw = false
                                        }) { Text("Reset") }
                                    }
                                }
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    QUICK_TAGS.forEach { tag ->
                                        val on = tag in selectedTags
                                        FilterChip(
                                            selected = on,
                                            onClick = {
                                                selectedTags = if (on) selectedTags - tag else selectedTags + tag
                                            },
                                            label = { Text(tag, style = MaterialTheme.typography.labelSmall) },
                                        )
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    TokenFilter.entries.forEach { tf ->
                                        FilterChip(
                                            selected = tokenFilter == tf,
                                            onClick = { tokenFilter = tf },
                                            label = { Text(tf.label, style = MaterialTheme.typography.labelSmall) },
                                        )
                                    }
                                }
                                OutlinedTextField(
                                    value = excludeTagsInput,
                                    onValueChange = { excludeTagsInput = it },
                                    label = { Text("Exclude tags (comma-separated)") },
                                    placeholder = { Text("e.g., gore, furry") },
                                    singleLine = true,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }

                    // Active tag chips summary when panel is collapsed
                    if (!showFiltersPanel && selectedTags.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(selectedTags.toList()) { tag ->
                                FilterChip(
                                    selected = true,
                                    onClick = { selectedTags = selectedTags - tag },
                                    label = { Text(tag, style = MaterialTheme.typography.labelSmall) },
                                    trailingIcon = { Icon(Icons.Default.Close, "Remove tag", Modifier.size(14.dp)) },
                                )
                            }
                        }
                    }

                    // Partial warnings in unified mode
                    if (warnings.isNotEmpty() && items.isNotEmpty()) {
                        Text(
                            "Note: ${warnings.joinToString(" • ")}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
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
                                if (selectedServerId != BuiltinServer.ALL.id) {
                                    Button(onClick = { selectedServerId = BuiltinServer.ALL.id }) { Text("Try All Sources") }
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
                        text = "Try different keywords, clear tag filters, switch servers above, or import a direct URL.",
                    )
                }
            } else {
                items(items, key = { it.fullPath }) { item ->
                    val busy = item.fullPath in importingPaths
                    val done = item.fullPath in importedPaths
                    OnlineItemRow(
                        item = item,
                        showSourceBadge = selectedServerId == BuiltinServer.ALL.id,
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
                    "Paste a link from Chub.ai, Pygmalion, RisuRealm, Perchance, JanitorAI, GitHub, or any direct .png / .charx / .json (cards, lorebooks, presets).",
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
                            Text(item.name.take(1).uppercase(), style = MaterialTheme.typography.headlineSmall)
                        }
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(item.name, style = MaterialTheme.typography.titleLarge)
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (item.creator.isNotBlank()) {
                                Text("by @${item.creator}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                            }
                            if (item.sourceLabel.isNotBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                ) {
                                    Text(
                                        item.sourceLabel,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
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
                            AssistChip(
                                onClick = {
                                    selectedTags = selectedTags + tag
                                    previewItem = null
                                },
                                label = { Text(tag, style = MaterialTheme.typography.labelSmall) },
                            )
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
                    val kindLabel = when (item.namespace) {
                        OnlineNamespace.LOREBOOKS -> "Lorebook"
                        OnlineNamespace.PRESETS -> "Preset"
                        OnlineNamespace.CHARACTERS -> "Character"
                    }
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
                        Text("Import $kindLabel")
                    }
                }
            }
        }
    }
}

@Composable
private fun OnlineItemRow(
    item: OnlineItem,
    showSourceBadge: Boolean,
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
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        item.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (showSourceBadge && item.sourceLabel.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                        ) {
                            Text(
                                item.sourceLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                    }
                }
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
