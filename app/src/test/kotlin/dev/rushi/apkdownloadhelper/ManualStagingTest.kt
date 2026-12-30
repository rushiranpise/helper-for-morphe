package dev.rushi.apkdownloadhelper

import dev.rushi.apkdownloadhelper.ui.model.CandidateOption
import dev.rushi.apkdownloadhelper.ui.model.DownloadCandidate
import dev.rushi.apkdownloadhelper.ui.model.DownloadSource
import dev.rushi.apkdownloadhelper.ui.model.VersionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
    }
}
