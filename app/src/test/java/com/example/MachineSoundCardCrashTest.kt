package com.example

import com.example.model.AudioAdapter
import com.example.model.Machine
import com.example.model.VmConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression tests for the previously reported NullPointerException in `Machine.getSoundCard()`.
 */
class MachineSoundCardCrashTest {

    @Test
    fun `safeGetSoundCard handles null Machine without throwing`() {
        assertEquals("none", Machine.safeGetSoundCard(null))
    }

    @Test
    fun `Machine getSoundCard handles null backing string safely`() {
        val machine = Machine(
            id = 1L,
            name = "Test VM",
            soundCardBacking = null,
            audioAdapter = AudioAdapter.NONE,
            isAudioBackendAvailable = true,
        )
        assertEquals("none", machine.getSoundCard())
        assertFalse(machine.hasActiveSoundCard())
    }

    @Test
    fun `Machine getSoundCard falls back to none when host audio backend is unavailable`() {
        val config = VmConfig(audioAdapter = AudioAdapter.INTEL_HDA)
        val machine = config.toMachine(audioAvailable = false)
        assertEquals("none", machine.getSoundCard())
        assertFalse(machine.hasActiveSoundCard())
    }

    @Test
    fun `Machine fromConfig null returns safe uninitialized Machine`() {
        val machine = Machine.fromConfig(null, audioAvailable = true)
        assertEquals("none", machine.getSoundCard())
        assertFalse(machine.hasActiveSoundCard())
    }

    @Test
    fun `Machine getSoundCard returns configured adapter when available`() {
        val config = VmConfig(audioAdapter = AudioAdapter.INTEL_HDA)
        val machine = config.toMachine(audioAvailable = true)
        assertEquals("hda", machine.getSoundCard())
        assertTrue(machine.hasActiveSoundCard())
    }
}
