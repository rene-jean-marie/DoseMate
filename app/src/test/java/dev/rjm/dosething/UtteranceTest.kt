package dev.rjm.dosething

import dev.rjm.dosething.model.Substance
import dev.rjm.dosething.speech.UtteranceParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UtteranceTest {

    @Test
    fun `same again carries no amount`() {
        val heard = UtteranceParser.parse("same again")
        assertTrue(heard.repeat)
        assertNull(heard.amount)
        assertNull(heard.substance)
    }

    @Test
    fun `another one point two is a repeat of 1_2`() {
        val heard = UtteranceParser.parse("another one point two")
        assertTrue(heard.repeat)
        assertEquals(1.2, heard.amount!!, 0.0001)
    }

    @Test
    fun `one five reads as 1_5`() {
        val heard = UtteranceParser.parse("one five")
        assertEquals(1.5, heard.amount!!, 0.0001)
    }

    @Test
    fun `digits run together read as 1_2`() {
        val heard = UtteranceParser.parse("1.2")
        assertEquals(1.2, heard.amount!!, 0.0001)
        assertFalse(heard.repeat)
    }

    @Test
    fun `decimal digits without a whole part`() {
        val heard = UtteranceParser.parse("point five")
        assertEquals(0.5, heard.amount!!, 0.0001)
    }

    @Test
    fun `meth point oh five names the substance and 0_05`() {
        val heard = UtteranceParser.parse("meth point oh five")
        assertEquals(Substance.METH, heard.substance)
        assertEquals(0.05, heard.amount!!, 0.00001)
    }

    @Test
    fun `gbl point eight`() {
        val heard = UtteranceParser.parse("GBL, 0.8")
        assertEquals(Substance.GBL, heard.substance)
        assertEquals(0.8, heard.amount!!, 0.0001)
    }

    @Test
    fun `bare number is an amount`() {
        val heard = UtteranceParser.parse("2")
        assertEquals(2.0, heard.amount!!, 0.0001)
    }

    @Test
    fun `spoken whole number`() {
        val heard = UtteranceParser.parse("twelve")
        assertEquals(12.0, heard.amount!!, 0.0001)
    }

    @Test
    fun `noise parses empty`() {
        val heard = UtteranceParser.parse("umm let me think")
        assertNull(heard.amount)
        assertFalse(heard.repeat)
        assertNull(heard.substance)
    }

    @Test
    fun `blank parses empty`() {
        val heard = UtteranceParser.parse("  ")
        assertNull(heard.amount)
        assertNull(heard.substance)
    }
}
