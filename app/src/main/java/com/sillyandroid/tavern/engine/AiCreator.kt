package com.sillyandroid.tavern.engine

import com.sillyandroid.tavern.Services
import com.sillyandroid.tavern.api.splitThinking
import com.sillyandroid.tavern.data.AppJson
import com.sillyandroid.tavern.data.Character
import com.sillyandroid.tavern.data.ConnectionProfile
import com.sillyandroid.tavern.data.GenerationSettings
import com.sillyandroid.tavern.data.Lorebook
import com.sillyandroid.tavern.data.Persona
import com.sillyandroid.tavern.data.WiPosition
import com.sillyandroid.tavern.data.WorldEntry
import com.sillyandroid.tavern.data.arr
import com.sillyandroid.tavern.data.bool
import com.sillyandroid.tavern.data.int
import com.sillyandroid.tavern.data.str
import com.sillyandroid.tavern.data.strings
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

enum class AiCreateKind(val label: String) {
    CHARACTER("Character"),
    LOREBOOK("Lorebook"),
    LORE_ENTRY("Lore Entry"),
    PERSONA("Persona"),
}

sealed class AiCreatedItem {
    data class CreatedCharacter(val character: Character) : AiCreatedItem()
    data class CreatedLorebook(val lorebook: Lorebook) : AiCreatedItem()
    data class CreatedLoreEntry(val entry: WorldEntry) : AiCreatedItem()
    data class CreatedPersona(val persona: Persona) : AiCreatedItem()
}

/**
 * Uses the user's active LLM connection to generate SillyTavern-ready Characters,
 * Lorebooks, World Info entries, and Personas — either from a user prompt or automatically.
 */
object AiCreator {

    private val characterSeeds = listOf(
        "an eccentric clockwork alchemist running a hidden shop in a rain-soaked steampunk city",
        "a sharp-tongued starship navigator stranded with the user on an uncharted ocean moon",
        "a warm-hearted retired knight who now runs a cozy mountain inn full of secrets",
        "a mischievous spirit bound to an antique lantern who grants clever, literal advice",
        "a nocturnal cyber-detective hunting rogue AIs through neon alleys",
        "a soft-spoken royal archivist guarding forbidden maps in a floating library",
        "a witty bounty hunter with a soft spot for stray creatures and bad coffee",
    )

    private val lorebookSeeds = listOf(
        "a floating archipelago of sky-islands powered by ancient wind crystals, factions, airships, and sky-pirates",
        "a cozy twilight city where humans and quiet spirits share tearooms, markets, and unspoken rules",
        "a sprawling cyberpunk megastructure divided into vertical strata, syndicates, and neural-net myths",
        "a mythic dark-fantasy frontier of ruined citadels, forgotten gods, and lantern-bearing wardens",
        "a deep-space research station orbiting a singing anomaly with rival corporations and strange flora",
    )

    private val personaSeeds = listOf(
        "a curious traveling cartographer who sketches ruins and keeps a leather satchel of oddities",
        "a clever freelance courier with quick reflexes, a dry sense of humor, and a mysterious past",
        "an observant apprentice scholar seeking lost folklore across distant towns",
        "a laid-back mechanic who can fix almost any machine with duct tape and stubbornness",
    )

    private fun requireConnection(): ConnectionProfile {
        val repo = Services.repo
        val conn = repo.connection(repo.settings.value.activeConnectionId)
            ?: throw IllegalStateException("No API connection configured. Set one up in Settings -> API Connection first.")
        if (conn.model.isBlank()) {
            throw IllegalStateException("Select a model in Settings -> API Connection first.")
        }
        return conn
    }

    private suspend fun askJson(system: String, user: String, maxTokens: Int = 2000): JsonObject {
        val conn = requireConnection()
        val settings = GenerationSettings(
            temperature = 0.9f,
            maxTokens = maxTokens,
            contextSize = 16384,
            stream = false,
        )
        val res = Services.llm.generate(
            p = conn,
            s = settings,
            messages = listOf(
                ApiMessage("system", system),
                ApiMessage("user", user),
            ),
            prefill = "",
            stream = false,
            onUpdate = { _, _ -> },
        )
        val (clean, _) = splitThinking(res.text)
        return extractJsonObject(clean)
    }

    suspend fun generateCharacter(idea: String): Character {
        val promptIdea = idea.trim().ifEmpty { characterSeeds.random() }
        val system = """
            You create rich, well-written SillyTavern roleplay character cards.
            Return ONLY a single valid JSON object (no markdown fences, no commentary) with these exact keys:
            - "name": string (character's name)
            - "description": string (detailed appearance, background, quirks, speech style; use {{char}} and {{user}})
            - "personality": string (concise personality summary, 1-2 sentences)
            - "scenario": string (the setting and initial situation between {{char}} and {{user}})
            - "first_mes": string (an engaging, atmospheric opening message from {{char}} using *actions* and "dialogue")
            - "mes_example": string (2 short example exchanges starting with <START>, using {{user}}: and {{char}}:)
            - "alternate_greetings": array of 1 alternative opening greeting string
            - "tags": array of 3 to 5 short lowercase tags
        """.trimIndent()

        val obj = askJson(system, "Create a SillyTavern character card based on: $promptIdea", maxTokens = 2200)
        return Character(
            name = obj.str("name")?.trim().orEmpty().ifBlank { "Unnamed Character" },
            description = obj.str("description")?.trim().orEmpty(),
            personality = obj.str("personality")?.trim().orEmpty(),
            scenario = obj.str("scenario")?.trim().orEmpty(),
            firstMes = obj.str("first_mes")?.trim().orEmpty(),
            mesExample = obj.str("mes_example")?.trim().orEmpty(),
            alternateGreetings = obj.arr("alternate_greetings")?.strings()?.filter { it.isNotBlank() } ?: emptyList(),
            tags = obj.arr("tags")?.strings()?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList(),
        )
    }

    suspend fun generateLorebook(idea: String, entryCount: Int = 6): Lorebook {
        val promptIdea = idea.trim().ifEmpty { lorebookSeeds.random() }
        val count = entryCount.coerceIn(3, 12)
        val system = """
            You create SillyTavern World Info / Lorebooks for rich roleplay settings.
            Return ONLY a single valid JSON object (no markdown fences, no commentary) with these exact keys:
            - "name": string (title of the lorebook)
            - "description": string (short overview of the world)
            - "entries": array of $count objects, each with:
              - "comment": string (entry title, e.g. "The Silver Spire")
              - "keys": array of 2 to 5 trigger keywords (lowercase words/phrases that mention this topic)
              - "content": string (concise, evocative lore paragraph, 2-4 sentences)
              - "constant": boolean (true for 1 core world overview entry, false for keyword-triggered entries)
        """.trimIndent()

        val obj = askJson(system, "Create a lorebook with $count entries for: $promptIdea", maxTokens = 2600)
        val entries = obj.arr("entries").orEmpty().mapIndexedNotNull { idx, el ->
            val eo = el as? JsonObject ?: return@mapIndexedNotNull null
            val content = eo.str("content")?.trim().orEmpty()
            if (content.isBlank()) return@mapIndexedNotNull null
            WorldEntry(
                uid = idx,
                comment = eo.str("comment")?.trim() ?: eo.str("name")?.trim() ?: "Entry ${idx + 1}",
                key = eo.arr("keys")?.strings()?.map { it.trim() }?.filter { it.isNotEmpty() }
                    ?: eo.arr("key")?.strings()?.map { it.trim() }?.filter { it.isNotEmpty() }
                    ?: emptyList(),
                content = content,
                constant = eo.bool("constant") ?: (idx == 0),
                order = 100 + idx * 5,
                position = WiPosition.BEFORE_CHAR,
            )
        }
        require(entries.isNotEmpty()) { "AI returned no lore entries. Try again." }
        return Lorebook(
            name = obj.str("name")?.trim().orEmpty().ifBlank { "AI Lorebook" },
            description = obj.str("description")?.trim().orEmpty(),
            entries = entries,
        )
    }

    suspend fun generateLoreEntry(book: Lorebook, idea: String): WorldEntry {
        val existingTitles = book.entries.take(15).mapNotNull { it.comment.takeIf { c -> c.isNotBlank() } }.joinToString(", ")
        val promptIdea = idea.trim().ifEmpty { "Invent a compelling new location, faction, character, item, or rumor that fits this world and does not duplicate existing entries." }
        val system = """
            You add a single World Info entry to an existing SillyTavern lorebook.
            Return ONLY a single valid JSON object (no markdown fences, no commentary) with:
            - "comment": string (entry title)
            - "keys": array of 2 to 5 trigger keywords
            - "content": string (2-4 evocative sentences of lore)
            - "constant": boolean (usually false)
            - "order": integer (default 100)
        """.trimIndent()
        val user = buildString {
            append("Lorebook: ${book.name}\n")
            if (book.description.isNotBlank()) append("Overview: ${book.description}\n")
            if (existingTitles.isNotBlank()) append("Existing entries: $existingTitles\n")
            append("New entry request: $promptIdea")
        }
        val obj = askJson(system, user, maxTokens = 900)
        val nextUid = (book.entries.maxOfOrNull { it.uid } ?: -1) + 1
        return WorldEntry(
            uid = nextUid,
            comment = obj.str("comment")?.trim().orEmpty().ifBlank { "New Lore Entry" },
            key = obj.arr("keys")?.strings()?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList(),
            content = obj.str("content")?.trim().orEmpty(),
            constant = obj.bool("constant") ?: false,
            order = obj.int("order") ?: 100,
            position = WiPosition.BEFORE_CHAR,
        )
    }

    suspend fun generatePersona(idea: String): Persona {
        val promptIdea = idea.trim().ifEmpty { personaSeeds.random() }
        val system = """
            You create a user roleplay persona for SillyTavern.
            Return ONLY a single valid JSON object (no markdown fences, no commentary) with:
            - "name": string (first name or alias)
            - "description": string (concise, vivid appearance, personality, and background in 2-4 sentences)
        """.trimIndent()
        val obj = askJson(system, "Create a user persona based on: $promptIdea", maxTokens = 700)
        return Persona(
            name = obj.str("name")?.trim().orEmpty().ifBlank { "Traveler" },
            description = obj.str("description")?.trim().orEmpty(),
        )
    }

    /** Robustly extracts a JSON object from an LLM reply (tolerates markdown fences & preamble). */
    fun extractJsonObject(raw: String): JsonObject {
        val cleaned = raw.trim()
            .removePrefix("```json").removePrefix("```JSON").removePrefix("```")
            .removeSuffix("```").trim()
        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')
        require(start >= 0 && end > start) { "AI didn't return structured JSON. Try again or switch to a stronger model." }
        val slice = cleaned.substring(start, end + 1)
        return runCatching { AppJson.parseToJsonElement(slice).jsonObject }
            .getOrElse { e -> throw IllegalStateException("Could not parse AI output: ${e.message}") }
    }
}
