package com.sillyandroid.tavern.ui.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.sillyandroid.tavern.Services
import com.sillyandroid.tavern.api.effectiveContextSize
import com.sillyandroid.tavern.api.splitThinking
import com.sillyandroid.tavern.data.ActivationStrategy
import com.sillyandroid.tavern.data.ApiType
import com.sillyandroid.tavern.data.AuthorNote
import com.sillyandroid.tavern.data.CardIO
import com.sillyandroid.tavern.data.Character
import com.sillyandroid.tavern.data.ChatMeta
import com.sillyandroid.tavern.data.ChatSummary
import com.sillyandroid.tavern.data.Group
import com.sillyandroid.tavern.data.ImageGenTriggerMode
import com.sillyandroid.tavern.data.Lorebook
import com.sillyandroid.tavern.data.Message
import com.sillyandroid.tavern.data.QuickReply
import com.sillyandroid.tavern.data.newId
import com.sillyandroid.tavern.engine.BuiltPrompt
import com.sillyandroid.tavern.engine.ContextSummarizer
import com.sillyandroid.tavern.engine.GenType
import com.sillyandroid.tavern.engine.MacroContext
import com.sillyandroid.tavern.engine.Macros
import com.sillyandroid.tavern.engine.PromptBuilder
import com.sillyandroid.tavern.engine.PromptInput
import com.sillyandroid.tavern.engine.RegexEngine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.random.Random

data class ChatUiState(
    val chatId: String = "",
    val meta: ChatMeta? = null,
    val character: Character? = null,
    val group: Group? = null,
    val groupMembers: List<Character> = emptyList(),
    val messages: List<Message> = emptyList(),
    val composer: String = "",
    val isGenerating: Boolean = false,
    val isImpersonating: Boolean = false,
    val isSummarizing: Boolean = false,
    val streamingMessageId: String? = null,
    val error: String? = null,
    val lastBuiltPrompt: BuiltPrompt? = null,
    val statusHint: String? = null,
)

class ChatViewModel : ViewModel() {
    private val repo = Services.repo
    private val llm = Services.llm
    private val chatService = Services.chats

    private val _state = MutableStateFlow(ChatUiState())
    val state: StateFlow<ChatUiState> = _state.asStateFlow()

    private var genJob: Job? = null
    private var summaryJob: Job? = null
    private var imageJob: Job? = null

    fun load(chatId: String) {
        if (_state.value.chatId == chatId && _state.value.meta != null) {
            refreshEntities()
            return
        }
        stopGeneration()
        viewModelScope.launch {
            val meta = repo.chatMeta(chatId)
            val msgs = if (meta != null) repo.loadMessages(chatId) else emptyList()
            val character = repo.character(meta?.characterId)
            val group = repo.group(meta?.groupId)
            val members = group?.let { chatService.groupMembers(it) } ?: emptyList()
            _state.value = ChatUiState(
                chatId = chatId,
                meta = meta,
                character = character,
                group = group,
                groupMembers = members,
                messages = msgs,
            )
        }
    }

    fun refreshEntities() {
        val st = _state.value
        val meta = repo.chatMeta(st.chatId) ?: st.meta ?: return
        val character = repo.character(meta.characterId)
        val group = repo.group(meta.groupId)
        val members = group?.let { chatService.groupMembers(it) } ?: emptyList()
        _state.update { it.copy(meta = meta, character = character, group = group, groupMembers = members) }
    }

    fun updateComposer(text: String) {
        _state.update { it.copy(composer = text) }
    }

    fun clearError() = _state.update { it.copy(error = null) }
    fun clearStatusHint() = _state.update { it.copy(statusHint = null) }

    /* ------------------------------------------------------------------ sending & slash commands */

    fun send(forcedSpeakerId: String? = null) {
        val st = _state.value
        if (st.isGenerating) return
        val raw = st.composer.trim()

        if (raw.startsWith("/")) {
            if (handleSlashCommand(raw)) {
                _state.update { it.copy(composer = "") }
                return
            }
        }

        val meta = st.meta ?: return
        val persona = chatService.personaFor(meta)

        if (raw.isNotEmpty()) {
            val ext = repo.settings.value.extensions
            val processed = if (ext.regexEnabled) RegexEngine.apply(raw, ext.regexScripts, isUser = true) else raw
            val userMsg = Message(
                name = persona.name,
                isUser = true,
                swipes = listOf(processed),
            )
            val updated = st.messages + userMsg
            _state.update { it.copy(messages = updated, composer = "", error = null) }
            persist(meta, updated)
            generateReply(GenType.NORMAL, forcedSpeakerId = forcedSpeakerId)
        } else {
            // Empty send: trigger character reply (like SillyTavern)
            val sendIfEmpty = repo.activePreset().settings.sendIfEmpty
            generateReply(GenType.NORMAL, forcedSpeakerId = forcedSpeakerId, extraUserTurn = sendIfEmpty.takeIf { it.isNotBlank() })
        }
    }

    private fun handleSlashCommand(raw: String): Boolean {
        val parts = raw.split(Regex("\\s+"), limit = 2)
        val cmd = parts[0].lowercase()
        val arg = parts.getOrNull(1)?.trim().orEmpty()
        val st = _state.value
        val meta = st.meta ?: return false

        when (cmd) {
            "/sys", "/narrator", "/comment" -> {
                if (arg.isBlank()) return false
                addNarratorMessage(arg, hidden = cmd == "/comment")
                return true
            }
            "/note" -> {
                updateAuthorNote(meta.authorNote.copy(content = arg))
                _state.update { it.copy(statusHint = if (arg.isBlank()) "Author's Note cleared" else "Author's Note updated") }
                return true
            }
            "/continue", "/cont" -> {
                continueLast()
                return true
            }
            "/impersonate", "/imp" -> {
                impersonate()
                return true
            }
            "/regen", "/regenerate" -> {
                regenerateLast()
                return true
            }
            "/roll" -> {
                val expr = arg.ifBlank { "1d20" }
                val res = Macros.substitute("{{roll $expr}}", MacroContext())
                addNarratorMessage("Rolled $expr: **$res**", hidden = false)
                return true
            }
            "/compact", "/summarize", "/memory" -> {
                summarizeNow(fullRebuild = arg.equals("full", ignoreCase = true))
                return true
            }
            "/img", "/imagine", "/image" -> {
                generateSceneImage(customPrompt = arg.takeIf { it.isNotBlank() })
                return true
            }
            "/help" -> {
                _state.update {
                    it.copy(statusHint = "Commands: /img [prompt], /sys <text>, /comment <hidden>, /note <text>, /compact, /continue, /impersonate, /regen, /roll 1d20")
                }
                return true
            }
            else -> return false
        }
    }

    fun addNarratorMessage(text: String, hidden: Boolean = false) {
        val st = _state.value
        val meta = st.meta ?: return
        if (text.isBlank()) return
        val msg = Message(
            name = if (hidden) "Note" else "Narrator",
            isUser = false,
            isNarrator = true,
            hidden = hidden,
            swipes = listOf(text.trim()),
        )
        val updated = st.messages + msg
        _state.update { it.copy(messages = updated) }
        persist(meta, updated)
    }

    /* ------------------------------------------------------------------ generation actions */

    fun regenerateLast() {
        val st = _state.value
        if (st.isGenerating) return
        val last = st.messages.lastOrNull() ?: return
        if (last.isUser || last.isNarrator) {
            generateReply(GenType.NORMAL)
            return
        }
        generateReply(GenType.REGENERATE, forcedSpeakerId = last.characterId)
    }

    fun swipeTo(messageId: String, targetIndex: Int) {
        val st = _state.value
        if (st.isGenerating) return
        val idx = st.messages.indexOfFirst { it.id == messageId }
        if (idx < 0) return
        val msg = st.messages[idx]
        if (targetIndex < 0) return
        if (targetIndex < msg.swipes.size) {
            val updatedMsg = msg.copy(swipeId = targetIndex)
            val updated = st.messages.toMutableList().also { it[idx] = updatedMsg }
            _state.update { it.copy(messages = updated) }
            st.meta?.let { persist(it, updated, touch = false) }
        } else if (idx == st.messages.lastIndex && !msg.isUser && !msg.isNarrator) {
            // Swiping past the last swipe generates a new alternative!
            generateReply(GenType.SWIPE, forcedSpeakerId = msg.characterId)
        }
    }

    fun continueLast() {
        val st = _state.value
        if (st.isGenerating || st.messages.isEmpty()) return
        val last = st.messages.last()
        generateReply(GenType.CONTINUE, forcedSpeakerId = last.characterId)
    }

    fun impersonate() {
        val st = _state.value
        if (st.isGenerating) return
        generateReply(GenType.IMPERSONATE)
    }

    fun triggerSpeaker(characterId: String) {
        if (_state.value.isGenerating) return
        generateReply(GenType.NORMAL, forcedSpeakerId = characterId)
    }

    fun stopGeneration() {
        genJob?.cancel()
        genJob = null
        val st = _state.value
        if (st.isGenerating) {
            _state.update { it.copy(isGenerating = false, isImpersonating = false, streamingMessageId = null) }
            st.meta?.let { persist(it, st.messages) }
        }
    }

    /* ------------------------------------------------------------------ core generation */

    private fun pickSpeaker(forcedId: String?): Character? {
        val st = _state.value
        if (st.group == null) return st.character
        val g = st.group
        val active = st.groupMembers.filterNot { it.id in g.disabledMemberIds }
        if (active.isEmpty()) return st.groupMembers.firstOrNull()
        forcedId?.let { id -> active.firstOrNull { it.id == id }?.let { return it } }

        val lastSpeakerId = st.messages.lastOrNull { !it.isUser && !it.isNarrator }?.characterId
        val eligible = if (!g.allowSelfResponses && active.size > 1) active.filter { it.id != lastSpeakerId } else active

        return when (g.strategy) {
            ActivationStrategy.LIST -> {
                val lastIdx = active.indexOfFirst { it.id == lastSpeakerId }
                active[(lastIdx + 1) % active.size]
            }
            ActivationStrategy.MANUAL -> eligible.first()
            ActivationStrategy.NATURAL -> {
                val lastText = st.messages.lastOrNull()?.text.orEmpty()
                val mentioned = eligible.filter { c ->
                    c.name.isNotBlank() && Regex("\\b${Regex.escape(c.name)}\\b", RegexOption.IGNORE_CASE).containsMatchIn(lastText)
                }
                if (mentioned.isNotEmpty()) mentioned.random()
                else {
                    val weights = eligible.map { it.talkativeness.coerceIn(0.05f, 1f) }
                    val total = weights.sum()
                    var r = Random.nextFloat() * total
                    eligible.indices.firstOrNull { i -> r -= weights[i]; r <= 0f }?.let { eligible[it] } ?: eligible.random()
                }
            }
        }
    }

    private fun collectLorebooks(speaker: Character, groupMembers: List<Character>): List<Lorebook> {
        val ids = LinkedHashSet<String>()
        ids.addAll(repo.settings.value.worldInfo.activeGlobalIds)
        ids.addAll(speaker.lorebookIds)
        groupMembers.forEach { ids.addAll(it.lorebookIds) }
        return ids.mapNotNull { repo.lorebook(it) }
    }

    private fun generateReply(
        type: GenType,
        forcedSpeakerId: String? = null,
        extraUserTurn: String? = null,
    ) {
        val st = _state.value
        val meta = st.meta ?: return
        val conn = repo.connection(repo.settings.value.activeConnectionId)
        if (conn == null) {
            _state.update { it.copy(error = "No API connection configured. Open Settings -> Connection to add one.") }
            return
        }
        if (conn.model.isBlank()) {
            _state.update { it.copy(error = "No model selected in \"${conn.name.ifBlank { conn.provider.label }}\".") }
            return
        }
        val speaker = pickSpeaker(forcedSpeakerId) ?: run {
            _state.update { it.copy(error = "No active character to reply.") }
            return
        }
        val persona = chatService.personaFor(meta)
        val preset = repo.activePreset().settings
        val lorebooks = collectLorebooks(speaker, st.groupMembers)

        // Prepare history list & target message
        val currentMessages = st.messages.toMutableList()
        val historyForPrompt: List<Message>
        val targetMsgId: String?
        val continueBaseText: String

        when (type) {
            GenType.IMPERSONATE -> {
                historyForPrompt = currentMessages.toList()
                targetMsgId = null
                continueBaseText = ""
            }
            GenType.CONTINUE -> {
                historyForPrompt = currentMessages.toList()
                val last = currentMessages.lastOrNull()
                targetMsgId = last?.id
                continueBaseText = last?.text.orEmpty()
            }
            GenType.REGENERATE -> {
                val last = currentMessages.lastOrNull()
                if (last != null && !last.isUser && !last.isNarrator) {
                    historyForPrompt = currentMessages.dropLast(1)
                    val cleared = last.withText("").withReasoning("").copy(model = conn.model)
                    currentMessages[currentMessages.lastIndex] = cleared
                    targetMsgId = cleared.id
                } else {
                    historyForPrompt = currentMessages.toList()
                    val placeholder = Message(name = speaker.name, characterId = speaker.id, swipes = listOf(""), model = conn.model)
                    currentMessages.add(placeholder)
                    targetMsgId = placeholder.id
                }
                continueBaseText = ""
            }
            GenType.SWIPE -> {
                val last = currentMessages.lastOrNull()
                if (last != null && !last.isUser && !last.isNarrator) {
                    historyForPrompt = currentMessages.dropLast(1)
                    val newIdx = last.swipes.size
                    val updated = last.copy(
                        swipes = last.swipes + "",
                        swipeId = newIdx,
                        reasonings = last.reasonings.toMutableList().apply { while (size <= newIdx) add("") },
                        model = conn.model,
                    )
                    currentMessages[currentMessages.lastIndex] = updated
                    targetMsgId = updated.id
                } else {
                    historyForPrompt = currentMessages.toList()
                    val placeholder = Message(name = speaker.name, characterId = speaker.id, swipes = listOf(""), model = conn.model)
                    currentMessages.add(placeholder)
                    targetMsgId = placeholder.id
                }
                continueBaseText = ""
            }
            GenType.NORMAL -> {
                historyForPrompt = currentMessages.toList()
                val placeholder = Message(name = speaker.name, characterId = speaker.id, swipes = listOf(""), model = conn.model)
                currentMessages.add(placeholder)
                targetMsgId = placeholder.id
                continueBaseText = ""
            }
        }

        val supportsPrefill = conn.provider.type == ApiType.CLAUDE || conn.extendedSamplers
        val resolvedCtx = effectiveContextSize(preset, conn)
        val built = PromptBuilder.build(
            PromptInput(
                type = type,
                character = speaker,
                group = st.group,
                groupMembers = st.groupMembers,
                persona = persona,
                chat = meta,
                history = historyForPrompt,
                settings = preset,
                wiSettings = repo.settings.value.worldInfo,
                extensions = repo.settings.value.extensions,
                lorebooks = lorebooks,
                model = conn.model,
                supportsPrefill = supportsPrefill,
                effectiveContextSize = resolvedCtx,
                extraUserTurn = extraUserTurn,
            )
        )
        // Lazily fetch model context limit once in background if not yet cached
        if (conn.modelContextLength <= 0 && conn.model.isNotBlank() && conn.baseUrl.isNotBlank()) {
            viewModelScope.launch {
                val info = Services.llm.fetchModelInfo(conn)
                if (info != null && (info.contextLength != null || info.supportedParameters.isNotEmpty())) {
                    val latest = repo.connection(conn.id) ?: return@launch
                    if (latest.model == conn.model && latest.modelContextLength <= 0) {
                        repo.saveConnection(
                            latest.copy(
                                modelContextLength = info.contextLength ?: latest.modelContextLength,
                                modelMaxOutputTokens = info.maxOutputTokens ?: latest.modelMaxOutputTokens,
                                supportedParameters = info.supportedParameters.ifEmpty { latest.supportedParameters },
                            )
                        )
                    }
                }
            }
        }

        _state.update {
            it.copy(
                messages = currentMessages,
                isGenerating = true,
                isImpersonating = type == GenType.IMPERSONATE,
                streamingMessageId = targetMsgId,
                error = null,
                lastBuiltPrompt = built,
            )
        }

        val isContinuePrefill = type == GenType.CONTINUE && preset.continuePrefill && supportsPrefill && currentMessages.lastOrNull()?.isUser == false
        val prefillPrefix = if (type != GenType.IMPERSONATE && !isContinuePrefill) built.prefill else ""

        genJob = viewModelScope.launch {
            try {
                val res = llm.generate(
                    p = conn,
                    s = preset,
                    messages = built.messages,
                    prefill = built.prefill,
                    stream = preset.stream,
                ) { rawText, rawReasoning ->
                    val (cleanText, inlineThink) = splitThinking(rawText)
                    val combinedReason = listOf(rawReasoning, inlineThink).filter { it.isNotBlank() }.joinToString("\n")
                    if (type == GenType.IMPERSONATE) {
                        _state.update { it.copy(composer = cleanText) }
                    } else if (targetMsgId != null) {
                        val assembled = assembleOutput(type, continueBaseText, prefillPrefix, cleanText, isContinuePrefill)
                        updateMessageInState(targetMsgId) { m -> m.withText(assembled).withReasoning(combinedReason) }
                    }
                }
                val (finalClean, finalThink) = splitThinking(res.text)
                val finalReason = listOf(res.reasoning, finalThink).filter { it.isNotBlank() }.joinToString("\n")
                if (type == GenType.IMPERSONATE) {
                    _state.update { it.copy(composer = finalClean.trim(), isGenerating = false, isImpersonating = false, streamingMessageId = null) }
                } else if (targetMsgId != null) {
                    val assembledRaw = assembleOutput(type, continueBaseText, prefillPrefix, finalClean, isContinuePrefill)
                    val ext = repo.settings.value.extensions
                    val assembled = if (ext.regexEnabled) RegexEngine.apply(assembledRaw, ext.regexScripts, isUser = false) else assembledRaw
                    updateMessageInState(targetMsgId) { m -> m.withText(assembled).withReasoning(finalReason) }
                    _state.update { it.copy(isGenerating = false, isImpersonating = false, streamingMessageId = null) }
                    val latestMeta = _state.value.meta ?: meta
                    persist(latestMeta, _state.value.messages)
                    maybeAutoSummarize()
                    maybeAutoGenerateImage(targetMsgId)
                }
            } catch (_: CancellationException) {
                // Handled by stopGeneration
            } catch (e: Throwable) {
                // Remove empty placeholder on failure
                if (type == GenType.NORMAL && targetMsgId != null) {
                    val msg = _state.value.messages.firstOrNull { it.id == targetMsgId }
                    if (msg != null && msg.text.isBlank()) {
                        _state.update { it.copy(messages = it.messages.filterNot { m -> m.id == targetMsgId }) }
                    }
                }
                _state.update {
                    it.copy(
                        isGenerating = false,
                        isImpersonating = false,
                        streamingMessageId = null,
                        error = e.message ?: "Generation failed",
                    )
                }
            }
        }
    }

    private fun assembleOutput(
        type: GenType,
        continueBase: String,
        prefillPrefix: String,
        chunk: String,
        isContinuePrefill: Boolean,
    ): String = when {
        type == GenType.CONTINUE -> {
            if (continueBase.isEmpty()) chunk
            else if (isContinuePrefill) continueBase + chunk
            else {
                val sep = if (continueBase.endsWith(" ") || continueBase.endsWith("\n") || chunk.startsWith(" ") || chunk.startsWith("\n") || chunk.isEmpty()) "" else " "
                continueBase + sep + chunk
            }
        }
        prefillPrefix.isNotBlank() -> prefillPrefix + chunk
        else -> chunk
    }

    private fun updateMessageInState(id: String, transform: (Message) -> Message) {
        _state.update { st ->
            st.copy(messages = st.messages.map { if (it.id == id) transform(it) else it })
        }
    }

    /* ------------------------------------------------------------------ message edits */

    fun editMessage(messageId: String, newText: String) {
        val st = _state.value
        val meta = st.meta ?: return
        val updated = st.messages.map { if (it.id == messageId) it.withText(newText) else it }
        _state.update { it.copy(messages = updated) }
        persist(meta, updated, touch = false)
    }

    fun toggleHidden(messageId: String) {
        val st = _state.value
        val meta = st.meta ?: return
        val updated = st.messages.map { if (it.id == messageId) it.copy(hidden = !it.hidden) else it }
        _state.update { it.copy(messages = updated) }
        persist(meta, updated, touch = false)
    }

    fun deleteMessage(messageId: String) {
        val st = _state.value
        val meta = st.meta ?: return
        val updated = st.messages.filterNot { it.id == messageId }
        val visibleCount = updated.count { !it.hidden && it.text.isNotBlank() }
        val fixedMeta = if (meta.summary.summarizedUpTo > visibleCount) {
            meta.copy(summary = meta.summary.copy(summarizedUpTo = visibleCount))
        } else meta
        _state.update { it.copy(meta = fixedMeta, messages = updated) }
        persist(fixedMeta, updated, touch = false)
    }

    fun deleteFromHere(messageId: String) {
        val st = _state.value
        val meta = st.meta ?: return
        val idx = st.messages.indexOfFirst { it.id == messageId }
        if (idx < 0) return
        val updated = st.messages.take(idx)
        val visibleCount = updated.count { !it.hidden && it.text.isNotBlank() }
        val fixedMeta = if (meta.summary.summarizedUpTo > visibleCount) {
            meta.copy(summary = meta.summary.copy(summarizedUpTo = visibleCount))
        } else meta
        _state.update { it.copy(meta = fixedMeta, messages = updated) }
        persist(fixedMeta, updated, touch = false)
    }

    fun deleteSwipe(messageId: String) {
        val st = _state.value
        val meta = st.meta ?: return
        val updated = st.messages.map { m ->
            if (m.id != messageId || m.swipes.size <= 1) m
            else {
                val swipes = m.swipes.toMutableList().also { it.removeAt(m.swipeId) }
                val reasonings = m.reasonings.toMutableList().also { if (m.swipeId in it.indices) it.removeAt(m.swipeId) }
                m.copy(swipes = swipes, reasonings = reasonings, swipeId = m.swipeId.coerceAtMost(swipes.lastIndex))
            }
        }
        _state.update { it.copy(messages = updated) }
        persist(meta, updated, touch = false)
    }

    /* ------------------------------------------------------------------ chat metadata & tools */

    fun updateAuthorNote(note: AuthorNote) {
        val meta = _state.value.meta ?: return
        val updated = meta.copy(authorNote = note)
        _state.update { it.copy(meta = updated) }
        viewModelScope.launch { repo.saveChatMeta(updated) }
    }

    fun updateSummary(summary: ChatSummary) {
        val meta = _state.value.meta ?: return
        val updated = meta.copy(summary = summary)
        _state.update { it.copy(meta = updated) }
        viewModelScope.launch { repo.saveChatMeta(updated) }
    }

    fun summarizeNow(fullRebuild: Boolean = false) {
        val st = _state.value
        val meta = st.meta ?: return
        if (st.isSummarizing) return
        val summarySettings = repo.settings.value.extensions.summary
        val persona = chatService.personaFor(meta)
        val charName = st.character?.name ?: st.group?.name ?: "Character"
        // In Auto-Compact mode, keep recent messages raw when compacting; in overlay mode, summarize all
        val includeRecent = !summarySettings.compactHistory
        _state.update { it.copy(isSummarizing = true) }
        summaryJob?.cancel()
        summaryJob = viewModelScope.launch {
            runCatching {
                ContextSummarizer.summarize(
                    meta = meta,
                    messages = st.messages,
                    charName = charName,
                    userName = persona.name,
                    settings = summarySettings,
                    fullRebuild = fullRebuild,
                    includeRecent = includeRecent,
                )
            }.onSuccess { updatedSummary ->
                val curMeta = _state.value.meta ?: meta
                val updatedMeta = curMeta.copy(summary = updatedSummary)
                val hint = if (summarySettings.compactHistory) {
                    "Compacted ${updatedSummary.summarizedUpTo} older messages into Story Memory"
                } else {
                    "Story memory updated"
                }
                _state.update { it.copy(meta = updatedMeta, isSummarizing = false, statusHint = hint) }
                repo.saveChatMeta(updatedMeta)
            }.onFailure { e ->
                _state.update { it.copy(isSummarizing = false, error = "Compact failed: ${e.message}") }
            }
        }
    }

    private fun maybeAutoSummarize() {
        val st = _state.value
        val meta = st.meta ?: return
        if (st.isSummarizing) return
        val sumSettings = repo.settings.value.extensions.summary
        val preset = repo.activePreset().settings
        val conn = repo.connection(repo.settings.value.activeConnectionId)
        val contextSize = effectiveContextSize(preset, conn)
        if (!ContextSummarizer.shouldAutoSummarize(meta, st.messages, sumSettings, contextSize)) return
        val persona = chatService.personaFor(meta)
        val charName = st.character?.name ?: st.group?.name ?: "Character"
        _state.update { it.copy(isSummarizing = true) }
        summaryJob = viewModelScope.launch {
            runCatching {
                ContextSummarizer.summarize(
                    meta = meta,
                    messages = st.messages,
                    charName = charName,
                    userName = persona.name,
                    settings = sumSettings,
                    fullRebuild = false,
                    includeRecent = false,
                )
            }.onSuccess { updatedSummary ->
                val curMeta = _state.value.meta ?: meta
                val updatedMeta = curMeta.copy(summary = updatedSummary)
                val hint = if (sumSettings.compactHistory) {
                    "Auto-compacted ${updatedSummary.summarizedUpTo} older messages"
                } else null
                _state.update { it.copy(meta = updatedMeta, isSummarizing = false, statusHint = hint ?: it.statusHint) }
                repo.saveChatMeta(updatedMeta)
            }.onFailure {
                _state.update { it.copy(isSummarizing = false) }
            }
        }
    }

    fun triggerQuickReply(qr: QuickReply) {
        val st = _state.value
        val meta = st.meta ?: return
        val persona = chatService.personaFor(meta)
        val charName = st.character?.name ?: st.group?.name ?: "Character"
        val resolved = Macros.substitute(qr.message, MacroContext(user = persona.name, char = charName))
        if (qr.autoSend && !st.isGenerating) {
            _state.update { it.copy(composer = resolved) }
            send()
        } else {
            val cur = st.composer
            val next = if (cur.isBlank()) resolved else "$cur $resolved"
            _state.update { it.copy(composer = next) }
        }
    }

    fun updateScenarioOverride(scenario: String) {
        val meta = _state.value.meta ?: return
        val updated = meta.copy(scenarioOverride = scenario)
        _state.update { it.copy(meta = updated) }
        viewModelScope.launch { repo.saveChatMeta(updated) }
    }

    fun lockPersona(personaId: String?) {
        val meta = _state.value.meta ?: return
        val updated = meta.copy(personaId = personaId)
        _state.update { it.copy(meta = updated) }
        viewModelScope.launch { repo.saveChatMeta(updated) }
    }

    fun renameChat(title: String) {
        val meta = _state.value.meta ?: return
        if (title.isBlank()) return
        val updated = meta.copy(title = title.trim())
        _state.update { it.copy(meta = updated) }
        viewModelScope.launch { repo.saveChatMeta(updated) }
    }

    fun toggleGroupMemberMute(characterId: String) {
        val g = _state.value.group ?: return
        val disabled = if (characterId in g.disabledMemberIds) g.disabledMemberIds - characterId else g.disabledMemberIds + characterId
        val updated = g.copy(disabledMemberIds = disabled)
        _state.update { it.copy(group = updated) }
        viewModelScope.launch { repo.saveGroup(updated) }
    }

    fun exportChatJsonl(): String? {
        val st = _state.value
        val meta = st.meta ?: return null
        val persona = chatService.personaFor(meta)
        val charName = st.character?.name ?: st.group?.name ?: "Character"
        return CardIO.exportChatJsonl(meta, st.messages, persona.name, charName)
    }

    fun importChatJsonl(text: String, onImported: (String) -> Unit) {
        val st = _state.value
        val meta = st.meta ?: return
        viewModelScope.launch {
            runCatching {
                val chars = repo.characters.value
                val parsed = CardIO.importChatJsonl(text) { name ->
                    st.character?.takeIf { it.name.equals(name, ignoreCase = true) }?.id
                        ?: chars.firstOrNull { it.name.equals(name, ignoreCase = true) }?.id
                        ?: st.character?.id
                }
                val newMeta = ChatMeta(
                    id = newId(),
                    title = "Imported - ${st.character?.name ?: st.group?.name ?: "Chat"}",
                    characterId = meta.characterId,
                    groupId = meta.groupId,
                    createdAt = parsed.createdAt,
                    authorNote = parsed.authorNote,
                    summary = if (parsed.summary.isNotBlank()) ChatSummary(content = parsed.summary, summarizedUpTo = parsed.messages.size) else ChatSummary(),
                    scenarioOverride = parsed.scenario,
                )
                repo.saveChat(newMeta, parsed.messages)
                newMeta.id
            }.onSuccess { newId ->
                load(newId)
                onImported(newId)
            }.onFailure { e ->
                _state.update { it.copy(error = "Import failed: ${e.message}") }
            }
        }
    }

    fun inspectCurrentPrompt(): BuiltPrompt? {
        val st = _state.value
        val meta = st.meta ?: return null
        val speaker = pickSpeaker(null) ?: return null
        val persona = chatService.personaFor(meta)
        val preset = repo.activePreset().settings
        val conn = repo.connection(repo.settings.value.activeConnectionId)
        val lorebooks = collectLorebooks(speaker, st.groupMembers)
        val resolvedCtx = effectiveContextSize(preset, conn)
        val built = PromptBuilder.build(
            PromptInput(
                type = GenType.NORMAL,
                character = speaker,
                group = st.group,
                groupMembers = st.groupMembers,
                persona = persona,
                chat = meta,
                history = st.messages,
                settings = preset,
                wiSettings = repo.settings.value.worldInfo,
                extensions = repo.settings.value.extensions,
                lorebooks = lorebooks,
                model = conn?.model.orEmpty(),
                supportsPrefill = conn?.provider?.type == ApiType.CLAUDE || conn?.extendedSamplers == true,
                effectiveContextSize = resolvedCtx,
            )
        )
        _state.update { it.copy(lastBuiltPrompt = built) }
        return built
    }

    private fun persist(meta: ChatMeta, messages: List<Message>, touch: Boolean = true) {
        viewModelScope.launch { repo.saveChat(meta, messages, touch = touch) }
    }

    /* ------------------------------------------------------------------ local image generation */

    fun cancelImageGeneration() {
        Services.imageGen.cancelActive()
        imageJob?.cancel()
        imageJob = null
    }

    fun generateSceneImage(customPrompt: String? = null) {
        val st = _state.value
        val target = st.messages.lastOrNull { !it.isUser && !it.isNarrator }
            ?: st.messages.lastOrNull()
        if (target != null && customPrompt.isNullOrBlank()) {
            generateImageForMessage(target.id, customPrompt = null)
        } else if (target != null && !target.isUser && customPrompt != null) {
            generateImageForMessage(target.id, customPrompt = customPrompt)
        } else {
            // Standalone illustrated scene message
            val meta = st.meta ?: return
            val prompt = customPrompt?.trim().orEmpty().ifBlank { "atmospheric fantasy scene, detailed illustration" }
            val placeholder = Message(
                name = "Scene",
                isUser = false,
                isNarrator = true,
                hidden = true,
                swipes = listOf("*$prompt*"),
            )
            val updated = st.messages + placeholder
            _state.update { it.copy(messages = updated) }
            persist(meta, updated)
            generateImageForMessage(placeholder.id, customPrompt = prompt)
        }
    }

    fun generateImageForMessage(messageId: String, customPrompt: String? = null) {
        val st = _state.value
        val meta = st.meta ?: return
        val msg = st.messages.firstOrNull { it.id == messageId } ?: return
        val cfg = repo.settings.value.imageGen
        if (!Services.imageGen.isReady(cfg)) {
            _state.update {
                it.copy(error = "Local image model not ready. Open Settings -> Local Image Generation to download a model.")
            }
            return
        }
        val speaker = st.groupMembers.firstOrNull { it.id == msg.characterId } ?: st.character
        val recentCtx = st.messages.takeLast(4).joinToString(" ") { "${it.name}: ${it.text.take(120)}" }

        imageJob?.cancel()
        imageJob = viewModelScope.launch {
            runCatching {
                val prompt = customPrompt?.trim()?.takeIf { it.isNotBlank() }
                    ?: Services.imageGen.buildScenePrompt(
                        character = speaker,
                        sceneText = msg.text,
                        recentContext = recentCtx,
                        cfg = cfg,
                    )
                Services.imageGen.generate(
                    rawPrompt = prompt,
                    targetMessageId = messageId,
                )
            }.onSuccess { result ->
                updateMessageInState(messageId) { m -> m.withImage(result.fileName, result.prompt) }
                val latestMeta = _state.value.meta ?: meta
                persist(latestMeta, _state.value.messages, touch = false)
                _state.update { it.copy(statusHint = "Generated image in %.1fs".format(result.elapsedMs / 1000f)) }
            }.onFailure { e ->
                if (e !is CancellationException) {
                    _state.update { it.copy(error = "Image gen failed: ${e.message}") }
                }
            }
        }
    }

    fun removeMessageImage(messageId: String) {
        val st = _state.value
        val meta = st.meta ?: return
        val existing = st.messages.firstOrNull { it.id == messageId }?.imagePath.orEmpty()
        updateMessageInState(messageId) { m -> m.withImage("", "") }
        persist(meta, _state.value.messages, touch = false)
        if (existing.isNotBlank()) {
            viewModelScope.launch { runCatching { repo.generatedImageFile(existing).delete() } }
        }
    }

    private fun maybeAutoGenerateImage(targetMsgId: String) {
        val cfg = repo.settings.value.imageGen
        if (!cfg.enabled || cfg.triggerMode == ImageGenTriggerMode.MANUAL) return
        if (!Services.imageGen.isReady(cfg)) return
        val st = _state.value
        val aiCount = st.messages.count { !it.isUser && !it.isNarrator }
        val shouldRun = when (cfg.triggerMode) {
            ImageGenTriggerMode.AUTO_EVERY_REPLY -> true
            ImageGenTriggerMode.AUTO_EVERY_N -> aiCount > 0 && (aiCount % cfg.autoEveryNReplies.coerceAtLeast(1) == 0)
            ImageGenTriggerMode.MANUAL -> false
        }
        if (shouldRun) {
            generateImageForMessage(targetMsgId, customPrompt = null)
        }
    }
}
