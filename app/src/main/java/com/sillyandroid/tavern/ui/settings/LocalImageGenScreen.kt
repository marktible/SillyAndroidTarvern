package com.sillyandroid.tavern.ui.settings

import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sillyandroid.tavern.Services
import com.sillyandroid.tavern.data.CustomImageModel
import com.sillyandroid.tavern.data.ImageGenBackend
import com.sillyandroid.tavern.data.ImageGenTriggerMode
import com.sillyandroid.tavern.data.ImagePromptMode
import com.sillyandroid.tavern.data.ImageStylePreset
import com.sillyandroid.tavern.data.LocalImageGenSettings
import com.sillyandroid.tavern.imagegen.ImageGenCatalog
import com.sillyandroid.tavern.imagegen.LocalImageModelSpec
import com.sillyandroid.tavern.imagegen.LocalImageNative
import com.sillyandroid.tavern.imagegen.ModelCategory
import com.sillyandroid.tavern.imagegen.ModelDownloadState
import com.sillyandroid.tavern.ui.components.ConfirmDialog
import com.sillyandroid.tavern.ui.components.LabeledField
import com.sillyandroid.tavern.ui.components.SectionHeader
import com.sillyandroid.tavern.ui.components.SettingsCard
import com.sillyandroid.tavern.ui.components.SimpleTopBar
import com.sillyandroid.tavern.ui.components.SliderRow
import com.sillyandroid.tavern.ui.components.SwitchRow
import com.sillyandroid.tavern.ui.components.toast
import kotlinx.coroutines.launch

private enum class ModelFilterTab(val label: String) {
    ALL("All"),
    S8G5("8 Gen 5 Picks"),
    FAST("Fast Turbo"),
    ANIME("Anime"),
    PHOTOREAL("Photoreal"),
    NEXTGEN("Next-Gen DiT"),
    COMPACT("Ultra-Light"),
    INSTALLED("Installed"),
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LocalImageGenScreen(onBack: () -> Unit) {
    val settings by Services.repo.settings.collectAsState()
    val downloads by Services.imageModels.downloads.collectAsState()
    val diskVersion by Services.imageModels.diskVersion.collectAsState()
    val genProgress by Services.imageGen.progress.collectAsState()
    val cfg = settings.imageGen
    val hw = remember { Services.imageGen.hardware }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    val allModels = remember(cfg.customModels) { ImageGenCatalog.allModels(cfg.customModels) }
    val activeSpec = remember(cfg.activeModelId, cfg.customModels) {
        ImageGenCatalog.findById(cfg.activeModelId, cfg.customModels)
    }
    val totalStorageMb = remember(diskVersion) {
        (Services.imageModels.totalStorageBytes() / (1024L * 1024L)).toInt()
    }

    var selectedTab by remember { mutableStateOf(ModelFilterTab.ALL) }
    var showCustomUrlDialog by remember { mutableStateOf(false) }
    var showTestSheet by remember { mutableStateOf(false) }
    var showLogsDialog by remember { mutableStateOf(false) }
    var logsSnapshot by remember { mutableStateOf("") }
    var confirmDeleteSpec by remember { mutableStateOf<LocalImageModelSpec?>(null) }
    var importingLocal by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current

    fun updateCfg(transform: (LocalImageGenSettings) -> LocalImageGenSettings) {
        scope.launch { Services.repo.updateSettings { it.copy(imageGen = transform(it.imageGen)) } }
    }

    fun selectModel(spec: LocalImageModelSpec) {
        updateCfg {
            it.copy(
                enabled = true,
                activeModelId = spec.id,
                width = spec.defaultWidth,
                height = spec.defaultHeight,
                steps = spec.defaultSteps,
                cfgScale = spec.defaultCfg,
                sampler = spec.defaultSampler,
                scheduler = spec.defaultScheduler,
            )
        }
        ctx.toast("Active model: ${spec.name}")
    }

    val importFileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            importingLocal = true
            scope.launch {
                runCatching { Services.imageModels.importLocalModelUri(uri) }
                    .onSuccess { custom ->
                        importingLocal = false
                        updateCfg {
                            it.copy(
                                enabled = true,
                                activeModelId = custom.id,
                                width = custom.width,
                                height = custom.height,
                                steps = custom.steps,
                                cfgScale = custom.cfgScale,
                                sampler = custom.sampler,
                                customModels = it.customModels + custom,
                            )
                        }
                        ctx.toast("Imported ${custom.name}")
                    }
                    .onFailure { e ->
                        importingLocal = false
                        ctx.toast("Import failed: ${e.message}")
                    }
            }
        }
    }

    val filteredModels = remember(allModels, selectedTab, diskVersion) {
        when (selectedTab) {
            ModelFilterTab.ALL -> allModels
            ModelFilterTab.S8G5 -> allModels.filter { it.recommendedForSnapdragon8Gen5 }
            ModelFilterTab.FAST -> allModels.filter { it.category == ModelCategory.FAST }
            ModelFilterTab.ANIME -> allModels.filter { it.category == ModelCategory.ANIME }
            ModelFilterTab.PHOTOREAL -> allModels.filter { it.category == ModelCategory.PHOTOREAL }
            ModelFilterTab.NEXTGEN -> allModels.filter { it.category == ModelCategory.NEXTGEN }
            ModelFilterTab.COMPACT -> allModels.filter { it.category == ModelCategory.COMPACT }
            ModelFilterTab.INSTALLED -> allModels.filter { Services.imageModels.isInstalled(it) }
        }
    }

    Scaffold(
        topBar = {
            SimpleTopBar(
                title = "Local Image Gen",
                onBack = onBack,
                actions = {
                    TextButton(
                        onClick = { showTestSheet = true },
                        enabled = Services.imageGen.isReady(cfg),
                    ) {
                        Icon(Icons.Default.AutoAwesome, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Test")
                    }
                },
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 40.dp),
        ) {
            // Hardware & Status Banner
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Default.Memory, null, tint = MaterialTheme.colorScheme.primary)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (hw.nativeLoaded) "On-Device Engine Ready" else "Engine Unavailable on This ABI",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                buildString {
                                    if (hw.hasVulkan) append("Vulkan GPU: ${hw.gpuDescription}")
                                    else append("CPU: ${hw.socLabel}")
                                    if (hw.totalRamGb > 0f) append(" • %.0f GB RAM".format(hw.totalRamGb))
                                    append(" • ${hw.cpuCores} cores")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }

                    if (!hw.nativeLoaded && !hw.nativeError.isNullOrBlank()) {
                        Text(
                            hw.nativeError,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        FilledTonalButton(
                            onClick = {
                                val idealThreads = hw.cpuCores.coerceIn(4, 8)
                                val lowMem = hw.totalRamGb <= 0f || hw.totalRamGb <= 14.5f
                                updateCfg {
                                    it.copy(
                                        backend = ImageGenBackend.AUTO_VULKAN,
                                        threads = idealThreads,
                                        flashAttn = true,
                                        vaeTiling = true,
                                        offloadParamsToCpu = false,
                                        keepClipOnCpu = true,
                                        enableMmap = true,
                                        lowMemoryMode = lowMem,
                                        maxMemoryGb = 0f,
                                        keepModelLoaded = !lowMem,
                                    )
                                }
                                ctx.toast("Applied Snapdragon 8 Gen 5 profile (${if (lowMem) "12GB Safe" else "High-RAM"})")
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Default.Bolt, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("8 Gen 5 Profile", style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    Services.imageGen.unloadModel()
                                    ctx.toast("Unloaded model from memory")
                                }
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text("Free RAM", style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(
                            onClick = {
                                logsSnapshot = LocalImageNative.getLastLogsSafe()
                                showLogsDialog = true
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(Icons.Default.Description, null, Modifier.size(15.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Logs", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }

            // Master Switch & Trigger Mode (Auto vs Manual Choice)
            SectionHeader("Generation Mode")
            SettingsCard {
                SwitchRow(
                    title = "Enable Local Image Generation",
                    subtitle = activeSpec?.let {
                        val ready = Services.imageModels.isInstalled(it)
                        if (ready) "Active: ${it.name} (${cfg.width}×${cfg.height}, ${cfg.steps} steps)"
                        else "Selected: ${it.name} — download below to start"
                    } ?: "Choose and download a model below",
                    checked = cfg.enabled,
                    onChange = { on -> updateCfg { it.copy(enabled = on) } },
                )
                HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("When to generate in chat", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ImageGenTriggerMode.entries.forEach { mode ->
                            FilterChip(
                                selected = cfg.triggerMode == mode,
                                onClick = { updateCfg { it.copy(triggerMode = mode) } },
                                label = { Text(mode.label) },
                            )
                        }
                    }
                    Text(cfg.triggerMode.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                if (cfg.triggerMode == ImageGenTriggerMode.AUTO_EVERY_N) {
                    SliderRow(
                        title = "Generate every N AI replies",
                        value = cfg.autoEveryNReplies.toFloat(),
                        range = 2f..10f,
                        steps = 7,
                        format = { "Every ${it.toInt()} replies" },
                        onChange = { v -> updateCfg { it.copy(autoEveryNReplies = v.toInt()) } },
                    )
                }

                HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Scene Prompt Builder", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ImagePromptMode.entries.forEach { pm ->
                            FilterChip(
                                selected = cfg.promptMode == pm,
                                onClick = { updateCfg { it.copy(promptMode = pm) } },
                                label = { Text(pm.label) },
                            )
                        }
                    }
                    Text(cfg.promptMode.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Visual Style Preset", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ImageStylePreset.entries.forEach { st ->
                            FilterChip(
                                selected = cfg.stylePreset == st,
                                onClick = {
                                    updateCfg { it.copy(stylePreset = st, negativePrompt = st.negativeDefault) }
                                },
                                label = { Text(st.label) },
                            )
                        }
                    }
                }
            }

            // Model Catalog & Downloads
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 16.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    "DOWNLOADABLE MODELS (${allModels.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    if (totalStorageMb >= 1024) "%.1f GB used".format(totalStorageMb / 1024f) else "$totalStorageMb MB used",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(bottom = 8.dp),
            ) {
                items(ModelFilterTab.entries) { tab ->
                    FilterChip(
                        selected = selectedTab == tab,
                        onClick = { selectedTab = tab },
                        label = { Text(tab.label) },
                    )
                }
            }

            Column(
                Modifier.padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                filteredModels.forEach { spec ->
                    val installed = remember(spec.id, diskVersion) { Services.imageModels.isInstalled(spec) }
                    val isActive = cfg.activeModelId == spec.id
                    val dlState = downloads[spec.id]
                    ModelCard(
                        spec = spec,
                        installed = installed,
                        active = isActive,
                        downloadState = dlState,
                        onSelect = { selectModel(spec) },
                        onDownload = {
                            Services.imageModels.startDownload(spec) {
                                // Auto-select first downloaded model if current one isn't installed
                                val cur = Services.repo.settings.value.imageGen
                                val curSpec = ImageGenCatalog.findById(cur.activeModelId, cur.customModels)
                                if (curSpec == null || !Services.imageModels.isInstalled(curSpec)) {
                                    scope.launch { selectModel(spec) }
                                }
                            }
                        },
                        onCancelDownload = { Services.imageModels.cancelDownload(spec.id) },
                        onDelete = { confirmDeleteSpec = spec },
                    )
                }

                // Import custom local file or URL
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { importFileLauncher.launch(arrayOf("*/*")) },
                        enabled = !importingLocal,
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        if (importingLocal) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                            Text("Importing...")
                        } else {
                            Icon(Icons.Default.FolderOpen, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Import File")
                        }
                    }
                    OutlinedButton(
                        onClick = { showCustomUrlDialog = true },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Icon(Icons.Default.Link, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Custom URL")
                    }
                }
            }

            // Image Quality & Sampling Settings
            SectionHeader("Resolution & Sampling")
            SettingsCard {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Dimensions", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            Triple(512, 512, "512×512 Fast"),
                            Triple(512, 768, "512×768 Portrait"),
                            Triple(768, 512, "768×512 Wide"),
                            Triple(768, 768, "768×768 HD"),
                            Triple(1024, 1024, "1024×1024 XL"),
                        ).forEach { (w, h, lbl) ->
                            FilterChip(
                                selected = cfg.width == w && cfg.height == h,
                                onClick = { updateCfg { it.copy(width = w, height = h) } },
                                label = { Text(lbl) },
                            )
                        }
                    }
                }
                SliderRow(
                    title = "Sampling Steps",
                    value = cfg.steps.toFloat(),
                    range = 1f..35f,
                    steps = 33,
                    format = { "${it.toInt()} steps" },
                    help = "Turbo/LCM models shine at 4–8 steps; standard SD/SDXL models work best at 16–24 steps",
                    onChange = { v -> updateCfg { it.copy(steps = v.toInt()) } },
                )
                SliderRow(
                    title = "Guidance Scale (CFG)",
                    value = cfg.cfgScale,
                    range = 1.0f..12.0f,
                    format = { "%.1f".format(it) },
                    help = "Turbo/DiT models use 1.0–2.0; classic checkpoints use 5.5–7.5",
                    onChange = { v -> updateCfg { it.copy(cfgScale = (v * 10).toInt() / 10f) } },
                )
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Sampler", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("auto", "er_sde", "lcm", "euler_a", "euler", "dpm++2m", "dpm++2s_a").forEach { s ->
                            FilterChip(
                                selected = cfg.sampler == s,
                                onClick = { updateCfg { it.copy(sampler = s) } },
                                label = { Text(s) },
                            )
                        }
                    }
                }
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Scheduler", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("auto", "smoothstep", "karras", "discrete", "beta", "sgm_uniform").forEach { sc ->
                            FilterChip(
                                selected = cfg.scheduler == sc,
                                onClick = { updateCfg { it.copy(scheduler = sc) } },
                                label = { Text(sc) },
                            )
                        }
                    }
                }
                LabeledField(
                    label = "Custom Positive Tags (optional)",
                    value = cfg.positivePrefix,
                    onChange = { v -> updateCfg { it.copy(positivePrefix = v) } },
                    singleLine = true,
                    placeholder = "e.g., studio lighting, sharp focus",
                )
                LabeledField(
                    label = "Negative Prompt",
                    value = cfg.negativePrompt,
                    onChange = { v -> updateCfg { it.copy(negativePrompt = v) } },
                    minLines = 2,
                )
            }

            // Hardware Acceleration & Memory Tuning
            SectionHeader("Hardware & Performance")
            SettingsCard {
                Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Compute Backend", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ImageGenBackend.entries.forEach { b ->
                            FilterChip(
                                selected = cfg.backend == b,
                                onClick = { updateCfg { it.copy(backend = b) } },
                                label = { Text(b.label) },
                            )
                        }
                    }
                    Text(cfg.backend.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                SliderRow(
                    title = "CPU Threads",
                    value = cfg.threads.toFloat(),
                    range = 1f..hw.cpuCores.coerceAtLeast(4).toFloat(),
                    steps = (hw.cpuCores.coerceAtLeast(4) - 2).coerceAtLeast(1),
                    format = { "${it.toInt()} threads" },
                    help = "6–8 threads is ideal on Snapdragon 8 Gen 5 Oryon cores",
                    onChange = { v -> updateCfg { it.copy(threads = v.toInt()) } },
                )
                SwitchRow(
                    title = "Sequential Low-RAM Mode (12GB Safe)",
                    subtitle = "Streams weights from disk & unloads stages sequentially to prevent Android OOM crashes",
                    checked = cfg.lowMemoryMode,
                    onChange = { on -> updateCfg { it.copy(lowMemoryMode = on) } },
                )
                Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Memory Budget Cap", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            0f to "Auto Safe",
                            2.5f to "2.5 GB",
                            3.5f to "3.5 GB",
                            4.5f to "4.5 GB",
                            6.0f to "6 GB",
                        ).forEach { (gb, lbl) ->
                            FilterChip(
                                selected = kotlin.math.abs(cfg.maxMemoryGb - gb) < 0.05f,
                                onClick = { updateCfg { it.copy(maxMemoryGb = gb) } },
                                label = { Text(lbl) },
                            )
                        }
                    }
                    Text(
                        "Caps native RAM/VRAM usage so Android doesn't kill the app on 12GB phones",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                SwitchRow(
                    title = "Flash Attention",
                    subtitle = "Faster diffusion & lower GPU memory on Adreno Vulkan",
                    checked = cfg.flashAttn,
                    onChange = { on -> updateCfg { it.copy(flashAttn = on) } },
                )
                SwitchRow(
                    title = "VAE Tiling",
                    subtitle = "Prevents out-of-memory errors at 768×768 and 1024×1024",
                    checked = cfg.vaeTiling,
                    onChange = { on -> updateCfg { it.copy(vaeTiling = on) } },
                )
                SwitchRow(
                    title = "Keep Text Encoder on CPU",
                    subtitle = "Saves GPU memory so UNet/DiT runs smoothly in Vulkan",
                    checked = cfg.keepClipOnCpu,
                    onChange = { on -> updateCfg { it.copy(keepClipOnCpu = on) } },
                )
                SwitchRow(
                    title = "Offload Weights to System RAM",
                    subtitle = "Enable if a large XL/DiT model runs out of GPU memory",
                    checked = cfg.offloadParamsToCpu,
                    onChange = { on -> updateCfg { it.copy(offloadParamsToCpu = on) } },
                )
                SwitchRow(
                    title = "Keep Model Loaded Between Images",
                    subtitle = "Instant follow-up generations (disable to free RAM after each image)",
                    checked = cfg.keepModelLoaded,
                    onChange = { on -> updateCfg { it.copy(keepModelLoaded = on) } },
                )
            }
        }
    }

    // Confirm Delete Dialog
    confirmDeleteSpec?.let { spec ->
        ConfirmDialog(
            title = "Delete ${spec.name}?",
            text = "Removes downloaded model files (${spec.sizeLabel}) from device storage. You can re-download anytime.",
            onDismiss = { confirmDeleteSpec = null },
            onConfirm = {
                scope.launch {
                    Services.imageGen.unloadModel()
                    Services.imageModels.deleteModel(spec, allModels)
                    if (cfg.customModels.any { it.id == spec.id }) {
                        updateCfg { it.copy(customModels = it.customModels.filterNot { m -> m.id == spec.id }) }
                    }
                    ctx.toast("Deleted ${spec.name}")
                }
                confirmDeleteSpec = null
            },
        )
    }

    // Custom URL Download Dialog
    if (showCustomUrlDialog) {
        var name by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCustomUrlDialog = false },
            title = { Text("Download Custom Model") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Paste any direct .gguf or .safetensors download URL (e.g., Hugging Face resolve/main/... link).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Model Name") },
                        placeholder = { Text("e.g., My Anime Checkpoint") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("Direct Download URL") },
                        placeholder = { Text("https://huggingface.co/.../model.gguf") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = url.startsWith("http", ignoreCase = true),
                    onClick = {
                        val cleanUrl = url.trim()
                        val rawFile = cleanUrl.substringBefore('?').substringAfterLast('/').ifBlank { "custom_model.gguf" }
                        val safeFile = rawFile.replace(Regex("[^a-zA-Z0-9._-]"), "_")
                        val custom = CustomImageModel(
                            name = name.trim().ifBlank { safeFile.substringBeforeLast('.') },
                            fileName = safeFile,
                        )
                        updateCfg { it.copy(customModels = it.customModels + custom) }
                        Services.imageModels.startCustomUrlDownload(custom, cleanUrl) {
                            scope.launch {
                                updateCfg { it.copy(enabled = true, activeModelId = custom.id) }
                            }
                        }
                        showCustomUrlDialog = false
                        ctx.toast("Downloading ${custom.name}...")
                    },
                ) { Text("Download") }
            },
            dismissButton = { TextButton(onClick = { showCustomUrlDialog = false }) { Text("Cancel") } },
        )
    }

    // Quick Test Generator Sheet
    if (showTestSheet) {
        var prompt by remember { mutableStateOf("silver-haired elf mage holding a glowing lantern in a moonlit forest tavern, warm cinematic lighting") }
        var previewPng by remember { mutableStateOf<ByteArray?>(null) }
        var statusLine by remember { mutableStateOf("") }
        var errorText by remember { mutableStateOf<String?>(null) }

        ModalBottomSheet(onDismissRequest = { if (!genProgress.active) showTestSheet = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Test Local Generation", style = MaterialTheme.typography.titleLarge)
                Text(
                    "Model: ${activeSpec?.name ?: "None"} • ${cfg.width}×${cfg.height} • ${cfg.steps} steps • ${cfg.backend.label}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = prompt,
                    onValueChange = { prompt = it },
                    label = { Text("Prompt") },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )

                if (genProgress.active) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(genProgress.stage, style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                            TextButton(onClick = { Services.imageGen.cancelActive() }) {
                                Icon(Icons.Default.Stop, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Cancel")
                            }
                        }
                        if (genProgress.totalSteps > 0 && genProgress.step > 0) {
                            LinearProgressIndicator(progress = { genProgress.fraction }, modifier = Modifier.fillMaxWidth())
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                } else {
                    Button(
                        onClick = {
                            errorText = null
                            statusLine = ""
                            scope.launch {
                                runCatching { Services.imageGen.generate(prompt) }
                                    .onSuccess { res ->
                                        previewPng = res.pngBytes
                                        val note = res.usedFallbackNote?.let { " • $it" }.orEmpty()
                                        statusLine = "Generated ${res.width}×${res.height} in %.1fs%s".format(res.elapsedMs / 1000f, note)
                                    }
                                    .onFailure { e -> errorText = e.message ?: "Generation failed" }
                            }
                        },
                        enabled = prompt.isNotBlank(),
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Icon(Icons.Default.AutoAwesome, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Generate Test Image")
                    }
                }

                errorText?.let { err ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        TextButton(
                            onClick = {
                                logsSnapshot = LocalImageNative.getLastLogsSafe()
                                showLogsDialog = true
                            },
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                        ) {
                            Icon(Icons.Default.Description, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("View Native Logs")
                        }
                    }
                }

                previewPng?.let { bytes ->
                    val bmp = remember(bytes) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Generated test image",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(bmp.width.toFloat() / bmp.height.coerceAtLeast(1).toFloat())
                                .clip(RoundedCornerShape(16.dp)),
                        )
                    }
                    if (statusLine.isNotBlank()) {
                        Text(statusLine, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }

    // Native Engine Diagnostic Logs Dialog
    if (showLogsDialog) {
        val logBody = logsSnapshot.ifBlank { "No native engine logs recorded yet. Run a generation to capture logs." }
        AlertDialog(
            onDismissRequest = { showLogsDialog = false },
            title = { Text("Native Engine Logs") },
            text = {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(340.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp),
                ) {
                    Text(
                        logBody,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        clipboard.setText(AnnotatedString(logBody))
                        ctx.toast("Copied engine logs")
                    },
                ) { Text("Copy") }
            },
            dismissButton = {
                TextButton(onClick = { showLogsDialog = false }) { Text("Close") }
            },
        )
    }
}

@Composable
private fun ModelCard(
    spec: LocalImageModelSpec,
    installed: Boolean,
    active: Boolean,
    downloadState: ModelDownloadState?,
    onSelect: () -> Unit,
    onDownload: () -> Unit,
    onCancelDownload: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (active && installed) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f) else MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(enabled = installed) { onSelect() },
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (active && installed) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                            else MaterialTheme.colorScheme.surfaceVariant
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (active && installed) Icons.Default.Check else Icons.Default.Image,
                        null,
                        tint = if (active && installed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            spec.name,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (spec.recommendedForSnapdragon8Gen5) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Text(
                                spec.badge,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (spec.recommendedForSnapdragon8Gen5) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Text(
                        "${spec.family} • ${spec.sizeLabel} • ${spec.defaultSteps} steps • ${spec.defaultWidth}px • ${spec.minRamGb}GB+ RAM",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }

            Text(
                spec.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Download progress or error
            AnimatedVisibility(visible = downloadState != null) {
                downloadState?.let { dl ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (dl.error != null) {
                            Text(
                                "Download error: ${dl.error}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        } else {
                            val mbDone = dl.downloadedBytes / (1024f * 1024f)
                            val mbTotal = dl.totalBytes / (1024f * 1024f)
                            val speedMb = dl.speedBytesPerSec / (1024f * 1024f)
                            val fileLabel = if (dl.fileCount > 1) "File ${dl.fileIndex + 1}/${dl.fileCount} • " else ""
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "$fileLabel%.0f / %.0f MB (%.1f MB/s)".format(mbDone, mbTotal, speedMb),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                Text(
                                    "${(dl.progress * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            LinearProgressIndicator(
                                progress = { dl.progress },
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)),
                            )
                        }
                    }
                }
            }

            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                when {
                    downloadState?.active == true -> {
                        OutlinedButton(
                            onClick = onCancelDownload,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Default.Close, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Cancel Download")
                        }
                    }
                    installed -> {
                        if (active) {
                            FilledTonalButton(
                                onClick = onSelect,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Icon(Icons.Default.Check, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Active Model")
                            }
                        } else {
                            Button(
                                onClick = onSelect,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text("Use Model")
                            }
                        }
                        IconButton(onClick = onDelete) {
                            Icon(Icons.Default.Delete, "Delete model", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    else -> {
                        Button(
                            onClick = onDownload,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Default.Download, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (downloadState?.error != null) "Retry Download" else "Download (${spec.sizeLabel})")
                        }
                    }
                }
            }
        }
    }
}
