package com.jdluu.flexinsight.data.preferences

import org.junit.Assert.assertEquals
import org.junit.Test

class NewWorkoutsToAnnounceTest {

    @Test
    fun `the first sync announces nothing, since onboarding reports the history`() {
        assertEquals(0, newWorkoutsToAnnounce(previousCount = null, currentCount = 347))
    }

    @Test
    fun `later syncs announce only what was added`() {
        assertEquals(2, newWorkoutsToAnnounce(previousCount = 347, currentCount = 349))
        assertEquals(0, newWorkoutsToAnnounce(previousCount = 349, currentCount = 349))
    }

    @Test
    fun `a smaller count after deletions announces nothing`() {
        assertEquals(0, newWorkoutsToAnnounce(previousCount = 349, currentCount = 348))
    }
}
