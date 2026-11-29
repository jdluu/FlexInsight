package com.jdluu.flexinsight.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import com.jdluu.flexinsight.ui.screens.AITrainerScreen
import com.jdluu.flexinsight.ui.screens.DashboardScreen
import com.jdluu.flexinsight.ui.screens.HistoryAnalysisScreen
import com.jdluu.flexinsight.ui.screens.HistoryScreen
import com.jdluu.flexinsight.ui.screens.OnboardingScreen
import com.jdluu.flexinsight.ui.screens.PRListScreen
import com.jdluu.flexinsight.ui.screens.PlannerScreen
import com.jdluu.flexinsight.ui.screens.PlateRackScreen
import com.jdluu.flexinsight.ui.screens.RecoveryScreen
import com.jdluu.flexinsight.ui.screens.SettingsScreen
import com.jdluu.flexinsight.ui.screens.WorkoutDetailScreen
import com.jdluu.flexinsight.ui.viewmodel.AITrainerViewModel
import com.jdluu.flexinsight.ui.viewmodel.DashboardViewModel
import com.jdluu.flexinsight.ui.viewmodel.HistoryViewModel
import com.jdluu.flexinsight.ui.viewmodel.PRListViewModel
import com.jdluu.flexinsight.ui.viewmodel.PlannerViewModel
import com.jdluu.flexinsight.ui.viewmodel.PlateRackViewModel
import com.jdluu.flexinsight.ui.viewmodel.RecoveryViewModel
import com.jdluu.flexinsight.ui.viewmodel.WorkoutDetailViewModel

@Composable
fun FlexAppNavigation(
    navController: NavHostController,
    needsOnboarding: Boolean,
    modifier: Modifier = Modifier
) {
    // The key can be removed later from Settings; send the user back through setup when it is.
    LaunchedEffect(needsOnboarding) {
        val current = navController.currentDestination
        if (needsOnboarding && current != null && !current.hasRoute<Route.Onboarding>()) {
            navController.navigate(Route.Onboarding) {
                popUpTo(navController.graph.id) { inclusive = true }
            }
        }
    }

    // Chosen once: later changes are handled by the effect above, not by rebuilding the graph.
    val startRoute: Route = remember { if (needsOnboarding) Route.Onboarding else Route.Dashboard }

    NavHost(
        navController = navController,
        startDestination = startRoute,
        modifier = modifier
    ) {
        composable<Route.Dashboard> {
            val viewModel = hiltViewModel<DashboardViewModel>()
            DashboardScreen(
                viewModel = viewModel,
                onNavigateToWorkoutDetail = { workoutId ->
                    navController.navigate(Route.WorkoutDetail(workoutId))
                },
                onNavigateToRecovery = {
                    navController.navigate(Route.Recovery)
                },
                onNavigateToHistory = {
                    navController.navigate(Route.History)
                },
                onNavigateToAITrainer = {
                    navController.navigate(Route.AITrainer)
                },
                onNavigateToPlanner = {
                    navController.navigate(Route.Planner)
                },
                onNavigateToSettings = {
                    navController.navigate(Route.Settings)
                },
                onNavigateToPlateRack = {
                    navController.navigate(Route.PlateRack())
                }
            )
        }
        composable<Route.Recovery> {
            val viewModel = hiltViewModel<RecoveryViewModel>()
            RecoveryScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToPlanner = { navController.navigate(Route.Planner) },
                onNavigateToSettings = { navController.navigate(Route.Settings) }
            )
        }
        composable<Route.History> {
            val viewModel = hiltViewModel<HistoryViewModel>()
            HistoryScreen(
                viewModel = viewModel,
                onNavigateToWorkoutDetail = { workoutId ->
                    navController.navigate(Route.WorkoutDetail(workoutId))
                },
                onNavigateToAnalysis = {
                    navController.navigate(Route.HistoryAnalysis)
                },
                onNavigateToPRList = {
                    navController.navigate(Route.PRList)
                }
            )
        }
        composable<Route.HistoryAnalysis> { backStackEntry ->
            val parentEntry = remember(backStackEntry) {
                runCatching { navController.getBackStackEntry<Route.History>() }
                    .getOrDefault(backStackEntry)
            }
            val viewModel = hiltViewModel<HistoryViewModel>(parentEntry)
            HistoryAnalysisScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }
        composable<Route.AITrainer> {
            val viewModel = hiltViewModel<AITrainerViewModel>()
            AITrainerScreen(
                viewModel = viewModel,
                onNavigateToSettings = { navController.navigate(Route.Settings) }
            )
        }
        composable<Route.Planner> {
            val viewModel = hiltViewModel<PlannerViewModel>()
            PlannerScreen(
                viewModel = viewModel,
                onNavigateToPlateRack = {
                    navController.navigate(Route.PlateRack())
                }
            )
        }
        composable<Route.Settings> {
            SettingsScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }
        composable<Route.PRList> {
            val viewModel = hiltViewModel<PRListViewModel>()
            PRListScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToWorkoutDetail = { workoutId ->
                    navController.navigate(Route.WorkoutDetail(workoutId))
                }
            )
        }
        composable<Route.WorkoutDetail> {
            val viewModel = hiltViewModel<WorkoutDetailViewModel>()
            WorkoutDetailScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() },
                onNavigateToPlateRack = { weight, unit ->
                    navController.navigate(Route.PlateRack.prefilled(weight, unit.name))
                }
            )
        }
        composable<Route.PlateRack> {
            val viewModel = hiltViewModel<PlateRackViewModel>()
            PlateRackScreen(
                viewModel = viewModel,
                onNavigateBack = { navController.popBackStack() }
            )
        }
        composable<Route.Onboarding> {
            OnboardingScreen(onComplete = {
                navController.navigate(Route.Dashboard) {
                    popUpTo<Route.Onboarding> { inclusive = true }
                }
            })
        }
    }
}
