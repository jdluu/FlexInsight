package com.jdluu.flexinsight.ui.screens

import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.jdluu.flexinsight.R
import com.jdluu.flexinsight.ui.common.LocalSnackbarHostState
import com.jdluu.flexinsight.ui.common.asString
import com.jdluu.flexinsight.ui.components.ErrorBanner
import com.jdluu.flexinsight.ui.components.PlannerSkeleton
import com.jdluu.flexinsight.ui.screens.planner.parts.*
import com.jdluu.flexinsight.ui.viewmodel.PlannerViewModel
import com.jdluu.flexinsight.ui.viewmodel.SaveToHevyStatus

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlannerScreen(
    viewModel: PlannerViewModel = viewModel(),
    onNavigateToPlateRack: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = LocalSnackbarHostState.current

    if (uiState.isLoading && uiState.weekCalendarData.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            PlannerHeader(onOpenPlateRack = onNavigateToPlateRack)
            PlannerSkeleton()
        }
        return
    }

    if (uiState.error != null && uiState.weekCalendarData.isEmpty()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            PlannerHeader(onOpenPlateRack = onNavigateToPlateRack)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                ErrorBanner(
                    error = uiState.error!!,
                    onRetry = { viewModel.refresh() }
                )
            }
        }
        return
    }

    if (uiState.isGeneratingPlan) {
        AlertDialog(
            onDismissRequest = {},
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(id = R.string.planner_toast_generating_title)) },
            text = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = stringResource(id = R.string.planner_toast_analyzing),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {}
        )
    }

    uiState.aiPlan?.let { plan ->
        val routineTitle = stringResource(id = R.string.planner_ai_routine_title)
        AlertDialog(
            onDismissRequest = { viewModel.clearAIPlan() },
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text(stringResource(id = R.string.planner_dialog_ai_title)) },
            text = {
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    items(plan.exercises) { exercise ->
                        Text(
                            text = stringResource(
                                id = R.string.planner_ai_plan_line,
                                exercise.name,
                                exercise.sets,
                                exercise.reps
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(vertical = 4.dp)
                        )
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (uiState.saveToHevyStatus) {
                        is SaveToHevyStatus.Saving -> {
                            CircularProgressIndicator(
                                modifier = Modifier.size(24.dp),
                                strokeWidth = 2.dp
                            )
                        }
                        is SaveToHevyStatus.Success -> {
                            Text(
                                text = stringResource(id = R.string.planner_saved),
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelLarge,
                                modifier = Modifier.align(Alignment.CenterVertically)
                            )
                        }
                        else -> {
                            TextButton(
                                onClick = { viewModel.pushRoutineToHevy(routineTitle) }
                            ) {
                                Text(stringResource(id = R.string.planner_save_to_hevy))
                            }
                        }
                    }

                    TextButton(onClick = { viewModel.clearAIPlan() }) {
                        Text(stringResource(id = R.string.action_close))
                    }
                }
            }
        )
    }

    val saveSuccessMessage: String? = when (val status = uiState.saveToHevyStatus) {
        is SaveToHevyStatus.NothingMatched -> stringResource(R.string.planner_save_nothing_matched)
        is SaveToHevyStatus.Success -> when {
            status.unmatchedNames.isEmpty() ->
                pluralStringResource(
                    R.plurals.planner_save_success_matched,
                    status.matchedCount,
                    status.matchedCount
                )
            status.matchedCount == 0 ->
                stringResource(
                    R.string.planner_save_success_unmatched,
                    status.unmatchedNames.joinToString(", ")
                )
            else ->
                pluralStringResource(
                    R.plurals.planner_save_success_matched_and_unmatched,
                    status.matchedCount,
                    status.matchedCount,
                    status.unmatchedNames.joinToString(", ")
                )
        }
        else -> null
    }

    val aiPlanErrorMessage = uiState.aiPlanError?.asString()
    LaunchedEffect(aiPlanErrorMessage) {
        aiPlanErrorMessage?.let { message ->
            snackbarHostState.showSnackbar(message)
            viewModel.clearAiPlanError()
        }
    }

    LaunchedEffect(uiState.saveToHevyStatus) {
        when (val status = uiState.saveToHevyStatus) {
            is SaveToHevyStatus.Success -> {
                saveSuccessMessage?.let { message ->
                    snackbarHostState.showSnackbar(message)
                }
                viewModel.clearSaveStatus()
            }
            is SaveToHevyStatus.Error -> {
                snackbarHostState.showSnackbar(status.message)
                viewModel.clearSaveStatus()
            }
            is SaveToHevyStatus.NothingMatched -> {
                saveSuccessMessage?.let { message -> snackbarHostState.showSnackbar(message) }
                viewModel.clearSaveStatus()
            }
            else -> {}
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        PlannerHeader(onOpenPlateRack = onNavigateToPlateRack)

        PullToRefreshBox(
            isRefreshing = uiState.isLoading,
            onRefresh = { viewModel.refresh() },
            modifier = Modifier.fillMaxSize()
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 16.dp, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                uiState.error?.let { err ->
                    item {
                        Box(modifier = Modifier.padding(horizontal = 16.dp)) {
                            ErrorBanner(
                                error = err,
                                onRetry = { viewModel.refresh() }
                            )
                        }
                    }
                }

                item {
                    WeeklyGoalCard(weeklyGoalProgress = uiState.weeklyGoalProgress)
                }
                item {
                    WeekCalendar(
                        weekCalendarData = uiState.weekCalendarData,
                        selectedDayIndex = uiState.selectedDayIndex,
                        onDaySelected = { viewModel.selectDay(it) }
                    )
                }
                item {
                    WorkoutListSection(
                        selectedDayWorkouts = uiState.selectedDayWorkouts,
                        selectedDayName = uiState.weekCalendarData.getOrNull(uiState.selectedDayIndex)?.name ?: "Day",
                        isAiAvailable = uiState.isAiAvailable,
                        onGeneratePlan = {
                            viewModel.generateAIWorkout()
                        }
                    )
                }
                item {
                    AIInsightsSection(
                        volumeBalance = uiState.volumeBalance,
                        muscleGroupProgress = uiState.muscleGroupProgress,
                        muscleRecovery = uiState.muscleRecovery,
                        isAiAvailable = uiState.isAiAvailable,
                        onGeneratePlan = {
                            viewModel.generateAIWorkout()
                        }
                    )
                }
            }
        }
    }
}
