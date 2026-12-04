package dev.rjm.dosething

import dev.rjm.dosething.web.StatsServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StatsServerTokenTest {

    @Test
    fun `tokens are 32 lowercase hex characters`() {
        val token = StatsServer.newToken()
        assertEquals(32, token.length)
        assertTrue(token.all { it in '0'..'9' || it in 'a'..'f' })
    }

    @Test
    fun `tokens do not repeat`() {
        val tokens = (1..32).map { StatsServer.newToken() }.toSet()
        assertEquals(32, tokens.size)
    }
}
