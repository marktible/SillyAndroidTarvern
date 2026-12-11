package com.sillyandroid.tavern.imagegen

import android.app.ActivityManager
import android.content.Context
import android.os.Build

/** Callback invoked directly from JNI during diffusion sampling/loading. */
interface NativeProgressCallback {
    fun onProgress(stage: String, detail: String, completed: Int, total: Int)
}

data class DeviceHardwareInfo(
    val nativeLoaded: Boolean,
    val nativeError: String?,
    val hasVulkan: Boolean,
    val vulkanDeviceName: String,
    val gpuDescription: String,
    val socLabel: String,
    val cpuCores: Int,
    val totalRamGb: Float,
    val isHighEndSnapdragon: Boolean,
)

/**
 * JNI bridge to `libtavern_sd.so` (stable-diffusion.cpp + GGML Vulkan GPU + ARM64 FP16/DotProd/I8MM CPU).
 * Never crashes if loaded on an unsupported ABI (e.g., x86_64 emulator or JVM unit test).
 */
object LocalImageNative {
    @Volatile
    var isAvailable: Boolean = false
        private set

    @Volatile
    var loadError: String? = null
        private set

    init {
        try {
            System.loadLibrary("tavern_sd")
            isAvailable = true
        } catch (t: Throwable) {
            isAvailable = false
            loadError = t.message ?: "Native image engine requires an arm64-v8a Android device"
        }
    }

    fun currentAvailableRamGb(context: Context): Float {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return 4f
        val mi = ActivityManager.MemoryInfo()
        am.getMemoryInfo(mi)
        return if (mi.availMem > 0) mi.availMem / (1024f * 1024f * 1024f) else 4f
    }

    fun getLastLogsSafe(): String =
        if (!isAvailable) loadError.orEmpty() else runCatching { nativeGetLastLogs() }.getOrDefault("")

    fun detectHardware(context: Context): DeviceHardwareInfo {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val mi = ActivityManager.MemoryInfo()
        am?.getMemoryInfo(mi)
        val totalRamGb = if (mi.totalMem > 0) mi.totalMem / (1024f * 1024f * 1024f) else 0f
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)

        val socRaw = buildString {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (Build.SOC_MANUFACTURER.isNotBlank()) append(Build.SOC_MANUFACTURER).append(' ')
                if (Build.SOC_MODEL.isNotBlank()) append(Build.SOC_MODEL)
            }
            if (isBlank()) append(Build.HARDWARE)
        }.trim()

        if (!isAvailable) {
            return DeviceHardwareInfo(
                nativeLoaded = false,
                nativeError = loadError,
                hasVulkan = false,
                vulkanDeviceName = "",
                gpuDescription = "Unavailable",
                socLabel = socRaw.ifBlank { Build.MODEL },
                cpuCores = cores,
                totalRamGb = totalRamGb,
                isHighEndSnapdragon = false,
            )
        }

        val raw = runCatching { nativeDetectHardware() }.getOrDefault("0|||0")
        val parts = raw.split('|')
        val hasVulkan = parts.getOrNull(0) == "1"
        val vkName = parts.getOrNull(1).orEmpty()
        val gpuDesc = parts.getOrNull(2).orEmpty().ifBlank { if (hasVulkan) "Vulkan GPU" else "CPU Only" }

        val combined = "$socRaw $gpuDesc ${Build.BOARD} ${Build.HARDWARE}".lowercase()
        val isSnapdragon8 = combined.contains("adreno") && (
            combined.contains("sm8850") ||
                combined.contains("sm8750") ||
                combined.contains("sm8650") ||
                combined.contains("sm8550") ||
                combined.contains("840") ||
                combined.contains("830") ||
                combined.contains("750") ||
                combined.contains("gen 5") ||
                combined.contains("elite") ||
                totalRamGb >= 10f
            )

        return DeviceHardwareInfo(
            nativeLoaded = true,
            nativeError = null,
            hasVulkan = hasVulkan,
            vulkanDeviceName = vkName,
            gpuDescription = gpuDesc,
            socLabel = socRaw.ifBlank { Build.MODEL },
            cpuCores = cores,
            totalRamGb = totalRamGb,
            isHighEndSnapdragon = isSnapdragon8,
        )
    }

    external fun nativeDetectHardware(): String

    external fun nativeGetLastLogs(): String

    external fun nativeLoadModel(
        modelPath: String,
        diffusionPath: String,
        vaePath: String,
        clipLPath: String,
        t5xxlPath: String,
        llmPath: String,
        backendMode: String,
        nThreads: Int,
        flashAttn: Boolean,
        offloadParamsToCpu: Boolean,
        keepClipOnCpu: Boolean,
        enableMmap: Boolean,
        lowMemoryMode: Boolean,
        maxRamGib: Float,
        maxVramGib: Float,
    ): String

    external fun nativeGenerateRgb(
        prompt: String,
        negativePrompt: String,
        width: Int,
        height: Int,
        steps: Int,
        cfgScale: Float,
        seed: Long,
        sampleMethod: String,
        scheduler: String,
        vaeTiling: Boolean,
        progressCallback: NativeProgressCallback?,
        outInfo: Array<String?>,
    ): ByteArray?

    external fun nativeCancel()

    external fun nativeUnloadModel()
}
