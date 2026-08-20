package com.example.fxmusicplayer.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DevicePowerStateTest {
    @Test
    fun `screen off enables playback energy saving`() {
        assertTrue(
            DevicePowerState(
                interactive = false,
                keyguardLocked = true,
                systemPowerSaveMode = false,
            ).playbackEnergySaving,
        )
    }

    @Test
    fun `locked keyguard is recognized even with an interactive display`() {
        assertTrue(
            DevicePowerState(
                interactive = true,
                keyguardLocked = true,
                systemPowerSaveMode = false,
            ).playbackEnergySaving,
        )
    }

    @Test
    fun `system battery saver enables playback energy saving`() {
        assertTrue(
            DevicePowerState(
                interactive = true,
                keyguardLocked = false,
                systemPowerSaveMode = true,
            ).playbackEnergySaving,
        )
    }

    @Test
    fun `active unlocked screen keeps rich mode available`() {
        assertFalse(
            DevicePowerState(
                interactive = true,
                keyguardLocked = false,
                systemPowerSaveMode = false,
            ).playbackEnergySaving,
        )
    }
}
