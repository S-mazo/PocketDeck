package com.example

import com.example.media.positionAt
import com.example.model.MediaTimeline
import org.junit.Assert.assertEquals
import org.junit.Test

class RemotePlaybackTimelineTest {
    private val line = MediaTimeline(10_000, 120_000, 100_000, 1_250, true)

    @Test fun playingUsesPcSampleClockAndRate() {
        assertEquals(12_500L, line.positionAt(102_000, true))
        assertEquals(10_000L, line.positionAt(99_000, true))
    }

    @Test fun pausedStaysFixedAndPlaybackCannotPassTheEnd() {
        assertEquals(10_000L, line.positionAt(102_000, false))
        assertEquals(120_000L, line.positionAt(1_000_000, true))
        assertEquals(10_000L, line.copy(updatedAtMs = null).positionAt(102_000, true))
    }
}
