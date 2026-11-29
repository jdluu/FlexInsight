package com.jdluu.flexinsight.domain.usecase

import org.junit.Assert.assertNull
import com.jdluu.flexinsight.domain.health.HealthConnectDataSource
import com.jdluu.flexinsight.domain.health.HealthConnectSnapshot
import com.jdluu.flexinsight.domain.model.WeeklyGoalProgress
import com.jdluu.flexinsight.fakes.FakeStatsRepository
import com.jdluu.flexinsight.fakes.TestDefaults
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import java.util.Locale

class CalculateTrainingLoadUseCaseTest {

    private lateinit var statsRepo: FakeStatsRepository
    private val healthRepo = mockk<HealthConnectDataSource>()

    private val originalLocale = Locale.getDefault()

    @Before
    fun setUp() {
        statsRepo = FakeStatsRepository()
        Locale.setDefault(Locale.US)
    }

    @After
    fun tearDown() {
        Locale.setDefault(originalLocale)
    }

    private fun snapshot(
        sleepHours: Double? = null,
        restingHr: Long? = null,
        steps: Long? = null,
        cardioSessions: Int = 0
    ): HealthConnectSnapshot {
        val snap = HealthConnectSnapshot(
            isAvailable = true,
            isPermissionGranted = true,
            sleepHoursLastNight = sleepHours,
            restingHeartRateBpm = restingHr,
            stepsToday = steps,
            cardioSessionsThisWeek = cardioSessions
        )
        coEvery { healthRepo.readSnapshot() } returns snap
        return snap
    }

    // ---- Hevy volume score ----

    @Test
    fun `volume score derived from weekly goal completion`() = runTest {
        statsRepo.goalToReturn = WeeklyGoalProgress(completed = 4, target = 4, status = "On Track")
        snapshot()

        val result = CalculateTrainingLoadUseCase(statsRepo, healthRepo)()

        assertEquals(100, result.hevyVolumeScore)
    }

    @Test
    fun `volume score truncates fractional percentage`() = runTest {
        // 2/3 of goal = 66.67%, integer division via toInt() truncates to 66
        statsRepo.goalToReturn = WeeklyGoalProgress(completed = 2, target = 3, status = "Behind")
        snapshot()

        assertEquals(66, CalculateTrainingLoadUseCase(statsRepo, healthRepo)().hevyVolumeScore)
    }

    @Test
    fun `volume score coerced to 100 when goal exceeded`() = runTest {
        statsRepo.goalToReturn = WeeklyGoalProgress(completed = 10, target = 5, status = "On Track")
        snapshot()

        assertEquals(100, CalculateTrainingLoadUseCase(statsRepo, healthRepo)().hevyVolumeScore)
    }

    @Test
    fun `volume score coerced to 0 when nothing completed`() = runTest {
        statsRepo.goalToReturn = WeeklyGoalProgress(completed = 0, target = 5, status = "Behind")
        snapshot()

        assertEquals(0, CalculateTrainingLoadUseCase(statsRepo, healthRepo)().hevyVolumeScore)
    }

    @Test
    fun `zero target goal skips goal branch and uses workout count fallback`() = runTest {
        // NOTE: possibly unintended - a configured goal with target == 0 silently falls through
        statsRepo.goalToReturn = WeeklyGoalProgress(completed = 0, target = 0, status = "Behind")
        statsRepo.statsToReturn = TestDefaults.emptyStats.copy(totalWorkouts = 3)
        snapshot()

        assertEquals(65, CalculateTrainingLoadUseCase(statsRepo, healthRepo)().hevyVolumeScore)
    }

    @Test
    fun `goal failure with existing workouts yields default 65`() = runTest {
        statsRepo.goalError = IllegalStateException("db closed")
        statsRepo.statsToReturn = TestDefaults.emptyStats.copy(totalWorkouts = 1)
        snapshot()

        assertEquals(65, CalculateTrainingLoadUseCase(statsRepo, healthRepo)().hevyVolumeScore)
    }

    @Test
    fun `stats and goal failures yield floor score of 30`() = runTest {
        statsRepo.goalError = IllegalStateException("db closed")
        statsRepo.statsError = IllegalStateException("db closed")
        snapshot()

        assertEquals(30, CalculateTrainingLoadUseCase(statsRepo, healthRepo)().hevyVolumeScore)
    }

    // ---- Cardio score ----

    @Test
    fun `cardio score is 15 points per session`() = runTest {
        statsRepo.goalToReturn = WeeklyGoalProgress(0, 5, "Behind")
        snapshot(cardioSessions = 4)

        assertEquals(60, CalculateTrainingLoadUseCase(statsRepo, healthRepo)().cardioScore)
    }

    @Test
    fun `cardio score capped at 100`() = runTest {
        // NOTE: possibly unintended - 7 sessions would naively be 105; capped at 100
        snapshot(cardioSessions = 7)

        assertEquals(100, CalculateTrainingLoadUseCase(statsRepo, healthRepo)().cardioScore)
    }

    @Test
    fun `no cardio sessions scores zero`() = runTest {
        snapshot(cardioSessions = 0)

        assertEquals(0, CalculateTrainingLoadUseCase(statsRepo, healthRepo)().cardioScore)
    }

    // ---- Sleep score bands ----

    @Test
    fun `missing sleep data has no score instead of a neutral 50`() = runTest {
        snapshot(sleepHours = null)

        assertNull(CalculateTrainingLoadUseCase(statsRepo, healthRepo)().sleepScore)
    }

    @Test
    fun `cardio is unknown, not zero, without Health Connect permission`() = runTest {
        coEvery { healthRepo.readSnapshot() } returns HealthConnectSnapshot(isAvailable = true, isPermissionGranted = false)

        assertNull(CalculateTrainingLoadUseCase(statsRepo, healthRepo)().cardioScore)
    }

    @Test
    fun `sleep of exactly 7 hours scores 90`() = runTest {
        snapshot(sleepHours = 7.0)

        assertEquals(90, CalculateTrainingLoadUseCase(statsRepo, healthRepo)().sleepScore)
    }

    @Test
    fun `sleep between 6 and 7 hours scores 70`() = runTest {
        snapshot(sleepHours = 6.5)

        assertEquals(70, CalculateTrainingLoadUseCase(statsRepo, healthRepo)().sleepScore)
    }

    @Test
    fun `sleep of exactly 6 hours scores 70 at band lower bound`() = runTest {
        snapshot(sleepHours = 6.0)

        assertEquals(70, CalculateTrainingLoadUseCase(statsRepo, healthRepo)().sleepScore)
    }

    @Test
    fun `sleep between 5 and 6 hours scores 50`() = runTest {
        snapshot(sleepHours = 5.5)

        assertEquals(50, CalculateTrainingLoadUseCase(statsRepo, healthRepo)().sleepScore)
    }

    @Test
    fun `sleep below 5 hours scores 25`() = runTest {
        snapshot(sleepHours = 4.99)

        assertEquals(25, CalculateTrainingLoadUseCase(statsRepo, healthRepo)().sleepScore)
    }

    // ---- Overall score and label ----

    @Test
    fun `high load label at 80 or above`() = runTest {
        statsRepo.goalToReturn = WeeklyGoalProgress(4, 4, "On Track")
        snapshot(sleepHours = 8.0, cardioSessions = 4) // 100*0.5 + 60*0.2 + 90*0.3 = 89

        val result = CalculateTrainingLoadUseCase(statsRepo, healthRepo)()

        assertEquals(89, result.overall)
        assertEquals("High load", result.label)
    }

    @Test
    fun `moderate load label between 55 and 79`() = runTest {
        statsRepo.goalError = IllegalStateException("no goal")
        statsRepo.statsToReturn = TestDefaults.emptyStats.copy(totalWorkouts = 3) // volume 65
        snapshot(sleepHours = 6.5, cardioSessions = 1) // 65*0.5 + 15*0.2 + 70*0.3 = 56.5 -> 56

        val result = CalculateTrainingLoadUseCase(statsRepo, healthRepo)()

        assertEquals(56, result.overall)
        assertEquals("Moderate load", result.label)
    }

    @Test
    fun `recovery focus label below 55`() = runTest {
        statsRepo.goalError = IllegalStateException("no goal")
        statsRepo.statsError = IllegalStateException("no stats") // volume 30
        snapshot() // cardio 0 (permission granted), sleep missing
        // (30*0.5 + 0*0.2) / 0.7 = 21.4 -> 21

        val result = CalculateTrainingLoadUseCase(statsRepo, healthRepo)()

        assertEquals(21, result.overall)
        assertEquals("Recovery focus", result.label)
    }

    @Test
    fun `overall stays recovery focused just under moderate threshold`() = runTest {
        statsRepo.goalError = IllegalStateException("no goal")
        statsRepo.statsError = IllegalStateException("no stats") // volume 30
        snapshot(cardioSessions = 7) // cardio capped 100, no sleep -> (30*0.5 + 100*0.2) / 0.7 = 50

        val result = CalculateTrainingLoadUseCase(statsRepo, healthRepo)()

        assertEquals(50, result.overall)
        assertEquals("Recovery focus", result.label)
    }

    // ---- Detail string ----

    @Test
    fun `detail omits health parts when snapshot has no data`() = runTest {
        statsRepo.goalError = IllegalStateException("no goal")
        statsRepo.statsToReturn = TestDefaults.emptyStats.copy(totalWorkouts = 2)
        snapshot() // all fields null/zero -> hasData false

        assertEquals(
            "Hevy volume 65/100",
            CalculateTrainingLoadUseCase(statsRepo, healthRepo)().detail
        )
    }

    @Test
    fun `detail includes sleep steps and cardio when present`() = runTest {
        statsRepo.goalToReturn = WeeklyGoalProgress(3, 5, "Behind") // volume 60
        snapshot(sleepHours = 7.5, steps = 5000L, cardioSessions = 2)

        assertEquals(
            "Hevy volume 60/100, sleep 7.5h, steps 5000, 2 cardio sessions",
            CalculateTrainingLoadUseCase(statsRepo, healthRepo)().detail
        )
    }

    @Test
    fun `detail ignores resting heart rate presence`() = runTest {
        // hasData becomes true via restingHr alone, but detail never mentions it
        // NOTE: possibly unintended - resting HR counts as "has data" yet never appears in detail
        statsRepo.goalError = IllegalStateException("no goal")
        statsRepo.statsToReturn = TestDefaults.emptyStats.copy(totalWorkouts = 1)
        snapshot(restingHr = 58L)

        assertEquals(
            "Hevy volume 65/100",
            CalculateTrainingLoadUseCase(statsRepo, healthRepo)().detail
        )
    }

    @Test
    fun `detail omits cardio segment when zero sessions`() = runTest {
        statsRepo.goalToReturn = WeeklyGoalProgress(1, 5, "Behind") // volume 20
        snapshot(sleepHours = 8.0, steps = 12000L, cardioSessions = 0)

        assertEquals(
            "Hevy volume 20/100, sleep 8.0h, steps 12000",
            CalculateTrainingLoadUseCase(statsRepo, healthRepo)().detail
        )
    }

    // ---- Error propagation asymmetry ----

    @Test
    fun `health snapshot failure is not caught and propagates`() {
        // Unlike the StatsQueryRepository calls, readSnapshot() is not wrapped in runCatching
        coEvery { healthRepo.readSnapshot() } throws RuntimeException("provider crashed")

        assertThrows(RuntimeException::class.java) {
            kotlinx.coroutines.runBlocking {
                CalculateTrainingLoadUseCase(statsRepo, healthRepo)()
            }
        }
    }
}
