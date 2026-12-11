package com.sillyandroid.tavern.imagegen

import com.sillyandroid.tavern.data.CustomImageModel

enum class ModelCategory(val label: String) {
    FAST("Fast Turbo"),
    ANIME("Anime"),
    PHOTOREAL("Photoreal"),
    NEXTGEN("Next-Gen DiT"),
    COMPACT("Ultra-Light"),
}

enum class ModelFileRole {
    CHECKPOINT,      // Single-file AIO / SD 1.5 / SDXL checkpoint (model_path)
    DIFFUSION_MODEL, // Standalone DiT / UNet (diffusion_model_path)
    VAE,             // Standalone VAE / AE (vae_path)
    CLIP_L,          // CLIP-L encoder (clip_l_path)
    T5XXL,           // T5-XXL encoder (t5xxl_path)
    LLM,             // Qwen3 / LLM text encoder for Z-Image / Flux.2 (llm_path)
}

data class ModelFileSpec(
    val fileName: String,
    val url: String,
    val sizeMb: Int,
    val role: ModelFileRole,
)

data class LocalImageModelSpec(
    val id: String,
    val name: String,
    val subtitle: String,
    val category: ModelCategory,
    val family: String,
    val badge: String,
    val minRamGb: Int,
    val files: List<ModelFileSpec>,
    val defaultWidth: Int,
    val defaultHeight: Int,
    val defaultSteps: Int,
    val defaultCfg: Float,
    val defaultSampler: String,
    val defaultScheduler: String = "auto",
    val recommendedForSnapdragon8Gen5: Boolean = false,
) {
    val totalSizeMb: Int get() = files.sumOf { it.sizeMb }
    val sizeLabel: String
        get() = if (totalSizeMb >= 1024) "%.1f GB".format(totalSizeMb / 1024f) else "$totalSizeMb MB"
}

/**
 * Verified, public, non-gated Hugging Face models converted specifically for `stable-diffusion.cpp`.
 * Sized primarily in the 1.5 GB – 2.8 GB Q4_K / Q4_K_S range so 12 GB RAM devices (like OnePlus Ace 6T /
 * Snapdragon 8 Gen 5) run smoothly without triggering Android's Low Memory Killer (`lmkd`).
 */
object ImageGenCatalog {

    val builtinModels: List<LocalImageModelSpec> = listOf(
        // ------------------------- NEXT-GEN ALL-IN-ONE & FAST TURBO (12GB RAM SWEET SPOT!) -------------------------
        LocalImageModelSpec(
            id = "anima_v1_turbo_aio",
            name = "Anima V1 Turbo AIO (Q4_K)",
            subtitle = "All-in-one Anima V1 DiT + Qwen3-0.6B + VAE in 2.2 GB — fast, crisp anime & RP scenes built for sd.cpp",
            category = ModelCategory.NEXTGEN,
            family = "Anima V1 AIO",
            badge = "12GB Best Pick",
            minRamGb = 8,
            files = listOf(
                ModelFileSpec(
                    fileName = "Anima-V1-Turbo-AIO-Q4_K.gguf",
                    url = "https://huggingface.co/n-Arno/Anima-P3-Turbo-AIO-Q4_K/resolve/main/Anima-V1-Turbo-AIO-Q4_K.gguf",
                    sizeMb = 2221,
                    role = ModelFileRole.CHECKPOINT,
                )
            ),
            defaultWidth = 512,
            defaultHeight = 768,
            defaultSteps = 12,
            defaultCfg = 1.0f,
            defaultSampler = "er_sde",
            defaultScheduler = "smoothstep",
            recommendedForSnapdragon8Gen5 = true,
        ),
        LocalImageModelSpec(
            id = "animagine_xl_40_q4ks",
            name = "Animagine XL 4.0 (Q4_K_S)",
            subtitle = "Official sd.cpp mobile GGUF quant (2.67 GB) — top-tier anime characters & clean lighting",
            category = ModelCategory.ANIME,
            family = "SDXL Anime GGUF",
            badge = "Top Anime XL",
            minRamGb = 8,
            files = listOf(
                ModelFileSpec(
                    fileName = "animagine-xl-4.0-Q4_K_S.gguf",
                    url = "https://huggingface.co/off-grid-ai/animagine-xl-4.0-GGUF/resolve/main/animagine-xl-4.0-Q4_K_S.gguf",
                    sizeMb = 2668,
                    role = ModelFileRole.CHECKPOINT,
                )
            ),
            defaultWidth = 768,
            defaultHeight = 768,
            defaultSteps = 20,
            defaultCfg = 5.0f,
            defaultSampler = "dpm++2m",
            defaultScheduler = "auto",
            recommendedForSnapdragon8Gen5 = true,
        ),
        LocalImageModelSpec(
            id = "dreamshaper_xl_turbo_q4ks",
            name = "DreamShaper XL v2 Turbo (Q4_K_S)",
            subtitle = "Ultra-fast 6-step quantized SDXL (2.67 GB) — versatile fantasy, portraits & RP scenes",
            category = ModelCategory.FAST,
            family = "SDXL Turbo GGUF",
            badge = "6-Step SDXL",
            minRamGb = 8,
            files = listOf(
                ModelFileSpec(
                    fileName = "dreamshaper-xl-v2-turbo-Q4_K_S.gguf",
                    url = "https://huggingface.co/off-grid-ai/dreamshaper-xl-v2-turbo-GGUF/resolve/main/dreamshaper-xl-v2-turbo-Q4_K_S.gguf",
                    sizeMb = 2669,
                    role = ModelFileRole.CHECKPOINT,
                )
            ),
            defaultWidth = 768,
            defaultHeight = 768,
            defaultSteps = 6,
            defaultCfg = 2.0f,
            defaultSampler = "dpm++2m",
            defaultScheduler = "karras",
            recommendedForSnapdragon8Gen5 = true,
        ),
        LocalImageModelSpec(
            id = "realvisxl_v5_lightning_q4ks",
            name = "RealVisXL V5.0 Lightning (Q4_K_S)",
            subtitle = "5-step photorealistic Lightning SDXL (2.67 GB) — ultra-fast realistic portraits & environments",
            category = ModelCategory.FAST,
            family = "SDXL Lightning",
            badge = "5-Step Photo",
            minRamGb = 8,
            files = listOf(
                ModelFileSpec(
                    fileName = "realvisxl-v5.0-lightning-Q4_K_S.gguf",
                    url = "https://huggingface.co/off-grid-ai/realvisxl-v5.0-lightning-GGUF/resolve/main/realvisxl-v5.0-lightning-Q4_K_S.gguf",
                    sizeMb = 2668,
                    role = ModelFileRole.CHECKPOINT,
                )
            ),
            defaultWidth = 768,
            defaultHeight = 768,
            defaultSteps = 5,
            defaultCfg = 1.5f,
            defaultSampler = "dpm++2m",
            defaultScheduler = "karras",
            recommendedForSnapdragon8Gen5 = true,
        ),
        LocalImageModelSpec(
            id = "unnameda_v1_turbo_aio",
            name = "UnNamedA V1 Turbo AIO (Q4_K)",
            subtitle = "Realistic Anima V1 All-in-One (2.2 GB) — natural lighting & semi-realistic portraits in 12 steps",
            category = ModelCategory.NEXTGEN,
            family = "Anima V1 AIO",
            badge = "Realistic DiT",
            minRamGb = 8,
            files = listOf(
                ModelFileSpec(
                    fileName = "UNNAMED-ANIMA-V1-Turbo-AIO-SdCpp-Q4_K.gguf",
                    url = "https://huggingface.co/n-Arno/Anima-P3-Turbo-AIO-Q4_K/resolve/main/UNNAMED-ANIMA-V1-Turbo-AIO-SdCpp-Q4_K.gguf",
                    sizeMb = 2221,
                    role = ModelFileRole.CHECKPOINT,
                )
            ),
            defaultWidth = 512,
            defaultHeight = 768,
            defaultSteps = 12,
            defaultCfg = 1.0f,
            defaultSampler = "er_sde",
            defaultScheduler = "smoothstep",
            recommendedForSnapdragon8Gen5 = true,
        ),
        LocalImageModelSpec(
            id = "dreamshaper8_lcm",
            name = "DreamShaper 8 LCM",
            subtitle = "Lightweight 6-step SD 1.5 all-rounder (2.0 GB) — fastest startup & lowest memory usage",
            category = ModelCategory.FAST,
            family = "SD 1.5 LCM",
            badge = "Fast & Light",
            minRamGb = 6,
            files = listOf(
                ModelFileSpec(
                    fileName = "DreamShaper8_LCM.safetensors",
                    url = "https://huggingface.co/Lykon/DreamShaper/resolve/main/DreamShaper8_LCM.safetensors",
                    sizeMb = 2035,
                    role = ModelFileRole.CHECKPOINT,
                )
            ),
            defaultWidth = 512,
            defaultHeight = 512,
            defaultSteps = 6,
            defaultCfg = 1.8f,
            defaultSampler = "lcm",
            recommendedForSnapdragon8Gen5 = true,
        ),

        // ------------------------- ANIME & ILLUSTRATION (Q4_K_S + FP16) -------------------------
        LocalImageModelSpec(
            id = "illustrious_xl_v20_q4ks",
            name = "Illustrious XL v2.0 (Q4_K_S)",
            subtitle = "Quantized Illustrious XL v2.0 (2.67 GB) — rich anime character art tuned for 12GB phones",
            category = ModelCategory.ANIME,
            family = "SDXL Anime GGUF",
            badge = "Anime XL 2.0",
            minRamGb = 8,
            files = listOf(
                ModelFileSpec(
                    fileName = "illustrious-xl-v2.0-Q4_K_S.gguf",
                    url = "https://huggingface.co/off-grid-ai/illustrious-xl-v2.0-GGUF/resolve/main/illustrious-xl-v2.0-Q4_K_S.gguf",
                    sizeMb = 2668,
                    role = ModelFileRole.CHECKPOINT,
                )
            ),
            defaultWidth = 768,
            defaultHeight = 768,
            defaultSteps = 20,
            defaultCfg = 5.5f,
            defaultSampler = "euler_a",
            recommendedForSnapdragon8Gen5 = true,
        ),
        LocalImageModelSpec(
            id = "pony_v6_xl_q4ks",
            name = "Pony Diffusion V6 XL (Q4_K_S)",
            subtitle = "Quantized Pony V6 XL (2.67 GB) — stylized anime, fantasy & expressive character scenes",
            category = ModelCategory.ANIME,
            family = "SDXL Pony GGUF",
            badge = "Pony XL",
            minRamGb = 8,
            files = listOf(
                ModelFileSpec(
                    fileName = "pony-diffusion-v6-xl-Q4_K_S.gguf",
                    url = "https://huggingface.co/off-grid-ai/pony-diffusion-v6-xl-GGUF/resolve/main/pony-diffusion-v6-xl-Q4_K_S.gguf",
                    sizeMb = 2668,
                    role = ModelFileRole.CHECKPOINT,
                )
            ),
            defaultWidth = 768,
            defaultHeight = 768,
            defaultSteps = 20,
            defaultCfg = 6.0f,
            defaultSampler = "euler_a",
        ),
        LocalImageModelSpec(
            id = "counterfeit_v25",
            name = "Counterfeit V2.5 FP16",
            subtitle = "Fast, classic anime illustration checkpoint (2.0 GB) with luminous lighting",
            category = ModelCategory.ANIME,
            family = "SD 1.5 Anime",
            badge = "Fast Anime",
            minRamGb = 6,
            files = listOf(
                ModelFileSpec(
                    fileName = "Counterfeit-V2.5_fp16.safetensors",
                    url = "https://huggingface.co/gsdf/Counterfeit-V2.5/resolve/main/Counterfeit-V2.5_fp16.safetensors",
                    sizeMb = 2034,
                    role = ModelFileRole.CHECKPOINT,
                )
            ),
            defaultWidth = 512,
            defaultHeight = 512,
            defaultSteps = 18,
            defaultCfg = 7.0f,
            defaultSampler = "euler_a",
        ),

        // ------------------------- PHOTOREALISTIC & CINEMATIC -------------------------
        LocalImageModelSpec(
            id = "juggernaut_xl_v9_q4ks",
            name = "Juggernaut XL v9 (Q4_K_S)",
            subtitle = "Quantized studio photorealism & cinematic roleplay stills (2.83 GB) — safe on 12GB RAM",
            category = ModelCategory.PHOTOREAL,
            family = "SDXL Photo GGUF",
            badge = "Photo XL",
            minRamGb = 8,
            files = listOf(
                ModelFileSpec(
                    fileName = "juggernaut-xl-v9-Q4_K_S.gguf",
                    url = "https://huggingface.co/off-grid-ai/juggernaut-xl-v9-GGUF/resolve/main/juggernaut-xl-v9-Q4_K_S.gguf",
                    sizeMb = 2828,
                    role = ModelFileRole.CHECKPOINT,
                )
            ),
            defaultWidth = 768,
            defaultHeight = 768,
            defaultSteps = 20,
            defaultCfg = 5.5f,
            defaultSampler = "dpm++2m",
            defaultScheduler = "karras",
            recommendedForSnapdragon8Gen5 = true,
        ),
        LocalImageModelSpec(
            id = "realistic_vision_51",
            name = "Realistic Vision V5.1",
            subtitle = "Fast photorealistic portraits and natural skin lighting (2.0 GB)",
            category = ModelCategory.PHOTOREAL,
            family = "SD 1.5 Photo",
            badge = "Fast Photo",
            minRamGb = 6,
            files = listOf(
                ModelFileSpec(
                    fileName = "Realistic_Vision_V5.1_fp16-no-ema.safetensors",
                    url = "https://huggingface.co/SG161222/Realistic_Vision_V5.1_noVAE/resolve/main/Realistic_Vision_V5.1_fp16-no-ema.safetensors",
                    sizeMb = 2034,
                    role = ModelFileRole.CHECKPOINT,
                )
            ),
            defaultWidth = 512,
            defaultHeight = 512,
            defaultSteps = 18,
            defaultCfg = 6.5f,
            defaultSampler = "dpm++2m",
            defaultScheduler = "karras",
        ),
        LocalImageModelSpec(
            id = "absolute_reality_181",
            name = "AbsoluteReality 1.8.1",
            subtitle = "Cinematic realism & dramatic fantasy portraits in a compact 2.0 GB checkpoint",
            category = ModelCategory.PHOTOREAL,
            family = "SD 1.5 Photo",
            badge = "Cinematic",
            minRamGb = 6,
            files = listOf(
                ModelFileSpec(
                    fileName = "AbsoluteReality_1.8.1_pruned.safetensors",
                    url = "https://huggingface.co/Lykon/AbsoluteReality/resolve/main/AbsoluteReality_1.8.1_pruned.safetensors",
                    sizeMb = 2034,
                    role = ModelFileRole.CHECKPOINT,
                )
            ),
            defaultWidth = 512,
            defaultHeight = 512,
            defaultSteps = 18,
            defaultCfg = 7.0f,
            defaultSampler = "dpm++2m",
            defaultScheduler = "karras",
        ),

        // ------------------------- HIGH-RAM NEXT-GEN DiT (12GB Low-RAM / 16GB+) -------------------------
        LocalImageModelSpec(
            id = "z_image_turbo_q2k",
            name = "Z-Image Turbo Q2_K",
            subtitle = "8-step DiT + Qwen3-4B bundle (requires Sequential Low-RAM Mode on 12GB phones)",
            category = ModelCategory.NEXTGEN,
            family = "Z-Image DiT",
            badge = "12GB+ DiT",
            minRamGb = 12,
            files = listOf(
                ModelFileSpec(
                    fileName = "z_image_turbo-Q2_K.gguf",
                    url = "https://huggingface.co/leejet/Z-Image-Turbo-GGUF/resolve/main/z_image_turbo-Q2_K.gguf",
                    sizeMb = 2472,
                    role = ModelFileRole.DIFFUSION_MODEL,
                ),
                ModelFileSpec(
                    fileName = "Qwen3-4B-Q4_K_M.gguf",
                    url = "https://huggingface.co/unsloth/Qwen3-4B-GGUF/resolve/main/Qwen3-4B-Q4_K_M.gguf",
                    sizeMb = 2382,
                    role = ModelFileRole.LLM,
                ),
                ModelFileSpec(
                    fileName = "ae.safetensors",
                    url = "https://huggingface.co/ffxvs/vae-flux/resolve/main/ae.safetensors",
                    sizeMb = 320,
                    role = ModelFileRole.VAE,
                ),
            ),
            defaultWidth = 768,
            defaultHeight = 768,
            defaultSteps = 8,
            defaultCfg = 1.0f,
            defaultSampler = "euler",
        ),
        LocalImageModelSpec(
            id = "z_image_turbo_q4k",
            name = "Z-Image Turbo Q4_K (16GB+)",
            subtitle = "Higher-precision 8-step Z-Image DiT bundle — recommended for 16GB–24GB RAM devices",
            category = ModelCategory.NEXTGEN,
            family = "Z-Image DiT",
            badge = "16GB+ Flagship",
            minRamGb = 16,
            files = listOf(
                ModelFileSpec(
                    fileName = "z_image_turbo-Q4_K.gguf",
                    url = "https://huggingface.co/leejet/Z-Image-Turbo-GGUF/resolve/main/z_image_turbo-Q4_K.gguf",
                    sizeMb = 3685,
                    role = ModelFileRole.DIFFUSION_MODEL,
                ),
                ModelFileSpec(
                    fileName = "Qwen3-4B-Q4_K_M.gguf",
                    url = "https://huggingface.co/unsloth/Qwen3-4B-GGUF/resolve/main/Qwen3-4B-Q4_K_M.gguf",
                    sizeMb = 2382,
                    role = ModelFileRole.LLM,
                ),
                ModelFileSpec(
                    fileName = "ae.safetensors",
                    url = "https://huggingface.co/ffxvs/vae-flux/resolve/main/ae.safetensors",
                    sizeMb = 320,
                    role = ModelFileRole.VAE,
                ),
            ),
            defaultWidth = 768,
            defaultHeight = 768,
            defaultSteps = 8,
            defaultCfg = 1.0f,
            defaultSampler = "euler",
        ),

        // ------------------------- ULTRA-LIGHT COMPACT GGUF -------------------------
        LocalImageModelSpec(
            id = "sd15_q4_0",
            name = "SD 1.5 Q4_0 (GGUF)",
            subtitle = "Smallest quantized model (1.5 GB) — ultra-safe fallback for any phone",
            category = ModelCategory.COMPACT,
            family = "SD 1.5 GGUF",
            badge = "Smallest",
            minRamGb = 4,
            files = listOf(
                ModelFileSpec(
                    fileName = "stable-diffusion-v1-5-pruned-emaonly-Q4_0.gguf",
                    url = "https://huggingface.co/second-state/stable-diffusion-v1-5-GGUF/resolve/main/stable-diffusion-v1-5-pruned-emaonly-Q4_0.gguf",
                    sizeMb = 1494,
                    role = ModelFileRole.CHECKPOINT,
                )
            ),
            defaultWidth = 512,
            defaultHeight = 512,
            defaultSteps = 16,
            defaultCfg = 7.0f,
            defaultSampler = "euler_a",
        ),
        LocalImageModelSpec(
            id = "sd15_q8_0",
            name = "SD 1.5 Q8_0 (GGUF)",
            subtitle = "High-precision 8-bit quantized SD 1.5 (1.7 GB) — crisp output with low RAM use",
            category = ModelCategory.COMPACT,
            family = "SD 1.5 GGUF",
            badge = "Q8 Crisp",
            minRamGb = 6,
            files = listOf(
                ModelFileSpec(
                    fileName = "stable-diffusion-v1-5-pruned-emaonly-Q8_0.gguf",
                    url = "https://huggingface.co/second-state/stable-diffusion-v1-5-GGUF/resolve/main/stable-diffusion-v1-5-pruned-emaonly-Q8_0.gguf",
                    sizeMb = 1682,
                    role = ModelFileRole.CHECKPOINT,
                )
            ),
            defaultWidth = 512,
            defaultHeight = 512,
            defaultSteps = 18,
            defaultCfg = 7.0f,
            defaultSampler = "euler_a",
        ),
    )

    fun findById(id: String, customModels: List<CustomImageModel> = emptyList()): LocalImageModelSpec? {
        builtinModels.firstOrNull { it.id == id }?.let { return it }
        return customModels.firstOrNull { it.id == id }?.toSpec()
    }

    fun allModels(customModels: List<CustomImageModel>): List<LocalImageModelSpec> =
        builtinModels + customModels.map { it.toSpec() }

    fun CustomImageModel.toSpec(): LocalImageModelSpec = LocalImageModelSpec(
        id = id,
        name = name.ifBlank { fileName.substringBeforeLast('.') },
        subtitle = "Custom imported checkpoint ($fileName)",
        category = ModelCategory.FAST,
        family = "Custom",
        badge = "Custom",
        minRamGb = 6,
        files = listOf(ModelFileSpec(fileName = fileName, url = "", sizeMb = 0, role = ModelFileRole.CHECKPOINT)),
        defaultWidth = width,
        defaultHeight = height,
        defaultSteps = steps,
        defaultCfg = cfgScale,
        defaultSampler = sampler,
        defaultScheduler = scheduler,
    )
}
