package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.ChatMessage
import com.example.core.ConnectionState
import com.example.core.ConnectionStatus
import com.example.core.DiagnosticItem
import com.example.core.EfficiencySnapshot
import com.example.core.LanguagePreference
import com.example.core.ModelInfo
import com.example.core.OperatingMode
import com.example.core.PermissionSnapshot
import com.example.core.VoiceOption
import com.example.data.AgentSettings
import com.example.data.db.ApiUsageDailyEntity
import com.example.ui.theme.AmberActing
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.ObsidianBase
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.TealSpeaking
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AgentSettings,
    maskedApiKey: String,
    connectionStatus: ConnectionStatus,
    discoveredModels: List<ModelInfo>,
    permissions: PermissionSnapshot,
    efficiency: EfficiencySnapshot,
    todayUsage: ApiUsageDailyEntity?,
    messages: List<ChatMessage>,
    diagnostics: List<DiagnosticItem>,
    onBack: () -> Unit,
    onSaveApiKey: (String) -> Unit,
    onClearApiKey: () -> Unit,
    onTestConnection: () -> Unit,
    onDiscoverModels: () -> Unit,
    onUpdateSettings: ((AgentSettings) -> AgentSettings) -> Unit,
    onRequestMic: () -> Unit,
    onRequestNotifications: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onRequestContacts: () -> Unit = {},
    onOpenOverlaySettings: () -> Unit,
    onRequestScreenShare: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onDeleteMemory: () -> Unit,
    onRunDiagnostics: () -> Unit,
    onRunSampleCommand: (String) -> Unit
) {
    BackHandler(onBack = onBack)

    var apiKeyDraft by remember { mutableStateOf("") }
    var revealKey by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBase)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .navigationBarsPadding()
    ) {
        // Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp)
                .align(Alignment.CenterHorizontally)
                .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack, modifier = Modifier.testTag("settings_back_button")) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.action_back),
                    tint = TextPrimary
                )
            }
            Text(
                text = stringResource(R.string.action_settings),
                style = MaterialTheme.typography.headlineSmall,
                color = TextPrimary
            )
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .align(Alignment.CenterHorizontally)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Gemini API & Connection
            item {
                SectionCard(title = "Gemini API & Live Mode") {
                    val badgeColor = when (connectionStatus.state) {
                        ConnectionState.CONNECTED -> TealSpeaking
                        ConnectionState.TESTING -> CyanPrimary
                        ConnectionState.RATE_LIMITED, ConnectionState.FALLBACK_STANDARD -> AmberActing
                        ConnectionState.FAILED -> CoralAlert
                        else -> TextMuted
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(badgeColor.copy(alpha = 0.12f))
                            .padding(10.dp)
                    ) {
                        Icon(
                            imageVector = if (connectionStatus.state == ConnectionState.CONNECTED) Icons.Default.CheckCircle else Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = badgeColor,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(connectionStatus.message, style = MaterialTheme.typography.bodySmall, color = TextPrimary)
                            if (maskedApiKey.isNotBlank()) {
                                Text("Stored key: $maskedApiKey", style = MaterialTheme.typography.labelSmall, color = TextMuted)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = apiKeyDraft,
                        onValueChange = { apiKeyDraft = it },
                        label = { Text(stringResource(R.string.api_key_label)) },
                        placeholder = { Text(stringResource(R.string.api_key_hint)) },
                        singleLine = true,
                        visualTransformation = if (revealKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { revealKey = !revealKey }) {
                                Icon(
                                    imageVector = if (revealKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = "Toggle key visibility",
                                    tint = TextSecondary
                                )
                            }
                        },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = CyanPrimary,
                            unfocusedBorderColor = ObsidianBorder,
                            focusedTextColor = TextPrimary,
                            unfocusedTextColor = TextPrimary
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("api_key_input")
                    )
                    Text(
                        text = stringResource(R.string.api_key_security_note),
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted,
                        modifier = Modifier.padding(top = 4.dp)
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                if (apiKeyDraft.isNotBlank()) {
                                    onSaveApiKey(apiKeyDraft)
                                    apiKeyDraft = ""
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary, contentColor = ObsidianBase),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("save_api_key_button")
                        ) {
                            Text(stringResource(R.string.action_save))
                        }
                        if (maskedApiKey.isNotBlank()) {
                            OutlinedButton(
                                onClick = onClearApiKey,
                                modifier = Modifier.testTag("clear_api_key_button")
                            ) {
                                Text(stringResource(R.string.action_clear))
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onTestConnection,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("test_connection_button")
                        ) {
                            Text(stringResource(R.string.action_test_connection))
                        }
                        OutlinedButton(
                            onClick = onDiscoverModels,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("discover_models_button")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Discover")
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Operating Mode", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                        OperatingMode.entries.forEach { mode ->
                            FilterChip(
                                selected = settings.operatingMode == mode,
                                onClick = { onUpdateSettings { it.copy(operatingMode = mode) } },
                                label = { Text(mode.label) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = CyanPrimary.copy(alpha = 0.2f),
                                    selectedLabelColor = CyanPrimary
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Active Models", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                    Text("Standard: ${settings.standardModel}", style = MaterialTheme.typography.labelSmall, color = CyanPrimary)
                    Text("Live Voice: ${settings.liveModel}", style = MaterialTheme.typography.labelSmall, color = TealSpeaking)
                    if (discoveredModels.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 6.dp)) {
                            discoveredModels.take(8).forEach { m ->
                                FilterChip(
                                    selected = m.shortId == settings.standardModel || m.shortId == settings.liveModel,
                                    onClick = {
                                        onUpdateSettings { s ->
                                            if (m.supportsLiveBidi) s.copy(liveModel = m.shortId)
                                            else s.copy(standardModel = m.shortId)
                                        }
                                    },
                                    label = {
                                        Text(
                                            "${m.shortId}${if (m.supportsLiveBidi) " ★" else ""}",
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Daily Usage", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                    val reqCount = todayUsage?.requestCount ?: 0
                    Text(
                        "$reqCount / ${settings.dailyRequestLimit} requests  •  ${(todayUsage?.inputTokens ?: 0L)} in / ${(todayUsage?.outputTokens ?: 0L)} out tokens  •  429 hits: ${todayUsage?.rateLimitHits ?: 0}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextPrimary
                    )
                }
            }

            // 2. Permissions & Setup
            item {
                SectionCard(title = "Permissions & System Setup") {
                    PermissionRow("Microphone", permissions.microphoneGranted, "Continuous Telugu-English voice", onRequestMic)
                    PermissionRow("Accessibility Service", permissions.accessibilityEnabled, "Inspect UI, tap, scroll & type", onOpenAccessibilitySettings)
                    PermissionRow("Contacts (Optional)", permissions.contactsGranted, "Resolve contact names for safe dialer prep", onRequestContacts)
                    PermissionRow("Floating Overlay", permissions.overlayGranted, "Compact draggable orb over apps", onOpenOverlaySettings)
                    PermissionRow("Live Screen Share", permissions.screenCaptureActive, "MediaProjection frames (optional w/ A11y)", onRequestScreenShare)
                    PermissionRow("Notifications", permissions.notificationsGranted, "Active mic/screen privacy indicator", onRequestNotifications)
                    PermissionRow("Battery Unrestricted", permissions.batteryUnrestricted, "Prevent OS killing background orb", onOpenBatterySettings)
                }
            }

            // 3. Voice & Language
            item {
                SectionCard(title = "Telugu & English Voice") {
                    Text("Recognition Language", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                        LanguagePreference.entries.forEach { lang ->
                            FilterChip(
                                selected = settings.language == lang,
                                onClick = { onUpdateSettings { it.copy(language = lang) } },
                                label = { Text(lang.label, style = MaterialTheme.typography.bodySmall) }
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Live API Voice", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                        VoiceOption.entries.forEach { voice ->
                            FilterChip(
                                selected = settings.voiceOption == voice,
                                onClick = { onUpdateSettings { it.copy(voiceOption = voice) } },
                                label = { Text(voice.apiName, style = MaterialTheme.typography.bodySmall) }
                            )
                        }
                    }
                    ToggleRow("Voice interruption (barge-in)", settings.enableBargeInInterrupt) { v ->
                        onUpdateSettings { it.copy(enableBargeInInterrupt = v) }
                    }
                    ToggleRow("Offline fallback router", settings.enableOfflineFallback) { v ->
                        onUpdateSettings { it.copy(enableOfflineFallback = v) }
                    }
                    Text(
                        "Note: On-device offline recognition depends on downloaded Google Speech language packs (te-IN / en-IN).",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextMuted
                    )
                }
            }

            // 4. Code_Zero V6 Efficiency Telemetry & Controls
            item {
                SectionCard(title = "Code_Zero V6 Efficiency") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MetricTile("Token Saved", "${efficiency.tokenSavingsPercent}%", TealSpeaking, Modifier.weight(1f))
                        MetricTile("BW Saved", "${efficiency.bandwidthSavingsPercent}%", CyanPrimary, Modifier.weight(1f))
                        MetricTile("Avg Latency", "${efficiency.averageLatencyMs}ms", AmberActing, Modifier.weight(1f))
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MetricTile("API Calls", "${efficiency.totalApiCalls}", TextPrimary, Modifier.weight(1f))
                        MetricTile("Offline Hits", "${efficiency.offlineRoutedCommands}", CyanPrimary, Modifier.weight(1f))
                        MetricTile("Dedup Skips", "${efficiency.skippedDuplicates}", TealSpeaking, Modifier.weight(1f))
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "Tokens: ${efficiency.totalInputTokens} in / ${efficiency.totalOutputTokens} out  •  Cached seq: ${efficiency.cachedSequenceHits}  •  RAM: ${"%.1f".format(efficiency.lastMemoryMb)} MB  •  Est. drain: ${"%.1f".format(efficiency.estimatedBatteryDrainPctPerHr)}%/hr  •  Tasks: ${efficiency.totalTasks} (${(efficiency.taskSuccessRate * 100).toInt()}%)",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    ToggleRow("V6 Efficiency (hash + dedup + routing)", settings.enableEfficiencyV6) { v ->
                        onUpdateSettings { it.copy(enableEfficiencyV6 = v) }
                    }
                    ToggleRow("Local ML Kit OCR before AI", settings.enableLocalOcrFirst) { v ->
                        onUpdateSettings { it.copy(enableLocalOcrFirst = v) }
                    }
                    ToggleRow("Adaptive screenshot resolution", settings.enableAdaptiveResolution) { v ->
                        onUpdateSettings { it.copy(enableAdaptiveResolution = v) }
                    }
                    ToggleRow("Audio silence gate (VAD)", settings.enableAudioSilenceGate) { v ->
                        onUpdateSettings { it.copy(enableAudioSilenceGate = v) }
                    }
                    ToggleRow("Auto error recovery", settings.enableAutoRecovery) { v ->
                        onUpdateSettings { it.copy(enableAutoRecovery = v) }
                    }
                    ToggleRow("Block sensitive/banking screens", settings.redactSensitiveScreens) { v ->
                        onUpdateSettings { it.copy(redactSensitiveScreens = v) }
                    }
                }
            }

            // 5. Quick Test Commands (Telugu + English)
            item {
                SectionCard(title = "Test Telugu & English Commands") {
                    val samples = listOf(
                        "YouTube open cheyyi",
                        "YouTube open చేసి first video play చెయ్",
                        "Naveenకి call చెయ్",
                        "Settings loki vellu",
                        "Konchem kindaki scroll cheyyi",
                        "Pause",
                        "Minimize",
                        "Back ki vellu",
                        "Screen lo em undo cheppu",
                        "Ippudu stop cheyyi"
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        samples.forEach { cmd ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    onRunSampleCommand(cmd)
                                    onBack()
                                },
                                label = { Text(cmd, style = MaterialTheme.typography.bodySmall) }
                            )
                        }
                    }
                }
            }

            // 6. Memory Controls
            item {
                SectionCard(title = "Conversation Memory") {
                    Text(
                        "${messages.size} recent turns stored locally in Room (rolling summaries compact older history automatically).",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                    if (messages.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        messages.takeLast(3).forEach { msg ->
                            Text(
                                "${msg.role}: ${msg.text.take(90)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (msg.role == "user") CyanPrimary else TextPrimary
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onDeleteMemory,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("delete_memory_button")
                    ) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = CoralAlert, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_delete_memory), color = CoralAlert)
                    }
                }
            }

            // 7. Diagnostics
            item {
                SectionCard(title = "System Diagnostics") {
                    OutlinedButton(
                        onClick = onRunDiagnostics,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("run_diagnostics_button")
                    ) {
                        Text(stringResource(R.string.action_run_diagnostics))
                    }
                    if (diagnostics.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        diagnostics.forEach { d ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(d.name, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium), color = TextPrimary)
                                    Text(d.detail, style = MaterialTheme.typography.labelSmall, color = TextMuted)
                                }
                                Text(
                                    d.status,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (d.passed) TealSpeaking else AmberActing
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun SectionCard(title: String, content: @Composable () -> Unit) {
    Surface(
        color = ObsidianSurface,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, ObsidianBorder, RoundedCornerShape(20.dp))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun PermissionRow(title: String, granted: Boolean, subtitle: String, onAction: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onAction)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = TextMuted)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = if (granted) stringResource(R.string.permission_granted) else stringResource(R.string.action_grant),
            style = MaterialTheme.typography.labelMedium,
            color = if (granted) TealSpeaking else CyanPrimary,
            modifier = Modifier
                .clip(RoundedCornerShape(999.dp))
                .background((if (granted) TealSpeaking else CyanPrimary).copy(alpha = 0.14f))
                .padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = TextPrimary, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = ObsidianBase, checkedTrackColor = CyanPrimary)
        )
    }
}

@Composable
private fun MetricTile(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(ObsidianElevated)
            .padding(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(value, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold), color = color)
        Text(label, style = MaterialTheme.typography.labelSmall, color = TextMuted)
    }
}
