package com.beatly.app.core.player

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class IntroStartTest {
    @Test fun startsAtSavedPointOnlyAtBeginning() {
        assertTrue(shouldStartAtMark(12_345, 180_000, 0))
        assertTrue(shouldStartAtMark(12_345, 180_000, 22))
        assertFalse(shouldStartAtMark(12_345, 180_000, 5_000))
        assertFalse(shouldStartAtMark(12_345, 180_000, 60_000))
    }

    @Test fun ignoresOutOfRangeMarksAndUnknownDurations() {
        assertFalse(shouldStartAtMark(12_345, 12_500, 0))
        assertFalse(shouldStartAtMark(12_345, -1, 0))
        assertFalse(shouldStartAtMark(0, 180_000, 0))
    }
}
