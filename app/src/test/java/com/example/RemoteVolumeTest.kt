package com.example

import com.example.media.RemoteVolumeChange
import org.junit.Assert.assertEquals
import org.junit.Test

class RemoteVolumeTest {
    @Test fun systemVolumeActionsMapToTheConfirmedPcVolume() {
        assertEquals(55, RemoteVolumeChange.Step(5).at(50))
        assertEquals(45, RemoteVolumeChange.Step(-5).at(50))
        assertEquals(100, RemoteVolumeChange.Step(5).at(98))
        assertEquals(0, RemoteVolumeChange.Step(-5).at(2))
        assertEquals(73, RemoteVolumeChange.Absolute(73).at(50))
        assertEquals(100, RemoteVolumeChange.Absolute(101).at(50))
    }
}
