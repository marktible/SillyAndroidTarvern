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
    CHECKPOINT,      // Single-file SD 1.5 / SDXL checkpoint (model_path)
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
 * Verified, public, non-gated Hugging Face models ready for direct on-device download.
 * Curated with Snapdragon 8 Gen 5 (12-24 GB RAM + Adreno Vulkan GPU) as the primary target,
 * plus ultra-lightweight options for smaller storage or quick startup.
 */
object ImageGenCatalog {

    val builtinModels: List<LocalImageModelSpec> = listOf(
        // ------------------------- FAST TURBO (1-8 steps!) -------------------------
        LocalImageModelSpec(
            id = "dreamshaper8_lcm",
            name = "DreamShaper 8 LCM",
            subtitle = "Blazing-fast 6-step all-rounder for RP portraits, fantasy, and anime scenes",
            category = ModelCategory.FAST,
            family = "SD 1.5 LCM",
            badge = "Best Fast Pick",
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
        LocalImageModelSpec(
            id = "sdxl_turbo_q8",
            name = "SDXL Turbo Q8 (GGUF)",
            subtitle = "Quantized 4-step SDXL — crisp composition in seconds on Adreno Vulkan",
            category = ModelCategory.FAST,
            family = "SDXL Turbo",
            badge = "4-Step SDXL",
            minRamGb = 8,
            files = listOf(
                ModelFileSpec(
                    fileName = "sd_xl_turbo_1.0.q8_0.gguf",
                    url = "https://huggingface.co/OlegSkutte/sdxl-turbo-GGUF/resolve/main/sd_xl_turbo_1.0.q8_0.gguf",
                    sizeMb = 3909,
                    role = ModelFileRole.CHECKPOINT,
                )
            ),
            defaultWidth = 512,
            defaultHeight = 512,
            defaultSteps = 4,
            defaultCfg = 1.0f,
            defaultSampler = "euler_a",
            recommendedForSnapdragon8Gen5 = true,
        ),
        LocalImageModelSpec(
            id = "dreamshaper_xl_turbo",
            name = "DreamShaper XL v2.1 Turbo",
            subtitle = "Flagship 6-step SDXL for cinematic fantasy, portraits, and vibrant RP scenes",
            category = ModelCategory.FAST,
            family = "SDXL Turbo",
            badge = "8 Gen 5 Flagship",
            minRamGb = 12,
            files = listOf(
                ModelFileSpec(
                    fileName = "DreamShaperXL_Turbo_v2_1.safetensors",
                    url = "https://huggingface.co/Lykon/dreamshaper-xl-v2-turbo/resolve/main/DreamShaperXL_Turbo_v2_1.safetensors",
                    sizeMb = 6618,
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

        // ------------------------- NEXT-GEN DiT (Snapdragon 8 Gen 5 Showcase) -------------------------
        LocalImageModelSpec(
            id = "z_image_turbo_q4k",
            name = "Z-Image Turbo Q4_K",
            subtitle = "Next-gen 2026 DiT + Qwen3-4B text encoder — extraordinary prompt adherence in 8 steps",
            category = ModelCategory.NEXTGEN,
            family = "Z-Image DiT",
            badge = "Next-Gen 2026",
            minRamGb = 12,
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
            recommendedForSnapdragon8Gen5 = true,
        ),
        LocalImageModelSpec(
            id = "z_image_turbo_q2k",
            name = "Z-Image Turbo Q2_K (Lite)",
            subtitle = "Lighter quantized Z-Image Turbo bundle for faster loading & lower RAM",
            category = ModelCategory.NEXTGEN,
            family = "Z-Image DiT",
            badge = "DiT Lite",
            minRamGb = 10,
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
            recommendedForSnapdragon8Gen5 = true,
        ),

        // ------------------------- ANIME & ILLUSTRATION -------------------------
        LocalImageModelSpec(
            id = "counterfeit_v25",
            name = "Counterfeit V2.5 FP16",
            subtitle = "Fast, rich anime illustration specialist with expressive character lighting",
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
        LocalImageModelSpec(
            id = "illustrious_xl_v01",
            name = "Illustrious XL v0.1",
            subtitle = "High-detail modern anime & character card art powerhouse (SDXL)",
            category = ModelCategory.ANIME,
            family = "SDXL Anime",
            badge = "Anime XL",
            minRamGb = 12,
            files = listOf(
                ModelFileSpec(
                    fileName = "Illustrious-XL-v0.1.safetensors",
                    url = "https://huggingface.co/OnomaAIResearch/Illustrious-xl-early-release-v0/resolve/main/Illustrious-XL-v0.1.safetensors",
                    sizeMb = 6617,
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
            id = "kohaku_xl_epsilon",
            name = "Kohaku XL Epsilon",
            subtitle = "Painterly, atmospheric anime & RPG character illustrations (SDXL)",
            category = ModelCategory.ANIME,
            family = "SDXL Anime",
            badge = "Painterly XL",
            minRamGb = 12,
            files = listOf(
                ModelFileSpec(
                    fileName = "kohaku-xl-epsilon-rev1.safetensors",
                    url = "https://huggingface.co/KBlueLeaf/Kohaku-XL-Epsilon/resolve/main/kohaku-xl-epsilon-rev1.safetensors",
                    sizeMb = 6617,
                    role = ModelFileRole.CHECKPOINT,
                )
            ),
            defaultWidth = 768,
            defaultHeight = 768,
            defaultSteps = 20,
            defaultCfg = 5.5f,
            defaultSampler = "euler_a",
        ),
        LocalImageModelSpec(
            id = "animagine_xl_20",
            name = "Animagine XL 2.0",
            subtitle = "Clean, crisp anime portraits & expressive character scenes (SDXL)",
            category = ModelCategory.ANIME,
            family = "SDXL Anime",
            badge = "Clean Anime",
            minRamGb = 12,
            files = listOf(
                ModelFileSpec(
                    fileName = "animagine-xl-2.0.safetensors",
                    url = "https://huggingface.co/Linaqruf/animagine-xl-2.0/resolve/main/animagine-xl-2.0.safetensors",
                    sizeMb = 6617,
                    role = ModelFileRole.CHECKPOINT,
                )
            ),
            defaultWidth = 768,
            defaultHeight = 768,
            defaultSteps = 20,
            defaultCfg = 6.5f,
            defaultSampler = "euler_a",
        ),

        // ------------------------- PHOTOREALISTIC & CINEMATIC -------------------------
        LocalImageModelSpec(
            id = "realistic_vision_51",
            name = "Realistic Vision V5.1",
            subtitle = "Fast photorealistic portraits, modern environments, and natural skin lighting",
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
            subtitle = "Cinematic realism & dramatic fantasy portraits in a compact 2GB checkpoint",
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
        LocalImageModelSpec(
            id = "juggernaut_xl_v9",
            name = "Juggernaut XL v9 Photo",
            subtitle = "Studio-grade photorealism & cinematic roleplay stills for Snapdragon 8 Gen 5",
            category = ModelCategory.PHOTOREAL,
            family = "SDXL Photo",
            badge = "Photo XL",
            minRamGb = 12,
            files = listOf(
                ModelFileSpec(
                    fileName = "Juggernaut-XL_v9_RunDiffusionPhoto_v2.safetensors",
                    url = "https://huggingface.co/RunDiffusion/Juggernaut-XL-v9/resolve/main/Juggernaut-XL_v9_RunDiffusionPhoto_v2.safetensors",
                    sizeMb = 6776,
                    role = ModelFileRole.CHECKPOINT,
                )
            ),
            defaultWidth = 768,
            defaultHeight = 768,
            defaultSteps = 22,
            defaultCfg = 5.5f,
            defaultSampler = "dpm++2m",
            defaultScheduler = "karras",
            recommendedForSnapdragon8Gen5 = true,
        ),

        // ------------------------- ULTRA-LIGHT COMPACT GGUF -------------------------
        LocalImageModelSpec(
            id = "sd15_q4_0",
            name = "SD 1.5 Q4_0 (GGUF)",
            subtitle = "Smallest quantized model (~1.5 GB) — quick download & low memory use",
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
            subtitle = "High-precision 8-bit quantized SD 1.5 — smaller than FP16 with crisp output",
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
