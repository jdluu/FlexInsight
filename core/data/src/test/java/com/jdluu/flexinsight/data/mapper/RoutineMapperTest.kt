package com.jdluu.flexinsight.data.mapper

import com.jdluu.flexinsight.data.api.HevyJson
import com.jdluu.flexinsight.data.model.RoutineExerciseResponse
import com.jdluu.flexinsight.data.model.RoutineFolderResponse
import com.jdluu.flexinsight.data.model.RoutineResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RoutineMapperTest {

    // region toRoutine

    @Test
    fun toRoutine_mapsBasicFields() {
        val response = RoutineResponse(
            id = "r1",
            name = "Push Day",
            exercises = null
        )

        val routine = RoutineMapper.toRoutine(response)

        assertEquals("r1", routine.id)
        assertEquals("Push Day", routine.name)
        assertEquals(0, routine.exerciseCount)
        assertNull(routine.exercises)
    }

    @Test
    fun toRoutine_countsExercisesAndParsesHevyTitle() {
        // Shape captured from GET /v1/routines: the name is "title", there is no count field.
        val response = HevyJson.decodeFromString(
            RoutineResponse.serializer(),
            """
            {"id":"r9","title":"Upper A","folder_id":12,"exercises":[
              {"index":0,"title":"Bench Press (Barbell)","exercise_template_id":"t1","sets":[]},
              {"index":1,"title":"Row","exercise_template_id":"t2","sets":[]}
            ]}
            """.trimIndent()
        )

        val routine = RoutineMapper.toRoutine(response)

        assertEquals("Upper A", routine.name)
        assertEquals(2, routine.exerciseCount)
        assertEquals(12, response.folderId)
    }

    @Test
    fun toRoutine_blankTitleFallsBackToUntitled() {
        val routine = RoutineMapper.toRoutine(RoutineResponse(id = "r0", name = null, exercises = null))

        assertEquals(RoutineMapper.UNTITLED_ROUTINE, routine.name)
    }

    @Test
    fun toRoutine_prefersApiTitleOverTemplateMapping() {
        val response = RoutineResponse(
            id = "r1",
            name = "Legs",
            exercises = listOf(
                RoutineExerciseResponse(templateId = "t1", title = "API Title")
            )
        )

        val routine = RoutineMapper.toRoutine(response, mapOf("t1" to "Mapped Title"))

        assertEquals("API Title", routine.exercises?.single()?.name)
        assertEquals("t1", routine.exercises?.single()?.templateId)
    }

    @Test
    fun toRoutine_fallsBackToTemplateMappingWhenTitleNull() {
        val response = RoutineResponse(
            id = "r2",
            name = "Pull Day",
            exercises = listOf(
                RoutineExerciseResponse(templateId = "t2", title = null)
            )
        )

        val routine = RoutineMapper.toRoutine(response, mapOf("t2" to "Mapped Name"))

        assertEquals("Mapped Name", routine.exercises?.single()?.name)
    }

    @Test
    fun toRoutine_nullExercisesStaysNull() {
        val response = RoutineResponse(id = "r3", name = "Rest", exercises = null)

        val routine = RoutineMapper.toRoutine(response, mapOf("t1" to "Unused"))

        assertNull(routine.exercises)
    }

    @Test
    fun toRoutine_defaultMappingYieldsNullExerciseNames() {
        val response = RoutineResponse(
            id = "r4",
            name = "Arms",
            exercises = listOf(RoutineExerciseResponse(templateId = "t9", title = null))
        )

        val routine = RoutineMapper.toRoutine(response)

        assertNull(routine.exercises?.single()?.name)
    }

    // endregion

    // region toRoutineExercise

    @Test
    fun toRoutineExercise_prefersApiTitle() {
        val exercise = RoutineMapper.toRoutineExercise(
            RoutineExerciseResponse(templateId = "t1", title = "Bench Press"),
            exerciseName = "Fallback"
        )

        assertEquals("t1", exercise.templateId)
        assertEquals("Bench Press", exercise.name)
    }

    @Test
    fun toRoutineExercise_usesFallbackWhenTitleNull() {
        val exercise = RoutineMapper.toRoutineExercise(
            RoutineExerciseResponse(templateId = "t1", title = null),
            exerciseName = "Fallback"
        )

        assertEquals("Fallback", exercise.name)
    }

    // endregion

    // region toRoutineFolder

    @Test
    fun toRoutineFolder_copiesFields() {
        val folder = RoutineMapper.toRoutineFolder(
            RoutineFolderResponse(id = 7, title = "Strength", index = 3, createdAt = "", updatedAt = "")
        )

        assertEquals(7, folder.id)
        assertEquals("Strength", folder.title)
        assertEquals(3, folder.index)
    }

    // region toCreateRoutineRequest

    @Test
    fun toCreateRoutineRequest_mapsDraftToNetworkPayload() {
        val draft = com.jdluu.flexinsight.domain.model.CreateRoutineDraft(
            title = "Upper A",
            folderId = 3,
            exercises = listOf(
                com.jdluu.flexinsight.domain.model.CreateRoutineExerciseDraft(
                    exerciseTemplateId = "tpl-1",
                    sets = listOf(
                        com.jdluu.flexinsight.domain.model.CreateRoutineSetDraft(
                            type = "normal",
                            weightKg = 80.0,
                            reps = 8
                        )
                    )
                )
            )
        )

        val request = RoutineMapper.toCreateRoutineRequest(draft)

        assertEquals("Upper A", request.routine.title)
        assertEquals(3, request.routine.folderId)
        assertEquals("tpl-1", request.routine.exercises.single().exerciseTemplateId)
        assertEquals(80.0, request.routine.exercises.single().sets.single().weightKg!!, 0.0)
        assertEquals(8, request.routine.exercises.single().sets.single().reps)
    }

    // endregion
}
