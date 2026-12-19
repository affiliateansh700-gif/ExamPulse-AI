package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import com.example.ui.icons.AppIcons
import com.example.ui.icons.AttachFile
import com.example.ui.icons.AutoAwesome
import com.example.ui.icons.DataObject
import com.example.ui.icons.DeleteSweep
import com.example.ui.icons.Launch
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.automation.AutoPilotMode
import com.example.automation.AutoPilotPhase
import com.example.data.local.ChatMessageEntity
import com.example.ui.components.AutoSizeText
import com.example.ui.components.EngineStatusChip
import com.example.ui.components.ErrorBanner
import com.example.ui.components.FormattedStudyResponse
import com.example.ui.theme.CorrectGreen
import com.example.ui.theme.ElectricIndigo
import com.example.ui.theme.ElectricIndigoSoft
import com.example.ui.theme.MidnightBg
import com.example.ui.theme.MidnightBorder
import com.example.ui.theme.MidnightCard
import com.example.ui.theme.MidnightElevated
import com.example.ui.theme.PulseCyan
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.WeakAmber
import com.example.ui.viewmodel.StudyChatViewModel

@Composable
fun AskAiScreen(
    viewModel: StudyChatViewModel,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val autoPilotStatus by viewModel.autoPilotStatus.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var reportMenuExpanded by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val itemCount = uiState.messages.size + if (uiState.isStreaming) 1 else 0
    LaunchedEffect(itemCount) {
        if (itemCount > 0) {
            listState.animateScrollToItem((itemCount - 1).coerceAtLeast(0))
        }
    }
    LaunchedEffect(uiState.streamingText.length) {
        if (uiState.isStreaming && itemCount > 0 && uiState.streamingText.isNotEmpty()) {
            listState.scrollToItem((itemCount - 1).coerceAtLeast(0))
        }
    }
    LaunchedEffect(autoPilotStatus.savedChatMessageId) {
        if (autoPilotStatus.mode == AutoPilotMode.ASK_AI_CHAT && autoPilotStatus.savedChatMessageId != null) {
            viewModel.consumeAutoPilotSavedChat()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .imePadding(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
        ) {
            // Top Study Context Bar + Automatic All-Saved-Reports JSON Indicator
            Surface(
                color = MidnightCard,
                border = BorderStroke(1.dp, MidnightBorder)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp, bottom = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 2.dp, end = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("ask_ai_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back to Analyze",
                                tint = TextPrimary
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            Surface(
                                onClick = { reportMenuExpanded = true },
                                shape = RoundedCornerShape(10.dp),
                                color = MidnightElevated,
                                border = BorderStroke(1.dp, MidnightBorder)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = AppIcons.AttachFile,
                                        contentDescription = null,
                                        tint = ElectricIndigo,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    AutoSizeText(
                                        text = uiState.selectedReport?.let { "Focus: ${it.title}" }
                                            ?: "All Saved Reports (Tap to focus test)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = TextPrimary,
                                        minFontSize = 9.sp,
                                        preferredMaxLines = 1,
                                        allowWrapFallback = true
                                    )
                                }
                            }

                            DropdownMenu(
                                expanded = reportMenuExpanded,
                                onDismissRequest = { reportMenuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("All Saved Reports (No Single Focus)") },
                                    onClick = {
                                        viewModel.attachReport(null)
                                        reportMenuExpanded = false
                                    }
                                )
                                uiState.availableReports.forEach { report ->
                                    DropdownMenuItem(
                                        text = {
                                            Text("${report.title} (${report.accuracyPercent.toInt()}%)")
                                        },
                                        onClick = {
                                            viewModel.attachReport(report.id)
                                            reportMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        if (uiState.messages.isNotEmpty()) {
                            TextButton(onClick = viewModel::clearHistory) {
                                Icon(
                                    imageVector = AppIcons.DeleteSweep,
                                    contentDescription = "Clear chat history",
                                    tint = TextMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    // All-Saved-Reports JSON Status + Accessibility Auto-Pilot Readiness Pill
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = ElectricIndigoSoft,
                            border = BorderStroke(1.dp, ElectricIndigo.copy(alpha = 0.5f)),
                            modifier = Modifier.weight(1f)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = AppIcons.DataObject,
                                    contentDescription = null,
                                    tint = PulseCyan,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                AutoSizeText(
                                    text = if (uiState.availableReports.isEmpty()) {
                                        "JSON Context Ready (0 Saved Reports)"
                                    } else {
                                        "All ${uiState.availableReports.size} Saved Reports JSON Sent Every Time"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = TextPrimary,
                                    minFontSize = 8.5.sp,
                                    preferredMaxLines = 1,
                                    allowWrapFallback = true
                                )
                            }
                        }

                        Surface(
                            onClick = {
                                if (!autoPilotStatus.isAccessibilityEnabled) {
                                    viewModel.openAccessibilitySettings(context)
                                }
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = MidnightElevated,
                            border = BorderStroke(
                                1.dp,
                                if (autoPilotStatus.isAccessibilityEnabled) CorrectGreen.copy(alpha = 0.6f)
                                else WeakAmber.copy(alpha = 0.7f)
                            )
                        ) {
                            AutoSizeText(
                                text = if (autoPilotStatus.isAccessibilityEnabled) "Auto-Pilot ON" else "Enable Auto-Pilot",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (autoPilotStatus.isAccessibilityEnabled) CorrectGreen else WeakAmber,
                                minFontSize = 8.5.sp,
                                preferredMaxLines = 1,
                                allowWrapFallback = false,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }

            // Live Ask AI Auto-Pilot Progress / Error Banner
            AnimatedVisibility(
                visible = autoPilotStatus.mode == AutoPilotMode.ASK_AI_CHAT &&
                    (autoPilotStatus.isActive || autoPilotStatus.phase == AutoPilotPhase.ERROR)
            ) {
                if (autoPilotStatus.phase == AutoPilotPhase.ERROR) {
                    ErrorBanner(
                        message = autoPilotStatus.errorMessage ?: "Gemini Auto-Pilot failed capturing reply.",
                        onDismiss = viewModel::dismissAutoPilotError,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ElectricIndigoSoft,
                        border = BorderStroke(1.dp, PulseCyan.copy(alpha = 0.55f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(
                                color = PulseCyan,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = autoPilotStatus.statusMessage.ifBlank { "Gemini Auto-Pilot capturing full formatted reply…" },
                                style = MaterialTheme.typography.bodySmall,
                                color = TextPrimary,
                                modifier = Modifier.weight(1f)
                            )
                            if (!autoPilotStatus.isAccessibilityEnabled) {
                                OutlinedButton(
                                    onClick = { viewModel.openAccessibilitySettings(context) },
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                                ) {
                                    Text("Enable", style = MaterialTheme.typography.labelSmall, color = WeakAmber)
                                }
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(visible = uiState.fallbackBanner != null) {
                uiState.fallbackBanner?.let { banner ->
                    Box(modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)) {
                        EngineStatusChip(label = banner, isFallback = true)
                    }
                }
            }

            AnimatedVisibility(visible = uiState.errorMessage != null) {
                uiState.errorMessage?.let { msg ->
                    ErrorBanner(
                        message = msg,
                        onDismiss = viewModel::dismissError,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
            }

            // Messages or Welcome Empty State
            if (uiState.messages.isEmpty() && !uiState.isStreaming) {
                AskAiWelcomeState(
                    savedReportsCount = uiState.availableReports.size,
                    onPromptClick = { prompt ->
                        viewModel.sendMessage(prompt)
                    },
                    onAutoPilotPromptClick = { prompt ->
                        viewModel.sendMessageViaGeminiAutoPilot(context, prompt)
                    },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
            } else {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    items(
                        items = uiState.messages,
                        key = { it.id },
                        contentType = { if (it.role == "USER") "user_bubble" else "model_bubble" }
                    ) { msg ->
                        ChatBubble(message = msg)
                    }
                    if (uiState.isStreaming) {
                        item(key = "streaming_bubble", contentType = "model_bubble") {
                            ChatBubble(
                                message = ChatMessageEntity(
                                    role = "MODEL",
                                    content = uiState.streamingText.ifBlank { "Thinking…" },
                                    engineUsed = uiState.streamingEngineLabel ?: "Inbuilt AI"
                                ),
                                isStreamingPreview = true
                            )
                        }
                    }
                }
            }

            AskAiBottomComposer(
                hasReports = uiState.availableReports.isNotEmpty(),
                isStreaming = uiState.isStreaming,
                isPreparingAutoPilot = uiState.isPreparingAutoPilot,
                onSendInbuilt = viewModel::sendMessage,
                onSendAutoPilot = { prompt -> viewModel.sendMessageViaGeminiAutoPilot(context, prompt) }
            )
        }
    }
}

@Composable
private fun AskAiBottomComposer(
    hasReports: Boolean,
    isStreaming: Boolean,
    isPreparingAutoPilot: Boolean,
    onSendInbuilt: (String) -> Unit,
    onSendAutoPilot: (String) -> Unit
) {
    var inputText by remember { mutableStateOf("") }
    val quickPrompts = remember(hasReports) {
        if (hasReports) {
            listOf(
                "Compare my weaklings across all saved reports",
                "Explain my wrong questions step by step",
                "Give me 5 practice drills for my weakest topic"
            )
        } else {
            listOf(
                "Create a 7-day revision plan",
                "Explain a hard concept simply",
                "Quiz me with 5 MCQs"
            )
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        quickPrompts.forEach { prompt ->
            AssistChip(
                onClick = { inputText = prompt },
                label = {
                    Text(
                        text = prompt,
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                },
                colors = AssistChipDefaults.assistChipColors(containerColor = MidnightCard),
                border = BorderStroke(1.dp, MidnightBorder)
            )
        }
    }

    Surface(
        color = MidnightCard,
        border = BorderStroke(1.dp, MidnightBorder)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = {
                        Text(
                            text = "Ask AI anything about your reports & studies…",
                            color = TextMuted
                        )
                    },
                    maxLines = 4,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = ElectricIndigo,
                        unfocusedBorderColor = MidnightBorder,
                        focusedContainerColor = MidnightElevated,
                        unfocusedContainerColor = MidnightElevated,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary
                    ),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("ask_ai_input")
                )
                Spacer(modifier = Modifier.width(8.dp))

                IconButton(
                    onClick = {
                        val toSend = inputText
                        inputText = ""
                        onSendInbuilt(toSend)
                    },
                    enabled = inputText.isNotBlank() && !isStreaming,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = ElectricIndigo,
                        contentColor = TextPrimary,
                        disabledContainerColor = MidnightElevated,
                        disabledContentColor = TextMuted
                    ),
                    modifier = Modifier
                        .size(50.dp)
                        .testTag("send_ai_message_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send with Inbuilt AI"
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                IconButton(
                    onClick = {
                        val toSend = inputText
                        inputText = ""
                        onSendAutoPilot(toSend)
                    },
                    enabled = inputText.isNotBlank() && !isPreparingAutoPilot,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = PulseCyan,
                        contentColor = MidnightBg,
                        disabledContainerColor = MidnightElevated,
                        disabledContentColor = TextMuted
                    ),
                    modifier = Modifier
                        .size(50.dp)
                        .testTag("send_autopilot_message_button")
                ) {
                    Icon(
                        imageVector = AppIcons.Launch,
                        contentDescription = "Send via Gemini App Auto-Pilot"
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Text(
                    text = "Purple: Inbuilt AI  •  Cyan: Gemini Auto-Pilot (Captures Full Formatted Output)",
                    style = MaterialTheme.typography.labelSmall,
                    color = TextMuted
                )
            }
        }
    }
}

@Composable
private fun ChatBubble(
    message: ChatMessageEntity,
    isStreamingPreview: Boolean = false
) {
    val isUser = message.role == "USER"
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
    ) {
        Surface(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = if (isUser) 18.dp else 4.dp,
                bottomEnd = if (isUser) 4.dp else 18.dp
            ),
            color = if (isUser) ElectricIndigoSoft else MidnightCard,
            border = BorderStroke(
                width = 1.dp,
                color = if (isUser) ElectricIndigo.copy(alpha = 0.6f) else MidnightBorder
            ),
            modifier = Modifier.widthIn(max = 560.dp)
        ) {
            Column(modifier = Modifier.padding(14.dp)) {
                if (!isUser) {
                    EngineStatusChip(
                        label = message.engineUsed,
                        isFallback = message.engineUsed.contains("Fallback", ignoreCase = true) ||
                            message.engineUsed.contains("Auto-Pilot", ignoreCase = true)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    FormattedStudyResponse(
                        text = message.content,
                        baseStyle = MaterialTheme.typography.bodyLarge,
                        baseColor = TextPrimary,
                        enableCache = !isStreamingPreview
                    )
                } else {
                    Text(
                        text = message.content,
                        style = MaterialTheme.typography.bodyLarge,
                        color = TextPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun AskAiWelcomeState(
    savedReportsCount: Int,
    onPromptClick: (String) -> Unit,
    onAutoPilotPromptClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.padding(20.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MidnightCard,
            border = BorderStroke(1.dp, MidnightBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = ElectricIndigo.copy(alpha = 0.18f),
                    modifier = Modifier.size(56.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = AppIcons.AutoAwesome,
                            contentDescription = null,
                            tint = PulseCyan,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
                Text(
                    text = "AI Study Tutor",
                    style = MaterialTheme.typography.headlineMedium,
                    color = TextPrimary
                )
                Text(
                    text = if (savedReportsCount > 0) {
                        "Every question converts all $savedReportsCount saved test report(s) into full JSON automatically so both Inbuilt AI and Gemini Auto-Pilot answer using your real scores and weaklings."
                    } else {
                        "Ask anything about your studies using Inbuilt AI or Gemini App Auto-Pilot. Once you save test reports, all reports convert to JSON automatically on every question."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                val starters = listOf(
                    "Break down my toughest weak topic across all saved reports",
                    "Give me step-by-step solutions and a 7-day study schedule"
                )
                starters.forEach { starter ->
                    Surface(
                        onClick = { onPromptClick(starter) },
                        shape = RoundedCornerShape(12.dp),
                        color = MidnightElevated,
                        border = BorderStroke(1.dp, MidnightBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = starter,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = PulseCyan,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            IconButton(
                                onClick = { onAutoPilotPromptClick(starter) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = AppIcons.Launch,
                                    contentDescription = "Ask via Gemini Auto-Pilot",
                                    tint = PulseCyan,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
