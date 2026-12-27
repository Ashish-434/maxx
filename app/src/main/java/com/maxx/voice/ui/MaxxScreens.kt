/* Jetpack Compose screens: Home, API Settings, and Permissions */
package com.maxx.voice.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.StopCircle
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.maxx.voice.*
import com.maxx.voice.core.*
import kotlinx.coroutines.launch

@Composable
fun MaxxRootScreen(
    orchestrator: MaxxOrchestrator,
    hasMicPermission: Boolean,
    hasOverlayPermission: Boolean,
    onRequestMicPermission: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onToggleFloatingMic: (Boolean) -> Unit,
    onRequestScreenCapture: () -> Unit,
    onRevokeScreenCapture: () -> Unit
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    val uiState by orchestrator.uiState.collectAsStateWithLifecycle()
    val isListening by orchestrator.voiceController.isListening.collectAsStateWithLifecycle()
    val voiceStatus by orchestrator.voiceController.voiceStatus.collectAsStateWithLifecycle()
    val partialTranscript by orchestrator.voiceController.partialTranscript.collectAsStateWithLifecycle()
    val continuousMode by orchestrator.settingsRepository.continuousMode.collectAsStateWithLifecycle()
    val speechLocale by orchestrator.settingsRepository.speechLocale.collectAsStateWithLifecycle()
    val apiConfig by orchestrator.settingsRepository.apiConfig.collectAsStateWithLifecycle()
    val accessibilityEnabled by MaxxAccessibilityService.isConnected.collectAsStateWithLifecycle()
    val floatingMicActive by FloatingMicService.isRunning.collectAsStateWithLifecycle()
    val screenCaptureAuthorized by orchestrator.screenCaptureManager.isAuthorized.collectAsStateWithLifecycle()

    Scaffold(
        bottomBar = {
            NavigationBar(containerColor = MaxxSurface) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Home, contentDescription = "Home") },
                    label = { Text("Home") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.Key, contentDescription = "API Settings") },
                    label = { Text("API Settings") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Default.VerifiedUser, contentDescription = "Permissions") },
                    label = { Text("Permissions") }
                )
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding)) {
            when (selectedTab) {
                0 -> HomeScreen(
                    uiState = uiState,
                    isListening = isListening,
                    voiceStatus = voiceStatus,
                    partialTranscript = partialTranscript,
                    continuousMode = continuousMode,
                    speechLocale = speechLocale,
                    accessibilityEnabled = accessibilityEnabled,
                    hasMicPermission = hasMicPermission,
                    floatingMicActive = floatingMicActive,
                    onMicClick = {
                        if (!hasMicPermission) {
                            onRequestMicPermission()
                        } else {
                            orchestrator.toggleListening()
                        }
                    },
                    onToggleFloatingMic = onToggleFloatingMic,
                    onSendTextCommand = { orchestrator.handleCommandInput(it) },
                    onStopClick = { orchestrator.emergencyStop() },
                    onToggleContinuousMode = { orchestrator.setContinuousMode(it) },
                    onSelectLocale = { orchestrator.setSpeechLocale(it) },
                    onConfirmPending = { orchestrator.confirmPendingAction() },
                    onCancelPending = { orchestrator.cancelPendingAction() },
                    onSelectDisambiguation = { orchestrator.selectDisambiguationOption(it) }
                )

                1 -> ApiSettingsScreen(
                    currentConfig = apiConfig,
                    onSaveConfig = { orchestrator.settingsRepository.saveApiConfig(it) },
                    onTestConnection = { orchestrator.testApiConnection(it) }
                )

                2 -> PermissionsScreen(
                    accessibilityEnabled = accessibilityEnabled,
                    micGranted = hasMicPermission,
                    overlayGranted = hasOverlayPermission,
                    floatingMicActive = floatingMicActive,
                    screenCaptureAuthorized = screenCaptureAuthorized,
                    onOpenAccessibilitySettings = onOpenAccessibilitySettings,
                    onRequestMicPermission = onRequestMicPermission,
                    onRequestOverlayPermission = onRequestOverlayPermission,
                    onToggleFloatingMic = onToggleFloatingMic,
                    onRequestScreenCapture = onRequestScreenCapture,
                    onRevokeScreenCapture = onRevokeScreenCapture
                )
            }
        }
    }
}

@Composable
fun HomeScreen(
    uiState: MaxxUiState,
    isListening: Boolean,
    voiceStatus: String,
    partialTranscript: String,
    continuousMode: Boolean,
    speechLocale: String,
    accessibilityEnabled: Boolean,
    hasMicPermission: Boolean,
    floatingMicActive: Boolean,
    onMicClick: () -> Unit,
    onToggleFloatingMic: (Boolean) -> Unit,
    onSendTextCommand: (String) -> Unit,
    onStopClick: () -> Unit,
    onToggleContinuousMode: (Boolean) -> Unit,
    onSelectLocale: (String) -> Unit,
    onConfirmPending: () -> Unit,
    onCancelPending: () -> Unit,
    onSelectDisambiguation: (UiElement) -> Unit
) {
    var commandText by remember { mutableStateOf("") }
    val scrollState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Header: Maxx logo + title + Accessibility indicator
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                MaxxLogo(size = 44.dp)
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Text(
                        text = "Maxx",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Speak. Maxx handles it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaxxTextSecondary
                    )
                }
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (accessibilityEnabled) MaxxOk.copy(alpha = 0.16f) else MaxxWarn.copy(alpha = 0.16f))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    text = if (accessibilityEnabled) "Operator Ready" else "Accessibility Off",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (accessibilityEnabled) MaxxOk else MaxxWarn,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        // Large Microphone Button
        Button(
            onClick = onMicClick,
            modifier = Modifier.size(116.dp),
            shape = CircleShape,
            colors = ButtonDefaults.buttonColors(
                containerColor = if (isListening) MaxxOk else MaxxAccent
            )
        ) {
            Icon(
                imageVector = if (isListening) Icons.Default.Mic else Icons.Default.MicOff,
                contentDescription = if (isListening) "Stop Listening" else "Start Listening",
                modifier = Modifier.size(46.dp),
                tint = Color.White
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = when {
                !hasMicPermission -> "Tap Mic to grant microphone permission"
                partialTranscript.isNotBlank() -> "\"$partialTranscript\""
                else -> voiceStatus
            },
            style = MaterialTheme.typography.bodyMedium,
            color = if (isListening) MaxxIce else MaxxTextSecondary
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Voice language selector + Continuous mode toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = speechLocale == "en-IN",
                    onClick = { onSelectLocale("en-IN") },
                    label = { Text("Hinglish / EN") }
                )
                FilterChip(
                    selected = speechLocale == "hi-IN",
                    onClick = { onSelectLocale("hi-IN") },
                    label = { Text("हिन्दी") }
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Continuous", style = MaterialTheme.typography.labelMedium, color = MaxxTextSecondary)
                Spacer(modifier = Modifier.width(6.dp))
                Switch(checked = continuousMode, onCheckedChange = onToggleContinuousMode)
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Floating Mic Overlay Quick Toggle
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaxxSurface),
            shape = RoundedCornerShape(14.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Floating Mic Bubble",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Tap the floating mic over any app to run voice commands directly",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaxxTextSecondary
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Switch(
                    checked = floatingMicActive,
                    onCheckedChange = onToggleFloatingMic
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Text Command Field
        OutlinedTextField(
            value = commandText,
            onValueChange = { commandText = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Type a command (Hindi, English, Hinglish)") },
            placeholder = { Text("e.g., Niche scroll karo / Open YouTube / Back") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(
                onSend = {
                    if (commandText.isNotBlank()) {
                        onSendTextCommand(commandText)
                        commandText = ""
                    }
                }
            ),
            trailingIcon = {
                IconButton(
                    onClick = {
                        if (commandText.isNotBlank()) {
                            onSendTextCommand(commandText)
                            commandText = ""
                        }
                    }
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Run command", tint = MaxxIce)
                }
            }
        )

        Spacer(modifier = Modifier.height(14.dp))

        // Pending Confirmation Card
        uiState.pendingConfirmation?.let { pending ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaxxWarn.copy(alpha = 0.14f)),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Confirmation Required",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaxxWarn,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(text = pending.prompt, style = MaterialTheme.typography.bodyMedium)
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onConfirmPending,
                            colors = ButtonDefaults.buttonColors(containerColor = MaxxOk)
                        ) {
                            Text("Confirm", color = Color.Black, fontWeight = FontWeight.Bold)
                        }
                        OutlinedButton(onClick = onCancelPending) {
                            Text("Cancel")
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        // Pending Disambiguation Card
        uiState.pendingDisambiguation?.let { disambig ->
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaxxSurfaceHigh),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Multiple Matches Found — Choose One",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaxxIce,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    disambig.candidates.forEachIndexed { idx, element ->
                        OutlinedButton(
                            onClick = { onSelectDisambiguation(element) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                        ) {
                            Text("${idx + 1}. ${element.displayLabel}")
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    OutlinedButton(onClick = onCancelPending, modifier = Modifier.fillMaxWidth()) {
                        Text("Cancel")
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        // Last Command & Action Status Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaxxSurface),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text(
                    text = "STATUS: ${uiState.actionStatus.uppercase()}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaxxIce,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Last command: ${uiState.lastCommand.ifBlank { "None yet" }}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = uiState.lastResponse,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaxxTextSecondary
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Emergency Stop Button
        Button(
            onClick = onStopClick,
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaxxStop)
        ) {
            Icon(Icons.Default.StopCircle, contentDescription = null, tint = Color.White)
            Spacer(modifier = Modifier.width(8.dp))
            Text("EMERGENCY STOP", fontWeight = FontWeight.Bold, color = Color.White)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApiSettingsScreen(
    currentConfig: ApiConfig,
    onSaveConfig: (ApiConfig) -> Unit,
    onTestConnection: suspend (ApiConfig) -> ConnectionTestResult
) {
    var provider by remember(currentConfig) { mutableStateOf(currentConfig.provider) }
    var apiUrl by remember(currentConfig) { mutableStateOf(currentConfig.apiUrl) }
    var apiKey by remember(currentConfig) { mutableStateOf(currentConfig.apiKey) }
    var model by remember(currentConfig) { mutableStateOf(currentConfig.model) }
    var visionFallback by remember(currentConfig) { mutableStateOf(currentConfig.visionFallbackEnabled) }
    var showKey by remember { mutableStateOf(false) }
    var providerMenuExpanded by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var statusSuccess by remember { mutableStateOf(true) }
    var testing by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "AI API Settings",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Common commands work locally with zero API calls. Configure your own AI key for complex natural-language commands and optional visual screen fallback.",
            style = MaterialTheme.typography.bodySmall,
            color = MaxxTextSecondary
        )

        // Provider Selector
        ExposedDropdownMenuBox(
            expanded = providerMenuExpanded,
            onExpandedChange = { providerMenuExpanded = !providerMenuExpanded }
        ) {
            OutlinedTextField(
                value = provider.displayName,
                onValueChange = {},
                readOnly = true,
                label = { Text("Provider") },
                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = providerMenuExpanded) },
                modifier = Modifier
                    .menuAnchor()
                    .fillMaxWidth()
            )
            ExposedDropdownMenu(
                expanded = providerMenuExpanded,
                onDismissRequest = { providerMenuExpanded = false }
            ) {
                AiProvider.entries.forEach { item ->
                    DropdownMenuItem(
                        text = { Text(item.displayName) },
                        onClick = {
                            provider = item
                            apiUrl = item.defaultUrl
                            model = item.defaultModel
                            providerMenuExpanded = false
                        }
                    )
                }
            }
        }

        OutlinedTextField(
            value = apiUrl,
            onValueChange = { apiUrl = it },
            label = { Text("API URL") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = apiKey,
            onValueChange = { apiKey = it },
            label = { Text("API Key (stored encrypted on device)") },
            singleLine = true,
            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { showKey = !showKey }) {
                    Icon(
                        imageVector = if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                        contentDescription = "Toggle API key visibility"
                    )
                }
            },
            modifier = Modifier.fillMaxWidth()
        )

        OutlinedTextField(
            value = model,
            onValueChange = { model = it },
            label = { Text("Model") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )

        Card(
            colors = CardDefaults.cardColors(containerColor = MaxxSurface),
            shape = RoundedCornerShape(14.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Visual AI Fallback", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = "Use MediaProjection screenshot only when Accessibility data is insufficient.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaxxTextSecondary
                    )
                }
                Switch(checked = visionFallback, onCheckedChange = { visionFallback = it })
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedButton(
                onClick = {
                    val draft = ApiConfig(provider, apiUrl.trim(), apiKey.trim(), model.trim(), visionFallback)
                    testing = true
                    statusMessage = "Testing connection..."
                    statusSuccess = true
                    scope.launch {
                        val result = onTestConnection(draft)
                        testing = false
                        statusSuccess = result.success
                        statusMessage = result.message
                    }
                },
                enabled = !testing,
                modifier = Modifier.weight(1f)
            ) {
                Text(if (testing) "Testing..." else "Test Connection")
            }

            Button(
                onClick = {
                    val saved = ApiConfig(provider, apiUrl.trim(), apiKey.trim(), model.trim(), visionFallback)
                    onSaveConfig(saved)
                    statusSuccess = true
                    statusMessage = "Configuration saved securely."
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("Save Configuration")
            }
        }

        statusMessage?.let { msg ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaxxSurface),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = msg,
                    modifier = Modifier.padding(12.dp),
                    color = if (statusSuccess) MaxxOk else MaxxStop,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Credentials are never hardcoded or sent anywhere except the API URL you configure.",
            style = MaterialTheme.typography.labelSmall,
            color = MaxxIce
        )
    }
}

@Composable
fun PermissionsScreen(
    accessibilityEnabled: Boolean,
    micGranted: Boolean,
    overlayGranted: Boolean,
    floatingMicActive: Boolean,
    screenCaptureAuthorized: Boolean,
    onOpenAccessibilitySettings: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onRequestOverlayPermission: () -> Unit,
    onToggleFloatingMic: (Boolean) -> Unit,
    onRequestScreenCapture: () -> Unit,
    onRevokeScreenCapture: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Permissions",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Text(
            text = "Maxx uses officially supported Android APIs and requests each permission transparently.",
            style = MaterialTheme.typography.bodySmall,
            color = MaxxTextSecondary
        )

        PermissionCard(
            title = "Accessibility Service",
            description = "Required for reading visible UI elements, Back/Home/Recents, scrolling, swiping, clicking, and typing text.",
            granted = accessibilityEnabled,
            actionLabel = if (accessibilityEnabled) "Open Settings" else "Enable Accessibility",
            onAction = onOpenAccessibilitySettings
        )

        PermissionCard(
            title = "Microphone Permission",
            description = "Required for voice commands using Android SpeechRecognizer. Never records in secret.",
            granted = micGranted,
            actionLabel = if (micGranted) "Granted" else "Grant Microphone",
            enabled = !micGranted,
            onAction = onRequestMicPermission
        )

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaxxSurface),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Floating Mic Overlay",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = when {
                            floatingMicActive -> "Running"
                            overlayGranted -> "Ready"
                            else -> "Permission Needed"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (floatingMicActive || overlayGranted) MaxxOk else MaxxWarn,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Displays a draggable floating mic icon over other apps so you can tap it directly to speak commands (long-press to emergency stop).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaxxTextSecondary
                )
                Spacer(modifier = Modifier.height(12.dp))
                if (!overlayGranted) {
                    Button(onClick = onRequestOverlayPermission) {
                        Text("Allow Display Over Other Apps")
                    }
                } else if (floatingMicActive) {
                    OutlinedButton(onClick = { onToggleFloatingMic(false) }) {
                        Text("Hide Floating Mic")
                    }
                } else {
                    Button(onClick = { onToggleFloatingMic(true) }) {
                        Text("Show Floating Mic")
                    }
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaxxSurface),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Screen Capture (Optional)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (screenCaptureAuthorized) "Authorized" else "Not Active",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (screenCaptureAuthorized) MaxxOk else MaxxTextSecondary,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Only needed if you enable Visual AI Fallback for apps with limited accessibility trees. Captures a single frame on demand.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaxxTextSecondary
                )
                Spacer(modifier = Modifier.height(12.dp))
                if (screenCaptureAuthorized) {
                    OutlinedButton(onClick = onRevokeScreenCapture) {
                        Text("Stop Screen Capture Session")
                    }
                } else {
                    Button(onClick = onRequestScreenCapture) {
                        Text("Authorize Screen Capture")
                    }
                }
            }
        }

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaxxSurface),
            shape = RoundedCornerShape(16.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                Text(
                    text = "Android Security & Limitations",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaxxWarn
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "• Protected/banking screens, password fields, and some system dialogs restrict accessibility access.\n• Maxx never enters passwords automatically or bypasses Android security controls.\n• Destructive, payment, and message-sending actions always require explicit confirmation.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaxxTextSecondary
                )
            }
        }
    }
}

@Composable
private fun PermissionCard(
    title: String,
    description: String,
    granted: Boolean,
    actionLabel: String,
    enabled: Boolean = true,
    onAction: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaxxSurface),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = if (granted) "Active" else "Required",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (granted) MaxxOk else MaxxWarn,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaxxTextSecondary
            )
            Spacer(modifier = Modifier.height(12.dp))
            Button(onClick = onAction, enabled = enabled) {
                Text(actionLabel)
            }
        }
    }
}
