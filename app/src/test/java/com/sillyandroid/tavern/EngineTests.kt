package com.sillyandroid.tavern

import com.sillyandroid.tavern.api.LlmClient
import com.sillyandroid.tavern.api.OnlineImporter
import com.sillyandroid.tavern.api.OnlineNamespace
import com.sillyandroid.tavern.api.effectiveContextSize
import com.sillyandroid.tavern.api.inferModelContextLength
import com.sillyandroid.tavern.api.splitThinking
import com.sillyandroid.tavern.data.AuthorNote
import com.sillyandroid.tavern.data.CardIO
import com.sillyandroid.tavern.data.Character
import com.sillyandroid.tavern.data.ChatMeta
import com.sillyandroid.tavern.data.ChatSummary
import com.sillyandroid.tavern.data.ConnectionProfile
import com.sillyandroid.tavern.data.ExtensionSettings
import com.sillyandroid.tavern.data.GenerationSettings
import com.sillyandroid.tavern.data.ImageStylePreset
import com.sillyandroid.tavern.data.LocalImageGenSettings
import com.sillyandroid.tavern.data.Lorebook
import com.sillyandroid.tavern.data.Message
import com.sillyandroid.tavern.data.Persona
import com.sillyandroid.tavern.data.Png
import com.sillyandroid.tavern.data.PromptExtension
import com.sillyandroid.tavern.data.Provider
import com.sillyandroid.tavern.data.RegexScript
import com.sillyandroid.tavern.data.SummarySettings
import com.sillyandroid.tavern.data.WiLogic
import com.sillyandroid.tavern.data.WiPosition
import com.sillyandroid.tavern.data.WorldEntry
import com.sillyandroid.tavern.data.WorldInfoSettings
import com.sillyandroid.tavern.engine.AiCreator
import com.sillyandroid.tavern.engine.ApiMessage
import com.sillyandroid.tavern.engine.ContextSummarizer
import com.sillyandroid.tavern.engine.GenType
import com.sillyandroid.tavern.engine.MacroContext
import com.sillyandroid.tavern.engine.Macros
import com.sillyandroid.tavern.engine.PromptBuilder
import com.sillyandroid.tavern.engine.PromptInput
import com.sillyandroid.tavern.engine.RegexEngine
import com.sillyandroid.tavern.engine.WorldInfo
import com.sillyandroid.tavern.imagegen.ImageGenCatalog
import com.sillyandroid.tavern.imagegen.LocalImageGenService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class EngineTests {

    @Test
    fun macrosSubstituteCoreAndHelpers() {
        val ctx = MacroContext(user = "Alice", char = "Seraphina", scenario = "A cozy tavern")
        assertEquals("Hello Alice from Seraphina!", Macros.substitute("Hello {{user}} from {{char}}!", ctx))
        assertEquals("Alice meets Seraphina", Macros.substitute("<USER> meets <BOT>", ctx))
        assertEquals("Keep  me", Macros.substitute("Keep {{// hidden comment }} me", ctx))
        assertEquals("cba", Macros.substitute("{{reverse:abc}}", ctx))
        val pick1 = Macros.substitute("{{pick::red::blue::green}}", ctx.copy(chatSeed = "seed1"))
        val pick2 = Macros.substitute("{{pick::red::blue::green}}", ctx.copy(chatSeed = "seed1"))
        assertEquals(pick1, pick2)
        assertTrue(pick1 in listOf("red", "blue", "green"))
        val roll = Macros.substitute("{{roll 2d6+3}}", ctx).toInt()
        assertTrue(roll in 5..15)
    }

    @Test
    fun worldInfoTriggersSelectiveAndRecursive() {
        val entries = listOf(
            WorldEntry(uid = 1, key = listOf("eldoria"), content = "Eldoria is ruled by Queen Lyra.", order = 100, position = WiPosition.BEFORE_CHAR),
            WorldEntry(uid = 2, key = listOf("lyra"), content = "Queen Lyra wields a silver staff.", order = 110, position = WiPosition.AFTER_CHAR),
            WorldEntry(uid = 3, key = listOf("tavern"), keysecondary = listOf("night"), selective = true, selectiveLogic = WiLogic.AND_ALL, content = "At night the tavern glows.", order = 120),
            WorldEntry(uid = 4, constant = true, content = "Always here.", order = 90, position = WiPosition.AT_DEPTH, depth = 2),
        )
        val res = WorldInfo.scan(
            entries = entries,
            chatNewestFirst = listOf("User: Tell me about Eldoria and the tavern."),
            settings = WorldInfoSettings(scanDepth = 2, recursive = true, maxRecursionSteps = 3),
            budgetTokens = 2000,
            macro = { it },
        )
        assertTrue(res.before.contains("Eldoria is ruled by Queen Lyra"))
        assertTrue("Recursive trigger failed", res.after.contains("silver staff"))
        assertFalse("Secondary key 'night' not present so should not activate", res.before.contains("tavern glows"))
        assertEquals(1, res.depth.size)
        assertEquals(2, res.depth[0].depth)
    }

    @Test
    fun promptBuilderRespectsAuthorNoteDepthAndHiddenMessages() {
        val c = Character(name = "Seraphina", description = "{{char}} is a guardian.", scenario = "Eldoria")
        val p = Persona(name = "Traveler", description = "A wandering bard.")
        val meta = ChatMeta(
            title = "Test",
            characterId = c.id,
            authorNote = AuthorNote(content = "Stay atmospheric.", position = 1, depth = 1, interval = 1, role = "system"),
        )
        val history = listOf(
            Message(name = "Seraphina", isUser = false, swipes = listOf("Welcome, Traveler.")),
            Message(name = "Note", isNarrator = true, hidden = true, swipes = listOf("SECRET HIDDEN")),
            Message(name = "Traveler", isUser = true, swipes = listOf("Hello there!")),
        )
        val built = PromptBuilder.build(
            PromptInput(
                type = GenType.NORMAL,
                character = c,
                persona = p,
                chat = meta,
                history = history,
                settings = GenerationSettings(),
                wiSettings = WorldInfoSettings(),
                lorebooks = listOf(Lorebook(name = "World", entries = listOf(WorldEntry(uid = 1, constant = true, content = "Magic is real.")))),
                model = "test-model",
                supportsPrefill = false,
            )
        )
        val allText = built.messages.joinToString("\n") { it.content }
        assertTrue(allText.contains("Seraphina is a guardian."))
        assertTrue(allText.contains("A wandering bard."))
        assertTrue(allText.contains("Magic is real."))
        assertTrue(allText.contains("Stay atmospheric."))
        assertFalse("Hidden message must not be sent", allText.contains("SECRET HIDDEN"))
        assertEquals("user", built.messages.last().role)
        assertEquals("Hello there!", built.messages.last().content)
    }

    @Test
    fun chatJsonlRoundTripPreservesSwipesAndNote() {
        val meta = ChatMeta(
            title = "Adventure",
            authorNote = AuthorNote(content = "Keep pace brisk", depth = 3, position = 1, interval = 1, role = "system"),
            scenarioOverride = "Stormy night",
        )
        val msgs = listOf(
            Message(name = "Seraphina", isUser = false, swipes = listOf("Greeting 1", "Greeting 2"), swipeId = 1, reasonings = listOf("", "thought 2")),
            Message(name = "User", isUser = true, swipes = listOf("Hi!")),
        )
        val jsonl = CardIO.exportChatJsonl(meta, msgs, "User", "Seraphina")
        val imported = CardIO.importChatJsonl(jsonl) { "char1" }
        assertEquals("Keep pace brisk", imported.authorNote.content)
        assertEquals("Stormy night", imported.scenario)
        assertEquals(2, imported.messages.size)
        assertEquals(1, imported.messages[0].swipeId)
        assertEquals("Greeting 2", imported.messages[0].text)
        assertEquals("thought 2", imported.messages[0].reasoning)
    }

    @Test
    fun splitThinkingExtractsInlineThinkBlock() {
        val (clean, think) = splitThinking("<think>Let me plan...</think>\nHello there!")
        assertEquals("Hello there!", clean)
        assertEquals("Let me plan...", think)

        val (streamingClean, streamingThink) = splitThinking("<think>Still thinking")
        assertEquals("", streamingClean)
        assertEquals("Still thinking", streamingThink)
    }

    @Test
    fun onlineUrlParsersHandleSupportedSites() {
        assertEquals(
            "creator/seraphina" to OnlineNamespace.CHARACTERS,
            OnlineImporter.parseChubPath("https://chub.ai/characters/creator/seraphina?ref=foo"),
        )
        assertEquals(
            "lorebooks/creator/eldoria" to OnlineNamespace.LOREBOOKS,
            OnlineImporter.parseChubPath("https://www.characterhub.org/lorebooks/creator/eldoria"),
        )
        assertEquals(
            "creator/char" to OnlineNamespace.CHARACTERS,
            OnlineImporter.parseChubPath("creator/char"),
        )
        assertEquals(
            "https://raw.githubusercontent.com/user/repo/main/card.json",
            OnlineImporter.normalizeGithubUrl("https://github.com/user/repo/blob/main/card.json"),
        )
        assertEquals(
            "7adb0ed8-d818-55c8-20b3-506980fb40f0",
            OnlineImporter.extractUuid("https://pygmalion.chat/character/7adb0ed8-d818-55c8-20b3-506980fb40f0"),
        )
        assertEquals(
            "abc123def",
            OnlineImporter.parseRisuUuid("https://realm.risuai.net/character/abc123def"),
        )
        assertEquals(
            "alice/mage",
            OnlineImporter.parseAiccSlug("https://aicharactercards.com/charactercards/fantasy/alice/mage/"),
        )
    }

    @Test
    fun sillyTavernPresetRoundTrips() {
        val raw = """
            {
              "temperature": 0.85,
              "top_p": 0.92,
              "openai_max_tokens": 512,
              "openai_max_context": 32768,
              "stream_openai": true,
              "prompts": [
                {"identifier": "main", "name": "Main Prompt", "role": "system", "content": "Be vivid.", "system_prompt": true},
                {"identifier": "chatHistory", "name": "Chat History", "marker": true, "system_prompt": true},
                {"identifier": "my_custom", "name": "Style Rule", "role": "system", "content": "Short paragraphs.", "injection_position": 1, "injection_depth": 2}
              ],
              "prompt_order": [
                {"character_id": 100001, "order": [
                  {"identifier": "main", "enabled": true},
                  {"identifier": "chatHistory", "enabled": true},
                  {"identifier": "my_custom", "enabled": false}
                ]}
              ]
            }
        """.trimIndent()
        val imported = CardIO.importPreset(raw, "MyPreset.json")
        assertEquals("MyPreset", imported.name)
        assertEquals(0.85f, imported.settings.temperature, 0.001f)
        assertEquals(512, imported.settings.maxTokens)
        assertEquals(32768, imported.settings.contextSize)
        assertEquals(3, imported.settings.prompts.size)
        assertEquals("Be vivid.", imported.settings.prompts[0].content)
        assertFalse(imported.settings.prompts[2].enabled)
        assertEquals(1, imported.settings.prompts[2].injectionPosition)
        assertEquals(2, imported.settings.prompts[2].injectionDepth)

        val exported = CardIO.exportPreset(imported)
        val reimported = CardIO.importPreset(exported, "again.json")
        assertEquals(imported.settings.maxTokens, reimported.settings.maxTokens)
        assertEquals(imported.settings.prompts.map { it.identifier }, reimported.settings.prompts.map { it.identifier })
    }

    @Test
    fun aiCreatorExtractsJsonFromFencedReply() {
        val raw = "Sure! Here is your card:\n```json\n{\"name\": \"Lyra\", \"description\": \"A starlight weaver.\"}\n```\nEnjoy!"
        val obj = AiCreator.extractJsonObject(raw)
        assertEquals("Lyra", obj["name"].toString().trim('"'))
    }

    @Test
    fun contextSummarizerAutoTriggersAndRespectsFreeze() {
        val msgs = (1..15).map { i -> Message(name = if (i % 2 == 0) "User" else "Seraphina", isUser = i % 2 == 0, swipes = listOf("Turn $i")) }
        val cfg = SummarySettings(enabled = true, autoSummarize = true, everyNMessages = 10, keepRecentMessages = 4)
        // 15 - 4 = 11 eligible >= 10 -> should trigger
        assertTrue(ContextSummarizer.shouldAutoSummarize(ChatMeta(), msgs, cfg, contextSize = 16384))
        // Frozen -> must not trigger
        assertFalse(ContextSummarizer.shouldAutoSummarize(ChatMeta(summary = ChatSummary(frozen = true)), msgs, cfg, contextSize = 16384))
        // Already summarized up to 10 -> only 1 new message -> must not trigger yet
        assertFalse(ContextSummarizer.shouldAutoSummarize(ChatMeta(summary = ChatSummary(summarizedUpTo = 10)), msgs, cfg, contextSize = 16384))
    }

    @Test
    fun extensionsInjectSummaryWorldInfoScanAndRegex() {
        val c = Character(name = "Seraphina")
        val meta = ChatMeta(
            characterId = c.id,
            summary = ChatSummary(content = "They discovered the Obsidian Key in the sunken vault.", summarizedUpTo = 12),
        )
        val ext = ExtensionSettings(
            summary = SummarySettings(enabled = true, position = 0, scanForWorldInfo = true),
            promptExtensions = listOf(PromptExtension(name = "Pacing", prompt = "Stay vivid.", position = 1, depth = 1, enabled = true)),
        )
        val lore = listOf(Lorebook(name = "World", entries = listOf(WorldEntry(uid = 1, key = listOf("obsidian key"), content = "The Obsidian Key opens the sky gate."))))
        val built = PromptBuilder.build(
            PromptInput(
                type = GenType.NORMAL,
                character = c,
                persona = Persona(name = "User"),
                chat = meta,
                history = listOf(Message(name = "User", isUser = true, swipes = listOf("What next?"))),
                settings = GenerationSettings(),
                wiSettings = WorldInfoSettings(),
                extensions = ext,
                lorebooks = lore,
                model = "test",
                supportsPrefill = false,
            )
        )
        val all = built.messages.joinToString("\n") { it.content }
        assertTrue("Summary should be injected", all.contains("Obsidian Key"))
        assertTrue("Lorebook should trigger from summary keyword", all.contains("opens the sky gate"))
        assertTrue("Prompt extension should be injected", all.contains("Stay vivid."))

        val cleaned = RegexEngine.apply(
            "OOC: Hello there!",
            listOf(RegexScript(pattern = "^OOC:\\s*", replacement = "", applyToAi = true, enabled = true)),
            isUser = false,
        )
        assertEquals("Hello there!", cleaned)
    }

    @Test
    fun autoCompactDropsOldMessagesAndKeepsRecentRaw() {
        val c = Character(name = "Seraphina")
        val msgs = (1..10).map { i ->
            Message(name = if (i % 2 == 1) "User" else "Seraphina", isUser = i % 2 == 1, swipes = listOf("UNIQUE_TURN_${i}_END"))
        }
        val meta = ChatMeta(
            characterId = c.id,
            summary = ChatSummary(content = "Earlier they crossed the frozen bridge.", summarizedUpTo = 6),
        )
        val builtCompact = PromptBuilder.build(
            PromptInput(
                type = GenType.NORMAL,
                character = c,
                persona = Persona(name = "User"),
                chat = meta,
                history = msgs,
                settings = GenerationSettings(),
                wiSettings = WorldInfoSettings(),
                extensions = ExtensionSettings(summary = SummarySettings(enabled = true, compactHistory = true)),
                lorebooks = emptyList(),
                model = "test",
                supportsPrefill = false,
            )
        )
        val body = builtCompact.messages.joinToString("\n") { it.content }
        assertEquals(6, builtCompact.compactedCount)
        assertEquals(4, builtCompact.historyIncluded)
        assertTrue("Story memory injected", body.contains("frozen bridge"))
        assertFalse("Old compacted turn 1 omitted", body.contains("UNIQUE_TURN_1_END"))
        assertFalse("Old compacted turn 6 omitted", body.contains("UNIQUE_TURN_6_END"))
        assertTrue("Recent raw turn 7 kept", body.contains("UNIQUE_TURN_7_END"))
        assertTrue("Recent raw turn 10 kept", body.contains("UNIQUE_TURN_10_END"))

        // Overlay mode (compactHistory = false) still sends all 10 messages
        val builtOverlay = PromptBuilder.build(
            PromptInput(
                type = GenType.NORMAL,
                character = c,
                persona = Persona(name = "User"),
                chat = meta,
                history = msgs,
                settings = GenerationSettings(),
                wiSettings = WorldInfoSettings(),
                extensions = ExtensionSettings(summary = SummarySettings(enabled = true, compactHistory = false)),
                lorebooks = emptyList(),
                model = "test",
                supportsPrefill = false,
            )
        )
        assertEquals(0, builtOverlay.compactedCount)
        assertEquals(10, builtOverlay.historyIncluded)
    }

    @Test
    fun contextLengthAutoCompactTriggersByActiveTokensAndCap() {
        val chunk = "word ".repeat(300) // ~375 tokens per message
        val msgs = (1..12).map { Message(name = "User", isUser = true, swipes = listOf(chunk)) }
        val cfg = SummarySettings(
            enabled = true,
            autoSummarize = true,
            compactHistory = true,
            contextThresholdPercent = 70,
            maxContextTokensBeforeCompact = 3000,
            everyNMessages = 0,
            keepRecentMessages = 4,
        )
        // 1M context model, but cap is 3000 tokens; 12 msgs ~ 4500 tokens -> triggers!
        assertTrue(ContextSummarizer.shouldAutoSummarize(ChatMeta(), msgs, cfg, contextSize = 1_048_576))
        // After compacting up to 8, only 4 raw msgs (~1500 tokens) remain active -> must NOT re-trigger!
        val compactedMeta = ChatMeta(summary = ChatSummary(content = "Short memory.", summarizedUpTo = 8))
        assertFalse(ContextSummarizer.shouldAutoSummarize(compactedMeta, msgs, cfg, contextSize = 1_048_576))
    }

    @Test
    fun modelMetadataParsingAndEffectiveContextSize() {
        val client = LlmClient()
        val json = """
            {
              "data": [
                {"id": "google/gemini-2.5-pro", "context_length": 1048576, "supported_parameters": ["temperature", "top_p", "top_k"]},
                {"id": "anthropic/claude-sonnet-4-5", "context_length": 200000, "top_provider": {"max_completion_tokens": 8192}},
                {"id": "deepseek/deepseek-v4.1-flash-uncensored", "context_length": 1048576, "max_output_tokens": 65536, "sampling_parameters": {"supported_parameters": ["temperature", "max_tokens"], "providers": [{"supported_parameters": ["top_p", "top_k"]}]}},
                {"id": "custom-1m", "inputTokenLimit": 2000000}
              ]
            }
        """.trimIndent()
        val parsed = client.parseModelsResponse(json)
        assertEquals(4, parsed.size)
        val gemini = parsed.first { it.id == "google/gemini-2.5-pro" }
        assertEquals(1_048_576, gemini.contextLength)
        assertTrue("top_k" in gemini.supportedParameters)
        val nanoDeepseek = parsed.first { it.id == "deepseek/deepseek-v4.1-flash-uncensored" }
        assertEquals(1_048_576, nanoDeepseek.contextLength)
        assertEquals(65_536, nanoDeepseek.maxOutputTokens)
        assertTrue("temperature" in nanoDeepseek.supportedParameters)
        assertTrue("top_k" in nanoDeepseek.supportedParameters)
        val custom = parsed.first { it.id == "custom-1m" }
        assertEquals(2_000_000, custom.contextLength)

        // Fallback inference
        assertEquals(200_000, inferModelContextLength("claude-sonnet-4-5"))
        assertEquals(1_048_576, inferModelContextLength("gemini-2.5-flash"))

        // Auto vs manual effective context size
        val conn = ConnectionProfile(model = "google/gemini-2.5-pro", modelContextLength = 1_048_576)
        assertEquals(1_048_576, effectiveContextSize(GenerationSettings(autoContextSize = true, contextSize = 16384), conn))
        assertEquals(524_288, effectiveContextSize(GenerationSettings(autoContextSize = false, contextSize = 524_288), conn))
    }

    @Test
    fun samplersDoNotOverrideModelDefaultsUnlessEnabled() {
        val client = LlmClient()
        val conn = ConnectionProfile(provider = Provider.OPENROUTER, model = "deepseek/deepseek-chat", extendedSamplers = true)
        val msgs = listOf(ApiMessage("user", "Hi"))

        // Default GenerationSettings has all sampler overrides OFF -> none sent!
        val defaultBody = client.openAiBody(conn, GenerationSettings(), msgs, "", stream = false)
        assertFalse("temperature omitted by default", defaultBody.containsKey("temperature"))
        assertFalse("top_p omitted by default", defaultBody.containsKey("top_p"))
        assertFalse("top_k omitted by default", defaultBody.containsKey("top_k"))
        assertFalse("min_p omitted by default", defaultBody.containsKey("min_p"))

        // Explicit Top-K override ONLY -> only top_k sent, temperature & top_p still untouched!
        val topKOnly = client.openAiBody(
            conn,
            GenerationSettings(topK = 40, overrideTopK = true),
            msgs,
            "",
            stream = false,
        )
        assertFalse("temperature still omitted", topKOnly.containsKey("temperature"))
        assertFalse("top_p still omitted", topKOnly.containsKey("top_p"))
        assertTrue("top_k sent when overridden", topKOnly.containsKey("top_k"))

        // Claude: default omits all samplers; overriding only top_p sends top_p without temperature
        val claudeConn = ConnectionProfile(provider = Provider.CLAUDE, model = "claude-sonnet-4-5")
        val claudeDefault = client.claudeBody(claudeConn, GenerationSettings(), msgs, "", stream = false)
        assertFalse(claudeDefault.containsKey("temperature"))
        assertFalse(claudeDefault.containsKey("top_p"))
        assertFalse(claudeDefault.containsKey("top_k"))

        val claudeTopP = client.claudeBody(claudeConn, GenerationSettings(topP = 0.9f, overrideTopP = true), msgs, "", stream = false)
        assertFalse(claudeTopP.containsKey("temperature"))
        assertTrue(claudeTopP.containsKey("top_p"))
    }

    @Test
    fun autoMemoryLengthScalesWithStoryAndGivesThinkingHeadroom() {
        val autoCfg = SummarySettings(maxWords = 0)
        // Short chat on 128K model stays concise
        val shortWords = ContextSummarizer.resolvedTargetWords(autoCfg, compactedMessageCount = 10, contextSize = 131_072)
        // Deep campaign on 128K model scales up generously
        val longWords = ContextSummarizer.resolvedTargetWords(autoCfg, compactedMessageCount = 200, contextSize = 131_072)
        assertTrue("Short chat stays compact ($shortWords)", shortWords in 200..320)
        assertTrue("Long campaign grows significantly ($longWords)", longWords >= 1500)

        // Small 8K local model stays bounded so memory doesn't eat the whole context
        val smallCtxWords = ContextSummarizer.resolvedTargetWords(autoCfg, compactedMessageCount = 200, contextSize = 8_192)
        assertTrue("8K context caps auto memory ($smallCtxWords)", smallCtxWords <= 800)

        // Manual setting supports up to 4000 words
        assertEquals(3000, ContextSummarizer.resolvedTargetWords(SummarySettings(maxWords = 3000), 10, 131_072))

        // Thinking/reasoning models get extra output token headroom
        val stdTokens = ContextSummarizer.summarizerOutputTokens(1500, isReasoningModel = false)
        val thinkTokens = ContextSummarizer.summarizerOutputTokens(1500, isReasoningModel = true)
        assertTrue("Reasoning headroom added ($thinkTokens > $stdTokens)", thinkTokens >= stdTokens + 2048)
    }

    @Test
    fun charxArchiveImportExtractsCardAndIcon() {
        val cardJson = """
            {
              "spec": "chara_card_v3",
              "spec_version": "3.0",
              "data": {
                "name": "Aeron",
                "description": "A silver-haired wanderer.",
                "first_mes": "*She waves.*",
                "assets": [{"type": "icon", "name": "main", "uri": "embeded://assets/icon/image/main.png"}]
              }
            }
        """.trimIndent()
        val fakePng = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10, 0, 0, 0, 0)
        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            zip.putNextEntry(ZipEntry("card.json"))
            zip.write(cardJson.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("assets/icon/image/main.png"))
            zip.write(fakePng)
            zip.closeEntry()
        }
        val bytes = baos.toByteArray()
        assertTrue(CardIO.isZip(bytes))
        val imported = CardIO.importAny(bytes, "aeron.charx")
        assertEquals("Aeron", imported.character.name)
        assertEquals("A silver-haired wanderer.", imported.character.description)
        assertTrue(imported.avatarPng != null && Png.isPng(imported.avatarPng))
    }

    @Test
    fun onlineImporterHandlesPresetsPerchanceAndHtmlCleanup() {
        assertEquals(
            "presets/statuotw/my-preset" to OnlineNamespace.PRESETS,
            OnlineImporter.parseChubPath("https://chub.ai/presets/statuotw/my-preset"),
        )
        assertEquals(
            "6903e991c90fd1dba52c036d917e99c6.gz",
            OnlineImporter.parsePerchanceSlug("https://perchance.org/ai-character-chat?data=Advisor~6903e991c90fd1dba52c036d917e99c6.gz"),
        )
        assertEquals(
            "Hello world & friends",
            OnlineImporter.cleanText("<p style=\"color:red\">Hello <b>world</b> &amp; friends</p>"),
        )
    }

    @Test
    fun localImageGenCatalogAndPromptExtraction() {
        assertTrue("Catalog has many downloadable models", ImageGenCatalog.builtinModels.size >= 12)
        assertTrue("Snapdragon 8 Gen 5 picks included", ImageGenCatalog.builtinModels.any { it.recommendedForSnapdragon8Gen5 })
        assertTrue("Anima V1 Turbo AIO included", ImageGenCatalog.builtinModels.any { it.id == "anima_v1_turbo_aio" })
        assertTrue("Animagine XL 4.0 Q4_K_S included", ImageGenCatalog.builtinModels.any { it.id == "animagine_xl_40_q4ks" })
        assertTrue("Default settings enable 12GB-safe lowMemoryMode", LocalImageGenSettings().lowMemoryMode)
        ImageGenCatalog.builtinModels.forEach { m ->
            assertTrue("Model ${m.id} has files", m.files.isNotEmpty())
            assertTrue("Model ${m.id} width aligned", m.defaultWidth % 64 == 0)
            assertTrue("Model ${m.id} height aligned", m.defaultHeight % 64 == 0)
            m.files.forEach { f ->
                assertTrue("Model ${m.id} url is https", f.url.startsWith("https://huggingface.co/"))
            }
        }

        val ch = Character(name = "Seraphina", description = "She has long silver hair and emerald eyes, wearing a midnight blue cloak.")
        val scene = "*Seraphina steps onto the moonlit balcony and gazes out over the lantern-lit harbor.* \"It's quiet tonight.\""
        val extracted = LocalImageGenService.extractLocalScenePrompt(ch, scene)
        assertTrue(extracted.contains("Seraphina"))
        assertTrue(extracted.contains("moonlit balcony"))

        val finalPrompt = LocalImageGenService.buildFinalPrompt(
            extracted,
            LocalImageGenSettings(stylePreset = ImageStylePreset.ANIME, positivePrefix = "cinematic glow"),
        )
        assertTrue(finalPrompt.contains("anime illustration"))
        assertTrue(finalPrompt.contains("cinematic glow"))

        val msg = Message(name = "Seraphina", swipes = listOf("a", "b"), swipeId = 1).withImage("img_1.png", "moonlit harbor")
        assertEquals("img_1.png", msg.imagePath)
        assertEquals("moonlit harbor", msg.imagePrompt)
        assertEquals("", msg.copy(swipeId = 0).imagePath)
    }
}
