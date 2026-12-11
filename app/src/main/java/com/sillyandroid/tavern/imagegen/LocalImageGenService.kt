package com.sillyandroid.tavern.imagegen

import android.content.Context
import android.graphics.Bitmap
import com.sillyandroid.tavern.api.LlmClient
import com.sillyandroid.tavern.data.Character
import com.sillyandroid.tavern.data.GenerationSettings
import com.sillyandroid.tavern.data.ImageGenBackend
import com.sillyandroid.tavern.data.ImagePromptMode
import com.sillyandroid.tavern.data.LocalImageGenSettings
import com.sillyandroid.tavern.data.Repository
import com.sillyandroid.tavern.engine.ApiMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.random.Random

data class ImageGenProgress(
    val active: Boolean = false,
    val targetMessageId: String? = null,
    val stage: String = "",
    val step: Int = 0,
    val totalSteps: Int = 0,
    val prompt: String = "",
) {
    val fraction: Float
        get() = if (totalSteps > 0) (step.toFloat() / totalSteps.toFloat()).coerceIn(0f, 1f) else 0f
}

data class GeneratedImageResult(
    val fileName: String,
    val pngBytes: ByteArray,
    val prompt: String,
    val width: Int,
    val height: Int,
    val elapsedMs: Long,
    val usedFallbackNote: String? = null,
)

/**
 * Coordinates on-device image generation via `stable-diffusion.cpp` (Vulkan GPU / ARM64 CPU),
 * with Android unified-memory protection (`run_once`, `params_backend=disk`, dynamic RAM/VRAM caps)
 * and automatic safe fallback in `AUTO_VULKAN` mode if a mobile GPU driver rejects a shader or buffer.
 */
class LocalImageGenService(
    private val context: Context,
    private val repo: Repository,
    private val llm: LlmClient,
    val models: ImageModelManager,
) {
    private val genMutex = Mutex()

    private val _progress = MutableStateFlow(ImageGenProgress())
    val progress: StateFlow<ImageGenProgress> = _progress.asStateFlow()

    val hardware: DeviceHardwareInfo by lazy { LocalImageNative.detectHardware(context) }

    fun activeModelSpec(cfg: LocalImageGenSettings = repo.settings.value.imageGen): LocalImageModelSpec? =
        ImageGenCatalog.findById(cfg.activeModelId, cfg.customModels)

    fun isReady(cfg: LocalImageGenSettings = repo.settings.value.imageGen): Boolean {
        if (!LocalImageNative.isAvailable) return false
        val spec = activeModelSpec(cfg) ?: return false
        return models.isInstalled(spec)
    }

    fun cancelActive() {
        LocalImageNative.nativeCancel()
    }

    suspend fun unloadModel() = withContext(Dispatchers.IO) {
        genMutex.withLock {
            if (LocalImageNative.isAvailable) LocalImageNative.nativeUnloadModel()
        }
    }

    /**
     * Computes a safe memory cap (GiB) for Android's unified RAM so Android's `lmkd` does not kill the app.
     * On a 12 GB device with ~5 GB free, this yields ~3.5 GiB (letting sd.cpp stream weights from disk safely).
     */
    fun resolveSafeMemoryBudgetGib(cfg: LocalImageGenSettings): Pair<Float, Float> {
        if (cfg.maxMemoryGb > 0.5f) {
            return cfg.maxMemoryGb to cfg.maxMemoryGb
        }
        val totalGb = hardware.totalRamGb.takeIf { it > 0f } ?: 12f
        val availGb = LocalImageNative.currentAvailableRamGb(context)
        // Leave generous OS headroom (~1.6 GB) and never exceed ~42% of total device RAM on unified-memory phones
        val byAvail = (availGb - 1.6f).coerceAtLeast(1.8f)
        val byTotal = (totalGb * 0.42f).coerceIn(2.0f, 8.0f)
        val safeCap = minOf(byAvail, byTotal).coerceIn(1.8f, 8.0f)
        return safeCap to safeCap
    }

    private data class AttemptPlan(
        val backendCode: String,
        val flashAttn: Boolean,
        val lowMemoryMode: Boolean,
        val label: String,
        val fallbackNote: String? = null,
    )

    /**
     * Generates an image on-device using the currently selected local model.
     * Saves the resulting PNG into [Repository.generatedImagesDir] and returns its metadata.
     */
    suspend fun generate(
        rawPrompt: String,
        negativeOverride: String? = null,
        widthOverride: Int? = null,
        heightOverride: Int? = null,
        targetMessageId: String? = null,
        seed: Long = -1L,
    ): GeneratedImageResult = withContext(Dispatchers.IO) {
        if (!LocalImageNative.isAvailable) {
            throw IllegalStateException(LocalImageNative.loadError ?: "Local image engine is unavailable on this device ABI.")
        }
        val cfg = repo.settings.value.imageGen
        val spec = activeModelSpec(cfg)
            ?: throw IllegalStateException("No local image model selected. Open Settings -> Local Image Generation to choose one.")
        if (!models.isInstalled(spec)) {
            throw IllegalStateException("Model \"${spec.name}\" is not downloaded yet. Open Settings -> Local Image Generation to download it.")
        }

        val finalPrompt = buildFinalPrompt(rawPrompt, cfg)
        val finalNegative = (negativeOverride ?: cfg.negativePrompt).trim()
        val w = align64(widthOverride ?: cfg.width)
        val h = align64(heightOverride ?: cfg.height)
        val steps = cfg.steps.coerceIn(1, 50)
        val cfgScale = cfg.cfgScale.coerceIn(0.5f, 15f)
        val actualSeed = if (seed >= 0L) seed else Random.nextLong(1L, Int.MAX_VALUE.toLong())

        val checkpointPath = spec.files.firstOrNull { it.role == ModelFileRole.CHECKPOINT }?.let { models.fileFor(it.fileName).absolutePath }.orEmpty()
        val diffusionPath = spec.files.firstOrNull { it.role == ModelFileRole.DIFFUSION_MODEL }?.let { models.fileFor(it.fileName).absolutePath }.orEmpty()
        val vaePath = spec.files.firstOrNull { it.role == ModelFileRole.VAE }?.let { models.fileFor(it.fileName).absolutePath }.orEmpty()
        val clipLPath = spec.files.firstOrNull { it.role == ModelFileRole.CLIP_L }?.let { models.fileFor(it.fileName).absolutePath }.orEmpty()
        val t5Path = spec.files.firstOrNull { it.role == ModelFileRole.T5XXL }?.let { models.fileFor(it.fileName).absolutePath }.orEmpty()
        val llmPath = spec.files.firstOrNull { it.role == ModelFileRole.LLM }?.let { models.fileFor(it.fileName).absolutePath }.orEmpty()

        // Force lowMemoryMode for multi-file or >3.5GB models on <=14GB phones to avoid lmkd crashes
        val totalRam = hardware.totalRamGb.takeIf { it > 0f } ?: 12f
        val effectiveLowMem = cfg.lowMemoryMode || (totalRam <= 14f && spec.totalSizeMb >= 3200)
        val (maxRamGib, maxVramGib) = resolveSafeMemoryBudgetGib(cfg)

        val attempts = buildList {
            add(AttemptPlan(cfg.backend.nativeCode, cfg.flashAttn, effectiveLowMem, "Loading ${spec.name}..."))
            if (cfg.backend == ImageGenBackend.AUTO_VULKAN) {
                if (cfg.flashAttn) {
                    add(
                        AttemptPlan(
                            backendCode = "AUTO",
                            flashAttn = false,
                            lowMemoryMode = true,
                            label = "Retrying Vulkan (safe attention)...",
                            fallbackNote = "Used Vulkan safe attention",
                        )
                    )
                }
                add(
                    AttemptPlan(
                        backendCode = "CPU",
                        flashAttn = false,
                        lowMemoryMode = true,
                        label = "Vulkan failed — retrying on ARM64 CPU...",
                        fallbackNote = "Fell back to ARM64 CPU",
                    )
                )
            }
        }

        genMutex.withLock {
            val t0 = System.currentTimeMillis()
            var lastFailure: String = "Image generation failed"
            try {
                for (attempt in attempts) {
                    _progress.value = ImageGenProgress(
                        active = true,
                        targetMessageId = targetMessageId,
                        stage = attempt.label,
                        step = 0,
                        totalSteps = steps,
                        prompt = finalPrompt,
                    )

                    val loadRes = LocalImageNative.nativeLoadModel(
                        modelPath = checkpointPath,
                        diffusionPath = diffusionPath,
                        vaePath = vaePath,
                        clipLPath = clipLPath,
                        t5xxlPath = t5Path,
                        llmPath = llmPath,
                        backendMode = attempt.backendCode,
                        nThreads = cfg.threads.coerceIn(1, hardware.cpuCores.coerceAtLeast(4)),
                        flashAttn = attempt.flashAttn,
                        offloadParamsToCpu = cfg.offloadParamsToCpu || attempt.lowMemoryMode,
                        keepClipOnCpu = cfg.keepClipOnCpu || attempt.lowMemoryMode,
                        enableMmap = cfg.enableMmap,
                        lowMemoryMode = attempt.lowMemoryMode,
                        maxRamGib = maxRamGib,
                        maxVramGib = maxVramGib,
                    )
                    if (loadRes.startsWith("ERR:")) {
                        lastFailure = loadRes.removePrefix("ERR:").trim()
                        LocalImageNative.nativeUnloadModel()
                        continue
                    }

                    _progress.value = _progress.value.copy(stage = "Encoding prompt...")

                    val outInfo = arrayOfNulls<String>(1)
                    val callback = object : NativeProgressCallback {
                        override fun onProgress(stage: String, detail: String, completed: Int, total: Int) {
                            val label = when (stage.lowercase()) {
                                "loading" -> "Loading weights..."
                                "sampling" -> if (total > 0) "Step $completed/$total" else "Sampling..."
                                "decoding", "vae" -> "Decoding image..."
                                else -> detail.ifBlank { stage.replaceFirstChar { it.uppercase() } }
                            }
                            _progress.value = _progress.value.copy(
                                stage = label,
                                step = if (stage.equals("sampling", true)) completed else _progress.value.step,
                                totalSteps = if (stage.equals("sampling", true) && total > 0) total else steps,
                            )
                        }
                    }

                    val rgb = LocalImageNative.nativeGenerateRgb(
                        prompt = finalPrompt,
                        negativePrompt = finalNegative,
                        width = w,
                        height = h,
                        steps = steps,
                        cfgScale = cfgScale,
                        seed = actualSeed,
                        sampleMethod = cfg.sampler,
                        scheduler = cfg.scheduler,
                        vaeTiling = cfg.vaeTiling || attempt.lowMemoryMode,
                        progressCallback = callback,
                        outInfo = outInfo,
                    )

                    val info = outInfo[0].orEmpty()
                    if (rgb == null) {
                        if (info == "CANCELLED") throw CancellationException("Image generation cancelled")
                        lastFailure = info.ifBlank { "Generation failed" }
                        LocalImageNative.nativeUnloadModel()
                        continue
                    }

                    _progress.value = _progress.value.copy(stage = "Saving PNG...")
                    val dims = info.split('x').mapNotNull { it.toIntOrNull() }
                    val outW = dims.getOrNull(0) ?: w
                    val outH = dims.getOrNull(1) ?: h
                    val channels = dims.getOrNull(2) ?: 3
                    val png = rgbToPng(rgb, outW, outH, channels)
                    val savedName = repo.saveGeneratedImage(png)

                    if (!cfg.keepModelLoaded || attempt.lowMemoryMode) {
                        LocalImageNative.nativeUnloadModel()
                    }

                    return@withLock GeneratedImageResult(
                        fileName = savedName,
                        pngBytes = png,
                        prompt = finalPrompt,
                        width = outW,
                        height = outH,
                        elapsedMs = System.currentTimeMillis() - t0,
                        usedFallbackNote = attempt.fallbackNote,
                    )
                }

                throw IllegalStateException(lastFailure)
            } finally {
                _progress.value = ImageGenProgress(active = false)
            }
        }
    }

    /**
     * Builds a vivid visual diffusion prompt from the active roleplay turn.
     * Uses either the active chat LLM (Smart LLM Director) or fast zero-token local extraction.
     */
    suspend fun buildScenePrompt(
        character: Character?,
        sceneText: String,
        recentContext: String = "",
        cfg: LocalImageGenSettings = repo.settings.value.imageGen,
    ): String {
        if (cfg.promptMode == ImagePromptMode.LLM_DIRECTOR) {
            val conn = repo.connection(repo.settings.value.activeConnectionId)
            if (conn != null && conn.model.isNotBlank()) {
                val llmResult = runCatching {
                    val sys = ApiMessage(
                        role = "system",
                        content = "You are a visual prompt director for Stable Diffusion. Convert the roleplay scene into a single concise, comma-separated visual prompt (under 55 words) describing the character's appearance, expression, pose, clothing, lighting, and environment. Output ONLY the prompt tags/description — no quotes, no preamble, no explanations.",
                    )
                    val user = ApiMessage(
                        role = "user",
                        content = buildString {
                            if (character != null) {
                                append("Character: ${character.name}\n")
                                if (character.description.isNotBlank()) {
                                    append("Appearance/Bio: ${character.description.take(450)}\n")
                                }
                            }
                            if (recentContext.isNotBlank()) {
                                append("Context: ${recentContext.take(260)}\n")
                            }
                            append("Latest scene:\n${sceneText.take(650)}")
                        },
                    )
                    val res = llm.generate(
                        p = conn,
                        s = GenerationSettings(temperature = 0.6f, overrideTemperature = true, maxTokens = 120, stream = false),
                        messages = listOf(sys, user),
                        prefill = "",
                        stream = false,
                        onUpdate = { _, _ -> },
                    )
                    res.text.replace(Regex("[\"`*]"), "").replace('\n', ' ').replace(Regex("\\s+"), " ").trim()
                }.getOrNull()
                if (!llmResult.isNullOrBlank() && llmResult.length >= 12) {
                    return llmResult
                }
            }
        }
        return extractLocalScenePrompt(character, sceneText)
    }

    companion object {
        fun align64(v: Int): Int = ((v.coerceIn(256, 1280) + 32) / 64) * 64

        fun buildFinalPrompt(rawPrompt: String, cfg: LocalImageGenSettings): String {
            return listOf(
                cfg.stylePreset.positivePrefix.trim(),
                cfg.positivePrefix.trim(),
                rawPrompt.trim(),
            ).filter { it.isNotBlank() }.joinToString(", ")
        }

        /** Fast offline visual prompt extractor: pulls appearance cues + narrated action/setting. */
        fun extractLocalScenePrompt(character: Character?, sceneText: String): String {
            val appearanceCues = character?.let { c ->
                val src = "${c.description} ${c.personality}".replace(Regex("\\s+"), " ").trim()
                val sentences = src.split(Regex("(?<=[.!?])\\s+"))
                val visualKeywords = listOf(
                    "hair", "eyes", "wear", "dress", "coat", "armor", "cloak", "tall", "short",
                    "skin", "wings", "horns", "ears", "scar", "glasses", "uniform", "robe",
                    "blonde", "silver", "crimson", "emerald", "black", "white", "blue", "red", "violet",
                    "girl", "woman", "boy", "man", "elf", "knight", "mage", "android", "fox", "cat",
                )
                val visual = sentences.filter { s -> visualKeywords.any { k -> s.contains(k, ignoreCase = true) } }
                val picked = (if (visual.isNotEmpty()) visual.take(2) else sentences.take(1)).joinToString(" ")
                "${c.name}, ${picked.take(160)}"
            }.orEmpty()

            val italics = Regex("\\*([^*]{8,220})\\*").findAll(sceneText).map { it.groupValues[1].trim() }.toList()
            val scenePart = if (italics.isNotEmpty()) {
                italics.take(2).joinToString(", ")
            } else {
                sceneText
                    .replace(Regex("\"[^\"]*\""), " ")
                    .replace(Regex("[*_~`#]"), " ")
                    .replace(Regex("\\s+"), " ")
                    .trim()
                    .take(200)
            }
            return listOf(appearanceCues, scenePart)
                .map { it.trim().trimEnd(',', '.') }
                .filter { it.isNotBlank() }
                .joinToString(", ")
                .ifBlank { "atmospheric fantasy roleplay scene, dramatic lighting, detailed illustration" }
        }

        fun buildAvatarPrompt(character: Character): String {
            val cues = extractLocalScenePrompt(character, character.scenario.take(120))
            return "character portrait, upper body, facing viewer, expressive face, detailed lighting, $cues"
        }

        fun rgbToPng(data: ByteArray, width: Int, height: Int, channels: Int): ByteArray {
            val count = width * height
            val pixels = IntArray(count)
            val stride = channels.coerceIn(1, 4)
            for (i in 0 until count) {
                val base = i * stride
                if (base + stride > data.size) break
                val r = data[base].toInt() and 0xFF
                val g = if (stride >= 3) data[base + 1].toInt() and 0xFF else r
                val b = if (stride >= 3) data[base + 2].toInt() and 0xFF else r
                val a = if (stride == 4) data[base + 3].toInt() and 0xFF else 0xFF
                pixels[i] = (a shl 24) or (r shl 16) or (g shl 8) or b
            }
            val bmp = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 95, out)
            bmp.recycle()
            return out.toByteArray()
        }
    }
}
