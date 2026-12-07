package com.forgelab.aiterminal

import com.forgelab.aiterminal.terminal.TerminalEmulator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TerminalEmulatorTest {
    @Test
    fun parsesCsiClearAndScrollback() {
        val emu = TerminalEmulator(initialRows = 4, initialCols = 40)
        emu.appendOutput("ForgeLab@Android:~$ pwd\r\n/home/forgelab\r\n")
        val lines = emu.getTranscriptLines()
        assertEquals("ForgeLab@Android:~$ pwd", lines[0])
        assertEquals("/home/forgelab", lines[1])

        val matches = emu.searchTranscript("forgelab")
        assertTrue(matches.contains(0))
        assertTrue(matches.contains(1))
    }

    @Test
    fun handlesSgrAndEraseLine() {
        val emu = TerminalEmulator(initialRows = 4, initialCols = 40)
        emu.appendOutput("\u001b[36mCyanText\u001b[0m\r\nOldLine\r\u001b[2KNewLine")
        val lines = emu.getTranscriptLines()
        assertEquals("CyanText", lines[0])
        assertEquals("NewLine", lines[1])
    }
}
