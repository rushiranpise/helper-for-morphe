package dev.rushi.apkdownloadhelper

import dev.rushi.apkdownloadhelper.ui.model.CandidateOption
import dev.rushi.apkdownloadhelper.ui.model.DownloadCandidate
import dev.rushi.apkdownloadhelper.ui.model.DownloadSource
import dev.rushi.apkdownloadhelper.ui.model.VersionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ManualStagingTest {

    private val safeName = "com.example.app-latest.apk"

    private fun manual(
        entryId: String = "entry-1",
        url: String = "https://example.com/first.apk"
    ) = DownloadCandidate(
        source = DownloadSource.MORPHE_LINK,
        name = "Example",
        packageName = "com.example.app",
        versionName = null,
        versionCode = null,
        url = url,
        fileKind = "apk",
        option = CandidateOption.MANUAL,
        directDownload = true,
        versionStatus = VersionStatus.LATEST,
        formatMatches = true,
        isManualDirectLink = true,
        manualEntryId = entryId
    )

    @Test
    fun `the same manual link maps to the same staged path`() {
        assertEquals(
            stagedDownloadFileName(manual(), safeName),
            stagedDownloadFileName(manual(), safeName)
        )
    }

    @Test
    fun `different manual urls map to different staged paths`() {
        assertNotEquals(
            stagedDownloadFileName(manual(url = "https://example.com/first.apk"), safeName),
            stagedDownloadFileName(manual(url = "https://example.com/second.apk"), safeName)
        )
    }

    @Test
    fun `different manual entries map to different staged paths`() {
        assertNotEquals(
            stagedDownloadFileName(manual(entryId = "entry-1"), safeName),
            stagedDownloadFileName(manual(entryId = "entry-2"), safeName)
        )
    }

    @Test
    fun `provider downloads keep their existing staged path`() {
        val provider = DownloadCandidate(
            source = DownloadSource.APK_MIRROR,
            name = "Example",
            packageName = "com.example.app",
            versionName = "1.0",
            versionCode = 1L,
            url = "https://example.com/app.apk",
            fileKind = "apk",
            option = CandidateOption.LATEST,
            directDownload = true,
            versionStatus = VersionStatus.LATEST,
            formatMatches = true
        )

        assertEquals(
            "com.example.app-1.0.apk.apk_mirror.part",
            stagedDownloadFileName(provider, "com.example.app-1.0.apk")
        )
        assertFalse(
            isManualStagedPartialForEntry(
                stagedDownloadFileName(provider, "com.example.app-1.0.apk"),
                "entry-1"
            )
        )
    }

    @Test
    fun `manual partial cleanup matches old and new urls for the same entry only`() {
        val oldUrl = stagedDownloadFileName(
            manual(entryId = "entry-1", url = "https://example.com/old.apk"),
            safeName
        )
        val newUrl = stagedDownloadFileName(
            manual(entryId = "entry-1", url = "https://example.com/new.apk"),
            safeName
        )
        val otherEntry = stagedDownloadFileName(
            manual(entryId = "entry-2", url = "https://example.com/old.apk"),
            safeName
        )

        assertTrue(isManualStagedPartialForEntry(oldUrl, "entry-1"))
        assertTrue(isManualStagedPartialForEntry(newUrl, "entry-1"))
        assertFalse(isManualStagedPartialForEntry(otherEntry, "entry-1"))
        assertFalse(isManualStagedPartialForEntry(oldUrl, "entry-2"))
        assertFalse(isManualStagedPartialForEntry(oldUrl.removeSuffix(".part"), "entry-1"))
    }

    @Test
    fun `manual partial cleanup also matches the earlier staged name format`() {
        val legacy = "$safeName.morphe_link.manual-entry1-0123456789abcdef.part"

        assertTrue(isManualStagedPartialForEntry(legacy, "entry-1"))
        assertFalse(isManualStagedPartialForEntry(legacy, "entry-2"))
        assertFalse(isManualStagedPartialForEntry(legacy.removeSuffix(".part"), "entry-1"))
    }
}
