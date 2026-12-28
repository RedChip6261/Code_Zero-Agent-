package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ScreenShare
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.AgentState
import com.example.core.ConnectionState
import com.example.core.ConnectionStatus
import com.example.core.OperatingMode
import com.example.core.PendingConfirmation
import com.example.core.PermissionSnapshot
import com.example.ui.components.AgentOrb
import com.example.ui.theme.AmberActing
import com.example.ui.theme.CoralAlert
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.GoldConfirm
import com.example.ui.theme.IndigoThinking
import com.example.ui.theme.ObsidianBase
import com.example.ui.theme.ObsidianBorder
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.TealSpeaking
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary

@Composable
fun MainScreen(
    agentState: AgentState,
    operatingMode: OperatingMode,
    isSessionActive: Boolean,
    isScreenSharing: Boolean,
    isOverlayRunning: Boolean,
    orbAmplitude: Float,
    statusSubtitle: String,
    activeTaskLabel: String,
    partialTranscript: String,
    connectionStatus: ConnectionStatus,
    permissions: PermissionSnapshot,
    pendingConfirmation: PendingConfirmation?,
    onStartSession: () -> Unit,
    onStopSession: () -> Unit,
    onToggleMic: () -> Unit,
    onSendCommand: (String) -> Unit,
    onToggleOverlay: () -> Unit,
    onToggleScreenShare: () -> Unit,
    onOpenSettings: () -> Unit,
    onConfirmAction: (Boolean) -> Unit
) {
    var commandDraft by remember { mutableStateOf("") }

    val ambientGlowColor = when (agentState) {
        AgentState.LISTENING -> CyanPrimary
        AgentState.THINKING -> IndigoThinking
        AgentState.SPEAKING -> TealSpeaking
        AgentState.ACTING -> AmberActing
        AgentState.ERROR -> CoralAlert
        AgentState.AWAITING_CONFIRMATION -> GoldConfirm
        else -> CyanPrimary
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        ambientGlowColor.copy(alpha = 0.08f),
                        ObsidianBase,
                        ObsidianBase
                    )
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 600.dp)
                .align(Alignment.Center)
                .padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Minimal Top Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Code_Zero",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = TextPrimary
                    )
                    ConnectionPill(connectionStatus, operatingMode)
                }

                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = stringResource(R.string.action_settings),
                        tint = TextSecondary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // Active Privacy Indicator Strip (shown only during active mic/screen share)
            AnimatedVisibility(visible = isSessionActive || isScreenSharing) {
                Row(
                    modifier = Modifier
                        .padding(top = 8.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(ObsidianElevated.copy(alpha = 0.9f))
                        .border(1.dp, CyanPrimary.copy(alpha = 0.25f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (isSessionActive) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(TealSpeaking)
                            )
                            Text(
                                text = stringResource(R.string.mic_active),
                                style = MaterialTheme.typography.labelSmall,
                                color = TextPrimary
                            )
                        }
                    }
                    if (isScreenSharing) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(CyanPrimary)
                            )
                            Text(
                                text = stringResource(R.string.screen_sharing_active),
                                style = MaterialTheme.typography.labelSmall,
                                color = CyanPrimary
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // Centerpiece Animated Orb
            AgentOrb(
                state = agentState,
                amplitude = orbAmplitude,
                modifier = Modifier
                    .fillMaxWidth(0.68f)
                    .testTag("agent_orb")
            )

            Spacer(modifier = Modifier.height(24.dp))

            // State Title & Subtitle
            Text(
                text = agentState.label,
                style = MaterialTheme.typography.displaySmall,
                color = TextPrimary,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = partialTranscript.ifBlank { activeTaskLabel.ifBlank { statusSubtitle } },
                style = MaterialTheme.typography.bodyLarge,
                color = if (partialTranscript.isNotBlank()) CyanPrimary else TextSecondary,
                textAlign = TextAlign.Center,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 12.dp)
            )

            // Safety Confirmation Card (blocks consequential actions until confirmed)
            AnimatedVisibility(visible = pendingConfirmation != null, enter = fadeIn(), exit = fadeOut()) {
                pendingConfirmation?.let { confirm ->
                    Surface(
                        color = ObsidianElevated,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 20.dp)
                            .border(1.dp, GoldConfirm.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Default.Shield, contentDescription = null, tint = GoldConfirm, modifier = Modifier.size(18.dp))
                                Text(
                                    text = stringResource(R.string.safety_title),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = GoldConfirm
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(confirm.reason, style = MaterialTheme.typography.bodyMedium, color = TextPrimary)
                            Text(
                                confirm.summary,
                                style = MaterialTheme.typography.labelMedium,
                                color = TextSecondary,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { onConfirmAction(false) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("deny_action_button")
                                ) {
                                    Text(stringResource(R.string.action_deny))
                                }
                                Button(
                                    onClick = { onConfirmAction(true) },
                                    colors = ButtonDefaults.buttonColors(containerColor = GoldConfirm, contentColor = ObsidianBase),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("confirm_action_button")
                                ) {
                                    Text(stringResource(R.string.action_confirm))
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            // Secondary Quick Pills (Orb & Screen Share) — minimal & functional
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(bottom = 16.dp)
            ) {
                QuickTogglePill(
                    icon = Icons.Default.Layers,
                    label = if (isOverlayRunning) "Orb On" else "Floating Orb",
                    active = isOverlayRunning,
                    onClick = onToggleOverlay,
                    testTag = "overlay_toggle_button"
                )
                QuickTogglePill(
                    icon = Icons.Default.ScreenShare,
                    label = if (isScreenSharing) "Sharing" else "Share Screen",
                    active = isScreenSharing,
                    onClick = onToggleScreenShare,
                    testTag = "screen_share_button"
                )
            }

            // Primary Start / Stop CTA
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!isSessionActive) {
                    Button(
                        onClick = onStartSession,
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CyanPrimary,
                            contentColor = ObsidianBase
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(60.dp)
                            .testTag("start_session_button")
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.action_start),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                } else {
                    OutlinedButton(
                        onClick = onToggleMic,
                        shape = CircleShape,
                        modifier = Modifier
                            .size(60.dp)
                            .testTag("mic_toggle_button")
                    ) {
                        Icon(
                            imageVector = if (agentState == AgentState.LISTENING) Icons.Default.Mic else Icons.Default.MicOff,
                            contentDescription = stringResource(R.string.overlay_mic_desc),
                            tint = CyanPrimary
                        )
                    }
                    Button(
                        onClick = onStopSession,
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CoralAlert,
                            contentColor = ObsidianBase
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(60.dp)
                            .testTag("stop_session_button")
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.action_stop),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }
            }

            // Minimal Telugu/English Command Input
            OutlinedTextField(
                value = commandDraft,
                onValueChange = { commandDraft = it },
                placeholder = {
                    Text(
                        text = stringResource(R.string.command_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(999.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = ObsidianSurface,
                    unfocusedContainerColor = ObsidianSurface,
                    focusedBorderColor = CyanPrimary.copy(alpha = 0.6f),
                    unfocusedBorderColor = ObsidianBorder,
                    focusedTextColor = TextPrimary,
                    unfocusedTextColor = TextPrimary
                ),
                trailingIcon = {
                    IconButton(
                        onClick = {
                            if (commandDraft.isNotBlank()) {
                                onSendCommand(commandDraft)
                                commandDraft = ""
                            }
                        },
                        modifier = Modifier.testTag("send_command_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = stringResource(R.string.action_send),
                            tint = if (commandDraft.isNotBlank()) CyanPrimary else TextMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        if (commandDraft.isNotBlank()) {
                            onSendCommand(commandDraft)
                            commandDraft = ""
                        }
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .testTag("command_input")
            )
        }
    }
}

@Composable
private fun ConnectionPill(status: ConnectionStatus, mode: OperatingMode) {
    val (dotColor, label) = when {
        mode == OperatingMode.OFFLINE -> Color(0xFF64748B) to "OFFLINE"
        status.state == ConnectionState.CONNECTED -> TealSpeaking to mode.label.uppercase()
        status.state == ConnectionState.FALLBACK_STANDARD -> AmberActing to "STANDARD"
        status.state == ConnectionState.TESTING -> IndigoThinking to "SYNC"
        status.state == ConnectionState.RATE_LIMITED -> AmberActing to "LIMIT"
        status.state == ConnectionState.FAILED -> CoralAlert to "ERROR"
        status.state == ConnectionState.NO_API_KEY -> GoldConfirm to "OFFLINE"
        else -> TextMuted to mode.label.uppercase()
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(ObsidianElevated)
            .border(1.dp, dotColor.copy(alpha = 0.35f), RoundedCornerShape(999.dp))
            .padding(horizontal = 8.dp, vertical = 3.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(dotColor)
        )
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
    }
}

@Composable
private fun QuickTogglePill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (active) CyanPrimary.copy(alpha = 0.16f) else ObsidianSurface)
            .border(
                1.dp,
                if (active) CyanPrimary.copy(alpha = 0.55f) else ObsidianBorder,
                RoundedCornerShape(999.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .testTag(testTag)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (active) CyanPrimary else TextSecondary,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (active) CyanPrimary else TextSecondary
        )
    }
}
