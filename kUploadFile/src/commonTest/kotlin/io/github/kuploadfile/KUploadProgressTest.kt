package io.github.kuploadfile

import io.github.kuploadfile.internal.withProgress
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class KUploadProgressTest {
    @Test
    fun percentFromBytes() {
        assertEquals(50, KUploadProgress(50, 100).percent)
        assertEquals(0.25f, KUploadProgress(1, 4).fraction)
    }

    @Test
    fun unknownTotalHasNoPercent() {
        assertNull(KUploadProgress(10, null).percent)
        assertNull(KUploadProgress(10, 0).percent)
    }

    @Test
    fun percentNeverGoesAbove100() {
        assertEquals(100, KUploadProgress(150, 100).percent)
    }

    @Test
    fun lastProgressIsAlways100PercentOnSuccess() = runTest {
        val seen = mutableListOf<KUploadProgress>()
        val result = withProgress({ seen += it }) { reporter ->
            reporter.report(10, 100)
            reporter.report(90, 100) // the platform's last event may stop short of the end
            "done"
        }
        assertEquals("done", result)
        assertEquals(KUploadProgress(100, 100), seen.last())
    }
}
