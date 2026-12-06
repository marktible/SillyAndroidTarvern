package com.sillyandroid.tavern.engine

import com.sillyandroid.tavern.Services
import com.sillyandroid.tavern.api.effectiveContextSize
import com.sillyandroid.tavern.api.splitThinking
import com.sillyandroid.tavern.data.ChatMeta
import com.sillyandroid.tavern.data.ChatSummary
import com.sillyandroid.tavern.data.GenerationSettings
import com.sillyandroid.tavern.data.Message
import com.sillyandroid.tavern.data.RegexScript
import com.sillyandroid.tavern.data.SummarySettings
import com.sillyandroid.tavern.data.SummaryStyle

/**
 * Smart roleplay context summarization (rolling incremental memory) modelled after
 * SillyTavern's Summarize/Memory extension, upgraded with structured roleplay tracking.
 */
object ContextSummarizer {

    /** Resolves target Story Memory length in words (0 = Auto, scaling with story length & context size). */
    fun resolvedTargetWords(settings: SummarySettings, compactedMessageCount: Int, contextSize: Int): Int {
        if (settings.maxWords > 0) return settings.maxWords.coerceIn(80, 4000)
        val ctxWordCap = ((contextSize.toDouble() * 0.12) / 1.35).toInt().coerceIn(220, 1800)
        val scaled = 180 + compactedMessageCount.coerceAtLeast(0) * 8
        return scaled.coerceIn(180, ctxWordCap)
    }

    /** Computes summarizer max_tokens with extra headroom for reasoning/thinking models so summaries never truncate. */
    fun summarizerOutputTokens(targetWords: Int, isReasoningModel: Boolean): Int {
        val base = (targetWords * 2.2).toInt().coerceIn(384, 8192)
        return if (isReasoningModel) (base + 2048).coerceAtMost(12_288) else base
    }

    private fun looksLikeReasoningModel(modelId: String, requestReasoning: Boolean): Boolean {
        if (requestReasoning) return true
        val m = modelId.lowercase()
        return "r1" in m || "qwq" in m || "thinking" in m || "reasoner" in m ||
            "gemini-2.5" in m || "gpt-5" in m || Regex("(^|/)o[134](-|$)").containsMatchIn(m)
    }

    /** Effective token count at which auto-compact triggers (minimum of % of context and optional hard cap). */
    fun effectiveCompactThreshold(settings: SummarySettings, contextSize: Int): Int {
        val pct = if (settings.contextThresholdPercent > 0) {
            ((contextSize.toLong() * settings.contextThresholdPercent) / 100L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        } else Int.MAX_VALUE
        val cap = if (settings.maxContextTokensBeforeCompact > 0) settings.maxContextTokensBeforeCompact else Int.MAX_VALUE
        return minOf(pct, cap)
    }

    /** Estimates currently active (uncompacted) prompt tokens for the chat history + memory. */
    fun activeHistoryTokens(meta: ChatMeta, messages: List<Message>, settings: SummarySettings): Int {
        val visible = messages.filter { !it.hidden && it.text.isNotBlank() }
        val activeStart = if (settings.compactHistory && meta.summary.content.isNotBlank()) {
            meta.summary.summarizedUpTo.coerceIn(0, visible.size)
        } else 0
        val memTokens = if (meta.summary.content.isNotBlank()) Tokens.estimateMessage(meta.summary.content) else 0
        return memTokens + visible.drop(activeStart).sumOf { Tokens.estimateMessage(it.text) }
    }

    /** Returns true when auto-compact / auto-summarization should run in the background after a reply. */
    fun shouldAutoSummarize(
        meta: ChatMeta,
        messages: List<Message>,
        settings: SummarySettings,
        contextSize: Int,
    ): Boolean {
        if (!settings.enabled || !settings.autoSummarize || meta.summary.frozen) return false
        val visible = messages.filter { !it.hidden && it.text.isNotBlank() }
        val eligibleCount = (visible.size - settings.keepRecentMessages).coerceAtLeast(0)
        val delta = eligibleCount - meta.summary.summarizedUpTo
        if (delta < 2) return false
        if (settings.everyNMessages > 0 && delta >= settings.everyNMessages) return true
        val thresholdTokens = effectiveCompactThreshold(settings, contextSize)
        if (thresholdTokens == Int.MAX_VALUE || thresholdTokens <= 0) return false
        val activeTokens = activeHistoryTokens(meta, visible, settings)
        return activeTokens >= thresholdTokens
    }

    /**
     * Generates or incrementally updates the chat's story memory.
     * @param fullRebuild when true, summarizes all visible messages from scratch instead of incrementally.
     */
    suspend fun summarize(
        meta: ChatMeta,
        messages: List<Message>,
        charName: String,
        userName: String,
        settings: SummarySettings,
        fullRebuild: Boolean = false,
        includeRecent: Boolean = false,
    ): ChatSummary {
        val repo = Services.repo
        val conn = repo.connection(settings.connectionId)
            ?: repo.connection(repo.settings.value.activeConnectionId)
            ?: throw IllegalStateException("No API connection configured for summarization.")
        if (conn.model.isBlank()) {
            throw IllegalStateException("Select a model in Settings -> API Connection first.")
        }

        val visible = messages.filter { !it.hidden && it.text.isNotBlank() }
        require(visible.isNotEmpty()) { "Not enough messages to summarize yet." }

        val targetUpTo = if (includeRecent) {
            visible.size
        } else {
            val keepingRecent = (visible.size - settings.keepRecentMessages).coerceAtLeast(0)
            if (keepingRecent > 0) keepingRecent
            else if (fullRebuild) visible.size
            else throw IllegalArgumentException(
                "Need more than ${settings.keepRecentMessages} messages to compact while keeping recent turns raw."
            )
        }

        val existing = if (fullRebuild) "" else meta.summary.content.trim()
        val startIndex = if (fullRebuild || existing.isBlank()) 0 else meta.summary.summarizedUpTo.coerceIn(0, targetUpTo)
        val slice = visible.subList(startIndex, targetUpTo)
        if (slice.isEmpty() && existing.isNotBlank()) {
            return meta.summary.copy(summarizedUpTo = targetUpTo, updatedAt = System.currentTimeMillis())
        }

        // Scale transcript budget to the summarizer model's context window (up to 128K input tokens per pass)
        val summarizerCtx = effectiveContextSize(GenerationSettings(autoContextSize = true, contextSize = 32_768), conn)
        val transcriptBudget = ((summarizerCtx.toLong() * 60L) / 100L).coerceIn(8_000L, 128_000L).toInt()
        val targetWords = resolvedTargetWords(settings, targetUpTo, summarizerCtx)
        val transcript = buildTranscript(slice, maxTokens = transcriptBudget)
        val systemPrompt = buildSystemPrompt(settings, charName, userName)
        val userPrompt = buildString {
            if (existing.isNotBlank()) {
                append("EXISTING STORY MEMORY:\n")
                append(existing)
                append("\n\nNEW ROLEPLAY EXCHANGES TO MERGE IN:\n")
            } else {
                append("ROLEPLAY TRANSCRIPT TO SUMMARIZE:\n")
            }
            append(transcript)
            append("\n\nProduce the updated memory now. Stay under ~$targetWords words.")
        }

        val reasoningHeadroom = looksLikeReasoningModel(conn.model, conn.requestReasoning)
        val genSettings = GenerationSettings(
            temperature = 0.35f,
            overrideTemperature = true,
            maxTokens = summarizerOutputTokens(targetWords, reasoningHeadroom),
            contextSize = summarizerCtx,
            stream = false,
        )

        val res = Services.llm.generate(
            p = conn,
            s = genSettings,
            messages = listOf(
                ApiMessage("system", systemPrompt),
                ApiMessage("user", userPrompt),
            ),
            prefill = "",
            stream = false,
            onUpdate = { _, _ -> },
        )
        val (clean, _) = splitThinking(res.text)
        val summaryText = clean.trim()
        require(summaryText.isNotBlank()) { "Summarizer returned an empty response." }

        return meta.summary.copy(
            content = summaryText,
            summarizedUpTo = targetUpTo,
            updatedAt = System.currentTimeMillis(),
        )
    }

    private fun buildTranscript(messages: List<Message>, maxTokens: Int): String {
        val kept = ArrayDeque<String>()
        var used = 0
        for (m in messages.asReversed()) {
            val line = "${m.name.ifBlank { if (m.isUser) "User" else "Character" }}: ${m.text.trim()}"
            val t = Tokens.estimate(line)
            if (used + t > maxTokens && kept.isNotEmpty()) break
            used += t
            kept.addFirst(line)
        }
        return kept.joinToString("\n\n")
    }

    fun defaultPromptFor(style: SummaryStyle): String = when (style) {
        SummaryStyle.SMART_RP -> """
            You are an expert roleplay continuity archivist maintaining long-term memory for a story between {{user}} and {{char}}.
            Merge the existing memory (if any) with the new exchanges into a single updated, factual, spoiler-preserving summary.
            Never invent events. Preserve character names, exact promises, secrets, injuries, items, emotional shifts, and current location.
            Format concisely with these exact headings:
            Story So Far: (chronological key events)
            Relationships: (emotional state, trust, dynamics, tensions)
            Key Facts & Items: (promises, secrets, inventory, established lore)
            Current Scene: (where they are right now, time, immediate situation)
            Output ONLY the memory text — no intro, no meta commentary.
        """.trimIndent()
        SummaryStyle.NARRATIVE -> """
            Summarize the most important events from the roleplay between {{user}} and {{char}} in concise, chronological third-person prose.
            If an existing summary is given, smoothly update and condense it to include the new events while dropping minor filler.
            Output ONLY the summary text.
        """.trimIndent()
        SummaryStyle.BULLETS -> """
            Maintain a concise chronological bullet-point log of key plot beats, character decisions, relationship changes, and current location in the roleplay between {{user}} and {{char}}.
            Merge any existing summary with the new exchanges, keeping the list tight and factual.
            Output ONLY the bullet points.
        """.trimIndent()
    }

    private fun buildSystemPrompt(settings: SummarySettings, charName: String, userName: String): String {
        val raw = settings.customPrompt.trim().ifBlank { defaultPromptFor(settings.style) }
        return raw.replace("{{char}}", charName.ifBlank { "Character" })
            .replace("{{user}}", userName.ifBlank { "User" })
    }

    fun formatForPrompt(summaryText: String, template: String): String {
        if (summaryText.isBlank()) return ""
        val tpl = template.trim().ifBlank { "[Story Memory & Summary]\n{{summary}}" }
        return if (tpl.contains("{{summary}}")) tpl.replace("{{summary}}", summaryText.trim())
        else "$tpl\n${summaryText.trim()}"
    }
}

/** Applies SillyTavern-style find-and-replace Regex Scripts safely. */
object RegexEngine {
    fun apply(text: String, scripts: List<RegexScript>, isUser: Boolean): String {
        if (text.isEmpty() || scripts.isEmpty()) return text
        var result = text
        for (s in scripts) {
            if (!s.enabled || s.pattern.isBlank()) continue
            if (isUser && !s.applyToUser) continue
            if (!isUser && !s.applyToAi) continue
            runCatching {
                val opts = buildSet {
                    if (s.ignoreCase) add(RegexOption.IGNORE_CASE)
                    add(RegexOption.MULTILINE)
                }
                result = Regex(s.pattern, opts).replace(result, s.replacement)
            }
        }
        return result
    }
}
