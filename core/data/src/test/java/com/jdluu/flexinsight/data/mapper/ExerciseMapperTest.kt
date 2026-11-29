package com.jdluu.flexinsight.data.mapper

import com.jdluu.flexinsight.data.api.HevyJson
import com.jdluu.flexinsight.data.model.ExerciseHistoryResponse
import com.jdluu.flexinsight.data.model.ExerciseTemplateResponse
import com.jdluu.flexinsight.data.model.PaginatedExerciseTemplatesResponse
import com.jdluu.flexinsight.data.model.PaginatedRoutineFolderResponse
import com.jdluu.flexinsight.domain.model.MuscleGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Payloads below follow the shapes the live Hevy API returned in November 2026. */
class ExerciseMapperTest {

    @Test
    fun `template muscle group comes from primary_muscle_group`() {
        val page = HevyJson.decodeFromString(
            PaginatedExerciseTemplatesResponse.serializer(),
            """{"page":1,"page_count":230,"exercise_templates":[
                {"id":"D04AC939","title":"Squat (Barbell)","type":"weight_reps",
                 "primary_muscle_group":"quadriceps","secondary_muscle_groups":["glutes"],
                 "equipment":"barbell","is_custom":false}]}"""
        )

        val template = ExerciseMapper.toExerciseTemplate(page.exerciseTemplates!!.single())

        assertEquals("Squat (Barbell)", template.name)
        assertEquals(MuscleGroup.LEGS.displayName, template.muscleGroup)
    }

    @Test
    fun `templates without a clear group fall back to the exercise name`() {
        val template = ExerciseMapper.toExerciseTemplate(
            ExerciseTemplateResponse(id = "tpl-2", title = "Burpee", muscleGroup = "full_body")
        )

        assertNull(template.muscleGroup)
    }

    @Test
    fun `hevy muscle names map onto the seven app groups`() {
        mapOf(
            "lats" to MuscleGroup.BACK,
            "upper_back" to MuscleGroup.BACK,
            "traps" to MuscleGroup.BACK,
            "forearms" to MuscleGroup.ARMS,
            "abductors" to MuscleGroup.LEGS,
            "adductors" to MuscleGroup.LEGS,
            "abdominals" to MuscleGroup.CORE,
            "Shoulders" to MuscleGroup.SHOULDERS
        ).forEach { (hevy, expected) ->
            assertEquals(hevy, expected, HevyMuscleGroups.toMuscleGroup(hevy))
        }
        assertNull(HevyMuscleGroups.toMuscleGroup("other"))
        assertNull(HevyMuscleGroups.toMuscleGroup(null))
    }

    @Test
    fun `exercise history groups set rows into workouts, newest first, without warm-ups`() {
        val response = HevyJson.decodeFromString(
            ExerciseHistoryResponse.serializer(),
            """{"exercise_history":[
              ${historyRow("w2", "Lower A", "2026-11-28T18:36:32+00:00", 60.0, 5, "warmup")},
              ${historyRow("w2", "Lower A", "2026-11-28T18:36:32+00:00", 140.0, 5, "normal")},
              ${historyRow("w2", "Lower A", "2026-11-28T18:36:32+00:00", 150.0, 3, "failure")},
              ${historyRow("w1", "Lower B", "2026-11-21T18:00:00+00:00", 130.0, 5, "normal")}
            ]}"""
        )

        val history = ExerciseMapper.toExerciseHistory("C6272009", response)

        assertEquals("C6272009", history.exerciseId)
        assertEquals(listOf("w2", "w1"), history.history.map { it.workoutId })
        val latest = history.history.first()
        assertEquals("Lower A", latest.name)
        assertEquals("2026-11-28T18:36:32+00:00", latest.date)
        assertEquals(listOf(140.0, 150.0), latest.sets!!.map { it.weightKg })
        assertEquals(140.0 * 5 + 150.0 * 3, latest.volume!!, 0.001)
        assertEquals(165.0, latest.oneRepMax!!, 0.01) // 150 × (1 + 3/30) beats 140 × (1 + 5/30)
    }

    @Test
    fun `routine folders are read from routine_folders`() {
        val page = HevyJson.decodeFromString(
            PaginatedRoutineFolderResponse.serializer(),
            """{"page":1,"page_count":1,"routine_folders":[{"id":1473149,"index":1,
                "title":"5 Day Split","updated_at":"2025-08-25T23:35:19.685Z",
                "created_at":"2025-08-25T23:30:27.763Z"}]}"""
        )

        assertEquals(1, page.pageCount)
        assertEquals("5 Day Split", page.folders!!.single().title)
    }

    private fun historyRow(
        workoutId: String,
        title: String,
        start: String,
        weightKg: Double,
        reps: Int,
        type: String
    ) = """{"workout_id":"$workoutId","workout_title":"$title","workout_start_time":"$start",
        "workout_end_time":"$start","exercise_template_id":"C6272009","weight_kg":$weightKg,
        "reps":$reps,"distance_meters":null,"duration_seconds":null,"rpe":8,
        "custom_metric":null,"set_type":"$type"}"""
}
