package com.jdluu.flexinsight.data.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CreatedRoutineTest {

    @Test
    fun `reads the id from each shape Hevy might send`() {
        assertEquals("r1", CreatedRoutine.idFrom("""{"id":"r1","title":"Upper A"}"""))
        assertEquals("r2", CreatedRoutine.idFrom("""{"routine":{"id":"r2","title":"Upper A"}}"""))
        assertEquals("r3", CreatedRoutine.idFrom("""{"routine":[{"id":"r3","title":"Upper A"}]}"""))
    }

    @Test
    fun `an unreadable body yields no id instead of an error`() {
        assertNull(CreatedRoutine.idFrom(null))
        assertNull(CreatedRoutine.idFrom(""))
        assertNull(CreatedRoutine.idFrom("Created"))
        assertNull(CreatedRoutine.idFrom("""{"routine":[]}"""))
        assertNull(CreatedRoutine.idFrom("""{"id":null}"""))
    }
}
