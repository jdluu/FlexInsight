package com.jdluu.flexinsight.domain.ai

import org.junit.Assert.assertTrue
import org.junit.Test

class AiInstructionsTest {

    @Test
    fun `every task has a short instruction that forbids invented data and markdown`() {
        AiTask.entries.forEach { task ->
            val instruction = AiInstructions.forTask(task)
            val words = instruction.split(Regex("\\s+")).size
            assertTrue("$task instruction has $words words", words < 150)
            assertTrue(instruction.contains("Never invent"))
            assertTrue(instruction.contains("no markdown"))
        }
    }

    @Test
    fun `the coach steers training away from muscles that are still recovering`() {
        assertTrue(AiInstructions.forTask(AiTask.CHAT).contains("avoid muscle groups the data lists as still recovering"))
    }
}
