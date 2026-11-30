package dev.rushi.apkdownloadhelper

import dev.rushi.apkdownloadhelper.sources.*
import dev.rushi.apkdownloadhelper.ui.model.FormFactor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** App pages as APKMirror listed them for com.disney.disneyplus on 2026-11-29. */
class ApkMirrorFormFactorTest {

    private val phone = "https://www.apkmirror.com/apk/disney/disney/"
    private val amazon = "https://www.apkmirror.com/apk/disney/disney-amazon-appstore-version/"
    private val androidTv = "https://www.apkmirror.com/apk/disney/disney-android-tv/"
    private val fireTv = "https://www.apkmirror.com/apk/disney/disney-fire-tv/"
    private val pages = listOf(amazon, fireTv, androidTv, phone)
    private val expected = setOf("disney", "disney-disneyplus")

    private fun ranked(formFactor: FormFactor?) =
        pages.sortedBy { apkMirrorAppSlugScore(it, expected, formFactor) }

    @Test
    fun `without a form factor the scores are the old ones`() {
        // The pre-protocol-3 scoring: only the editions in the old pattern (amazon,
        // fire-tv) are pushed back. The old pattern spells it "androidtv", so the
        // "android-tv" listing ties with the phone one; that is unchanged on purpose.
        // Captured so the legacy path cannot drift.
        assertEquals(0, apkMirrorAppSlugScore(phone, expected))
        assertEquals(4, apkMirrorAppSlugScore(amazon, expected))
        assertEquals(4, apkMirrorAppSlugScore(fireTv, expected))
        assertEquals(0, apkMirrorAppSlugScore(androidTv, expected))
    }

    @Test
    fun `a phone request scores exactly like a request without a form factor`() {
        for (page in pages) {
            assertEquals(
                apkMirrorAppSlugScore(page, expected, null),
                apkMirrorAppSlugScore(page, expected, FormFactor.MOBILE)
            )
        }
    }

    @Test
    fun `a tv request prefers Android TV, then Fire TV, then the phone listing`() {
        assertEquals(listOf(androidTv, fireTv, phone, amazon), ranked(FormFactor.TV))
    }

    @Test
    fun `a wearable request prefers the Wear OS listing`() {
        val watch = "https://www.apkmirror.com/apk/facer-studios/facer-watch-faces/"
        val wear = "https://www.apkmirror.com/apk/facer-studios/facer-watch-faces-android-wear/"
        val slugs = setOf("facer-watch-faces", "jeremysteckling-facerrel")

        val order = listOf(watch, wear).sortedBy { apkMirrorAppSlugScore(it, slugs, FormFactor.WEARABLE) }
        assertEquals(listOf(wear, watch), order)
        val phoneOrder = listOf(wear, watch).sortedBy { apkMirrorAppSlugScore(it, slugs, null) }
        assertEquals(listOf(watch, wear), phoneOrder)
    }

    @Test
    fun `a plain tv slug counts as a tv listing`() {
        val plainTv = "https://www.apkmirror.com/apk/bbc/bbc-iplayer-tv/"
        assertTrue(apkMirrorUrlFitsFormFactor(plainTv, FormFactor.TV))
        assertFalse(apkMirrorUrlFitsFormFactor("https://www.apkmirror.com/apk/bbc/bbc-iplayer/", FormFactor.TV))
    }

    @Test
    fun `api shortcuts are kept for phone and legacy requests`() {
        assertTrue(apkMirrorUrlFitsFormFactor(phone, null))
        assertTrue(apkMirrorUrlFitsFormFactor(phone, FormFactor.MOBILE))
        assertTrue(apkMirrorUrlFitsFormFactor(androidTv, null))
    }

    @Test
    fun `a tv request only takes an api shortcut to a tv listing`() {
        val release = "https://www.apkmirror.com/apk/disney/disney-android-tv/disney-4-10-0-release/"
        assertTrue(apkMirrorUrlFitsFormFactor(release, FormFactor.TV))
        assertFalse(
            apkMirrorUrlFitsFormFactor("https://www.apkmirror.com/apk/disney/disney/disney-4-10-0-release/", FormFactor.TV)
        )
    }
}
