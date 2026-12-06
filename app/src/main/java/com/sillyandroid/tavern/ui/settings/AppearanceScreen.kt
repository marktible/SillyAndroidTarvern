package com.sillyandroid.tavern.ui.settings

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.sillyandroid.tavern.Services
import com.sillyandroid.tavern.data.AppearanceSettings
import com.sillyandroid.tavern.data.ChatStyle
import com.sillyandroid.tavern.data.ThemeMode
import com.sillyandroid.tavern.ui.components.MessageFormatter
import com.sillyandroid.tavern.ui.components.SectionHeader
import com.sillyandroid.tavern.ui.components.SettingsCard
import com.sillyandroid.tavern.ui.components.SimpleTopBar
import com.sillyandroid.tavern.ui.components.SliderRow
import com.sillyandroid.tavern.ui.components.SwitchRow
import com.sillyandroid.tavern.ui.theme.AccentChoices
import kotlinx.coroutines.launch

private val QuoteSwatches = listOf(0xFFE8B86B, 0xFFFFB74D, 0xFF81C784, 0xFF64B5F6, 0xFFF48FB1, 0xFFE9E4EF)
private val ItalicSwatches = listOf(0xFF9E9AA8, 0xFFB0BEC5, 0xFFBCAAA4, 0xFFA5D6A7, 0xFFCE93D8, 0xFF80CBC4)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AppearanceScreen(onBack: () -> Unit) {
    val settings by Services.repo.settings.collectAsState()
    val a = settings.appearance
    val scope = rememberCoroutineScope()

    fun update(transform: (AppearanceSettings) -> AppearanceSettings) {
        scope.launch { Services.repo.updateSettings { it.copy(appearance = transform(it.appearance)) } }
    }

    Scaffold(
        topBar = { SimpleTopBar("Appearance", onBack = onBack) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 36.dp),
        ) {
            // Live chat formatting preview
            val colors = MessageFormatter.Colors(
                quote = Color(a.quoteColor),
                italic = Color(a.italicColor),
                codeBg = MaterialTheme.colorScheme.surfaceContainerHighest,
                heading = MaterialTheme.colorScheme.primary,
            )
            val preview = remember(colors) {
                MessageFormatter.format("*The tavern hearth crackles warmly.* \"Pull up a chair, traveler. What tale shall we weave tonight?\"", colors)
            }
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Column(Modifier.padding(16.dp)) {
                    Text("Seraphina", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.height(4.dp))
                    Text(preview, style = MaterialTheme.typography.bodyLarge)
                }
            }

            SectionHeader("Theme")
            FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(
                    ThemeMode.DARK to "Dark",
                    ThemeMode.AMOLED to "AMOLED Black",
                    ThemeMode.LIGHT to "Light",
                    ThemeMode.SYSTEM to "System",
                ).forEach { (mode, label) ->
                    FilterChip(selected = a.themeMode == mode, onClick = { update { it.copy(themeMode = mode) } }, label = { Text(label) })
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                Spacer(Modifier.height(6.dp))
                SettingsCard {
                    SwitchRow("Dynamic Material You colors", a.dynamicColor, "Match your Android wallpaper palette") { b -> update { it.copy(dynamicColor = b) } }
                }
            }

            if (!a.dynamicColor) {
                SectionHeader("Accent Color")
                ColorSwatchRow(AccentChoices, a.accent) { c -> update { it.copy(accent = c) } }
            }

            SectionHeader("Chat Layout")
            FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = a.chatStyle == ChatStyle.BUBBLES, onClick = { update { it.copy(chatStyle = ChatStyle.BUBBLES) } }, label = { Text("Bubbles") })
                FilterChip(selected = a.chatStyle == ChatStyle.FLAT, onClick = { update { it.copy(chatStyle = ChatStyle.FLAT) } }, label = { Text("Flat (Novel)") })
            }

            Spacer(Modifier.height(8.dp))
            SettingsCard {
                SliderRow(
                    title = "Font Size",
                    value = a.fontScale,
                    range = 0.85f..1.35f,
                    format = { "${(it * 100).toInt()}%" },
                    onChange = { v -> update { it.copy(fontScale = v) } },
                )
                SwitchRow("Show avatars", a.showAvatars) { b -> update { it.copy(showAvatars = b) } }
                SwitchRow("Show thinking / reasoning", a.showReasoning, "Display collapsible reasoning blocks") { b -> update { it.copy(showReasoning = b) } }
                SwitchRow("Swipe gestures on replies", a.swipeGestures, "Swipe left/right on the last reply to cycle or regenerate") { b -> update { it.copy(swipeGestures = b) } }
                SwitchRow("Show timestamps", a.showTimestamps) { b -> update { it.copy(showTimestamps = b) } }
                SwitchRow("Show token estimates", a.showTokenCounts) { b -> update { it.copy(showTokenCounts = b) } }
                SwitchRow("Keyboard Enter to send", a.enterToSend) { b -> update { it.copy(enterToSend = b) } }
            }

            SectionHeader("Dialogue Quote Color")
            ColorSwatchRow(QuoteSwatches, a.quoteColor) { c -> update { it.copy(quoteColor = c) } }

            SectionHeader("Action / Italic Color")
            ColorSwatchRow(ItalicSwatches, a.italicColor) { c -> update { it.copy(italicColor = c) } }
        }
    }
}

@Composable
private fun ColorSwatchRow(choices: List<Long>, selected: Long, onPick: (Long) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        choices.forEach { argb ->
            val isSel = argb == selected
            val scale by animateFloatAsState(
                targetValue = if (isSel) 1.12f else 1f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                label = "swatch_scale",
            )
            Box(
                Modifier
                    .size(36.dp)
                    .scale(scale)
                    .clip(CircleShape)
                    .background(Color(argb))
                    .then(if (isSel) Modifier.border(2.5.dp, MaterialTheme.colorScheme.onBackground, CircleShape) else Modifier)
                    .clickable { onPick(argb) },
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = isSel,
                    enter = scaleIn(spring(dampingRatio = Spring.DampingRatioMediumBouncy)) + fadeIn(),
                    exit = scaleOut() + fadeOut(),
                ) {
                    Icon(Icons.Default.Check, null, tint = Color.Black.copy(alpha = 0.75f), modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}
