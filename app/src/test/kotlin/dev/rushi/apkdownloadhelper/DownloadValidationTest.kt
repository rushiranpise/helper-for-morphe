package dev.rushi.apkdownloadhelper

import dev.rushi.apkdownloadhelper.download.*

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

class DownloadValidationTest {

    private val html = "<html><body>Apps on Google Play</body></html>".toByteArray()

    private fun failureOf(bytes: ByteArray, contentType: String?, finalUrl: String?): String? =
        runCatching { validateApkLikeStream(ByteArrayInputStream(bytes), contentType, finalUrl) }
            .exceptionOrNull()
            ?.message

    @Test
    fun `a download that ends on Google Play says the source does not host it`() {
        // APKMirror's download.php for a "Play Store Download" build redirects here.
        assertEquals(
            DOWNLOAD_REDIRECTED_TO_PLAY_MESSAGE,
            failureOf(html, "text/html; charset=utf-8", "https://play.google.com/store/apps/details?id=bbc.iplayer.android")
        )
    }

    @Test
    fun `other html responses keep the old message`() {
        assertEquals(
            "Source did not return a valid APK/APKS/XAPK (text/html).",
            failureOf(html, "text/html", "https://www.apkmirror.com/wp-content/themes/APKMirror/download.php?id=1")
        )
        assertEquals(
            "Source did not return a valid APK/APKS/XAPK (text/html).",
            failureOf(html, "text/html", null)
        )
    }

    @Test
    fun `a zip passes whatever the url`() {
        val zip = byteArrayOf('P'.code.toByte(), 'K'.code.toByte(), 3, 4, 0, 0)
        val stream = validateApkLikeStream(ByteArrayInputStream(zip), "application/octet-stream", "https://play.google.com/x")
        assertTrue(stream.readBytes().contentEquals(zip))
    }

    @Test
    fun `search engine results pages are recognised, site searches are not`() {
        // Morphe's resolver answers an unknown build with this Google search.
        assertTrue("https://www.google.com/search?q=bbc.iplayer.android%201.0.1".isWebSearchPageUrl())
        assertTrue("https://google.co.uk/search?q=x".isWebSearchPageUrl())
        assertTrue("https://www.bing.com/search?q=x".isWebSearchPageUrl())
        assertFalse("https://www.apkmirror.com/?post_type=app_release&s=x".isWebSearchPageUrl())
        assertFalse("https://www.google.com/".isWebSearchPageUrl())
        assertFalse(null.isWebSearchPageUrl())
    }

    @Test
    fun `only play google com counts as Google Play`() {
        assertTrue("https://play.google.com/store/apps/details?id=a".isGooglePlayUrl())
        assertFalse("https://play.google.com.evil.example/".isGooglePlayUrl())
        assertFalse("https://www.google.com/search?q=play".isGooglePlayUrl())
        assertFalse(null.isGooglePlayUrl())
    }
}
