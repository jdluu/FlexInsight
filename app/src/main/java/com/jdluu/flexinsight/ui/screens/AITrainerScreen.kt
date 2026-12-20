package com.jdluu.flexinsight.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jdluu.flexinsight.R
import com.jdluu.flexinsight.domain.ai.PromptBudget
import com.jdluu.flexinsight.ui.common.asString
import com.jdluu.flexinsight.ui.screens.aitrainer.parts.*
import com.jdluu.flexinsight.ui.viewmodel.AITrainerViewModel
import kotlinx.coroutines.delay
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

@Composable
fun AITrainerScreen(
    viewModel: AITrainerViewModel,
    onNavigateToSettings: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var inputText by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    val lastMessageLength = uiState.messages.lastOrNull()?.text?.length ?: 0

    LaunchedEffect(uiState.messages.size, lastMessageLength) {
        if (uiState.messages.isNotEmpty()) {
            delay(50)
            listState.animateScrollToItem(uiState.messages.size - 1)
        }
    }

    val currentFormattedTime = remember {
        LocalDateTime.now().format(DateTimeFormatter.ofPattern("EEEE, h:mm a"))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
            .background(MaterialTheme.colorScheme.background)
    ) {
        AITrainerHeader(
            onSettings = onNavigateToSettings,
            hevyWorkoutCount = uiState.hevyWorkoutCount,
            isSyncingHevy = uiState.isSyncingHevyData,
            onRefreshHevy = { viewModel.refreshHevySync() },
            usesLiveExerciseHistory = uiState.usesLiveExerciseHistory,
            modelName = uiState.modelName
        )

        val chatHistoryDescription = stringResource(id = R.string.coach_chat_history_desc)
        val typingDescription = stringResource(id = R.string.coach_typing_desc)
        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .semantics { contentDescription = chatHistoryDescription },
            state = listState,
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                DateDivider(currentFormattedTime)
            }

            items(
                items = uiState.messages,
                key = { message -> message.id }
            ) { message ->
                ChatBubble(message)
            }

            if (uiState.isTyping) {
                item {
                    Box(modifier = Modifier.semantics { contentDescription = typingDescription }) {
                        TypingIndicator()
                    }
                }
            }
        }

        if (uiState.isAiAvailable && !uiState.isPreparingModel) {
            QuickActionChips(
                enabled = !uiState.isTyping,
                onSelectPrompt = { prompt ->
                    if (!uiState.isTyping) {
                        viewModel.sendMessage(prompt)
                    }
                }
            )
        }

        if (uiState.isPreparingModel) {
            val progress = uiState.downloadProgress
            val progressModifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
            if (progress != null) {
                LinearProgressIndicator(progress = { progress }, modifier = progressModifier)
            } else {
                LinearProgressIndicator(modifier = progressModifier)
            }
        }

        (uiState.error ?: uiState.notice)?.let { message ->
            Text(
                text = message.asString(),
                style = MaterialTheme.typography.bodyMedium,
                color = if (uiState.error != null) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }

        ChatInput(
            text = inputText,
            onTextChange = { inputText = it.take(PromptBudget.MAX_USER_MESSAGE_CHARS) },
            onSend = {
                if (inputText.isNotBlank() && !uiState.isTyping) {
                    viewModel.sendMessage(inputText)
                    inputText = ""
                }
            },
            enabled = uiState.isAiAvailable && !uiState.isPreparingModel && !uiState.isTyping
        )
    }
}
