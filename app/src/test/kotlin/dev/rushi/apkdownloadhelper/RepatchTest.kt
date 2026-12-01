package dev.rushi.apkdownloadhelper

import dev.rushi.apkdownloadhelper.ui.model.InstalledBuild
import dev.rushi.apkdownloadhelper.ui.model.repatchPackages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RepatchTest {

    private val stock = InstalledBuild(100, setOf("aa"))
    private val updated = InstalledBuild(101, setOf("aa"))
    private val resigned = InstalledBuild(100, setOf("bb"))

    @Test
    fun `an index change offers an installed app`() {
        val result = repatchPackages(
            installed = mapOf("com.a" to stock),
            previous = mapOf("com.a" to stock),
            changed = setOf("com.a"),
            checkBuild = false
        )

        assertEquals(listOf("com.a"), result)
    }

    @Test
    fun `an index change never offers an app that is not installed`() {
        val result = repatchPackages(
            installed = emptyMap(),
            previous = emptyMap(),
            changed = setOf("com.a"),
            checkBuild = true
        )

        assertEquals(emptyList<String>(), result)
    }

    @Test
    fun `a changed version or signer is ignored unless the build check is on`() {
        val installed = mapOf("com.a" to updated, "com.b" to resigned)
        val previous = mapOf("com.a" to stock, "com.b" to stock)

        assertEquals(
            emptyList<String>(),
            repatchPackages(installed, previous, emptySet(), checkBuild = false)
        )
        assertEquals(
            listOf("com.a", "com.b"),
            repatchPackages(installed, previous, emptySet(), checkBuild = true)
        )
    }

    @Test
    fun `an unchanged build is not offered`() {
        val result = repatchPackages(
            installed = mapOf("com.a" to stock),
            previous = mapOf("com.a" to stock),
            changed = emptySet(),
            checkBuild = true
        )

        assertEquals(emptyList<String>(), result)
    }

    @Test
    fun `a build seen for the first time is only recorded`() {
        val result = repatchPackages(
            installed = mapOf("com.a" to stock),
            previous = emptyMap(),
            changed = emptySet(),
            checkBuild = true
        )

        assertEquals(emptyList<String>(), result)
    }

    @Test
    fun `an app with both an index change and a new build is listed once`() {
        val result = repatchPackages(
            installed = mapOf("com.a" to updated),
            previous = mapOf("com.a" to stock),
            changed = setOf("com.a"),
            checkBuild = true
        )

        assertEquals(listOf("com.a"), result)
    }

    @Test
    fun `a stored build survives a round trip`() {
        val build = InstalledBuild(7020000, setOf("bb", "aa"))

        assertEquals(build, InstalledBuild.decode(build.encode()))
        assertEquals(InstalledBuild(5, emptySet()), InstalledBuild.decode(InstalledBuild(5, emptySet()).encode()))
    }

    @Test
    fun `a malformed stored build decodes to null`() {
        assertNull(InstalledBuild.decode(null))
        assertNull(InstalledBuild.decode(""))
        assertNull(InstalledBuild.decode("no-separator"))
        assertNull(InstalledBuild.decode("abc|aa"))
    }
}
