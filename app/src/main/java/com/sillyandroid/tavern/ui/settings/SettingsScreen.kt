package com.sillyandroid.tavern.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.sillyandroid.tavern.Services
import com.sillyandroid.tavern.data.CardIO
import com.sillyandroid.tavern.imagegen.ImageGenCatalog
import com.sillyandroid.tavern.ui.components.SectionHeader
import com.sillyandroid.tavern.ui.components.SettingsCard
import com.sillyandroid.tavern.ui.components.SettingsItem
import com.sillyandroid.tavern.ui.components.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onOpenConnections: () -> Unit,
    onOpenPresets: () -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenImageGen: () -> Unit,
    onOpenPersonas: () -> Unit,
    onOpenLorebooks: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenOnlineImport: () -> Unit,
    onOpenSetupGuide: () -> Unit,
) {
    val settings by Services.repo.settings.collectAsState()
    val connections by Services.repo.connections.collectAsState()
    val presets by Services.repo.presets.collectAsState()
    val personas by Services.repo.personas.collectAsState()
    val lorebooks by Services.repo.lorebooks.collectAsState()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    val activeConn = connections.firstOrNull { it.id == settings.activeConnectionId }
    val activePreset = presets.firstOrNull { it.id == settings.activePresetId } ?: presets.firstOrNull()
    val defaultPersona = personas.firstOrNull { it.id == settings.defaultPersonaId } ?: personas.firstOrNull()

    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        ctx.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                            CardIO.backup(Services.repo.root, out)
                        } != null
                    }.getOrDefault(false)
                }
                ctx.toast(if (ok) "Backup saved" else "Backup failed")
            }
        }
    }

    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    runCatching {
                        ctx.contentResolver.openInputStream(uri)?.use { input ->
                            CardIO.restore(Services.repo.root, input)
                        } ?: error("Cannot read file")
                        Services.repo.loadAll()
                    }
                }
                ctx.toast(if (res.isSuccess) "Backup restored" else "Restore failed: ${res.exceptionOrNull()?.message}")
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings", style = MaterialTheme.typography.headlineSmall) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 32.dp),
        ) {
            SectionHeader("AI & Prompts")
            SettingsCard {
                SettingsItem(
                    title = "API Connection",
                    subtitle = activeConn?.let { "${it.name.ifBlank { it.provider.label }} • ${it.model.ifBlank { "no model" }}" }
                        ?: "Not connected — tap to configure",
                    icon = Icons.Default.Bolt,
                    onClick = onOpenConnections,
                )
                HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                SettingsItem(
                    title = "Generation & Prompt Manager",
                    subtitle = activePreset?.let { "${it.name} • Temp ${"%.2f".format(it.settings.temperature)} • ${it.settings.maxTokens} tokens" } ?: "Default",
                    icon = Icons.Default.Tune,
                    onClick = onOpenPresets,
                )
                HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                val ext = settings.extensions
                val summaryStatus = if (ext.summary.enabled) "Memory On (${ext.summary.style.label})" else "Memory Off"
                SettingsItem(
                    title = "Extensions & Story Memory",
                    subtitle = "$summaryStatus • Quick Replies, Regex & Modules",
                    icon = Icons.Default.Extension,
                    onClick = onOpenExtensions,
                )
                HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                val imgCfg = settings.imageGen
                val activeImgModel = ImageGenCatalog.findById(imgCfg.activeModelId, imgCfg.customModels)
                val imgSubtitle = if (imgCfg.enabled && activeImgModel != null) {
                    "${activeImgModel.name} • ${imgCfg.triggerMode.label}"
                } else {
                    "On-device Vulkan GPU / CPU • Download SDXL, Z-Image & SD models"
                }
                SettingsItem(
                    title = "Local Image Generation",
                    subtitle = imgSubtitle,
                    icon = Icons.Default.Image,
                    onClick = onOpenImageGen,
                )
            }

            SectionHeader("Roleplay World")
            SettingsCard {
                SettingsItem(
                    title = "Personas",
                    subtitle = defaultPersona?.let { "Default: ${it.name} (${personas.size} total)" } ?: "Manage your identities",
                    icon = Icons.Default.Face,
                    onClick = onOpenPersonas,
                )
                HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                SettingsItem(
                    title = "Lorebooks (World Info)",
                    subtitle = "${lorebooks.size} lorebook(s) • ${settings.worldInfo.activeGlobalIds.size} active globally",
                    icon = Icons.Default.AutoStories,
                    onClick = onOpenLorebooks,
                )
                HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                SettingsItem(
                    title = "Import Online",
                    subtitle = "Browse Chub, Wyvern, Pygmalion, RisuRealm or paste URLs",
                    icon = Icons.Default.Public,
                    onClick = onOpenOnlineImport,
                )
            }

            SectionHeader("Look & Feel")
            SettingsCard {
                SettingsItem(
                    title = "Appearance & Chat Style",
                    subtitle = "${settings.appearance.themeMode.name.lowercase().replaceFirstChar { it.uppercase() }} • ${settings.appearance.chatStyle.name.lowercase().replaceFirstChar { it.uppercase() }}",
                    icon = Icons.Default.Palette,
                    onClick = onOpenAppearance,
                )
            }

            SectionHeader("Data")
            SettingsCard {
                SettingsItem(
                    title = "Backup Everything (.zip)",
                    subtitle = "Characters, chats, lorebooks, personas & settings",
                    icon = Icons.Default.Backup,
                    onClick = {
                        val stamp = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
                        backupLauncher.launch("sillytavern-android-backup-$stamp.zip")
                    },
                )
                HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                SettingsItem(
                    title = "Restore Backup (.zip)",
                    subtitle = "Replaces local data with a previously saved backup",
                    icon = Icons.Default.Restore,
                    onClick = { restoreLauncher.launch(arrayOf("application/zip", "*/*")) },
                )
                HorizontalDivider(Modifier.padding(start = 68.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                SettingsItem(
                    title = "Setup Guide",
                    subtitle = "Re-open the quick walkthrough for connecting an AI & getting started",
                    icon = Icons.AutoMirrored.Filled.HelpOutline,
                    onClick = onOpenSetupGuide,
                )
            }
        }
    }
}
