package com.jdluu.flexinsight.domain.ai

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PromptBudgetTest {

    /** One token per character keeps the arithmetic readable. */
    private val countChars: suspend (AiPrompt) -> Int = { p ->
        p.text.length + (p.context?.length ?: 0) + p.history.sumOf { it.text.length }
    }

    private fun turns(vararg texts: String) = texts.mapIndexed { i, t ->
        AiTurn(if (i % 2 == 0) AiTurn.Role.USER else AiTurn.Role.MODEL, t)
    }

    @Test
    fun `a prompt under the limit is returned unchanged`() = runTest {
        val prompt = AiPrompt(text = "q", context = "ctx", history = turns("a", "b"))
        assertSame(prompt, PromptBudget.fit(prompt, tokenLimit = 100, countTokens = countChars))
    }

    @Test
    fun `oldest turns are dropped in question and answer pairs first`() = runTest {
        val prompt = AiPrompt(
            text = "q",
            context = "c".repeat(10),
            history = turns("1".repeat(20), "2".repeat(20), "3", "4")
        )
        val fitted = PromptBudget.fit(prompt, tokenLimit = 20, countTokens = countChars)!!
        assertEquals(turns("3", "4"), fitted.history)
        assertEquals(prompt.context, fitted.context)
    }

    @Test
    fun `context is shortened once history is gone, and the question is kept whole`() = runTest {
        val question = "what about my squat?"
        val prompt = AiPrompt(text = question, context = "x".repeat(2_000), history = turns("a", "b"))

        val fitted = PromptBudget.fit(prompt, tokenLimit = 500, countTokens = countChars)!!

        assertTrue(fitted.history.isEmpty())
        assertEquals(question, fitted.text)
        assertTrue(fitted.context!!.endsWith(PromptBudget.TRUNCATION_MARK))
        assertTrue(countChars(fitted) <= 500)
    }

    @Test
    fun `null when the question alone is over the limit`() = runTest {
        val prompt = AiPrompt(text = "q".repeat(50), context = "c".repeat(50))
        assertNull(PromptBudget.fit(prompt, tokenLimit = 10, countTokens = countChars))
    }
}
