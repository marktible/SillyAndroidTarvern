package com.sillyandroid.tavern.imagegen

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.sillyandroid.tavern.data.CustomImageModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

data class ModelDownloadState(
    val modelId: String,
    val fileIndex: Int = 0,
    val fileCount: Int = 1,
    val currentFileName: String = "",
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val speedBytesPerSec: Long = 0L,
    val active: Boolean = false,
    val error: String? = null,
) {
    val progress: Float
        get() = if (totalBytes > 0L) (downloadedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

/**
 * Manages downloaded diffusion models under `filesDir/sd_models` (intentionally outside `filesDir/tavern`
 * so chat .zip backups never include gigabytes of model weights!).
 * Supports resumable HTTP downloads, multi-file bundles (e.g., Z-Image-Turbo), custom URL downloads,
 * and local file imports.
 */
class ImageModelManager(private val context: Context) {
    val modelsDir: File = File(context.filesDir, "sd_models").apply { mkdirs() }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val http = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private val jobs = ConcurrentHashMap<String, Job>()

    private val _downloads = MutableStateFlow<Map<String, ModelDownloadState>>(emptyMap())
    val downloads: StateFlow<Map<String, ModelDownloadState>> = _downloads.asStateFlow()

    /** Incremented whenever files on disk change so UI recomposes cleanly. */
    private val _diskVersion = MutableStateFlow(0L)
    val diskVersion: StateFlow<Long> = _diskVersion.asStateFlow()

    fun fileFor(fileName: String): File = File(modelsDir, fileName)

    fun isInstalled(spec: LocalImageModelSpec): Boolean =
        spec.files.isNotEmpty() && spec.files.all { f ->
            val file = fileFor(f.fileName)
            file.exists() && file.length() > 1024L * 1024L
        }

    fun installedBytes(spec: LocalImageModelSpec): Long =
        spec.files.sumOf { f -> fileFor(f.fileName).takeIf { it.exists() }?.length() ?: 0L }

    fun totalStorageBytes(): Long =
        modelsDir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L

    fun startDownload(spec: LocalImageModelSpec, onComplete: (() -> Unit)? = null) {
        if (jobs[spec.id]?.isActive == true) return
        val job = scope.launch {
            try {
                val totalExpected = spec.files.sumOf { it.sizeMb.toLong() * 1024L * 1024L }
                var completedBeforeCurrent = 0L

                spec.files.forEachIndexed { idx, fileSpec ->
                    val target = fileFor(fileSpec.fileName)
                    if (target.exists() && target.length() > 1024L * 1024L) {
                        completedBeforeCurrent += target.length()
                        return@forEachIndexed
                    }
                    if (fileSpec.url.isBlank()) {
                        throw IOException("No download URL for ${fileSpec.fileName}")
                    }
                    downloadSingleFile(
                        modelId = spec.id,
                        fileSpec = fileSpec,
                        fileIndex = idx,
                        fileCount = spec.files.size,
                        baseDownloaded = completedBeforeCurrent,
                        estimatedTotal = totalExpected,
                    )
                    completedBeforeCurrent += target.length()
                }
                _downloads.update { it - spec.id }
                _diskVersion.value = System.currentTimeMillis()
                onComplete?.invoke()
            } catch (_: CancellationException) {
                _downloads.update { it - spec.id }
            } catch (t: Throwable) {
                _downloads.update { map ->
                    val cur = map[spec.id] ?: ModelDownloadState(spec.id)
                    map + (spec.id to cur.copy(active = false, error = t.message ?: "Download failed"))
                }
            } finally {
                jobs.remove(spec.id)
            }
        }
        jobs[spec.id] = job
    }

    fun cancelDownload(modelId: String) {
        jobs.remove(modelId)?.cancel()
        _downloads.update { it - modelId }
    }

    fun clearError(modelId: String) {
        _downloads.update { it - modelId }
    }

    suspend fun deleteModel(spec: LocalImageModelSpec, allSpecs: List<LocalImageModelSpec>) = withContext(Dispatchers.IO) {
        cancelDownload(spec.id)
        // Do not delete shared auxiliary files (e.g., Qwen3-4B / ae.safetensors) still used by another installed model!
        val otherInstalledFiles = allSpecs
            .filter { it.id != spec.id && isInstalled(it) }
            .flatMap { it.files.map { f -> f.fileName } }
            .toSet()

        spec.files.forEach { f ->
            if (f.fileName !in otherInstalledFiles) {
                fileFor(f.fileName).delete()
                File(modelsDir, "${f.fileName}.part").delete()
            }
        }
        _diskVersion.value = System.currentTimeMillis()
    }

    suspend fun importLocalModelUri(uri: Uri, customName: String? = null): CustomImageModel = withContext(Dispatchers.IO) {
        val displayName = resolveUriFileName(uri) ?: "custom_${System.currentTimeMillis()}.safetensors"
        val safeName = displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val finalName = if (safeName.endsWith(".gguf", true) || safeName.endsWith(".safetensors", true) || safeName.endsWith(".ckpt", true)) {
            safeName
        } else {
            "$safeName.safetensors"
        }
        val dest = fileFor(finalName)
        val tmp = File(modelsDir, "$finalName.part")
        context.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(tmp).use { output ->
                input.copyTo(output, bufferSize = 256 * 1024)
            }
        } ?: throw IOException("Cannot read selected file")
        if (!tmp.renameTo(dest)) {
            dest.delete()
            if (!tmp.renameTo(dest)) throw IOException("Failed to save imported model")
        }
        _diskVersion.value = System.currentTimeMillis()
        val lower = finalName.lowercase()
        val isXl = lower.contains("xl") || lower.contains("pony") || lower.contains("illustrious")
        val isTurbo = lower.contains("turbo") || lower.contains("lcm") || lower.contains("lightning")
        CustomImageModel(
            name = customName?.trim()?.ifBlank { null } ?: finalName.substringBeforeLast('.'),
            fileName = finalName,
            width = if (isXl) 768 else 512,
            height = if (isXl) 768 else 512,
            steps = if (isTurbo) 6 else 18,
            cfgScale = if (isTurbo) 2.0f else 6.5f,
            sampler = if (lower.contains("lcm")) "lcm" else "euler_a",
        )
    }

    fun startCustomUrlDownload(
        model: CustomImageModel,
        url: String,
        onComplete: () -> Unit,
    ) {
        val spec = LocalImageModelSpec(
            id = model.id,
            name = model.name,
            subtitle = "Custom download",
            category = ModelCategory.FAST,
            family = "Custom",
            badge = "Custom",
            minRamGb = 6,
            files = listOf(ModelFileSpec(model.fileName, url.trim(), 0, ModelFileRole.CHECKPOINT)),
            defaultWidth = model.width,
            defaultHeight = model.height,
            defaultSteps = model.steps,
            defaultCfg = model.cfgScale,
            defaultSampler = model.sampler,
        )
        startDownload(spec, onComplete)
    }

    private suspend fun downloadSingleFile(
        modelId: String,
        fileSpec: ModelFileSpec,
        fileIndex: Int,
        fileCount: Int,
        baseDownloaded: Long,
        estimatedTotal: Long,
    ) = withContext(Dispatchers.IO) {
        val dest = fileFor(fileSpec.fileName)
        val part = File(modelsDir, "${fileSpec.fileName}.part")
        var existingBytes = if (part.exists()) part.length() else 0L

        val reqBuilder = Request.Builder()
            .url(fileSpec.url)
            .header("User-Agent", "SillyAndroidTavern/1.3")
        if (existingBytes > 0L) {
            reqBuilder.header("Range", "bytes=$existingBytes-")
        }

        http.newCall(reqBuilder.build()).execute().use { resp ->
            val resumed = resp.code == 206
            if (!resumed && existingBytes > 0L) {
                part.delete()
                existingBytes = 0L
            }
            if (!resp.isSuccessful && resp.code != 206) {
                throw IOException("HTTP ${resp.code} downloading ${fileSpec.fileName}")
            }
            val body = resp.body ?: throw IOException("Empty download response")
            val contentLen = body.contentLength()
            val fileTotal = if (contentLen > 0) existingBytes + contentLen else fileSpec.sizeMb.toLong() * 1024L * 1024L
            val overallTotal = maxOf(estimatedTotal, baseDownloaded + fileTotal)

            var fileDownloaded = existingBytes
            var lastTickTime = System.currentTimeMillis()
            var lastTickBytes = fileDownloaded

            _downloads.update {
                it + (modelId to ModelDownloadState(
                    modelId = modelId,
                    fileIndex = fileIndex,
                    fileCount = fileCount,
                    currentFileName = fileSpec.fileName,
                    downloadedBytes = baseDownloaded + fileDownloaded,
                    totalBytes = overallTotal,
                    active = true,
                ))
            }

            body.byteStream().use { input ->
                FileOutputStream(part, resumed).use { output ->
                    val buf = ByteArray(128 * 1024)
                    while (isActive) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        fileDownloaded += read

                        val now = System.currentTimeMillis()
                        val dt = now - lastTickTime
                        if (dt >= 350L) {
                            val speed = ((fileDownloaded - lastTickBytes) * 1000L) / dt.coerceAtLeast(1L)
                            lastTickTime = now
                            lastTickBytes = fileDownloaded
                            _downloads.update {
                                it + (modelId to ModelDownloadState(
                                    modelId = modelId,
                                    fileIndex = fileIndex,
                                    fileCount = fileCount,
                                    currentFileName = fileSpec.fileName,
                                    downloadedBytes = baseDownloaded + fileDownloaded,
                                    totalBytes = overallTotal,
                                    speedBytesPerSec = speed,
                                    active = true,
                                ))
                            }
                        }
                    }
                }
            }
            if (!isActive) throw CancellationException()
        }

        if (dest.exists()) dest.delete()
        if (!part.renameTo(dest)) {
            throw IOException("Failed to finalize ${fileSpec.fileName}")
        }
    }

    private fun resolveUriFileName(uri: Uri): String? {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) return c.getString(0)
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/')
    }
}
