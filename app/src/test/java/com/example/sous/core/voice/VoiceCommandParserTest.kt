package com.example.sous.core.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VoiceCommandParserTest {

    private val parser = VoiceCommandParser()

    @Test
    fun `parsePassive returns null without wake phrase`() {
        val parsed = parser.parsePassive("next step")
        assertNull(parsed)
    }

    @Test
    fun `parsePassive returns done command with wake phrase`() {
        val parsed = parser.parsePassive("hey sous done")
        assertEquals(VoiceCommand.Done, parsed?.command)
    }

    @Test
    fun `parsePassive accepts wake phrase with punctuation`() {
        val parsed = parser.parsePassive("hey, sous, done")
        assertEquals(VoiceCommand.Done, parsed?.command)
    }

    @Test
    fun `parsePassive accepts common wake phrase alias`() {
        val parsed = parser.parsePassive("hey sue next")
        assertEquals(VoiceCommand.Next, parsed?.command)
    }

    @Test
    fun `parsePassive accepts hey so alias`() {
        val parsed = parser.parsePassive("hey so done")
        assertEquals(VoiceCommand.Done, parsed?.command)
    }

    @Test
    fun `parsePassive accepts hey chef alias`() {
        val parsed = parser.parsePassive("hey chef done")
        assertEquals(VoiceCommand.Done, parsed?.command)
    }

    @Test
    fun `parsePassive accepts hey zeus alias`() {
        val parsed = parser.parsePassive("hey zeus done")
        assertEquals(VoiceCommand.Done, parsed?.command)
    }

    @Test
    fun `parsePassive accepts jesus alias`() {
        val parsed = parser.parsePassive("jesus next")
        assertEquals(VoiceCommand.Next, parsed?.command)
    }

    @Test
    fun `parseActive parses timer durations`() {
        val parsed = parser.parseActive("set a timer for 5 minutes")
        assertEquals(VoiceCommand.SetTimer(300), parsed.command)
    }

    @Test
    fun `parseActive treats question as clarification`() {
        val parsed = parser.parseActive("how small should i dice the onions")
        assertEquals(
            VoiceCommand.Clarification("how small should i dice the onions"),
            parsed.command
        )
    }
}

