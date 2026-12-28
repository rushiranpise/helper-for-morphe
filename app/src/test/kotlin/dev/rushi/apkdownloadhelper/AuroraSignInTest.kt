package dev.rushi.apkdownloadhelper

import dev.rushi.apkdownloadhelper.download.sourceFailureMessage
import dev.rushi.apkdownloadhelper.sources.*
import dev.rushi.apkdownloadhelper.ui.model.DownloadSource
import dev.rushi.apkdownloadhelper.ui.model.FastModeNoMatchOutcome
import dev.rushi.apkdownloadhelper.ui.model.fastModeNoMatchSummary
import dev.rushi.apkdownloadhelper.ui.model.selectFastModeNoMatchOutcome

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuroraSignInTest {

    @Test
    fun fastModeSummary_doesNotClaimNoSourceHasTheBuildWhenSomeLookupsFailed() {
        assertEquals(
            FastModeNoMatchOutcome.NONE_FOUND,
            selectFastModeNoMatchOutcome(anyLookupCompleted = true, anyLookupFailed = false)
        )
        assertEquals(
            FastModeNoMatchOutcome.PARTIAL_FAILED,
            selectFastModeNoMatchOutcome(anyLookupCompleted = true, anyLookupFailed = true)
        )
        assertEquals(
            FastModeNoMatchOutcome.ALL_FAILED,
            selectFastModeNoMatchOutcome(anyLookupCompleted = false, anyLookupFailed = true)
        )
        assertEquals(
            FastModeNoMatchOutcome.NONE_CHECKED,
            selectFastModeNoMatchOutcome(anyLookupCompleted = false, anyLookupFailed = false)
        )
        assertEquals(
            "No source had the exact version 1.0.",
            fastModeNoMatchSummary(anyLookupCompleted = true, anyLookupFailed = false, versionLabel = "1.0").message
        )
        assertEquals(
            "No checked source had the exact version 1.0, and some sources could not be checked.",
            fastModeNoMatchSummary(anyLookupCompleted = true, anyLookupFailed = true, versionLabel = "1.0").message
        )
        assertEquals(
            "No source could be checked for 1.0.",
            fastModeNoMatchSummary(anyLookupCompleted = false, anyLookupFailed = true, versionLabel = "1.0").message
        )
        val noneChecked = fastModeNoMatchSummary(
            anyLookupCompleted = false,
            anyLookupFailed = false,
            versionLabel = "1.0"
        )
        assertEquals("No source could be checked for 1.0.", noneChecked.message)
        assertEquals(
            "Fast Mode: no source could be checked for the exact version. Use the sources below.",
            noneChecked.logLine
        )
    }

    @Test
    fun `a failed sign-in names the failure and says Play was not searched`() {
        val message = auroraSignInFailedMessage("HTTP 500")
        assertTrue(message.startsWith("Aurora sign-in failed (HTTP 500)."))
        assertTrue(message.contains("Play was not searched"))
    }

    @Test
    fun `a sign-in failure is shown as it is, not as a generic HTTP error`() {
        val error = SourceSignInException(auroraSignInFailedMessage("HTTP 500"))
        // Without the special case this would read "Aurora returned HTTP 500 during check".
        assertEquals(error.message, sourceFailureMessage(DownloadSource.AURORA, error))
    }

    @Test
    fun `an empty or tokenless sign-in body is not a login`() {
        assertNull(parseAuroraAuthData("null"))
        assertNull(parseAuroraAuthData("""{"email":"x@example.com"}"""))
    }

    @Test
    fun `a sign-in body with a token is a login`() {
        val auth = parseAuroraAuthData("""{"email":"x@example.com","authToken":"t"}""")
        assertEquals("t", auth?.authToken)
    }

    @Test
    fun `a broken sign-in body throws so the retry loop can catch it`() {
        assertTrue(runCatching { parseAuroraAuthData("{not json") }.isFailure)
    }

    @Test
    fun `other HTTP failures keep the generic message`() {
        val message = sourceFailureMessage(DownloadSource.AURORA, IllegalStateException("HTTP 500"))
        assertEquals("Aurora returned HTTP 500 during check. Use Manual mode for this source instead.", message)
    }
}
