package dev.rushi.apkdownloadhelper

import dev.rushi.apkdownloadhelper.ui.model.CandidateOption
import dev.rushi.apkdownloadhelper.ui.model.DownloadCandidate
import dev.rushi.apkdownloadhelper.ui.model.DownloadSource
import dev.rushi.apkdownloadhelper.ui.model.VersionStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ManualStagingTest {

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
    fun `the same manual link keeps the same partial file name`() {
        assertEquals(
            manualStagedFileProvenance(manual()),
            manualStagedFileProvenance(manual())
        )
    }

    @Test
    fun `different manual urls get different partial file names`() {
        assertNotEquals(
            manualStagedFileProvenance(manual(url = "https://example.com/first.apk")),
            manualStagedFileProvenance(manual(url = "https://example.com/second.apk"))
        )
    }

    @Test
    fun `different manual entries get different partial file names`() {
        assertNotEquals(
            manualStagedFileProvenance(manual(entryId = "entry-1")),
            manualStagedFileProvenance(manual(entryId = "entry-2"))
        )
    }

    @Test
    fun `provider downloads keep their existing staged name`() {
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

        assertNull(manualStagedFileProvenance(provider))
    }
}
