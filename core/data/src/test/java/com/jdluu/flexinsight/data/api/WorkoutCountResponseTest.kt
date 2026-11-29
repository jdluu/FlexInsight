package com.jdluu.flexinsight.data.api

import org.junit.Assert.assertEquals
import org.junit.Test

class WorkoutCountResponseTest {

    @Test
    fun `parses workout_count field from Hevy API JSON`() {
        val json = """{"workout_count": 342}"""
        val response = HevyJson.decodeFromString(WorkoutCountResponse.serializer(), json)
        assertEquals(342, response.workoutCount)
    }
}
