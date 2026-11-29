package dev.rushi.apkdownloadhelper

import dev.rushi.apkdownloadhelper.sources.*
import dev.rushi.apkdownloadhelper.ui.model.FormFactor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MorpheResolverTest {

    private val variant =
        "https://www.apkmirror.com/apk/google-inc/youtube/youtube-21-20-405-release/youtube-21-20-405-4-android-apk-download/"
    private val release =
        "https://www.apkmirror.com/apk/google-inc/youtube/youtube-21-20-405-release/"

    @Test
    fun `the query is package, version and abi`() {
        val request = testRequest(
            packageName = "com.example.app",
            versionName = "2.0.0"
        )

        assertEquals("com.example.app~2.0.0~arm64-v8a", morpheResolveQuery(request))
    }

    @Test
    fun `the query includes a single build code`() {
        val request = testRequest(
            packageName = "com.example.app",
            versionName = "2.0.0",
            versionCode = 123456L
        )

        assertEquals("com.example.app~2.0.0~arm64-v8a~123456", morpheResolveQuery(request))
    }

    @Test
    fun `one query per build code, in Morphe's order, then the bare query`() {
        // Hushfacebook declares an arm64-v8a build and an armeabi-v7a build of the same
        // version, so Morphe sends both codes. Asking for each keeps the resolver from
        // answering the bare query with a default variant that neither code names.
        val request = testRequest(
            packageName = "com.facebook.katana",
            versionName = "588.0.0.42.55"
        ).copy(versionCodes = linkedSetOf(707615136L, 707615135L))

        assertEquals(
            listOf(
                "com.facebook.katana~588.0.0.42.55~arm64-v8a~707615136",
                "com.facebook.katana~588.0.0.42.55~arm64-v8a~707615135",
                "com.facebook.katana~588.0.0.42.55~arm64-v8a"
            ),
            morpheResolveQueries(request)
        )
        assertEquals("com.facebook.katana~588.0.0.42.55~arm64-v8a~707615136", morpheResolveQuery(request))
    }

    @Test
    fun `a tv request appends the form factor to every query, like Morphe`() {
        // Asked for from a phone: the build runs on the TV, so 32-bit ARM is asked for.
        val request = testRequest(
            packageName = "bbc.iplayer.android",
            versionName = "1.0.1",
            versionCode = 101L
        ).copy(formFactor = FormFactor.TV)

        assertEquals(
            listOf("bbc.iplayer.android~1.0.1~armeabi-v7a~101~tv", "bbc.iplayer.android~1.0.1~armeabi-v7a~tv"),
            morpheResolveQueries(request)
        )
    }

    @Test
    fun `a tv request from the helper running on a tv uses the tv's own abi`() {
        val request = testRequest(packageName = "bbc.iplayer.android", versionName = "1.0.1", versionCode = 101L)
            .copy(formFactor = FormFactor.TV)
            .withRunningFormFactor(FormFactor.TV)

        assertEquals("bbc.iplayer.android~1.0.1~arm64-v8a~101~tv", morpheResolveQuery(request))
    }

    @Test
    fun `for a build on another device the phone's device code goes last`() {
        val request = testRequest(packageName = "com.example.app", versionName = "2.0")
            .copy(formFactor = FormFactor.TV, versionCodes = linkedSetOf(10L, 20L), deviceVersionCode = 20L)

        assertEquals(
            listOf("com.example.app~2.0~armeabi-v7a~10~tv", "com.example.app~2.0~armeabi-v7a~20~tv", "com.example.app~2.0~armeabi-v7a~tv"),
            morpheResolveQueries(request)
        )
    }

    @Test
    fun `a phone request and a request without a form factor send the old queries`() {
        val legacy = testRequest(packageName = "com.example.app", versionName = "2.0.0", versionCode = 7L)
        val expected = listOf("com.example.app~2.0.0~arm64-v8a~7", "com.example.app~2.0.0~arm64-v8a")

        assertEquals(expected, morpheResolveQueries(legacy))
        assertEquals(expected, morpheResolveQueries(legacy.copy(formFactor = FormFactor.MOBILE)))
    }

    @Test
    fun `the device build code is queried first`() {
        val request = testRequest(packageName = "com.facebook.katana", versionName = "588.0.0.42.55")
            .copy(versionCodes = linkedSetOf(707615136L, 707615135L), deviceVersionCode = 707615135L)

        assertEquals(
            "com.facebook.katana~588.0.0.42.55~arm64-v8a~707615135",
            morpheResolveQuery(request)
        )
    }

    @Test
    fun `without Morphe's link the start urls are exactly the helper's queries`() {
        val request = testRequest(packageName = "com.example.app", versionName = "2.0.0")

        assertEquals(
            listOf("https://api.morphe.software/v2/web-search/com.example.app~2.0.0~arm64-v8a"),
            morpheResolveStartUrls(request)
        )
    }

    @Test
    fun `Morphe's own link is tried first`() {
        val managerUrl = "https://api.morphe.software/v2/web-search/com.example.app~2.0.0~arm64-v8a~9"
        val request = testRequest(packageName = "com.example.app", versionName = "2.0.0")
            .copy(formFactor = FormFactor.MOBILE, webSearchUrl = managerUrl)

        val urls = morpheResolveStartUrls(request)
        assertEquals(managerUrl, urls.first())
        assertEquals(
            "https://api.morphe.software/v2/web-search/com.example.app~2.0.0~arm64-v8a",
            urls.last()
        )
    }

    @Test
    fun `for a build on another device Morphe's phone-abi link goes last`() {
        val managerUrl = "https://api.morphe.software/v2/web-search/com.example.app~2.0.0~arm64-v8a~9~tv"
        val request = testRequest(packageName = "com.example.app", versionName = "2.0.0")
            .copy(formFactor = FormFactor.TV, webSearchUrl = managerUrl)

        val urls = morpheResolveStartUrls(request)
        assertEquals("https://api.morphe.software/v2/web-search/com.example.app~2.0.0~armeabi-v7a~tv", urls.first())
        assertEquals(managerUrl, urls.last())
    }

    @Test
    fun `a web search url that is not the resolver is ignored`() {
        val request = testRequest(packageName = "com.example.app", versionName = "2.0.0")
        assertNull(morpheManagerSearchUrl(request.copy(webSearchUrl = "https://google.com/search?q=x")))
        assertNull(morpheManagerSearchUrl(request.copy(webSearchUrl = "https://api.morphe.software.evil.example/v2/web-search/x")))
        assertNull(morpheManagerSearchUrl(request.copy(webSearchUrl = "https://api.morphe.software/v1/other")))
    }

    @Test
    fun `a single build code is queried once, then the bare query`() {
        val request = testRequest(
            packageName = "com.example.app",
            versionName = "2.0.0",
            versionCode = 123456L
        )

        assertEquals(
            listOf("com.example.app~2.0.0~arm64-v8a~123456", "com.example.app~2.0.0~arm64-v8a"),
            morpheResolveQueries(request)
        )
    }

    @Test
    fun `a resolver answer names one build only on a variant or file page`() {
        assertEquals(true, resolvedUrlNamesOneBuild(variant))
        assertEquals(true, resolvedUrlNamesOneBuild("https://instagram.en.uptodown.com/android/download/1233072194-x"))
        assertEquals(false, resolvedUrlNamesOneBuild(release))
        assertEquals(false, resolvedUrlNamesOneBuild("https://google.com/search?q=com.example.app+nodpi"))
    }

    @Test
    fun `with no requested version the resolver is asked for any`() {
        val request = testRequest(packageName = "com.example.app", versionName = null)

        assertEquals("com.example.app~any~arm64-v8a", morpheResolveQuery(request))
    }

    @Test
    fun `a variant page is recognised and mapped to its release page`() {
        assertEquals(ApkMirrorPage.VARIANT, apkMirrorPageOf(variant))
        assertEquals(release, apkMirrorReleaseUrlOfVariantPage(variant))
    }

    @Test
    fun `a release page is recognised and not mistaken for a variant`() {
        assertEquals(ApkMirrorPage.RELEASE, apkMirrorPageOf(release))
        assertNull(apkMirrorReleaseUrlOfVariantPage(release))
    }

    @Test
    fun `the app page is derived from the release page`() {
        assertEquals(
            "https://www.apkmirror.com/apk/google-inc/youtube/",
            apkMirrorAppPageOfReleaseUrl(release)
        )
    }

    @Test
    fun `pages this helper cannot continue from are rejected`() {
        // The resolver falls back to a Google search when it finds nothing, and it can
        // also land on an app page or another site; none of those is a shortcut.
        assertNull(apkMirrorPageOf("https://google.com/search?q=com.example.app+apkmirror.com"))
        assertNull(apkMirrorPageOf("https://www.apkmirror.com/apk/google-inc/youtube/"))
        assertNull(apkMirrorPageOf("https://instagram.en.uptodown.com/android/download/1-x"))
        assertNull(apkMirrorPageOf("not a url"))
    }

    @Test
    fun `a lookalike host is not treated as APKMirror`() {
        assertNull(apkMirrorPageOf("https://www.apkmirror.com.evil.example/apk/a/b/1-0-release/"))
    }

    @Test
    fun `an Uptodown file page is recognised with its file id`() {
        val page = uptodownResolvedPageOf("https://instagram.en.uptodown.com/android/download/1233072194-x")

        assertEquals("1233072194", page?.fileId)
        assertEquals("1233072194", uptodownResolvedPageOf("https://instagram.en.uptodown.com/android/download/1233072194")?.fileId)
        assertEquals("1233072194", uptodownResolvedPageOf("https://instagram.en.uptodown.com/android/download/1233072194-x/")?.fileId)
    }

    @Test
    fun `an Uptodown listing is not mistaken for one build`() {
        // A generic listing has no app subdomain, and a search or versions page names no file.
        assertNull(uptodownResolvedPageOf("https://en.uptodown.com/android/search?query=instagram"))
        assertNull(uptodownResolvedPageOf("https://www.uptodown.com/android"))
        assertNull(uptodownResolvedPageOf("https://instagram.en.uptodown.com/android"))
        assertNull(uptodownResolvedPageOf("https://instagram.en.uptodown.com/android/versions"))
    }

    @Test
    fun `a lookalike Uptodown host is rejected`() {
        assertNull(uptodownResolvedPageOf("https://evil.example.uptodown.com.evil.example/android/download/1-x"))
        assertNull(uptodownResolvedPageOf("not a url"))
    }

    @Test
    fun `resolved links are cached until their ttl`() {
        val cache = ResolvedLinkCache(ttlMillis = 1_000L)
        cache.put("com.example.app~2.0.0~arm64-v8a", variant, now = 10_000L)

        assertEquals(variant, cache.get("com.example.app~2.0.0~arm64-v8a", now = 10_500L))
        assertNull(cache.get("com.example.app~2.0.0~arm64-v8a", now = 11_001L))
    }

    @Test
    fun `the least recently used link is evicted first`() {
        val cache = ResolvedLinkCache(ttlMillis = 10_000L, maxEntries = 2)
        cache.put("first", variant, now = 10_000L)
        cache.put("second", release, now = 10_000L)

        assertEquals(variant, cache.get("first", now = 10_100L))
        cache.put("third", "https://example.com/file.apk", now = 10_200L)

        assertNull(cache.get("second", now = 10_300L))
        assertEquals(variant, cache.get("first", now = 10_300L))
        assertEquals("https://example.com/file.apk", cache.get("third", now = 10_300L))
    }
}
