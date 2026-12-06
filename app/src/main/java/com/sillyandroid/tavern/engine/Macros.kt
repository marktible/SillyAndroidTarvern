package com.sillyandroid.tavern.engine

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

/** Values used to substitute SillyTavern-style {{macros}}. */
data class MacroContext(
    val user: String = "User",
    val char: String = "",
    val group: String = "",
    val description: String = "",
    val personality: String = "",
    val scenario: String = "",
    val persona: String = "",
    val mesExamples: String = "",
    val charPrompt: String = "",
    val charJailbreak: String = "",
    val model: String = "",
    val lastMessage: String = "",
    val lastUserMessage: String = "",
    val lastCharMessage: String = "",
    val lastMessageId: Int = 0,
    val idleDuration: String = "just now",
    val input: String = "",
    val chatSeed: String = "",
)

object Macros {
    private val comment = Regex("""\{\{//[\s\S]*?\}\}""")
    private val trim = Regex("""(?:\r?\n)*\{\{trim\}\}(?:\r?\n)*""", RegexOption.IGNORE_CASE)
    private val random = Regex("""\{\{random\s?::?([^}]+)\}\}""", RegexOption.IGNORE_CASE)
    private val pick = Regex("""\{\{pick\s?::?([^}]+)\}\}""", RegexOption.IGNORE_CASE)
    private val roll = Regex("""\{\{roll[ :]([^}]+)\}\}""", RegexOption.IGNORE_CASE)
    private val banned = Regex("""\{\{banned\s+"[^"]*"\}\}""", RegexOption.IGNORE_CASE)
    private val reverse = Regex("""\{\{reverse:(.+?)\}\}""", RegexOption.IGNORE_CASE)
    private val dateFormat = Regex("""\{\{datetimeformat\s+([^}]+)\}\}""", RegexOption.IGNORE_CASE)
    private val simple = Regex("""\{\{([a-zA-Z_]+)\}\}""")

    /**
     * @param original value of {{original}} (used by character prompt overrides)
     */
    fun substitute(text: String, ctx: MacroContext, original: String? = null): String {
        if (text.isEmpty()) return text
        if (!text.contains("{{") && !text.contains("<USER>") && !text.contains("<BOT>") && !text.contains("<CHAR>")) return text
        var s = text
        s = comment.replace(s, "")
        s = banned.replace(s, "")
        s = s.replace("<USER>", ctx.user, ignoreCase = true)
            .replace("<BOT>", ctx.char, ignoreCase = true)
            .replace("<CHAR>", ctx.char, ignoreCase = true)
            .replace("<CHARIFNOTGROUP>", ctx.group.ifEmpty { ctx.char }, ignoreCase = true)
            .replace("<GROUP>", ctx.group.ifEmpty { ctx.char }, ignoreCase = true)

        val now = Date()
        s = simple.replace(s) { m ->
            when (m.groupValues[1].lowercase()) {
                "user" -> ctx.user
                "char" -> ctx.char
                "group", "charifnotgroup" -> ctx.group.ifEmpty { ctx.char }
                "description" -> ctx.description
                "personality" -> ctx.personality
                "scenario" -> ctx.scenario
                "persona" -> ctx.persona
                "mesexamples", "mesexamplesraw" -> ctx.mesExamples
                "charprompt" -> ctx.charPrompt
                "charjailbreak", "charinstruction" -> ctx.charJailbreak
                "model" -> ctx.model
                "lastmessage" -> ctx.lastMessage
                "lastusermessage" -> ctx.lastUserMessage
                "lastcharmessage" -> ctx.lastCharMessage
                "lastmessageid" -> ctx.lastMessageId.toString()
                "input" -> ctx.input
                "original" -> original ?: ""
                "newline" -> "\n"
                "noop" -> ""
                "time" -> SimpleDateFormat("h:mm a", Locale.getDefault()).format(now)
                "date" -> SimpleDateFormat("MMMM d, yyyy", Locale.getDefault()).format(now)
                "weekday" -> SimpleDateFormat("EEEE", Locale.getDefault()).format(now)
                "isotime" -> SimpleDateFormat("HH:mm", Locale.US).format(now)
                "isodate" -> SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now)
                "idle_duration" -> ctx.idleDuration
                "trim" -> m.value
                else -> m.value
            }
        }
        s = dateFormat.replace(s) { m ->
            runCatching { SimpleDateFormat(convertMomentFormat(m.groupValues[1].trim()), Locale.getDefault()).format(now) }.getOrDefault(m.value)
        }
        s = reverse.replace(s) { it.groupValues[1].reversed() }
        s = random.replace(s) { m -> options(m.groupValues[1]).let { if (it.isEmpty()) "" else it.random() } }
        s = pick.replace(s) { m ->
            val opts = options(m.groupValues[1])
            if (opts.isEmpty()) "" else opts[Random((ctx.chatSeed + m.value).hashCode()).nextInt(opts.size)]
        }
        s = roll.replace(s) { m -> rollDice(m.groupValues[1].trim()) ?: m.value }
        s = trim.replace(s, "")
        return s
    }

    private fun options(raw: String): List<String> =
        if (raw.contains("::")) raw.split("::") else raw.replace("\\,", "\u0000").split(',').map { it.replace("\u0000", ",").trim() }

    private fun rollDice(expr: String): String? {
        val m = Regex("""^(\d*)d(\d+)([+-]\d+)?$""", RegexOption.IGNORE_CASE).find(expr.replace(" ", ""))
            ?: return expr.toIntOrNull()?.let { (1..maxOf(1, it)).random().toString() }
        val count = m.groupValues[1].toIntOrNull() ?: 1
        val sides = m.groupValues[2].toIntOrNull() ?: return null
        val mod = m.groupValues[3].toIntOrNull() ?: 0
        if (sides < 1 || count > 1000) return null
        return ((1..count).sumOf { (1..sides).random() } + mod).toString()
    }

    private fun convertMomentFormat(f: String): String = f
        .replace("YYYY", "yyyy").replace("YY", "yy").replace("DD", "dd").replace("Do", "d")
        .replace("dddd", "EEEE").replace("ddd", "EEE").replace("A", "a")
}

/** Rough token estimate (SillyTavern falls back to ~3.35 chars/token without a tokenizer). */
object Tokens {
    fun estimate(text: String): Int = if (text.isEmpty()) 0 else (text.length / 3.35).toInt() + 1
    fun estimateMessage(content: String): Int = estimate(content) + 4
}
