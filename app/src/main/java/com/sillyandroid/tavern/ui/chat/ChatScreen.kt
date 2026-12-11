package com.sillyandroid.tavern.ui.chat

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.sillyandroid.tavern.Services
import com.sillyandroid.tavern.data.ChatStyle
import com.sillyandroid.tavern.data.ImageGenTriggerMode
import com.sillyandroid.tavern.data.Message
import com.sillyandroid.tavern.imagegen.ImageGenCatalog
import com.sillyandroid.tavern.engine.Tokens
import com.sillyandroid.tavern.ui.components.CharacterAvatar
import com.sillyandroid.tavern.ui.components.GroupAvatar
import com.sillyandroid.tavern.ui.components.MessageFormatter
import com.sillyandroid.tavern.ui.components.PersonaAvatar
import com.sillyandroid.tavern.ui.components.TextInputDialog
import com.sillyandroid.tavern.ui.components.readBytes
import com.sillyandroid.tavern.ui.components.safeFileName
import com.sillyandroid.tavern.ui.components.toast
import com.sillyandroid.tavern.ui.components.writeBytes
import com.sillyandroid.tavern.ui.theme.LocalAppearance
import com.sillyandroid.tavern.ui.theme.PulseDot
import com.sillyandroid.tavern.ui.theme.TypingIndicator
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChatScreen(
    chatId: String,
    onBack: () -> Unit,
    onOpenChat: (String) -> Unit,
    onEditCharacter: (String) -> Unit,
    onEditGroup: (String) -> Unit,
    onOpenConnections: () -> Unit,
    onOpenPresets: () -> Unit,
    onOpenImageGen: () -> Unit,
    vm: ChatViewModel = viewModel(),
) {
    LaunchedEffect(chatId) { vm.load(chatId) }

    val state by vm.state.collectAsState()
    val settings by Services.repo.settings.collectAsState()
    val connections by Services.repo.connections.collectAsState()
    val imageGenProgress by Services.imageGen.progress.collectAsState()
    val appearance = LocalAppearance.current
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val listState = rememberLazyListState()

    val activeConn = connections.firstOrNull { it.id == settings.activeConnectionId }
    val persona = remember(state.meta?.personaId, settings.defaultPersonaId) { Services.chats.personaFor(state.meta) }

    var showQuickBar by remember { mutableStateOf(false) }
    var showToolsSheet by remember { mutableStateOf(false) }
    var showQuickSamplers by remember { mutableStateOf(false) }
    var showSummarySheet by remember { mutableStateOf(false) }
    var showAuthorNote by remember { mutableStateOf(false) }
    var showChatHistory by remember { mutableStateOf(false) }
    var showPromptInspector by remember { mutableStateOf(false) }
    var showNarratorDialog by remember { mutableStateOf(false) }
    var showImagineSheet by remember { mutableStateOf(false) }
    var viewingImageMessage by remember { mutableStateOf<Message?>(null) }
    var activeMessageForMenu by remember { mutableStateOf<Pair<Int, Message>?>(null) }
    var editingMessage by remember { mutableStateOf<Message?>(null) }

    val exportJsonlLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/x-jsonlines")) { uri ->
        if (uri != null) {
            val content = vm.exportChatJsonl()
            if (content != null && ctx.writeBytes(uri, content.toByteArray())) ctx.toast("Chat exported")
            else ctx.toast("Export failed")
        }
    }
    val importJsonlLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val bytes = ctx.readBytes(uri)
            if (bytes != null) {
                vm.importChatJsonl(String(bytes, Charsets.UTF_8)) { newId ->
                    ctx.toast("Chat imported")
                    onOpenChat(newId)
                }
            }
        }
    }

    LaunchedEffect(state.statusHint) {
        state.statusHint?.let {
            snackbar.showSnackbar(it)
            vm.clearStatusHint()
        }
    }

    // Smoothly scroll when new messages arrive; instant follow while streaming
    LaunchedEffect(state.messages.size) {
        if (state.messages.isNotEmpty()) {
            listState.animateScrollToItem(state.messages.lastIndex)
        }
    }
    val lastTextLen = state.messages.lastOrNull()?.text?.length ?: 0
    LaunchedEffect(lastTextLen) {
        if (state.isGenerating && state.messages.isNotEmpty()) {
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            if (lastVisible >= state.messages.lastIndex - 2) {
                listState.scrollToItem(state.messages.lastIndex)
            }
        }
    }

    val title = state.character?.name ?: state.group?.name ?: state.meta?.title ?: "Chat"
    val subtitle = when {
        activeConn == null -> "Tap to connect an API"
        state.isGenerating -> if (state.isImpersonating) "Writing as ${persona.name}..." else "Thinking..."
        state.isSummarizing -> "Updating story memory..."
        state.group != null -> "${state.groupMembers.size} members • ${activeConn.model.substringAfterLast('/')}"
        else -> activeConn.model.substringAfterLast('/').ifBlank { activeConn.provider.label }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                },
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable {
                            when {
                                activeConn == null -> onOpenConnections()
                                state.character != null -> onEditCharacter(state.character!!.id)
                                state.group != null -> onEditGroup(state.group!!.id)
                            }
                        },
                    ) {
                        if (state.group != null) {
                            GroupAvatar(state.group!!.memberIds, 36.dp)
                        } else {
                            CharacterAvatar(state.character?.id, title, 36.dp, version = state.character?.avatarVersion ?: 0)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (state.isGenerating || state.isSummarizing) {
                                    PulseDot(size = 6.dp)
                                    Spacer(Modifier.width(6.dp))
                                }
                                Text(
                                    subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (activeConn == null || state.isGenerating || state.isSummarizing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { showImagineSheet = true }) {
                        Icon(
                            Icons.Default.Image,
                            "Local Image Gen",
                            tint = if (settings.imageGen.enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    IconButton(onClick = { showQuickSamplers = true }) {
                        Icon(Icons.Default.Tune, "Quick Samplers")
                    }
                    IconButton(onClick = { showToolsSheet = true }) {
                        Icon(Icons.Default.MoreVert, "Chat Tools")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
        ) {
            AnimatedVisibility(
                visible = state.isGenerating,
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(220)),
            ) {
                LinearProgressIndicator(Modifier.fillMaxWidth().height(2.dp))
            }

            // Local image generation live progress banner
            AnimatedVisibility(
                visible = imageGenProgress.active,
                enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut(),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                ) {
                    Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Image, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "Local Image: ${imageGenProgress.stage}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "Stop",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.clickable { vm.cancelImageGeneration() }.padding(horizontal = 6.dp),
                            )
                        }
                        if (imageGenProgress.totalSteps > 0 && imageGenProgress.step > 0) {
                            LinearProgressIndicator(
                                progress = { imageGenProgress.fraction },
                                modifier = Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)),
                            )
                        } else {
                            LinearProgressIndicator(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)))
                        }
                    }
                }
            }

            // Error banner
            AnimatedVisibility(
                visible = state.error != null,
                enter = expandVertically(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut(),
            ) {
                state.error?.let { err ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Warning, null, tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.weight(1f))
                            if (activeConn == null) {
                                Text(
                                    "Connect",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable { vm.clearError(); onOpenConnections() }.padding(horizontal = 8.dp),
                                )
                            }
                            IconButton(onClick = { vm.clearError() }, modifier = Modifier.size(28.dp)) {
                                Icon(Icons.Default.Close, "Dismiss", tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }

            // Messages list
            val formatterColors = MessageFormatter.Colors(
                quote = Color(appearance.quoteColor),
                italic = Color(appearance.italicColor),
                codeBg = MaterialTheme.colorScheme.surfaceContainerHighest,
                heading = MaterialTheme.colorScheme.primary,
            )

            val sumCfg = settings.extensions.summary
            val compactBoundaryMsgId = remember(state.messages, state.meta?.summary, sumCfg.enabled, sumCfg.compactHistory) {
                val sum = state.meta?.summary
                if (sumCfg.enabled && sumCfg.compactHistory && sum != null && sum.content.isNotBlank() && sum.summarizedUpTo > 0) {
                    val visible = state.messages.filter { !it.hidden && it.text.isNotBlank() }
                    visible.getOrNull(sum.summarizedUpTo - 1)?.id
                } else null
            }

            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(if (appearance.chatStyle == ChatStyle.BUBBLES) 10.dp else 4.dp),
            ) {
                itemsIndexed(state.messages, key = { _, m -> m.id }) { index, msg ->
                    val isLast = index == state.messages.lastIndex
                    val isStreaming = state.isGenerating && state.streamingMessageId == msg.id
                    val canSwipe = !msg.isUser && !msg.isNarrator && (msg.swipes.size > 1 || (isLast && !state.isGenerating))
                    Column(
                        modifier = Modifier.animateItem(
                            fadeInSpec = tween(220),
                            fadeOutSpec = tween(160),
                            placementSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                        ),
                    ) {
                        MessageRow(
                            msg = msg,
                            index = index,
                            isLast = isLast,
                            isStreaming = isStreaming,
                            canSwipe = canSwipe,
                            canGenerateNextSwipe = isLast && !msg.isUser && !msg.isNarrator && !state.isGenerating,
                            personaId = persona.id,
                            personaAvatarVersion = persona.avatarVersion,
                            charAvatarVersion = state.character?.takeIf { it.id == msg.characterId }?.avatarVersion
                                ?: state.groupMembers.firstOrNull { it.id == msg.characterId }?.avatarVersion ?: 0,
                            formatterColors = formatterColors,
                            onLongPress = { activeMessageForMenu = index to msg },
                            onSwipe = { target -> vm.swipeTo(msg.id, target) },
                            onOpenImage = { viewingImageMessage = msg },
                        )
                        if (msg.id == compactBoundaryMsgId) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(top = 12.dp, bottom = 4.dp)
                                    .clickable { showSummarySheet = true },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                                ) {
                                    Row(
                                        Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(
                                            Icons.Default.Psychology,
                                            null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text(
                                            "Compacted into Story Memory above",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                                HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                            }
                        }
                    }
                }
            }

            // Group member speaker bar
            if (state.group != null && state.groupMembers.isNotEmpty()) {
                val disabled = state.group!!.disabledMemberIds
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(state.groupMembers, key = { it.id }) { member ->
                        val muted = member.id in disabled
                        FilterChip(
                            selected = !muted,
                            onClick = {
                                if (!muted && !state.isGenerating) vm.triggerSpeaker(member.id)
                                else if (muted) vm.toggleGroupMemberMute(member.id)
                            },
                            label = {
                                Text(
                                    if (muted) "${member.name} (muted)" else member.name,
                                    maxLines = 1,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            },
                            leadingIcon = {
                                CharacterAvatar(member.id, member.name, 20.dp, version = member.avatarVersion)
                            },
                        )
                    }
                }
            }

            // Quick Replies bar (when Quick Replies extension is enabled)
            val enabledQuickReplies = remember(settings.extensions) {
                if (settings.extensions.quickRepliesEnabled) settings.extensions.quickReplies.filter { it.enabled && it.label.isNotBlank() }
                else emptyList()
            }
            if (enabledQuickReplies.isNotEmpty() && !showQuickBar) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(enabledQuickReplies, key = { it.id }) { qr ->
                        AssistChip(
                            onClick = { vm.triggerQuickReply(qr) },
                            enabled = !state.isGenerating || !qr.autoSend,
                            label = { Text(qr.label, style = MaterialTheme.typography.labelMedium) },
                        )
                    }
                }
            }

            // Expandable quick actions grid (zero-scroll 3x2)
            AnimatedVisibility(
                visible = showQuickBar,
                enter = expandVertically(spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMedium)) + fadeIn(tween(160)),
                exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut(tween(120)),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    val noteActive = state.meta?.authorNote?.content?.isNotBlank() == true
                    val memoryActive = state.meta?.summary?.content?.isNotBlank() == true
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            QuickActionTile(
                                icon = Icons.Default.FastForward,
                                label = "Continue",
                                enabled = !state.isGenerating && state.messages.isNotEmpty(),
                                onClick = { showQuickBar = false; vm.continueLast() },
                                modifier = Modifier.weight(1f),
                            )
                            QuickActionTile(
                                icon = Icons.Default.Refresh,
                                label = "Regenerate",
                                enabled = !state.isGenerating && state.messages.isNotEmpty(),
                                onClick = { showQuickBar = false; vm.regenerateLast() },
                                modifier = Modifier.weight(1f),
                            )
                            QuickActionTile(
                                icon = Icons.Default.AutoAwesome,
                                label = "Impersonate",
                                enabled = !state.isGenerating,
                                onClick = { showQuickBar = false; vm.impersonate() },
                                modifier = Modifier.weight(1f),
                            )
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            QuickActionTile(
                                icon = Icons.Default.Psychology,
                                label = if (memoryActive) "Memory •" else "Memory",
                                highlighted = memoryActive,
                                onClick = { showQuickBar = false; showSummarySheet = true },
                                modifier = Modifier.weight(1f),
                            )
                            QuickActionTile(
                                icon = Icons.Default.EditNote,
                                label = if (noteActive) "Note •" else "Author's Note",
                                highlighted = noteActive,
                                onClick = { showQuickBar = false; showAuthorNote = true },
                                modifier = Modifier.weight(1f),
                            )
                            QuickActionTile(
                                icon = Icons.Default.Image,
                                label = if (settings.imageGen.enabled && settings.imageGen.triggerMode != ImageGenTriggerMode.MANUAL) "Imagine •" else "Imagine",
                                highlighted = settings.imageGen.enabled,
                                onClick = { showQuickBar = false; showImagineSheet = true },
                                modifier = Modifier.weight(1f),
                            )
                            QuickActionTile(
                                icon = Icons.Default.Person,
                                label = "Narrator",
                                onClick = { showQuickBar = false; showNarratorDialog = true },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            // Composer
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                tonalElevation = 2.dp,
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Bottom,
                ) {
                    val plusRotation by animateFloatAsState(
                        targetValue = if (showQuickBar) 45f else 0f,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                        label = "plus_rot",
                    )
                    IconButton(onClick = { showQuickBar = !showQuickBar }) {
                        Icon(
                            Icons.Default.Add,
                            "Actions",
                            tint = if (showQuickBar) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.rotate(plusRotation),
                        )
                    }
                    OutlinedTextField(
                        value = state.composer,
                        onValueChange = { vm.updateComposer(it) },
                        placeholder = {
                            Text(
                                if (state.isImpersonating) "Writing as ${persona.name}..."
                                else "Message $title...",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        maxLines = 5,
                        shape = RoundedCornerShape(24.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                            focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                            unfocusedBorderColor = Color.Transparent,
                        ),
                        keyboardOptions = if (appearance.enterToSend) KeyboardOptions(imeAction = ImeAction.Send) else KeyboardOptions.Default,
                        keyboardActions = KeyboardActions(onSend = { if (appearance.enterToSend) vm.send() }),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(6.dp))
                    AnimatedContent(
                        targetState = state.isGenerating,
                        transitionSpec = {
                            (scaleIn(spring(dampingRatio = Spring.DampingRatioMediumBouncy), initialScale = 0.75f) + fadeIn(tween(140)))
                                .togetherWith(scaleOut(tween(110), targetScale = 0.75f) + fadeOut(tween(110)))
                        },
                        label = "send_stop_btn",
                    ) { generating ->
                        if (generating) {
                            FilledIconButton(
                                onClick = { vm.stopGeneration() },
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer,
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer,
                                ),
                            ) {
                                Icon(Icons.Default.Stop, "Stop")
                            }
                        } else {
                            FilledIconButton(
                                onClick = { vm.send() },
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                ),
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Send, "Send")
                            }
                        }
                    }
                }
            }
        }
    }

    /* ------------------------------------------------------------------ Sheets & Dialogs */

    activeMessageForMenu?.let { (idx, msg) ->
        MessageActionSheet(
            message = msg,
            isLast = idx == state.messages.lastIndex,
            onDismiss = { activeMessageForMenu = null },
            onEdit = { activeMessageForMenu = null; editingMessage = msg },
            onCopy = {
                val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Message", msg.text))
                ctx.toast("Copied")
                activeMessageForMenu = null
            },
            onIllustrate = {
                activeMessageForMenu = null
                vm.generateImageForMessage(msg.id)
            },
            onRemoveImage = if (msg.imagePath.isNotBlank()) {
                {
                    activeMessageForMenu = null
                    vm.removeMessageImage(msg.id)
                }
            } else null,
            onRegenerate = { activeMessageForMenu = null; vm.regenerateLast() },
            onContinue = { activeMessageForMenu = null; vm.continueLast() },
            onBranch = {
                activeMessageForMenu = null
                scope.launch {
                    val newId = Services.chats.branch(chatId, idx)
                    ctx.toast("Branched to new chat")
                    onOpenChat(newId)
                }
            },
            onToggleHide = { activeMessageForMenu = null; vm.toggleHidden(msg.id) },
            onDeleteSwipe = { activeMessageForMenu = null; vm.deleteSwipe(msg.id) },
            onDelete = { activeMessageForMenu = null; vm.deleteMessage(msg.id) },
            onDeleteFromHere = { activeMessageForMenu = null; vm.deleteFromHere(msg.id) },
        )
    }

    editingMessage?.let { msg ->
        TextInputDialog(
            title = "Edit message",
            initial = msg.text,
            singleLine = false,
            confirmLabel = "Save",
            onDismiss = { editingMessage = null },
            onConfirm = { newText -> vm.editMessage(msg.id, newText); editingMessage = null },
        )
    }

    if (showNarratorDialog) {
        TextInputDialog(
            title = "Narrator / System Message",
            label = "Story event or narration",
            singleLine = false,
            confirmLabel = "Insert",
            onDismiss = { showNarratorDialog = false },
            onConfirm = { txt -> vm.addNarratorMessage(txt); showNarratorDialog = false },
        )
    }

    if (showToolsSheet && state.meta != null) {
        ChatToolsSheet(
            state = state,
            onDismiss = { showToolsSheet = false },
            onSummary = { showToolsSheet = false; showSummarySheet = true },
            onImageGenSettings = { showToolsSheet = false; onOpenImageGen() },
            onAuthorNote = { showToolsSheet = false; showAuthorNote = true },
            onChatHistory = { showToolsSheet = false; showChatHistory = true },
            onNewChat = {
                showToolsSheet = false
                scope.launch {
                    val newId = when {
                        state.character != null -> Services.chats.newCharacterChat(state.character!!.id)
                        state.group != null -> Services.chats.newGroupChat(state.group!!.id)
                        else -> null
                    }
                    if (newId != null) onOpenChat(newId)
                }
            },
            onInspectPrompt = {
                showToolsSheet = false
                vm.inspectCurrentPrompt()
                showPromptInspector = true
            },
            onLockPersona = { pid -> vm.lockPersona(pid) },
            onUpdateScenario = { vm.updateScenarioOverride(it) },
            onRenameChat = { vm.renameChat(it) },
            onEditEntity = {
                showToolsSheet = false
                state.character?.let { onEditCharacter(it.id) }
                state.group?.let { onEditGroup(it.id) }
            },
            onExportJsonl = {
                showToolsSheet = false
                exportJsonlLauncher.launch("${safeFileName(title)}.jsonl")
            },
            onImportJsonl = {
                showToolsSheet = false
                importJsonlLauncher.launch(arrayOf("application/*", "text/*"))
            },
        )
    }

    if (showSummarySheet && state.meta != null) {
        SummarySheet(
            summary = state.meta!!.summary,
            totalVisibleMessages = state.messages.count { !it.hidden },
            isSummarizing = state.isSummarizing,
            onDismiss = { showSummarySheet = false },
            onSave = { vm.updateSummary(it) },
            onSummarizeNow = { full -> vm.summarizeNow(full) },
        )
    }

    if (showAuthorNote && state.meta != null) {
        AuthorNoteSheet(
            note = state.meta!!.authorNote,
            onDismiss = { showAuthorNote = false },
            onSave = { vm.updateAuthorNote(it); showAuthorNote = false },
        )
    }

    if (showChatHistory && state.meta != null) {
        ChatHistorySheet(
            currentChatId = chatId,
            characterId = state.meta!!.characterId,
            groupId = state.meta!!.groupId,
            onDismiss = { showChatHistory = false },
            onSelectChat = { id -> showChatHistory = false; onOpenChat(id) },
            onNewChat = {
                showChatHistory = false
                scope.launch {
                    val newId = when {
                        state.character != null -> Services.chats.newCharacterChat(state.character!!.id)
                        state.group != null -> Services.chats.newGroupChat(state.group!!.id)
                        else -> null
                    }
                    if (newId != null) onOpenChat(newId)
                }
            },
            onDeleteChat = { id ->
                scope.launch {
                    Services.repo.deleteChat(id)
                    if (id == chatId) onBack()
                }
            },
        )
    }

    if (showPromptInspector) {
        state.lastBuiltPrompt?.let { prompt ->
            PromptInspectorSheet(prompt = prompt, onDismiss = { showPromptInspector = false })
        }
    }

    if (showQuickSamplers) {
        QuickSamplersSheet(
            onDismiss = { showQuickSamplers = false },
            onOpenAllPresets = { showQuickSamplers = false; onOpenPresets() },
            onOpenConnections = { showQuickSamplers = false; onOpenConnections() },
        )
    }

    // Imagine / Local Image Gen Quick Sheet
    if (showImagineSheet) {
        var customPrompt by remember { mutableStateOf("") }
        val imgCfg = settings.imageGen
        val activeModel = remember(imgCfg.activeModelId, imgCfg.customModels) {
            ImageGenCatalog.findById(imgCfg.activeModelId, imgCfg.customModels)
        }
        val modelReady = Services.imageGen.isReady(imgCfg)

        ModalBottomSheet(onDismissRequest = { showImagineSheet = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(
                Modifier
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Image, null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Local Image Generation", style = MaterialTheme.typography.titleLarge)
                        Text(
                            if (modelReady && activeModel != null) "${activeModel.name} • ${imgCfg.width}×${imgCfg.height} • ${imgCfg.steps} steps"
                            else "No model downloaded yet",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    TextButton(onClick = { showImagineSheet = false; onOpenImageGen() }) {
                        Text("Models")
                    }
                }

                // Quick switch between Manual Choice vs Auto Every Reply vs Auto Every N
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ImageGenTriggerMode.entries.forEach { mode ->
                        FilterChip(
                            selected = imgCfg.triggerMode == mode && (imgCfg.enabled || mode == ImageGenTriggerMode.MANUAL),
                            onClick = {
                                scope.launch {
                                    Services.repo.updateSettings { st ->
                                        st.copy(
                                            imageGen = st.imageGen.copy(
                                                enabled = true,
                                                triggerMode = mode,
                                            )
                                        )
                                    }
                                }
                            },
                            label = { Text(mode.label, style = MaterialTheme.typography.labelMedium) },
                        )
                    }
                }

                if (!modelReady) {
                    Button(
                        onClick = { showImagineSheet = false; onOpenImageGen() },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text("Download a Local Model")
                    }
                } else {
                    OutlinedTextField(
                        value = customPrompt,
                        onValueChange = { customPrompt = it },
                        label = { Text("Custom prompt (optional)") },
                        placeholder = { Text("Leave blank to auto-illustrate the latest scene...") },
                        minLines = 2,
                        maxLines = 4,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = {
                            val p = customPrompt.trim().takeIf { it.isNotBlank() }
                            showImagineSheet = false
                            vm.generateSceneImage(p)
                        },
                        enabled = !imageGenProgress.active,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Icon(Icons.Default.AutoAwesome, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (customPrompt.isBlank()) "Illustrate Current Scene" else "Generate Custom Scene")
                    }
                }
            }
        }
    }

    // Full-screen Lightbox Viewer for generated images
    viewingImageMessage?.let { msg ->
        val file = remember(msg.imagePath) { Services.repo.generatedImageFile(msg.imagePath) }
        if (msg.imagePath.isNotBlank() && file.exists()) {
            Dialog(
                onDismissRequest = { viewingImageMessage = null },
                properties = DialogProperties(usePlatformDefaultWidth = false),
            ) {
                Surface(
                    color = Color.Black.copy(alpha = 0.94f),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .navigationBarsPadding()
                            .padding(16.dp),
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(msg.name, style = MaterialTheme.typography.titleMedium, color = Color.White, modifier = Modifier.weight(1f))
                            IconButton(onClick = { viewingImageMessage = null }) {
                                Icon(Icons.Default.Close, "Close", tint = Color.White)
                            }
                        }
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                            AsyncImage(
                                model = file,
                                contentDescription = msg.imagePrompt,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp)),
                            )
                        }
                        if (msg.imagePrompt.isNotBlank()) {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                msg.imagePrompt,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.78f),
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = {
                                    viewingImageMessage = null
                                    vm.removeMessageImage(msg.id)
                                },
                                modifier = Modifier.weight(1f),
                            ) { Text("Remove", color = Color.White) }
                            Button(
                                onClick = {
                                    viewingImageMessage = null
                                    vm.generateImageForMessage(msg.id)
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(Icons.Default.Refresh, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Regenerate")
                            }
                        }
                    }
                }
            }
        } else {
            viewingImageMessage = null
        }
    }
}

/* ==============================================================================================
 * Message Row
 * ============================================================================================ */

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageRow(
    msg: Message,
    index: Int,
    isLast: Boolean,
    isStreaming: Boolean,
    canSwipe: Boolean,
    canGenerateNextSwipe: Boolean,
    personaId: String,
    personaAvatarVersion: Long,
    charAvatarVersion: Long,
    formatterColors: MessageFormatter.Colors,
    onLongPress: () -> Unit,
    onSwipe: (Int) -> Unit,
    onOpenImage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val appearance = LocalAppearance.current
    var dragAccum by remember(msg.id, msg.swipeId) { mutableFloatStateOf(0f) }
    val dragOffset by animateFloatAsState(
        targetValue = (dragAccum * 0.35f).coerceIn(-48f, 48f),
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "swipe_drag",
    )

    val swipeModifier = if (appearance.swipeGestures && canSwipe) {
        Modifier
            .offset { IntOffset(dragOffset.roundToInt(), 0) }
            .pointerInput(msg.id, msg.swipeId, msg.swipes.size, canGenerateNextSwipe) {
                detectHorizontalDragGestures(
                    onDragStart = { dragAccum = 0f },
                    onHorizontalDrag = { _, amount -> dragAccum += amount },
                    onDragCancel = { dragAccum = 0f },
                    onDragEnd = {
                        val threshold = 80f
                        if (dragAccum > threshold && msg.swipeId > 0) {
                            onSwipe(msg.swipeId - 1)
                        } else if (dragAccum < -threshold) {
                            if (msg.swipeId < msg.swipes.lastIndex || canGenerateNextSwipe) {
                                onSwipe(msg.swipeId + 1)
                            }
                        }
                        dragAccum = 0f
                    },
                )
            }
    } else Modifier

    val alpha by animateFloatAsState(
        targetValue = if (msg.hidden) 0.48f else 1f,
        animationSpec = tween(220),
        label = "msg_hidden_alpha",
    )

    // Narrator / system message
    if (msg.isNarrator) {
        val formatted = remember(msg.text, formatterColors) { MessageFormatter.format(msg.text, formatterColors) }
        Box(
            modifier
                .fillMaxWidth()
                .alpha(alpha)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .combinedClickable(onClick = {}, onLongClick = onLongPress)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (msg.hidden) {
                    Text("Hidden note", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                if (msg.imagePath.isNotBlank()) {
                    val imgFile = remember(msg.imagePath) { Services.repo.generatedImageFile(msg.imagePath) }
                    if (imgFile.exists()) {
                        AsyncImage(
                            model = imgFile,
                            contentDescription = msg.imagePrompt,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(onClick = onOpenImage),
                        )
                        Spacer(Modifier.height(6.dp))
                    }
                }
                Text(
                    formatted,
                    style = MaterialTheme.typography.bodyMedium,
                    fontStyle = FontStyle.Italic,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        return
    }

    if (appearance.chatStyle == ChatStyle.FLAT) {
        // Novel / document flat layout (popular in SillyTavern)
        Column(
            modifier
                .fillMaxWidth()
                .alpha(alpha)
                .then(swipeModifier)
                .clip(RoundedCornerShape(12.dp))
                .combinedClickable(onClick = {}, onLongClick = onLongPress)
                .padding(horizontal = 6.dp, vertical = 8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (appearance.showAvatars) {
                    if (msg.isUser) PersonaAvatar(personaId, msg.name, 28.dp, version = personaAvatarVersion)
                    else CharacterAvatar(msg.characterId, msg.name, 28.dp, version = charAvatarVersion)
                    Spacer(Modifier.width(8.dp))
                }
                Text(
                    msg.name,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (msg.isUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
                MessageMetaBadges(msg, appearance.showTimestamps, appearance.showTokenCounts)
            }
            Spacer(Modifier.height(6.dp))
            AnimatedSwipeBody(
                msg = msg,
                isStreaming = isStreaming,
                showReasoning = appearance.showReasoning,
                formatterColors = formatterColors,
                textColor = MaterialTheme.colorScheme.onSurface,
                onOpenImage = onOpenImage,
            )
            if (canSwipe) {
                Spacer(Modifier.height(6.dp))
                SwipeControls(msg.swipeId, msg.swipes.size, canGenerateNextSwipe, onSwipe)
            }
            if (!isLast) {
                Spacer(Modifier.height(10.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }
        }
    } else {
        // Clean modern bubbles layout
        val isUser = msg.isUser
        Row(
            modifier
                .fillMaxWidth()
                .alpha(alpha)
                .then(swipeModifier),
            horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.Top,
        ) {
            if (!isUser && appearance.showAvatars) {
                CharacterAvatar(msg.characterId, msg.name, 34.dp, version = charAvatarVersion, modifier = Modifier.padding(top = 2.dp))
                Spacer(Modifier.width(8.dp))
            }

            Column(
                horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
                modifier = Modifier.weight(1f, fill = false).widthIn(max = 340.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                ) {
                    Text(
                        msg.name,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    MessageMetaBadges(msg, appearance.showTimestamps, appearance.showTokenCounts)
                }

                val bubbleShape = if (isUser) RoundedCornerShape(18.dp, 4.dp, 18.dp, 18.dp) else RoundedCornerShape(4.dp, 18.dp, 18.dp, 18.dp)
                val bubbleColor = if (isUser) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f) else MaterialTheme.colorScheme.surfaceContainer

                Surface(
                    shape = bubbleShape,
                    color = bubbleColor,
                    modifier = Modifier
                        .clip(bubbleShape)
                        .combinedClickable(onClick = {}, onLongClick = onLongPress),
                ) {
                    Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                        AnimatedSwipeBody(
                            msg = msg,
                            isStreaming = isStreaming,
                            showReasoning = appearance.showReasoning,
                            formatterColors = formatterColors,
                            textColor = if (isUser) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                            onOpenImage = onOpenImage,
                        )
                    }
                }

                if (canSwipe) {
                    Spacer(Modifier.height(4.dp))
                    SwipeControls(msg.swipeId, msg.swipes.size, canGenerateNextSwipe, onSwipe)
                }
            }

            if (isUser && appearance.showAvatars) {
                Spacer(Modifier.width(8.dp))
                PersonaAvatar(personaId, msg.name, 34.dp, version = personaAvatarVersion, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

@Composable
private fun AnimatedSwipeBody(
    msg: Message,
    isStreaming: Boolean,
    showReasoning: Boolean,
    formatterColors: MessageFormatter.Colors,
    textColor: Color,
    onOpenImage: () -> Unit,
) {
    AnimatedContent(
        targetState = msg.swipeId,
        transitionSpec = {
            val forward = targetState > initialState
            val dir = if (forward) 1 else -1
            (slideInHorizontally(tween(200, easing = FastOutSlowInEasing)) { dir * it / 5 } + fadeIn(tween(180)))
                .togetherWith(slideOutHorizontally(tween(160, easing = FastOutSlowInEasing)) { -dir * it / 5 } + fadeOut(tween(140)))
        },
        label = "swipe_body",
    ) { swipeIdx ->
        val text = msg.swipes.getOrElse(swipeIdx) { "" }
        val reasoning = msg.reasonings.getOrElse(swipeIdx) { "" }
        val imagePath = msg.imagePaths.getOrElse(swipeIdx) { "" }
        val formatted = remember(text, formatterColors) { MessageFormatter.format(text, formatterColors) }
        Column {
            if (showReasoning && reasoning.isNotBlank()) {
                ReasoningBlock(reasoning, isStreaming && text.isBlank())
                Spacer(Modifier.height(6.dp))
            }
            if (imagePath.isNotBlank()) {
                val imgFile = remember(imagePath) { Services.repo.generatedImageFile(imagePath) }
                if (imgFile.exists()) {
                    AsyncImage(
                        model = imgFile,
                        contentDescription = msg.imagePrompts.getOrElse(swipeIdx) { "" },
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable(onClick = onOpenImage),
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }
            if (text.isEmpty() && isStreaming) {
                TypingIndicator()
            } else {
                Text(
                    formatted,
                    style = MaterialTheme.typography.bodyLarge,
                    color = textColor,
                )
            }
        }
    }
}

@Composable
private fun MessageMetaBadges(msg: Message, showTime: Boolean, showTokens: Boolean) {
    if (msg.hidden) {
        Spacer(Modifier.width(6.dp))
        Icon(Icons.Default.VisibilityOff, "Hidden from prompt", Modifier.size(13.dp), tint = MaterialTheme.colorScheme.primary)
    }
    if (showTime) {
        val time = remember(msg.sendDate) { SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(msg.sendDate)) }
        Spacer(Modifier.width(6.dp))
        Text(time, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
    }
    if (showTokens && msg.text.isNotEmpty()) {
        Spacer(Modifier.width(6.dp))
        Text("~${Tokens.estimate(msg.text)}t", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
    }
}

@Composable
private fun ReasoningBlock(reasoning: String, isThinkingNow: Boolean) {
    var expanded by remember { mutableStateOf(false) }
    val chevronRot by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "reasoning_chevron",
    )
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.7f),
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow))
            .clickable { expanded = !expanded },
    ) {
        Column(Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isThinkingNow) {
                    PulseDot(size = 7.dp)
                } else {
                    Icon(Icons.Default.Psychology, null, Modifier.size(15.dp), tint = MaterialTheme.colorScheme.primary)
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    if (isThinkingNow) "Thinking..." else "Thought process",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    Icons.Default.ExpandMore,
                    null,
                    Modifier.size(16.dp).rotate(chevronRot),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (expanded) {
                Spacer(Modifier.height(6.dp))
                Text(
                    reasoning,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun SwipeControls(current: Int, total: Int, canGenerateNext: Boolean, onSwipe: (Int) -> Unit) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.border(0.5.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)) {
            IconButton(
                onClick = { if (current > 0) onSwipe(current - 1) },
                enabled = current > 0,
                modifier = Modifier.size(28.dp),
            ) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous swipe", Modifier.size(18.dp))
            }
            Text(
                "${current + 1} / $total",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            IconButton(
                onClick = { onSwipe(current + 1) },
                enabled = current < total - 1 || canGenerateNext,
                modifier = Modifier.size(28.dp),
            ) {
                Icon(
                    if (current == total - 1 && canGenerateNext) Icons.Default.AutoAwesome else Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    if (current == total - 1) "Generate new swipe" else "Next swipe",
                    Modifier.size(if (current == total - 1 && canGenerateNext) 15.dp else 18.dp),
                    tint = if (current == total - 1 && canGenerateNext) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun QuickActionTile(
    icon: ImageVector,
    label: String,
    enabled: Boolean = true,
    highlighted: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bg = when {
        highlighted -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        else -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val fg = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
        highlighted -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurface
    }
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bg,
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick),
    ) {
        Column(
            Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(icon, null, tint = if (enabled) MaterialTheme.colorScheme.primary else fg, modifier = Modifier.size(20.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
