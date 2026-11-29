package com.jdluu.flexinsight.domain.calc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OneRepMaxCalculatorTest {

    @Test
    fun `a single is its own max`() {
        assertEquals(140.0, OneRepMaxCalculator.epleyKg(140.0, 1)!!, 0.0)
    }

    @Test
    fun `five reps at 100 kg estimates about 116_7 kg`() {
        assertEquals(116.67, OneRepMaxCalculator.epleyKg(100.0, 5)!!, 0.01)
    }

    @Test
    fun `unloaded, empty or high-rep sets give no estimate`() {
        assertNull(OneRepMaxCalculator.epleyKg(null, 5))
        assertNull(OneRepMaxCalculator.epleyKg(0.0, 5))
        assertNull(OneRepMaxCalculator.epleyKg(100.0, 0))
        assertNull(OneRepMaxCalculator.epleyKg(100.0, null))
        assertNull(OneRepMaxCalculator.epleyKg(60.0, 20))
    }
}
