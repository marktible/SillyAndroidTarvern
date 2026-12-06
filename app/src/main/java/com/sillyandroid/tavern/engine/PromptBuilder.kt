package com.sillyandroid.tavern.engine

import com.sillyandroid.tavern.data.AuthorNote
import com.sillyandroid.tavern.data.Character
import com.sillyandroid.tavern.data.ChatMeta
import com.sillyandroid.tavern.data.ExtensionSettings
import com.sillyandroid.tavern.data.GenerationSettings
import com.sillyandroid.tavern.data.Group
import com.sillyandroid.tavern.data.Lorebook
import com.sillyandroid.tavern.data.Message
import com.sillyandroid.tavern.data.Persona
import com.sillyandroid.tavern.data.PromptIds
import com.sillyandroid.tavern.data.WorldInfoSettings

enum class GenType { NORMAL, REGENERATE, SWIPE, CONTINUE, IMPERSONATE }

data class ApiMessage(val role: String, val content: String)

/** One block of the final prompt, used by the prompt inspector. */
data class PromptPart(val label: String, val role: String, val content: String) {
    val tokens: Int get() = Tokens.estimateMessage(content)
}

data class BuiltPrompt(
    val messages: List<ApiMessage>,
    val prefill: String,
    val parts: List<PromptPart>,
    val totalTokens: Int,
    val historyIncluded: Int,
    val historyTotal: Int,
    val activatedLore: List<String>,
    val compactedCount: Int = 0,
    val effectiveContextSize: Int = 0,
)

data class PromptInput(
    val type: GenType,
    val character: Character,
    val group: Group? = null,
    val groupMembers: List<Character> = emptyList(),
    val persona: Persona,
    val chat: ChatMeta,
    /** Visible chat messages (oldest first) that form the history for this generation. */
    val history: List<Message>,
    val settings: GenerationSettings,
    val wiSettings: WorldInfoSettings,
    val extensions: ExtensionSettings = ExtensionSettings(),
    val lorebooks: List<Lorebook>,
    val model: String,
    val supportsPrefill: Boolean,
    /** Resolved context limit in tokens (from model metadata or manual preset override). */
    val effectiveContextSize: Int = settings.contextSize,
    /** Text added as a user turn when the user sends an empty message (ST "send if empty"). */
    val extraUserTurn: String? = null,
)

/**
 * Builds a Chat Completion prompt the way SillyTavern's prompt manager does: ordered system
 * prompts & markers, world info, example dialogues, trimmed chat history, in-chat depth
 * injections (author's note, character note, lore), post-history instructions and prefill.
 */
object PromptBuilder {

    private class Slot(val label: String, val role: String, val content: String)

    fun build(input: PromptInput): BuiltPrompt {
        val s = input.settings
        val c = input.character
        val isGroup = input.group != null
        val visible = input.history.filter { !it.hidden }

        val lastUser = visible.lastOrNull { it.isUser }?.text ?: ""
        val lastChar = visible.lastOrNull { !it.isUser && !it.isNarrator }?.text ?: ""
        val baseCtx = MacroContext(
            user = input.persona.name,
            char = c.name,
            group = if (isGroup) input.groupMembers.joinToString(", ") { it.name } else "",
            persona = input.persona.description,
            model = input.model,
            lastMessage = visible.lastOrNull()?.text ?: "",
            lastUserMessage = lastUser,
            lastCharMessage = lastChar,
            lastMessageId = (input.history.size - 1).coerceAtLeast(0),
            idleDuration = idle(visible.lastOrNull { it.isUser }?.sendDate),
            chatSeed = input.chat.id,
        )
        val m0: (String) -> String = { Macros.substitute(it, baseCtx) }
        val scenarioRaw = input.chat.scenarioOverride.ifBlank { c.scenario }
        val ctx = baseCtx.copy(
            description = m0(c.description.trim()),
            personality = m0(c.personality.trim()),
            scenario = m0(scenarioRaw.trim()),
            persona = m0(input.persona.description.trim()),
            mesExamples = m0(c.mesExample.trim()),
            charPrompt = m0(c.systemPrompt.trim()),
            charJailbreak = m0(c.postHistoryInstructions.trim()),
        )
        val m: (String) -> String = { Macros.substitute(it, ctx) }

        // ---------------------------------------------------------- summary & auto-compact
        val sumCfg = input.extensions.summary
        val summaryText = if (sumCfg.enabled && input.chat.summary.content.isNotBlank()) {
            m(ContextSummarizer.formatForPrompt(input.chat.summary.content, sumCfg.template))
        } else ""
        val compactedCount = if (sumCfg.enabled && sumCfg.compactHistory && summaryText.isNotBlank() && input.chat.summary.summarizedUpTo > 0) {
            input.chat.summary.summarizedUpTo.coerceIn(0, visible.size)
        } else 0
        val activeVisible = if (compactedCount > 0) visible.drop(compactedCount) else visible
        val activePromptExts = input.extensions.promptExtensions.filter { it.enabled && it.prompt.isNotBlank() }

        // ---------------------------------------------------------- world info
        val baseScanTexts = activeVisible.asReversed().map { if (input.wiSettings.includeNames) "${it.name}: ${it.text}" else it.text }
        val scanTexts = if (summaryText.isNotBlank() && sumCfg.scanForWorldInfo) baseScanTexts + summaryText else baseScanTexts
        val ctxSize = input.effectiveContextSize.coerceAtLeast(2048)
        val reservedOut = s.maxTokens.coerceAtMost(ctxSize / 2)
        val budgetTotal = (ctxSize - reservedOut).coerceAtLeast(512)
        val allEntries = input.lorebooks.flatMap { it.entries }
        val wi = WorldInfo.scan(allEntries, scanTexts, input.wiSettings, budgetTotal * input.wiSettings.budgetPercent / 100, m)

        // ---------------------------------------------------------- main / jailbreak overrides
        val prompts = s.prompts
        val presetMain = prompts.firstOrNull { it.identifier == PromptIds.MAIN }?.content ?: ""
        val presetJb = prompts.firstOrNull { it.identifier == PromptIds.JAILBREAK }?.content ?: ""
        val mainText = if (s.preferCharacterPrompt && c.systemPrompt.isNotBlank())
            Macros.substitute(c.systemPrompt, ctx, original = m(presetMain)) else m(presetMain)
        val jbText = if (s.preferCharacterJailbreak && c.postHistoryInstructions.isNotBlank())
            Macros.substitute(c.postHistoryInstructions, ctx, original = m(presetJb)) else m(presetJb)

        // ---------------------------------------------------------- persona & author's note
        val personaText = ctx.persona
        val note: AuthorNote = input.chat.authorNote
        val userCount = visible.count { it.isUser }
        val noteActive = note.content.isNotBlank() && note.interval > 0 && (userCount % note.interval == 0)
        val anParts = buildList {
            addAll(wi.anTop)
            if (input.persona.position == 1 && personaText.isNotBlank()) add(personaText)
            if (noteActive) add(m(note.content))
            addAll(wi.anBottom)
            if (input.persona.position == 2 && personaText.isNotBlank()) add(personaText)
        }
        val anText = anParts.filter { it.isNotBlank() }.joinToString("\n")

        // ---------------------------------------------------------- examples
        val exampleBlocks = parseExamples(ctx.mesExamples).map { block ->
            Slot("Example dialogue", "system", "${m(s.newExampleChatPrompt)}\n$block")
        }
        val emTop = wi.emTop.map { Slot("World Info (examples top)", "system", it) }
        val emBottom = wi.emBottom.map { Slot("World Info (examples bottom)", "system", it) }
        val exampleSlots = emTop + exampleBlocks + emBottom

        // ---------------------------------------------------------- depth injections
        val injections = mutableListOf<DepthInjection>()
        if (anText.isNotBlank() && note.position == 1) injections += DepthInjection(note.depth, note.role, anText)
        if (summaryText.isNotBlank() && sumCfg.position == 1) injections += DepthInjection(sumCfg.depth, sumCfg.role, summaryText, order = 50)
        activePromptExts.filter { it.position == 1 }.forEach { ext ->
            injections += DepthInjection(ext.depth, ext.role, m(ext.prompt), order = 90)
        }
        if (c.depthPrompt.prompt.isNotBlank()) injections += DepthInjection(c.depthPrompt.depth, c.depthPrompt.role, m(c.depthPrompt.prompt))
        if (input.persona.position == 4 && personaText.isNotBlank()) injections += DepthInjection(input.persona.depth, input.persona.role, personaText)
        injections += wi.depth
        prompts.filter { it.enabled && !it.marker && it.injectionPosition == 1 && it.content.isNotBlank() }
            .forEach { injections += DepthInjection(it.injectionDepth, it.role, m(it.content)) }

        // ---------------------------------------------------------- relative slots in prompt order
        val before = mutableListOf<Slot>()   // before chat history
        val after = mutableListOf<Slot>()    // after chat history
        var seenHistory = false
        var examplesIndex = -1
        if (summaryText.isNotBlank() && sumCfg.position == 2) before += Slot("Story Memory (Summary)", sumCfg.role, summaryText)
        if (anText.isNotBlank() && note.position == 2) before += Slot("Author's Note", "system", anText)
        for (p in prompts) {
            if (!p.enabled) continue
            if (p.identifier == PromptIds.HISTORY) { seenHistory = true; continue }
            if (!p.marker && p.injectionPosition == 1) continue
            val target = if (seenHistory) after else before
            when (p.identifier) {
                PromptIds.MAIN -> {
                    if (mainText.isNotBlank()) target += Slot("Main Prompt", p.role, mainText)
                    if (summaryText.isNotBlank() && sumCfg.position == 0) target += Slot("Story Memory (Summary)", sumCfg.role, summaryText)
                    activePromptExts.filter { it.position == 0 }.forEach { ext ->
                        target += Slot(ext.name, ext.role, m(ext.prompt))
                    }
                    if (anText.isNotBlank() && note.position == 0) target += Slot("Author's Note", "system", anText)
                }
                PromptIds.JAILBREAK -> if (jbText.isNotBlank()) target += Slot("Post-History Instructions", p.role, jbText)
                PromptIds.WI_BEFORE -> if (wi.before.isNotBlank()) target += Slot("World Info (before)", "system", wi.before)
                PromptIds.WI_AFTER -> if (wi.after.isNotBlank()) target += Slot("World Info (after)", "system", wi.after)
                PromptIds.PERSONA -> if (input.persona.position == 0 && personaText.isNotBlank()) target += Slot("Persona", "system", personaText)
                PromptIds.CHAR_DESC -> if (isGroup) {
                    // Group "swap" mode: current speaker's card. Other members get a short mention.
                    if (ctx.description.isNotBlank()) target += Slot("Char Description", "system", ctx.description)
                } else if (ctx.description.isNotBlank()) target += Slot("Char Description", "system", ctx.description)
                PromptIds.CHAR_PERSONALITY -> if (ctx.personality.isNotBlank()) target += Slot("Char Personality", "system", ctx.personality)
                PromptIds.SCENARIO -> if (ctx.scenario.isNotBlank()) target += Slot("Scenario", "system", ctx.scenario)
                PromptIds.EXAMPLES -> { examplesIndex = target.size; if (target === after) examplesIndex = -2 }
                else -> if (p.content.isNotBlank()) target += Slot(p.name, p.role, m(p.content))
            }
        }

        // ---------------------------------------------------------- tail prompts (type specific)
        val tail = mutableListOf<Slot>()
        activePromptExts.filter { it.position == 2 }.forEach { ext ->
            tail += Slot(ext.name, ext.role, m(ext.prompt))
        }
        if (isGroup && input.type != GenType.IMPERSONATE && s.groupNudgePrompt.isNotBlank())
            tail += Slot("Group Nudge", "system", m(s.groupNudgePrompt))
        if (input.type == GenType.IMPERSONATE && s.impersonationPrompt.isNotBlank())
            tail += Slot("Impersonation Prompt", "system", m(s.impersonationPrompt))

        // continue handling
        var historyMsgs = activeVisible
        var prefill = if (input.type == GenType.IMPERSONATE) "" else m(s.assistantPrefill)
        if (input.type == GenType.CONTINUE) {
            val last = activeVisible.lastOrNull() ?: visible.lastOrNull()
            if (last != null && s.continuePrefill && input.supportsPrefill && !last.isUser) {
                historyMsgs = if (activeVisible.isNotEmpty()) activeVisible.dropLast(1) else emptyList()
                prefill = (if (prefill.isNotBlank()) prefill + "\n\n" else "") + last.text
            } else if (s.continueNudgePrompt.isNotBlank()) {
                if (historyMsgs.isEmpty() && last != null) historyMsgs = listOf(last)
                tail += Slot("Continue Nudge", "system", m(s.continueNudgePrompt))
            }
        }

        // ---------------------------------------------------------- history to api messages
        val historyApi: List<Pair<ApiMessage, Message?>> = historyMsgs.map { msg ->
            val role = when {
                msg.isNarrator -> "system"
                msg.isUser -> "user"
                else -> "assistant"
            }
            val content = if (isGroup && !msg.isNarrator) "${msg.name}: ${msg.text}" else msg.text
            ApiMessage(role, content) to msg
        } + listOfNotNull(input.extraUserTurn?.takeIf { it.isNotBlank() }?.let { ApiMessage("user", m(it)) to null })

        val newChatSlot = Slot(
            "New Chat separator", "system",
            if (isGroup) m(s.newGroupChatPrompt) else m(s.newChatPrompt),
        )

        // ---------------------------------------------------------- budget
        val budget = budgetTotal
        fun slotTokens(l: List<Slot>) = l.sumOf { Tokens.estimateMessage(it.content) }
        var used = slotTokens(before) + slotTokens(after) + slotTokens(tail) + injections.sumOf { Tokens.estimateMessage(it.content) } +
            Tokens.estimate(prefill) + (if (newChatSlot.content.isNotBlank()) Tokens.estimateMessage(newChatSlot.content) else 0)
        val pinnedExamples = s.pinExamples && examplesIndex != -1
        if (pinnedExamples) used += slotTokens(exampleSlots)

        val keptHistory = ArrayDeque<ApiMessage>()
        for ((api, _) in historyApi.asReversed()) {
            val t = Tokens.estimateMessage(api.content)
            if (used + t > budget && keptHistory.isNotEmpty()) break
            used += t
            keptHistory.addFirst(api)
        }
        var finalExamples = emptyList<Slot>()
        if (examplesIndex != -1) {
            if (pinnedExamples) finalExamples = exampleSlots else {
                val kept = mutableListOf<Slot>()
                for (ex in exampleSlots) {
                    val t = Tokens.estimateMessage(ex.content)
                    if (used + t > budget) break
                    used += t; kept += ex
                }
                finalExamples = kept
            }
        }

        // ---------------------------------------------------------- assemble
        val parts = mutableListOf<PromptPart>()
        fun addSlots(l: List<Slot>) = l.forEach { parts += PromptPart(it.label, it.role, it.content) }
        if (examplesIndex >= 0) {
            addSlots(before.subList(0, examplesIndex.coerceAtMost(before.size)))
            addSlots(finalExamples)
            addSlots(before.subList(examplesIndex.coerceAtMost(before.size), before.size))
        } else addSlots(before)

        // history with injections
        val hist = keptHistory.map { PromptPart(if (it.role == "user") "Chat (user)" else if (it.role == "assistant") "Chat (assistant)" else "Chat (system)", it.role, it.content) }.toMutableList()
        val byDepth = injections.groupBy { it.depth.coerceAtLeast(0) }.toSortedMap(compareByDescending { it })
        for ((depth, list) in byDepth) {
            val idx = (hist.size - depth).coerceIn(0, hist.size)
            val grouped = list.groupBy { it.role }
            val inject = listOf("system", "user", "assistant").mapNotNull { r ->
                grouped[r]?.sortedBy { it.order }?.joinToString("\n") { it.content }?.takeIf { it.isNotBlank() }?.let { PromptPart("Injection @$depth", r, it) }
            }
            hist.addAll(idx, inject)
        }
        if (newChatSlot.content.isNotBlank()) parts += PromptPart(newChatSlot.label, newChatSlot.role, newChatSlot.content)
        parts.addAll(hist)
        addSlots(after)
        if (examplesIndex == -2) addSlots(finalExamples)
        addSlots(tail)

        var api = parts.filter { it.content.isNotBlank() }.map { ApiMessage(it.role, it.content) }
        if (s.squashSystemMessages) api = squash(api)
        if (prefill.isNotBlank()) parts += PromptPart("Assistant Prefill", "assistant", prefill)

        return BuiltPrompt(
            messages = api,
            prefill = prefill,
            parts = parts,
            totalTokens = parts.sumOf { it.tokens },
            historyIncluded = keptHistory.size,
            historyTotal = visible.size,
            activatedLore = wi.activated.map { it.comment.ifBlank { it.key.firstOrNull() ?: "entry ${it.uid}" } },
            compactedCount = compactedCount,
            effectiveContextSize = ctxSize,
        )
    }

    private fun squash(list: List<ApiMessage>): List<ApiMessage> {
        val out = mutableListOf<ApiMessage>()
        for (msg in list) {
            val last = out.lastOrNull()
            if (last != null && last.role == "system" && msg.role == "system") out[out.lastIndex] = ApiMessage("system", last.content + "\n" + msg.content)
            else out += msg
        }
        return out
    }

    /** Splits mes_example on <START> into blocks. */
    fun parseExamples(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        val normalized = if (raw.trimStart().startsWith("<START>", ignoreCase = true)) raw else "<START>\n$raw"
        return normalized.split(Regex("<START>", RegexOption.IGNORE_CASE)).map { it.trim() }.filter { it.isNotEmpty() }
    }

    private fun idle(t: Long?): String {
        if (t == null) return "just now"
        val mins = (System.currentTimeMillis() - t) / 60000
        return when {
            mins < 1 -> "just now"
            mins < 60 -> "$mins minutes"
            mins < 60 * 24 -> "${mins / 60} hours"
            else -> "${mins / 1440} days"
        }
    }
}
