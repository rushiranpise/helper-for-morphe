package dev.rushi.apkdownloadhelper

import dev.rushi.apkdownloadhelper.sources.*
import dev.rushi.apkdownloadhelper.ui.model.*

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FormFactorTest {

    @Test
    fun `Morphe's spellings map to form factors`() {
        assertEquals(FormFactor.MOBILE, FormFactor.fromExtra("mobile"))
        assertEquals(FormFactor.TV, FormFactor.fromExtra("tv"))
        assertEquals(FormFactor.WEARABLE, FormFactor.fromExtra("wearable"))
        assertEquals(FormFactor.AUTOMOTIVE, FormFactor.fromExtra("automotive"))
        assertEquals(FormFactor.TV, FormFactor.fromExtra(" TV "))
    }

    @Test
    fun `a missing, blank or unknown form factor is null`() {
        // Null keeps every form-factor path out of the way, so an older Morphe (no extra)
        // or a future device type this helper does not know gets today's behaviour.
        assertNull(FormFactor.fromExtra(null))
        assertNull(FormFactor.fromExtra(""))
        assertNull(FormFactor.fromExtra("  "))
        assertNull(FormFactor.fromExtra("xr"))
    }

    @Test
    fun `only non-phone form factors count as non-mobile`() {
        assertFalse(testRequest().isNonMobileRequest)
        assertFalse(testRequest().copy(formFactor = FormFactor.MOBILE).isNonMobileRequest)
        assertTrue(testRequest().copy(formFactor = FormFactor.TV).isNonMobileRequest)
        assertTrue(testRequest().copy(formFactor = FormFactor.WEARABLE).isNonMobileRequest)
        assertTrue(testRequest().copy(formFactor = FormFactor.AUTOMOTIVE).isNonMobileRequest)
    }

    @Test
    fun `cache keys only change for non-phone requests`() {
        assertEquals("", testRequest().formFactorKeySuffix)
        assertEquals("", testRequest().copy(formFactor = FormFactor.MOBILE).formFactorKeySuffix)
        assertEquals("|tv", testRequest().copy(formFactor = FormFactor.TV).formFactorKeySuffix)
        assertEquals("|wearable", testRequest().copy(formFactor = FormFactor.WEARABLE).formFactorKeySuffix)
    }

    @Test
    fun `the device build code is tried before the other codes`() {
        val request = testRequest(versionName = "1.0", versionCode = 10L)
            .copy(versionCodes = linkedSetOf(10L, 20L), deviceVersionCode = 20L)

        assertEquals(listOf(20L, 10L), request.requestedVersionCodes.toList())
    }

    @Test
    fun `without a device build code the codes keep their old order`() {
        val request = testRequest(versionName = "1.0", versionCode = 10L)
            .copy(versionCodes = linkedSetOf(10L, 20L))

        assertEquals(listOf(10L, 20L), request.requestedVersionCodes.toList())
    }

    @Test
    fun `only http links are kept as the web search url`() {
        assertEquals(
            "https://api.morphe.software/v2/web-search/a~1~arm64-v8a",
            HelperRequest.webSearchUrlOrNull(" https://api.morphe.software/v2/web-search/a~1~arm64-v8a ")
        )
        assertNull(HelperRequest.webSearchUrlOrNull(null))
        assertNull(HelperRequest.webSearchUrlOrNull(""))
        assertNull(HelperRequest.webSearchUrlOrNull("intent://evil"))
    }
}
