package com.zelvior.keyboard

import com.zelvior.keyboard.engine.MathEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MathEngineTest {

    private fun formatted(expression: String): String? =
        MathEngine.detect(expression)?.formatted

    @Test
    fun basicArithmetic() {
        assertEquals("4", formatted("2+2"))
        assertEquals("9", formatted("7+2"))
        assertEquals("6", formatted("10-4"))
        assertEquals("42", formatted("6*7"))
        assertEquals("2.5", formatted("5/2"))
        assertEquals("14", formatted("2+3*4"))
        assertEquals("20", formatted("(2+3)*4"))
        assertEquals("512", formatted("2^9"))
        assertEquals("-3", formatted("5+-8"))
    }

    @Test
    fun percentBehavesLikeACalculator() {
        assertEquals("220", formatted("200+10%"))
        assertEquals("180", formatted("200-10%"))
        assertEquals("5", formatted("50*10%"))
        assertEquals("0.5", formatted("50%"))
        assertEquals("60", formatted("20% of 300"))
    }

    @Test
    fun functionsAndConstants() {
        assertEquals("16", formatted("sqrt(256)"))
        assertEquals("1", formatted("cos(0)"))
        assertEquals("1", formatted("sin(90)"))
        assertEquals("6.28318531", formatted("2*pi"))
        assertEquals("9", formatted("abs(-9)"))
        assertEquals("1,000", formatted("900+100"))
    }

    @Test
    fun implicitMultiplication() {
        assertEquals("42", formatted("6(7)"))
        assertEquals("12", formatted("3(2+2)"))
    }

    @Test
    fun findsLongestEvaluableSuffix() {
        assertEquals("15", formatted("total is 12+3"))
        assertEquals("75", formatted("I paid 50+25 yesterday"))
        assertEquals("546", formatted("call 555-12+3"))
    }

    @Test
    fun rejectsNonExpressions() {
        assertNull(formatted("hello"))
        assertNull(formatted("just words here"))
        assertNull(formatted("42"))           // lone number: no operator
        assertNull(formatted("in 2024 I travelled")) // year alone
        assertNull(formatted("1/0"))           // division by zero
        assertNull(formatted("2+"))            // incomplete
        assertNull(formatted("sqrt("))         // incomplete
        assertNull(formatted(""))              // empty
    }

    @Test
    fun longNumbersUseGrouping() {
        assertEquals("1,234,567", formatted("1000000+234567"))
        assertTrue(MathEngine.evaluate("0.1+0.2") != null)
    }

    @Test
    fun evaluateReturnsExactValue() {
        val value = MathEngine.evaluate("2+2*3")
        assertEquals(8.0, value!!, 1e-9)
        val fifth = MathEngine.evaluate("1/3")
        assertEquals(0.3333333333333333, fifth!!, 1e-9)
    }
}
