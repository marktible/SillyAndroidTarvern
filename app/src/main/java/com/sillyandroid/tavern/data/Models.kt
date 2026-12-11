package com.sillyandroid.tavern.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import java.util.UUID

fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(16)

/* ----------------------------------------------------------------------------------------------
 * Characters (mirrors the Character Card V2/V3 spec fields used by SillyTavern)
 * -------------------------------------------------------------------------------------------- */

@Serializable
data class DepthPrompt(
    val prompt: String = "",
    val depth: Int = 4,
    val role: String = "system",
)

@Serializable
data class Character(
    val id: String = newId(),
    val name: String = "",
    val description: String = "",
    val personality: String = "",
    val scenario: String = "",
    val firstMes: String = "",
    val mesExample: String = "",
    val alternateGreetings: List<String> = emptyList(),
    val groupOnlyGreetings: List<String> = emptyList(),
    val systemPrompt: String = "",
    val postHistoryInstructions: String = "",
    val creatorNotes: String = "",
    val creator: String = "",
    val characterVersion: String = "",
    val tags: List<String> = emptyList(),
    val talkativeness: Float = 0.5f,
    val fav: Boolean = false,
    val depthPrompt: DepthPrompt = DepthPrompt(),
    /** Lorebook ids linked to this character (ST "character world" + extra books). */
    val lorebookIds: List<String> = emptyList(),
    /** Unknown card extensions kept so exports stay lossless. */
    val extensions: JsonObject = JsonObject(emptyMap()),
    val createdAt: Long = System.currentTimeMillis(),
    val avatarVersion: Long = 0,
)

/* ----------------------------------------------------------------------------------------------
 * Groups
 * -------------------------------------------------------------------------------------------- */

enum class ActivationStrategy { NATURAL, LIST, MANUAL }

@Serializable
data class Group(
    val id: String = newId(),
    val name: String = "",
    val memberIds: List<String> = emptyList(),
    val disabledMemberIds: List<String> = emptyList(),
    val strategy: ActivationStrategy = ActivationStrategy.NATURAL,
    val allowSelfResponses: Boolean = false,
    val fav: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
)

/* ----------------------------------------------------------------------------------------------
 * Chats
 * -------------------------------------------------------------------------------------------- */

@Serializable
data class AuthorNote(
    val content: String = "",
    /** 0 = after main prompt / story string, 1 = in-chat at depth, 2 = before main prompt */
    val position: Int = 1,
    val depth: Int = 4,
    /** Insert every N user messages. 0 disables. */
    val interval: Int = 1,
    val role: String = "system",
)

@Serializable
data class ChatSummary(
    val content: String = "",
    /** Number of visible messages already folded into [content]. */
    val summarizedUpTo: Int = 0,
    val frozen: Boolean = false,
    val updatedAt: Long = 0L,
)

@Serializable
data class ChatMeta(
    val id: String = newId(),
    val title: String = "",
    val characterId: String? = null,
    val groupId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val messageCount: Int = 0,
    val lastMessage: String = "",
    val authorNote: AuthorNote = AuthorNote(),
    val summary: ChatSummary = ChatSummary(),
    /** Persona locked to this chat (ST "lock persona to chat"). */
    val personaId: String? = null,
    /** Per-chat scenario override (ST chat_metadata.scenario). */
    val scenarioOverride: String = "",
)

@Serializable
data class Message(
    val id: String = newId(),
    val name: String = "",
    val isUser: Boolean = false,
    /** Narrator / system message shown in chat. */
    val isNarrator: Boolean = false,
    /** Hidden from the prompt (ST "ghost" / is_system). */
    val hidden: Boolean = false,
    val characterId: String? = null,
    val sendDate: Long = System.currentTimeMillis(),
    val swipes: List<String> = listOf(""),
    val swipeId: Int = 0,
    /** Reasoning / thinking text per swipe. */
    val reasonings: List<String> = emptyList(),
    /** Locally generated image filenames (under generated_images/) per swipe. */
    val imagePaths: List<String> = emptyList(),
    /** Visual prompts used for generated images per swipe. */
    val imagePrompts: List<String> = emptyList(),
    val model: String = "",
) {
    val text: String get() = swipes.getOrElse(swipeId) { "" }
    val reasoning: String get() = reasonings.getOrElse(swipeId) { "" }
    val imagePath: String get() = imagePaths.getOrElse(swipeId) { "" }
    val imagePrompt: String get() = imagePrompts.getOrElse(swipeId) { "" }

    fun withText(t: String): Message = copy(swipes = swipes.toMutableList().also {
        if (swipeId in it.indices) it[swipeId] = t else it.add(t)
    })

    fun withReasoning(r: String): Message {
        val list = reasonings.toMutableList()
        while (list.size <= swipeId) list.add("")
        list[swipeId] = r
        return copy(reasonings = list)
    }

    fun withImage(fileName: String, prompt: String = ""): Message {
        val imgs = imagePaths.toMutableList()
        while (imgs.size <= swipeId) imgs.add("")
        imgs[swipeId] = fileName
        val prompts = imagePrompts.toMutableList()
        while (prompts.size <= swipeId) prompts.add("")
        prompts[swipeId] = prompt
        return copy(imagePaths = imgs, imagePrompts = prompts)
    }
}

/* ----------------------------------------------------------------------------------------------
 * Personas
 * -------------------------------------------------------------------------------------------- */

@Serializable
data class Persona(
    val id: String = newId(),
    val name: String = "User",
    val description: String = "",
    /** 0 = in prompt (persona description marker), 1 = top of AN, 2 = bottom of AN, 4 = at depth, 9 = none */
    val position: Int = 0,
    val depth: Int = 2,
    val role: String = "system",
    val avatarVersion: Long = 0,
)

/* ----------------------------------------------------------------------------------------------
 * API connections
 * -------------------------------------------------------------------------------------------- */

enum class ApiType { OPENAI_COMPATIBLE, CLAUDE }

enum class Provider(
    val label: String,
    val type: ApiType,
    val defaultUrl: String,
    val needsKey: Boolean,
    val extendedSamplers: Boolean,
    val defaultModel: String = "",
) {
    OPENAI("OpenAI", ApiType.OPENAI_COMPATIBLE, "https://api.openai.com/v1", true, false, "gpt-4o-mini"),
    CLAUDE("Anthropic Claude", ApiType.CLAUDE, "https://api.anthropic.com/v1", true, false, "claude-sonnet-4-5"),
    GEMINI("Google Gemini", ApiType.OPENAI_COMPATIBLE, "https://generativelanguage.googleapis.com/v1beta/openai", true, false, "gemini-2.5-flash"),
    OPENROUTER("OpenRouter", ApiType.OPENAI_COMPATIBLE, "https://openrouter.ai/api/v1", true, true),
    DEEPSEEK("DeepSeek", ApiType.OPENAI_COMPATIBLE, "https://api.deepseek.com/v1", true, false, "deepseek-chat"),
    MISTRAL("Mistral AI", ApiType.OPENAI_COMPATIBLE, "https://api.mistral.ai/v1", true, false, "mistral-large-latest"),
    GROQ("Groq", ApiType.OPENAI_COMPATIBLE, "https://api.groq.com/openai/v1", true, false),
    XAI("xAI Grok", ApiType.OPENAI_COMPATIBLE, "https://api.x.ai/v1", true, false, "grok-3-mini"),
    NANOGPT("NanoGPT", ApiType.OPENAI_COMPATIBLE, "https://nano-gpt.com/api/v1", true, true),
    KOBOLDCPP("KoboldCpp", ApiType.OPENAI_COMPATIBLE, "http://192.168.1.2:5001/v1", false, true),
    OLLAMA("Ollama", ApiType.OPENAI_COMPATIBLE, "http://192.168.1.2:11434/v1", false, true),
    LMSTUDIO("LM Studio", ApiType.OPENAI_COMPATIBLE, "http://192.168.1.2:1234/v1", false, true),
    TEXTGEN("Text Gen WebUI (ooba)", ApiType.OPENAI_COMPATIBLE, "http://192.168.1.2:5000/v1", false, true),
    CUSTOM("Custom (OpenAI-compatible)", ApiType.OPENAI_COMPATIBLE, "", false, true),
}

@Serializable
data class ConnectionProfile(
    val id: String = newId(),
    val name: String = "",
    val provider: Provider = Provider.OPENROUTER,
    val baseUrl: String = provider.defaultUrl,
    val apiKey: String = "",
    val model: String = provider.defaultModel,
    /** Send top_k / min_p / repetition_penalty (not accepted by every API). */
    val extendedSamplers: Boolean = provider.extendedSamplers,
    /** Extra headers, one "Name: value" per line. */
    val customHeaders: String = "",
    /** Ask the API to return reasoning (OpenRouter include_reasoning / Claude thinking). */
    val requestReasoning: Boolean = false,
    val reasoningEffort: String = "auto",
    /** Fetched or detected context limit (in tokens) for [model]; 0 = unknown. */
    val modelContextLength: Int = 0,
    /** Fetched max completion/output tokens for [model]; 0 = unknown. */
    val modelMaxOutputTokens: Int = 0,
    /** Optional list of sampler names supported by [model] when reported by the API. */
    val supportedParameters: List<String> = emptyList(),
)

/* ----------------------------------------------------------------------------------------------
 * Generation preset / prompt manager
 * -------------------------------------------------------------------------------------------- */

@Serializable
data class PromptItem(
    val identifier: String,
    val name: String,
    val role: String = "system",
    val content: String = "",
    /** Marker prompts are filled from character / chat data. */
    val marker: Boolean = false,
    val enabled: Boolean = true,
    /** Custom (user-created) prompts can be deleted. */
    val custom: Boolean = false,
    /** 0 = relative (in order), 1 = in-chat at depth */
    val injectionPosition: Int = 0,
    val injectionDepth: Int = 4,
)

object PromptIds {
    const val MAIN = "main"
    const val WI_BEFORE = "worldInfoBefore"
    const val PERSONA = "personaDescription"
    const val CHAR_DESC = "charDescription"
    const val CHAR_PERSONALITY = "charPersonality"
    const val SCENARIO = "scenario"
    const val ENHANCE = "enhanceDefinitions"
    const val NSFW = "nsfw"
    const val WI_AFTER = "worldInfoAfter"
    const val EXAMPLES = "dialogueExamples"
    const val HISTORY = "chatHistory"
    const val JAILBREAK = "jailbreak"
}

fun defaultPromptOrder(): List<PromptItem> = listOf(
    PromptItem(PromptIds.MAIN, "Main Prompt", content = "Write {{char}}'s next reply in a fictional chat between {{char}} and {{user}}."),
    PromptItem(PromptIds.WI_BEFORE, "World Info (before)", marker = true),
    PromptItem(PromptIds.PERSONA, "Persona Description", marker = true),
    PromptItem(PromptIds.CHAR_DESC, "Char Description", marker = true),
    PromptItem(PromptIds.CHAR_PERSONALITY, "Char Personality", marker = true),
    PromptItem(PromptIds.SCENARIO, "Scenario", marker = true),
    PromptItem(
        PromptIds.ENHANCE, "Enhance Definitions", enabled = false,
        content = "If you have more knowledge of {{char}}, add to the character's lore and personality to enhance them but keep the Character Sheet's definitions absolute.",
    ),
    PromptItem(PromptIds.NSFW, "Auxiliary Prompt", content = ""),
    PromptItem(PromptIds.WI_AFTER, "World Info (after)", marker = true),
    PromptItem(PromptIds.EXAMPLES, "Chat Examples", marker = true),
    PromptItem(PromptIds.HISTORY, "Chat History", marker = true),
    PromptItem(PromptIds.JAILBREAK, "Post-History Instructions", content = ""),
)

@Serializable
data class GenerationSettings(
    val temperature: Float = 1.0f,
    val topP: Float = 1.0f,
    val topK: Int = 0,
    val minP: Float = 0f,
    val frequencyPenalty: Float = 0f,
    val presencePenalty: Float = 0f,
    val repetitionPenalty: Float = 1f,
    /** When false, omit temperature from the request so the model/provider uses its own default. */
    val overrideTemperature: Boolean = false,
    /** When false, omit top_p from the request so the model/provider uses its own default. */
    val overrideTopP: Boolean = false,
    /** When false, omit top_k from the request so the model/provider uses its own default. */
    val overrideTopK: Boolean = false,
    /** When false, omit min_p from the request so the model/provider uses its own default. */
    val overrideMinP: Boolean = false,
    val maxTokens: Int = 400,
    val contextSize: Int = 16384,
    /** When true, automatically use the active model's fetched/known context limit (up to 2M+). */
    val autoContextSize: Boolean = true,
    val stream: Boolean = true,
    val seed: Int = -1,
    val stopStrings: List<String> = emptyList(),

    val prompts: List<PromptItem> = defaultPromptOrder(),
    val impersonationPrompt: String = "[Write your next reply from the point of view of {{user}}, using the chat history so far as a guide. Don't write as {{char}} or system. Don't describe actions of {{char}}.]",
    val newChatPrompt: String = "[Start a new Chat]",
    val newGroupChatPrompt: String = "[Start a new group chat. Group members: {{group}}]",
    val newExampleChatPrompt: String = "[Example Chat]",
    val continueNudgePrompt: String = "[Continue your last message without repeating its original content.]",
    val groupNudgePrompt: String = "[Write the next reply only as {{char}}.]",
    val sendIfEmpty: String = "",
    val assistantPrefill: String = "",
    val continuePrefill: Boolean = false,
    val preferCharacterPrompt: Boolean = true,
    val preferCharacterJailbreak: Boolean = true,
    val squashSystemMessages: Boolean = false,
    /** Keep example dialogues even when the context is full. */
    val pinExamples: Boolean = false,
)

@Serializable
data class GenerationPreset(
    val id: String = newId(),
    val name: String = "Default",
    val settings: GenerationSettings = GenerationSettings(),
)

/* ----------------------------------------------------------------------------------------------
 * World Info / Lorebooks (field names follow SillyTavern's world file format)
 * -------------------------------------------------------------------------------------------- */

object WiPosition {
    const val BEFORE_CHAR = 0
    const val AFTER_CHAR = 1
    const val AN_TOP = 2
    const val AN_BOTTOM = 3
    const val AT_DEPTH = 4
    const val EM_TOP = 5
    const val EM_BOTTOM = 6
}

object WiLogic {
    const val AND_ANY = 0
    const val NOT_ALL = 1
    const val NOT_ANY = 2
    const val AND_ALL = 3
}

@Serializable
data class WorldEntry(
    val uid: Int = 0,
    val key: List<String> = emptyList(),
    val keysecondary: List<String> = emptyList(),
    val comment: String = "",
    val content: String = "",
    val constant: Boolean = false,
    val selective: Boolean = true,
    val selectiveLogic: Int = WiLogic.AND_ANY,
    val order: Int = 100,
    val position: Int = WiPosition.BEFORE_CHAR,
    val disable: Boolean = false,
    val depth: Int = 4,
    /** 0 system, 1 user, 2 assistant (ST numeric roles) */
    val role: Int? = 0,
    val probability: Int = 100,
    val useProbability: Boolean = true,
    val caseSensitive: Boolean? = null,
    val matchWholeWords: Boolean? = null,
    val excludeRecursion: Boolean = false,
    val preventRecursion: Boolean = false,
    val scanDepth: Int? = null,
)

@Serializable
data class Lorebook(
    val id: String = newId(),
    val name: String = "",
    val description: String = "",
    val entries: List<WorldEntry> = emptyList(),
)

@Serializable
data class WorldInfoSettings(
    val activeGlobalIds: List<String> = emptyList(),
    val scanDepth: Int = 2,
    /** Budget as % of context. */
    val budgetPercent: Int = 25,
    val recursive: Boolean = true,
    val maxRecursionSteps: Int = 3,
    val caseSensitive: Boolean = false,
    val matchWholeWords: Boolean = false,
    val includeNames: Boolean = true,
)

/* ----------------------------------------------------------------------------------------------
 * App settings
 * -------------------------------------------------------------------------------------------- */

enum class ThemeMode { SYSTEM, LIGHT, DARK, AMOLED }
enum class ChatStyle { BUBBLES, FLAT }

@Serializable
data class AppearanceSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val accent: Long = 0xFFE8B86B,
    val dynamicColor: Boolean = false,
    val chatStyle: ChatStyle = ChatStyle.BUBBLES,
    val fontScale: Float = 1.0f,
    val showAvatars: Boolean = true,
    val showTimestamps: Boolean = false,
    val showTokenCounts: Boolean = false,
    val enterToSend: Boolean = false,
    val swipeGestures: Boolean = true,
    val quoteColor: Long = 0xFFE8B86B,
    val italicColor: Long = 0xFF9E9AA8,
    val showReasoning: Boolean = true,
)

/* ----------------------------------------------------------------------------------------------
 * Extensions (Context Summarization, Regex Scripts, Quick Replies, Custom Modules)
 * -------------------------------------------------------------------------------------------- */

enum class SummaryStyle(val label: String, val subtitle: String) {
    SMART_RP(
        "Smart Roleplay",
        "Tracks story events, relationships, promises, inventory & current scene",
    ),
    NARRATIVE(
        "Concise Narrative",
        "Classic SillyTavern chronological prose summary",
    ),
    BULLETS(
        "Bullet Chronicles",
        "Crisp bullet points of key plot beats",
    ),
}

@Serializable
data class SummarySettings(
    val enabled: Boolean = true,
    val autoSummarize: Boolean = true,
    /** Auto-Compact: omit already-summarized older messages from LLM prompts (messages stay visible in chat). */
    val compactHistory: Boolean = true,
    /** Trigger auto-compact when active prompt reaches this % of effective context size (0 = disabled). */
    val contextThresholdPercent: Int = 70,
    /** Optional token cap to trigger compaction early on huge-context models (0 = no cap, follow % of context). */
    val maxContextTokensBeforeCompact: Int = 0,
    /** Optional message-count trigger (0 = trigger by context length only). */
    val everyNMessages: Int = 0,
    /** Keep the latest N messages raw & unsummarized so the active scene stays fresh. */
    val keepRecentMessages: Int = 8,
    val style: SummaryStyle = SummaryStyle.SMART_RP,
    /** Target Story Memory length in words (0 = Auto, scales dynamically with chat length & model context; manual 80..4000). */
    val maxWords: Int = 0,
    /** Optional separate API connection ID for summarization (null = use active chat connection). */
    val connectionId: String? = null,
    /** 0 = After Main Prompt, 1 = In-chat @ depth, 2 = Before Main Prompt */
    val position: Int = 0,
    val depth: Int = 4,
    val role: String = "system",
    val template: String = "[Story Memory & Summary]\n{{summary}}",
    /** Custom override prompt (blank = use built-in smart prompt for [style]). */
    val customPrompt: String = "",
    /** Allow World Info / Lorebooks to scan the summary text for keywords. */
    val scanForWorldInfo: Boolean = true,
)

@Serializable
data class RegexScript(
    val id: String = newId(),
    val name: String = "",
    val pattern: String = "",
    val replacement: String = "",
    val ignoreCase: Boolean = true,
    val applyToAi: Boolean = true,
    val applyToUser: Boolean = false,
    val enabled: Boolean = true,
)

@Serializable
data class QuickReply(
    val id: String = newId(),
    val label: String = "",
    val message: String = "",
    /** If true, sends immediately; if false, inserts into composer. */
    val autoSend: Boolean = true,
    val enabled: Boolean = true,
)

@Serializable
data class PromptExtension(
    val id: String = newId(),
    val name: String = "",
    val description: String = "",
    val prompt: String = "",
    /** 0 = After Main Prompt, 1 = In-chat @ depth, 2 = Post-history */
    val position: Int = 1,
    val depth: Int = 2,
    val role: String = "system",
    val enabled: Boolean = false,
    val builtin: Boolean = false,
)

fun defaultPromptExtensions(): List<PromptExtension> = listOf(
    PromptExtension(
        id = "builtin_rp_immersion",
        name = "RP Immersion & Pacing Guard",
        description = "Prevents the AI from speaking for {{user}} and encourages grounded sensory detail.",
        prompt = "[Stay strictly in character as {{char}}. Never write dialogue, decisions, or actions for {{user}}. Ground scenes in sensory detail and natural pacing.]",
        position = 1,
        depth = 1,
        role = "system",
        enabled = false,
        builtin = true,
    ),
    PromptExtension(
        id = "builtin_scene_tracker",
        name = "Scene Status Tracker",
        description = "Appends a compact Location / Time / Mood header to each reply for consistency.",
        prompt = "[At the very end of your reply, include a compact one-line status block in italics: *(Location: ... | Time: ... | Mood: ...)*]",
        position = 1,
        depth = 0,
        role = "system",
        enabled = false,
        builtin = true,
    ),
)

fun defaultQuickReplies(): List<QuickReply> = listOf(
    QuickReply(id = "qr_detail", label = "More Detail", message = "[Continue with vivid sensory detail and character thoughts.]", autoSend = true, enabled = true),
    QuickReply(id = "qr_ooc_plot", label = "Plot Twist", message = "[OOC: Introduce an unexpected twist or complication to the current scene.]", autoSend = true, enabled = true),
    QuickReply(id = "qr_pause", label = "OOC Note", message = "[OOC: ]", autoSend = false, enabled = true),
)

@Serializable
data class ExtensionSettings(
    val summary: SummarySettings = SummarySettings(),
    val quickRepliesEnabled: Boolean = false,
    val quickReplies: List<QuickReply> = defaultQuickReplies(),
    val regexEnabled: Boolean = false,
    val regexScripts: List<RegexScript> = emptyList(),
    val promptExtensions: List<PromptExtension> = defaultPromptExtensions(),
)

/* ----------------------------------------------------------------------------------------------
 * Local On-Device Image Generation (stable-diffusion.cpp Vulkan GPU + ARM64 CPU)
 * -------------------------------------------------------------------------------------------- */

enum class ImageGenTriggerMode(val label: String, val subtitle: String) {
    MANUAL("Manual Choice", "Generate images when you tap Imagine, long-press a message, or type /img"),
    AUTO_EVERY_REPLY("Auto Every Reply", "Automatically illustrate every AI message after it finishes"),
    AUTO_EVERY_N("Auto Every N Replies", "Automatically generate a scene illustration every few AI turns"),
}

enum class ImageGenBackend(val label: String, val nativeCode: String, val subtitle: String) {
    AUTO_VULKAN("Auto (Vulkan GPU)", "AUTO", "Uses Snapdragon Adreno GPU via Vulkan with CPU fallback"),
    VULKAN_GPU("Vulkan GPU", "VULKAN_GPU", "Forces Adreno / Mali Vulkan compute shaders"),
    CPU_NEON("ARM64 CPU", "CPU", "Uses ARMv8.2 FP16 + DotProd + I8MM CPU kernels"),
}

enum class ImagePromptMode(val label: String, val subtitle: String) {
    LOCAL_FAST("Fast Offline Extractor", "Builds scene prompts locally with zero extra LLM tokens"),
    LLM_DIRECTOR("Smart LLM Director", "Asks your active LLM to craft a vivid image prompt from the scene"),
}

enum class ImageStylePreset(val label: String, val positivePrefix: String, val negativeDefault: String) {
    NONE("Model Default", "", "lowres, bad anatomy, bad hands, blurry, text, watermark, deformed"),
    ANIME("Anime Illustration", "masterpiece, best quality, anime illustration, vibrant lighting, expressive eyes,", "lowres, bad anatomy, bad hands, worst quality, low quality, blurry, watermark, 3d, photo"),
    CINEMATIC("Cinematic Photo", "cinematic film still, ultra detailed, natural lighting, shallow depth of field, photorealistic,", "cartoon, anime, drawing, lowres, bad anatomy, deformed, plastic skin, blurry, watermark"),
    FANTASY("Fantasy Art", "epic fantasy digital painting, atmospheric lighting, intricate details, painterly,", "lowres, blurry, bad anatomy, modern objects, text, watermark, amateur"),
    PORTRAIT("Character Portrait", "detailed upper body portrait, expressive face, soft rim lighting, sharp focus,", "lowres, bad anatomy, cropped head, extra fingers, blurry, watermark, text"),
}

@Serializable
data class CustomImageModel(
    val id: String = newId(),
    val name: String = "",
    val fileName: String = "",
    val width: Int = 512,
    val height: Int = 512,
    val steps: Int = 16,
    val cfgScale: Float = 5.0f,
    val sampler: String = "euler_a",
    val scheduler: String = "auto",
)

@Serializable
data class LocalImageGenSettings(
    val enabled: Boolean = false,
    val triggerMode: ImageGenTriggerMode = ImageGenTriggerMode.MANUAL,
    val autoEveryNReplies: Int = 2,
    val activeModelId: String = "anima_v1_turbo_aio",
    val backend: ImageGenBackend = ImageGenBackend.AUTO_VULKAN,
    val promptMode: ImagePromptMode = ImagePromptMode.LOCAL_FAST,
    val stylePreset: ImageStylePreset = ImageStylePreset.ANIME,
    val width: Int = 512,
    val height: Int = 768,
    val steps: Int = 12,
    val cfgScale: Float = 1.0f,
    val sampler: String = "er_sde",
    val scheduler: String = "smoothstep",
    val positivePrefix: String = "",
    val negativePrompt: String = "lowres, bad anatomy, bad hands, blurry, text, watermark, deformed",
    /** Optimized default for Snapdragon 8 Gen 5 (6-8 high-performance Oryon cores). */
    val threads: Int = 6,
    val flashAttn: Boolean = true,
    val vaeTiling: Boolean = true,
    /** Sequential stage unloading + on-demand disk streaming (prevents Android lmkd crashes on 12GB phones). */
    val lowMemoryMode: Boolean = true,
    /** Memory budget cap in GiB (0 = Auto safe cap from available Android RAM). */
    val maxMemoryGb: Float = 0f,
    val offloadParamsToCpu: Boolean = false,
    val keepClipOnCpu: Boolean = true,
    val enableMmap: Boolean = true,
    val keepModelLoaded: Boolean = false,
    val customModels: List<CustomImageModel> = emptyList(),
)

@Serializable
data class CustomCatalogServer(
    val id: String = newId(),
    val name: String = "",
    val url: String = "",
)

@Serializable
data class AppSettings(
    val activeConnectionId: String? = null,
    val activePresetId: String? = null,
    val defaultPersonaId: String? = null,
    val appearance: AppearanceSettings = AppearanceSettings(),
    val worldInfo: WorldInfoSettings = WorldInfoSettings(),
    val extensions: ExtensionSettings = ExtensionSettings(),
    val imageGen: LocalImageGenSettings = LocalImageGenSettings(),
    val customCatalogServers: List<CustomCatalogServer> = emptyList(),
    val autoTitleChats: Boolean = true,
    val onboarded: Boolean = false,
    val guideCompleted: Boolean = false,
)
