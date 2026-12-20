package com.jdluu.flexinsight.domain.usecase

import com.jdluu.flexinsight.domain.ai.AiTask
import com.jdluu.flexinsight.core.errors.ApiError
import com.jdluu.flexinsight.core.errors.Result
import com.jdluu.flexinsight.domain.ai.AiContextProvider
import com.jdluu.flexinsight.domain.ai.AiContextSnapshot
import com.jdluu.flexinsight.domain.health.HealthConnectDataSource
import com.jdluu.flexinsight.domain.health.HealthConnectSnapshot
import com.jdluu.flexinsight.domain.model.PRDetails
import com.jdluu.flexinsight.domain.model.WeeklyGoalProgress
import com.jdluu.flexinsight.domain.model.WorkoutStats
import com.jdluu.flexinsight.fakes.FakeFlexAIClient
import com.jdluu.flexinsight.fakes.FakeStatsRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class ExportCoachReportUseCaseTest {

    private val statsRepo = FakeStatsRepository()
    private val aiClient = FakeFlexAIClient()
    private val accessor = mockk<AiContextProvider>()
    private val healthRepo = mockk<HealthConnectDataSource>()
    private val originalLocale = Locale.getDefault()

    @Before
    fun setUp() {
        Locale.setDefault(Locale.US)
        coEvery { healthRepo.readSnapshot() } returns HealthConnectSnapshot()
        coEvery { accessor.buildContext(any()) } returns AiContextSnapshot(
            text = "AI CONTEXT",
            hasWorkoutData = true,
            hasApiKey = true,
            workoutCount = 5
        )
    }

    @After
    fun tearDown() {
        Locale.setDefault(originalLocale)
    }

    private fun useCase(): ExportCoachReportUseCase {
        val load = CalculateTrainingLoadUseCase(statsRepo, healthRepo)
        val context = BuildAiContextUseCase(accessor)
        return ExportCoachReportUseCase(statsRepo, context, aiClient, load)
    }

    private fun today(): String =
        LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.getDefault()))

    @Test
    fun `full report includes summary load prs and ai notes sections`() = runTest {
        statsRepo.statsToReturn = WorkoutStats(
            totalWorkouts = 12, totalVolume = 1200.0, averageVolume = 100.0,
            totalSets = 120, totalDuration = 600L, averageDuration = 50L,
            bestWeekVolume = 800.0, bestWeekDate = null
        )
        statsRepo.goalToReturn = WeeklyGoalProgress(completed = 3, target = 5, status = "Behind")
        statsRepo.prsToReturn = listOf(
            PRDetails("Bench Press", 1700000000000L, "Chest", 100.0, "w1", "s1")
        )
        aiClient.available = true
        aiClient.response = Result.Success("Great week!")

        val report = useCase()()

        val expected =
            "# FlexInsight Weekly Coach Report\n" +
                "Generated: ${today()}\n" +
                "\n" +
                "## Summary\n" +
                "- Total workouts: 12\n" +
                "- Total volume: 1200 kg\n" +
                "\n" +
                "## Training load\n" +
                "- Overall: 60/100 (Moderate load)\n" + // volume only: no Health Connect data to blend in
                "- Hevy volume 60/100\n" +
                "\n" +
                "## Recent PRs\n" +
                "- Bench Press: 100.0 kg\n" +
                "\n" +
                "## AI Coach Notes\n" +
                "Great week!\n"
        assertEquals(expected, report)
        // PR query uses a hard limit of 10
        assertEquals(listOf(10), statsRepo.requestedPrLimits)
    }

    @Test
    fun `stats failure omits summary section only`() = runTest {
        statsRepo.statsError = IllegalStateException("db down")
        statsRepo.goalToReturn = WeeklyGoalProgress(0, 5, "Behind")

        val report = useCase()()

        assertTrue(!report.contains("## Summary"))
        assertTrue(report.contains("## Training load"))
    }

    @Test
    fun `no PRs omits PR section`() = runTest {
        statsRepo.prsToReturn = emptyList()
        statsRepo.goalToReturn = WeeklyGoalProgress(0, 5, "Behind")

        val report = useCase()()

        assertTrue(!report.contains("## Recent PRs"))
    }

    @Test
    fun `ai unavailable skips notes section entirely`() = runTest {
        statsRepo.goalToReturn = WeeklyGoalProgress(0, 5, "Behind")
        aiClient.available = false

        val report = useCase()()

        assertTrue(!report.contains("## AI Coach Notes"))
        // NOTE: possibly unintended - AI context is still built even when the model is unavailable
        coVerify(exactly = 1) { accessor.buildContext(null) }
    }

    @Test
    fun `ai error renders generic unavailable line without leaking raw error message`() = runTest {
        statsRepo.goalToReturn = WeeklyGoalProgress(0, 5, "Behind")
        aiClient.available = true
        aiClient.response = Result.Error(ApiError.Unknown("secret-sql-table / internal stack"))

        val report = useCase()()

        assertTrue(report.contains("## AI Coach Notes\nUnavailable"))
        assertTrue(!report.contains("secret-sql-table"))
        assertTrue(!report.contains("internal stack"))
    }

    @Test
    fun `ai prompt embeds context and coaching instruction`() = runTest {
        statsRepo.goalToReturn = WeeklyGoalProgress(0, 5, "Behind")
        aiClient.available = true

        useCase()()

        val prompt = aiClient.sentPrompts.single()
        assertEquals(AiTask.REPORT, prompt.task)
        assertEquals("AI CONTEXT", prompt.context)
        assertTrue(prompt.text.startsWith("## Task\nWrite this week's coaching summary in 3 paragraphs"))
    }
}
