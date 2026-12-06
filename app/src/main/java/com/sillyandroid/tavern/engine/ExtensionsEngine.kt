package com.sillyandroid.tavern.engine

import com.sillyandroid.tavern.Services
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

    /** Returns true when auto-summarization should run in the background after a reply. */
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
        if (delta <= 0) return false
        if (settings.everyNMessages > 0 && delta >= settings.everyNMessages) return true
        val totalTokens = visible.sumOf { Tokens.estimateMessage(it.text) }
        val thresholdTokens = (contextSize * settings.contextThresholdPercent) / 100
        return thresholdTokens > 0 && totalTokens >= thresholdTokens && delta >= 4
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

        val targetUpTo = if (fullRebuild || includeRecent) {
            visible.size
        } else {
            (visible.size - settings.keepRecentMessages).coerceAtLeast(1)
        }

        val existing = if (fullRebuild) "" else meta.summary.content.trim()
        val startIndex = if (fullRebuild || existing.isBlank()) 0 else meta.summary.summarizedUpTo.coerceIn(0, targetUpTo)
        val slice = visible.subList(startIndex, targetUpTo)
        if (slice.isEmpty() && existing.isNotBlank()) {
            return meta.summary.copy(summarizedUpTo = targetUpTo, updatedAt = System.currentTimeMillis())
        }

        // Format transcript, trimming oldest chunks if extremely large so we never overflow the summary model
        val transcript = buildTranscript(slice, maxTokens = 9000)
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
            append("\n\nProduce the updated memory now. Stay under ~${settings.maxWords} words.")
        }

        val genSettings = GenerationSettings(
            temperature = 0.35f,
            maxTokens = (settings.maxWords * 2).coerceIn(256, 1600),
            contextSize = 16384,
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
