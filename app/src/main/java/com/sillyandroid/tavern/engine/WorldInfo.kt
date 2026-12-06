package com.sillyandroid.tavern.engine

import com.sillyandroid.tavern.data.WiLogic
import com.sillyandroid.tavern.data.WiPosition
import com.sillyandroid.tavern.data.WorldEntry
import com.sillyandroid.tavern.data.WorldInfoSettings
import kotlin.random.Random

data class DepthInjection(val depth: Int, val role: String, val content: String, val order: Int = 100)

data class WorldInfoResult(
    val before: String = "",
    val after: String = "",
    val anTop: List<String> = emptyList(),
    val anBottom: List<String> = emptyList(),
    val emTop: List<String> = emptyList(),
    val emBottom: List<String> = emptyList(),
    val depth: List<DepthInjection> = emptyList(),
    val activated: List<WorldEntry> = emptyList(),
)

/**
 * Keyword-triggered lore insertion modelled after SillyTavern's World Info:
 * constant entries, primary / secondary keys with selective logic, regex keys,
 * probability, recursion, token budget and insertion positions.
 */
object WorldInfo {

    /**
     * @param chatNewestFirst chat messages already formatted for scanning (optionally "Name: text"), newest first.
     */
    fun scan(
        entries: List<WorldEntry>,
        chatNewestFirst: List<String>,
        settings: WorldInfoSettings,
        budgetTokens: Int,
        macro: (String) -> String,
    ): WorldInfoResult {
        val candidates = entries.filter { !it.disable && (it.content.isNotBlank()) }
        if (candidates.isEmpty()) return WorldInfoResult()

        val activated = LinkedHashMap<WorldEntry, Unit>()
        fun buffer(depth: Int) = chatNewestFirst.take(depth.coerceAtLeast(0)).joinToString("\n")

        // constant entries first
        candidates.filter { it.constant }.forEach { if (passesProbability(it)) activated[it] = Unit }

        // primary pass over chat
        for (e in candidates) {
            if (e in activated || e.constant) continue
            val text = buffer(e.scanDepth ?: settings.scanDepth)
            if (text.isNotEmpty() && matches(e, text, settings, macro) && passesProbability(e)) activated[e] = Unit
        }

        // recursive passes over activated content
        if (settings.recursive) {
            var step = 0
            var newlyAdded = activated.keys.toList()
            while (step < settings.maxRecursionSteps && newlyAdded.isNotEmpty()) {
                val recBuffer = newlyAdded.filterNot { it.preventRecursion }.joinToString("\n") { macro(it.content) }
                if (recBuffer.isBlank()) break
                val added = mutableListOf<WorldEntry>()
                for (e in candidates) {
                    if (e in activated || e.excludeRecursion) continue
                    if (matches(e, recBuffer, settings, macro) && passesProbability(e)) {
                        activated[e] = Unit; added += e
                    }
                }
                newlyAdded = added
                step++
            }
        }

        // budget: highest order first
        var used = 0
        val accepted = mutableListOf<WorldEntry>()
        for (e in activated.keys.sortedByDescending { it.order }) {
            val t = Tokens.estimate(e.content)
            if (budgetTokens > 0 && used + t > budgetTokens && !e.constant) continue
            used += t
            accepted += e
        }
        // insertion: ascending order so that higher order lands closer to the end
        val ordered = accepted.sortedBy { it.order }
        fun join(pos: Int) = ordered.filter { it.position == pos }.map { macro(it.content) }
        return WorldInfoResult(
            before = join(WiPosition.BEFORE_CHAR).joinToString("\n"),
            after = join(WiPosition.AFTER_CHAR).joinToString("\n"),
            anTop = join(WiPosition.AN_TOP),
            anBottom = join(WiPosition.AN_BOTTOM),
            emTop = join(WiPosition.EM_TOP),
            emBottom = join(WiPosition.EM_BOTTOM),
            depth = ordered.filter { it.position == WiPosition.AT_DEPTH }.map {
                DepthInjection(it.depth, roleName(it.role), macro(it.content), it.order)
            },
            activated = ordered,
        )
    }

    private fun roleName(r: Int?) = when (r) { 1 -> "user"; 2 -> "assistant"; else -> "system" }

    private fun passesProbability(e: WorldEntry): Boolean =
        !e.useProbability || e.probability >= 100 || Random.nextInt(100) < e.probability

    private fun matches(e: WorldEntry, text: String, s: WorldInfoSettings, macro: (String) -> String): Boolean {
        val keys = e.key.map { macro(it).trim() }.filter { it.isNotEmpty() }
        if (keys.isEmpty()) return false
        val cs = e.caseSensitive ?: s.caseSensitive
        val ww = e.matchWholeWords ?: s.matchWholeWords
        if (keys.none { keyMatch(it, text, cs, ww) }) return false
        val secondary = e.keysecondary.map { macro(it).trim() }.filter { it.isNotEmpty() }
        if (!e.selective || secondary.isEmpty()) return true
        val hits = secondary.map { keyMatch(it, text, cs, ww) }
        return when (e.selectiveLogic) {
            WiLogic.AND_ALL -> hits.all { it }
            WiLogic.NOT_ANY -> hits.none { it }
            WiLogic.NOT_ALL -> !hits.all { it }
            else -> hits.any { it }
        }
    }

    private val regexKey = Regex("""^/(.+)/([gimsuy]*)$""")

    fun keyMatch(key: String, text: String, caseSensitive: Boolean, wholeWords: Boolean): Boolean {
        regexKey.find(key)?.let { m ->
            val opts = buildSet {
                if ('i' in m.groupValues[2]) add(RegexOption.IGNORE_CASE)
                if ('m' in m.groupValues[2]) add(RegexOption.MULTILINE)
                if ('s' in m.groupValues[2]) add(RegexOption.DOT_MATCHES_ALL)
            }
            return runCatching { Regex(m.groupValues[1], opts).containsMatchIn(text) }.getOrDefault(false)
        }
        val hay = if (caseSensitive) text else text.lowercase()
        val needle = if (caseSensitive) key else key.lowercase()
        if (!wholeWords || needle.contains(' ')) return hay.contains(needle)
        return Regex("""(?:^|\W)(${Regex.escape(needle)})(?:$|\W)""").containsMatchIn(hay)
    }
}
