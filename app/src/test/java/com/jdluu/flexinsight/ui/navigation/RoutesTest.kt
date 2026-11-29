package com.jdluu.flexinsight.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Test

class RoutesTest {

    @Test
    fun `plate rack prefill keeps a real load and drops empty values`() {
        assertEquals(Route.PlateRack("102.5", "KG"), Route.PlateRack.prefilled(102.5, "KG"))
        assertEquals(Route.PlateRack(), Route.PlateRack.prefilled(0.0, " "))
        assertEquals(Route.PlateRack(), Route.PlateRack.prefilled(null, null))
    }

    @Test
    fun `the bottom bar tabs are today, history, planner and coach`() {
        assertEquals(
            listOf(Route.Dashboard, Route.History, Route.Planner, Route.AITrainer),
            TopLevelRoutes
        )
    }
}
