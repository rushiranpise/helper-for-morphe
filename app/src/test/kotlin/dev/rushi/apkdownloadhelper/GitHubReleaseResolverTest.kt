package dev.rushi.apkdownloadhelper

import dev.rushi.apkdownloadhelper.sources.GitHubAsset
import dev.rushi.apkdownloadhelper.sources.GitHubRelease
import dev.rushi.apkdownloadhelper.sources.selectGitHubAsset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Split requests keep a plain GitHub APK available for the second pass. */
class GitHubReleaseResolverTest {

    @Test
    fun splitPassStillPrefersTheSplitAsset() {
        val release = release("App-1.0.0-universal.apk", "App-1.0.0-universal.xapk")
        val request = testRequest(requestedFileType = "APKS", allowSplitArchive = true)

        val chosen = selectGitHubAsset(request, release)

        assertNotNull(chosen)
        assertEquals("xapk", chosen!!.first)
    }

    @Test
    fun plainAssetRemainsWhenTheReleaseHasNoSplit() {
        val release = release("App-1.0.0-universal.apk")
        val request = testRequest(requestedFileType = "XAPK", allowSplitArchive = true)

        val chosen = selectGitHubAsset(request, release)

        assertNotNull(chosen)
        assertEquals("apk", chosen!!.first)
    }

    @Test
    fun anApkRequestDoesNotAskForASplitFirst() {
        val release = release("App-1.0.0-universal.xapk", "App-1.0.0-universal.apk")
        val request = testRequest(requestedFileType = "APK")

        val chosen = selectGitHubAsset(request, release)

        assertNotNull(chosen)
        assertEquals("apk", chosen!!.first)
    }

    @Test
    fun aReleaseWithNoAssetYieldsNothing() {
        val request = testRequest(requestedFileType = "XAPK", allowSplitArchive = true)
        assertNull(selectGitHubAsset(request, GitHubRelease(assets = emptyList())))
    }

    private fun release(vararg names: String): GitHubRelease = GitHubRelease(
        tagName = "v1.0.0",
        assets = names.map { name ->
            GitHubAsset(name = name, url = "https://example.com/$name")
        }
    )
}
