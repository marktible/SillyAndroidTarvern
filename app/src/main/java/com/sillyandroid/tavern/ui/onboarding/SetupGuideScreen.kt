package com.sillyandroid.tavern.ui.onboarding

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sillyandroid.tavern.Services
import com.sillyandroid.tavern.api.ModelInfo
import com.sillyandroid.tavern.api.formatContextTokens
import com.sillyandroid.tavern.api.inferModelContextLength
import com.sillyandroid.tavern.data.ConnectionProfile
import com.sillyandroid.tavern.data.Persona
import com.sillyandroid.tavern.data.Provider
import kotlinx.coroutines.launch

private val GuideProviders = listOf(
    Provider.OPENROUTER,
    Provider.NANOGPT,
    Provider.GEMINI,
    Provider.OPENAI,
    Provider.CLAUDE,
    Provider.DEEPSEEK,
    Provider.OLLAMA,
    Provider.KOBOLDCPP,
    Provider.LMSTUDIO,
)

private fun providerTip(p: Provider): String = when (p) {
    Provider.OPENROUTER -> "Great starting point: one key gives access to hundreds of models (including free ones) at openrouter.ai/keys."
    Provider.NANOGPT -> "Pay-as-you-go access to top roleplay & reasoning models with no subscription — get your key at nano-gpt.com/api."
    Provider.GEMINI -> "Get a free API key from Google AI Studio (aistudio.google.com/apikey)."
    Provider.OPENAI -> "Use your API key from platform.openai.com."
    Provider.CLAUDE -> "Use your Anthropic API key from console.anthropic.com."
    Provider.DEEPSEEK -> "Affordable roleplay models from platform.deepseek.com."
    Provider.OLLAMA -> "Runs locally on your PC — enter your computer's local IP (e.g. http://192.168.1.50:11434/v1). No API key needed."
    Provider.KOBOLDCPP -> "Runs locally on your PC — enter http://<PC-IP>:5001/v1. No API key needed."
    Provider.LMSTUDIO -> "Enable 'Local Server' in LM Studio on your PC and enter http://<PC-IP>:1234/v1."
    else -> "Enter your OpenAI-compatible server URL and key."
}

@Composable
fun SetupGuideScreen(
    onFinishHome: () -> Unit,
    onFinishOpenChat: (String) -> Unit,
    onFinishBrowseOnline: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val connections by Services.repo.connections.collectAsState()
    val personas by Services.repo.personas.collectAsState()
    val characters by Services.repo.characters.collectAsState()

    var step by remember { mutableIntStateOf(0) } // 0 = Welcome, 1 = Connect AI, 2 = Persona & Finish

    // Step 2: Connection draft
    var provider by remember { mutableStateOf(Provider.OPENROUTER) }
    var baseUrl by remember { mutableStateOf(provider.defaultUrl) }
    var apiKey by remember { mutableStateOf("") }
    var model by remember { mutableStateOf(provider.defaultModel) }
    var showKey by remember { mutableStateOf(false) }
    var testing by remember { mutableStateOf(false) }
    var fetchedModels by remember { mutableStateOf<List<ModelInfo>>(emptyList()) }
    var showModelDialog by remember { mutableStateOf(false) }
    var connStatus by remember { mutableStateOf<String?>(null) }
    var savedConnection by remember { mutableStateOf(connections.isNotEmpty()) }

    // Step 3: Persona draft
    val existingPersona = personas.firstOrNull()
    var personaName by remember(existingPersona?.id) { mutableStateOf(existingPersona?.name ?: "User") }
    var personaDesc by remember(existingPersona?.id) { mutableStateOf(existingPersona?.description ?: "") }

    suspend fun markComplete() {
        Services.repo.updateSettings { it.copy(guideCompleted = true) }
    }

    suspend fun savePersonaIfChanged() {
        val trimmed = personaName.trim().ifBlank { "User" }
        val base = existingPersona ?: Persona()
        val updated = base.copy(name = trimmed, description = personaDesc.trim())
        Services.repo.savePersona(updated)
        if (Services.repo.settings.value.defaultPersonaId == null) {
            Services.repo.updateSettings { it.copy(defaultPersonaId = updated.id) }
        }
    }

    fun saveConnectionAndContinue(advance: Boolean) {
        if (baseUrl.isBlank()) {
            connStatus = "Enter a server URL first."
            return
        }
        val trimmedModel = model.trim()
        val matched = fetchedModels.firstOrNull { it.id.equals(trimmedModel, ignoreCase = true) }
        val profile = ConnectionProfile(
            name = provider.label,
            provider = provider,
            baseUrl = baseUrl.trim(),
            apiKey = apiKey.trim(),
            model = trimmedModel,
            extendedSamplers = provider.extendedSamplers,
            modelContextLength = matched?.contextLength ?: inferModelContextLength(trimmedModel) ?: 0,
            modelMaxOutputTokens = matched?.maxOutputTokens ?: 0,
            supportedParameters = matched?.supportedParameters.orEmpty(),
        )
        scope.launch {
            Services.repo.saveConnection(profile)
            Services.repo.updateSettings { it.copy(activeConnectionId = profile.id) }
            savedConnection = true
            connStatus = "Saved ${profile.name}!"
            if (advance) step = 2
        }
    }

    fun testAndFetchModels() {
        if (baseUrl.isBlank()) {
            connStatus = "Enter a server URL first."
            return
        }
        val probe = ConnectionProfile(
            provider = provider,
            baseUrl = baseUrl.trim(),
            apiKey = apiKey.trim(),
            model = model.trim(),
        )
        testing = true
        connStatus = null
        scope.launch {
            runCatching { Services.llm.listModelsWithInfo(probe) }
                .onSuccess { list ->
                    testing = false
                    fetchedModels = list
                    if (list.isEmpty()) {
                        connStatus = "Connected! Type your model ID below."
                    } else {
                        connStatus = "Connected! Found ${list.size} models."
                        if (model.isBlank()) model = list.first().id
                        showModelDialog = true
                    }
                }
                .onFailure { e ->
                    testing = false
                    connStatus = e.message ?: "Connection failed"
                }
        }
    }

    Scaffold(
        topBar = {
            Row(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (step > 0) {
                    IconButton(onClick = { step-- }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                    }
                } else {
                    Spacer(Modifier.width(48.dp))
                }
                Row(
                    Modifier.weight(1f),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    repeat(3) { i ->
                        val active = i == step
                        val dotWidth by animateDpAsState(
                            targetValue = if (active) 26.dp else 7.dp,
                            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                            label = "step_dot_w_$i",
                        )
                        val dotColor by animateColorAsState(
                            targetValue = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            animationSpec = tween(220),
                            label = "step_dot_c_$i",
                        )
                        Box(
                            Modifier
                                .padding(horizontal = 4.dp)
                                .height(7.dp)
                                .width(dotWidth)
                                .clip(CircleShape)
                                .background(dotColor)
                        )
                    }
                }
                TextButton(onClick = {
                    scope.launch {
                        markComplete()
                        onFinishHome()
                    }
                }) {
                    Text("Skip")
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        AnimatedContent(
            targetState = step,
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (slideInHorizontally(tween(260, easing = FastOutSlowInEasing)) { dir * it / 4 } + fadeIn(tween(220)))
                    .togetherWith(slideOutHorizontally(tween(200, easing = FastOutSlowInEasing)) { -dir * it / 4 } + fadeOut(tween(160)))
            },
            modifier = Modifier.fillMaxSize().padding(padding),
            label = "setup_step",
        ) { currentStep ->
            when (currentStep) {
                0 -> WelcomeStep(
                    onNext = { step = 1 },
                    onSkip = {
                        scope.launch {
                            markComplete()
                            onFinishHome()
                        }
                    },
                )
                1 -> ConnectStep(
                    provider = provider,
                    baseUrl = baseUrl,
                    apiKey = apiKey,
                    model = model,
                    showKey = showKey,
                    testing = testing,
                    fetchedCount = fetchedModels.size,
                    status = connStatus,
                    alreadyConnected = savedConnection,
                    onPickProvider = { p ->
                        provider = p
                        baseUrl = p.defaultUrl
                        model = p.defaultModel
                        connStatus = null
                    },
                    onBaseUrl = { baseUrl = it },
                    onApiKey = { apiKey = it },
                    onToggleKey = { showKey = !showKey },
                    onModel = { model = it },
                    onTest = ::testAndFetchModels,
                    onPickModel = { showModelDialog = true },
                    onSaveAndNext = { saveConnectionAndContinue(advance = true) },
                    onSkipStep = { step = 2 },
                )
                else -> ReadyStep(
                    personaName = personaName,
                    personaDesc = personaDesc,
                    hasCharacter = characters.isNotEmpty(),
                    onName = { personaName = it },
                    onDesc = { personaDesc = it },
                    onStartChat = {
                        scope.launch {
                            savePersonaIfChanged()
                            markComplete()
                            val firstChar = Services.repo.characters.value.firstOrNull()
                            if (firstChar != null) onFinishOpenChat(Services.chats.openCharacter(firstChar.id))
                            else onFinishHome()
                        }
                    },
                    onBrowseOnline = {
                        scope.launch {
                            savePersonaIfChanged()
                            markComplete()
                            onFinishBrowseOnline()
                        }
                    },
                    onGoHome = {
                        scope.launch {
                            savePersonaIfChanged()
                            markComplete()
                            onFinishHome()
                        }
                    },
                )
            }
        }
    }

    if (showModelDialog) {
        var search by remember { mutableStateOf("") }
        val filtered = remember(fetchedModels, search) {
            val q = search.trim().lowercase()
            if (q.isEmpty()) fetchedModels else fetchedModels.filter { it.id.lowercase().contains(q) }
        }
        AlertDialog(
            onDismissRequest = { showModelDialog = false },
            title = { Text("Choose a Model (${filtered.size})") },
            text = {
                Column {
                    OutlinedTextField(
                        value = search,
                        onValueChange = { search = it },
                        placeholder = { Text("Search models...") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(Modifier.heightIn(max = 340.dp)) {
                        items(filtered, key = { it.id }) { m ->
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        model = m.id
                                        showModelDialog = false
                                    }
                                    .padding(vertical = 10.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(m.id, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                                m.contextLength?.let { ctxLen ->
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    ) {
                                        Text(
                                            formatContextTokens(ctxLen),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                        )
                                    }
                                }
                                if (m.id == model) Icon(Icons.Default.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showModelDialog = false }) { Text("Done") } },
        )
    }
}

@Composable
private fun WelcomeStep(
    onNext: () -> Unit,
    onSkip: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(12.dp))
        Box(
            Modifier
                .size(76.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.AutoAwesome, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(38.dp))
        }
        Spacer(Modifier.height(20.dp))
        Text("Welcome to Silly Tavern", style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(
            "A clean, pocket-sized home for AI roleplay — all the power of SillyTavern without the clutter.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(24.dp))
        GuideTipCard(
            icon = Icons.Default.Bolt,
            title = "1. Bring your own AI",
            body = "Connect OpenRouter, Gemini, OpenAI, Claude, DeepSeek, or a local PC server (Ollama, LM Studio, KoboldCpp).",
        )
        Spacer(Modifier.height(10.dp))
        GuideTipCard(
            icon = Icons.Default.Public,
            title = "2. Import characters & lorebooks",
            body = "Browse online or paste links from Chub.ai, Pygmalion, RisuRealm, or import local PNG/JSON cards.",
        )
        Spacer(Modifier.height(10.dp))
        GuideTipCard(
            icon = Icons.Default.Tune,
            title = "3. Simple surface, deep tools",
            body = "Swipe left/right on replies to regenerate, long-press any message to edit or branch, and tap '+' for Author's Note, Continue & Impersonate.",
        )

        Spacer(Modifier.weight(1f))
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = onNext,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(16.dp),
        ) {
            Text("Quick Setup (1 min)")
            Spacer(Modifier.width(8.dp))
            Icon(Icons.AutoMirrored.Filled.ArrowForward, null, Modifier.size(18.dp))
        }
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth()) {
            Text("Skip guide & explore on my own")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConnectStep(
    provider: Provider,
    baseUrl: String,
    apiKey: String,
    model: String,
    showKey: Boolean,
    testing: Boolean,
    fetchedCount: Int,
    status: String?,
    alreadyConnected: Boolean,
    onPickProvider: (Provider) -> Unit,
    onBaseUrl: (String) -> Unit,
    onApiKey: (String) -> Unit,
    onToggleKey: () -> Unit,
    onModel: (String) -> Unit,
    onTest: () -> Unit,
    onPickModel: () -> Unit,
    onSaveAndNext: () -> Unit,
    onSkipStep: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        Text("Connect an AI", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(4.dp))
        Text(
            "Characters need an AI model to reply. Pick a provider below — you can always add more later in Settings.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (alreadyConnected) {
            Spacer(Modifier.height(10.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("You already have an API connection set up! You can add another or continue.", style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GuideProviders.forEach { p ->
                FilterChip(selected = provider == p, onClick = { onPickProvider(p) }, label = { Text(p.label) })
            }
        }

        Spacer(Modifier.height(10.dp))
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                providerTip(provider),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(12.dp),
            )
        }

        Spacer(Modifier.height(12.dp))
        if (!provider.needsKey) {
            OutlinedTextField(
                value = baseUrl,
                onValueChange = onBaseUrl,
                label = { Text("Server URL") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
        } else {
            OutlinedTextField(
                value = apiKey,
                onValueChange = onApiKey,
                label = { Text("API Key") },
                singleLine = true,
                visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = onToggleKey) {
                        Icon(if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility, "Show key")
                    }
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
        }

        OutlinedTextField(
            value = model,
            onValueChange = onModel,
            label = { Text("Model ID") },
            placeholder = { Text(provider.defaultModel.ifBlank { "Tap 'Fetch Models' below" }) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onTest, enabled = !testing) {
                if (testing) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                else Icon(Icons.Default.CloudDownload, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Test & Fetch Models")
            }
            if (fetchedCount > 0) {
                TextButton(onClick = onPickModel) { Text("Pick ($fetchedCount)") }
            }
        }

        status?.let { msg ->
            Spacer(Modifier.height(6.dp))
            Text(
                msg,
                style = MaterialTheme.typography.bodySmall,
                color = if (msg.startsWith("Connected") || msg.startsWith("Saved")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
        }

        Spacer(Modifier.height(24.dp))
        val canSave = (apiKey.isNotBlank() || !provider.needsKey) && model.isNotBlank()
        Button(
            onClick = { if (canSave) onSaveAndNext() else onSkipStep() },
            modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = RoundedCornerShape(16.dp),
        ) {
            Text(if (canSave) "Save & Continue" else if (alreadyConnected) "Continue" else "Continue Without API")
        }
        if (canSave) {
            TextButton(onClick = onSkipStep, modifier = Modifier.fillMaxWidth()) { Text("Skip for now") }
        }
    }
}

@Composable
private fun ReadyStep(
    personaName: String,
    personaDesc: String,
    hasCharacter: Boolean,
    onName: (String) -> Unit,
    onDesc: (String) -> Unit,
    onStartChat: () -> Unit,
    onBrowseOnline: () -> Unit,
    onGoHome: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Default.Face, null, tint = MaterialTheme.colorScheme.primary) }
            Spacer(Modifier.width(12.dp))
            Column {
                Text("Who are you?", style = MaterialTheme.typography.headlineSmall)
                Text("Characters will call you by this name ({{user}}).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        Spacer(Modifier.height(18.dp))
        OutlinedTextField(
            value = personaName,
            onValueChange = onName,
            label = { Text("Your Name") },
            placeholder = { Text("e.g., Alex") },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = personaDesc,
            onValueChange = onDesc,
            label = { Text("Short Bio (optional)") },
            placeholder = { Text("Appearance, traits, or background characters should know...") },
            minLines = 3,
            maxLines = 5,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(20.dp))
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.AutoStories, null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Text(
                    "Tip: Seraphina (SillyTavern's starter character + Eldoria lorebook) is already ready in your library, or you can import thousands more online.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.weight(1f))
        Spacer(Modifier.height(24.dp))
        Button(
            onClick = if (hasCharacter) onStartChat else onGoHome,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(16.dp),
        ) {
            Text(if (hasCharacter) "Start Chatting with Seraphina" else "Enter Tavern")
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = onBrowseOnline,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(16.dp),
        ) {
            Icon(Icons.Default.Public, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Browse & Import Characters Online")
        }
        Spacer(Modifier.height(4.dp))
        TextButton(onClick = onGoHome, modifier = Modifier.fillMaxWidth()) {
            Text("Go to Home")
        }
    }
}

@Composable
private fun GuideTipCard(icon: ImageVector, title: String, body: String) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.Top) {
            Box(
                Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp)) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(2.dp))
                Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
