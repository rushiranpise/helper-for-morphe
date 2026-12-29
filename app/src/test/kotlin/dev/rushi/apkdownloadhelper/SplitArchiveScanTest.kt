package dev.rushi.apkdownloadhelper

import dev.rushi.apkdownloadhelper.download.*
import dev.rushi.apkdownloadhelper.sources.namedAbis

import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SplitArchiveScanTest {

    private fun zipWithEntries(entries: List<String>): File {
        val file = File.createTempFile("split-scan", ".apk")
        ZipOutputStream(file.outputStream()).use { zip ->
            entries.forEach { name ->
                zip.putNextEntry(ZipEntry(name))
                zip.write("placeholder".toByteArray())
                zip.closeEntry()
            }
        }
        return file
    }

    @Test
    fun `a split container named apk is detected from its inner apks`() {
        val file = zipWithEntries(listOf("base.apk", "split_config.arm64_v8a.apk"))
        try {
            assertTrue(file.isSplitApkContainer())
        } finally {
            file.delete()
        }
    }

    @Test
    fun `a plain apk is not treated as a split container`() {
        val file = zipWithEntries(listOf("AndroidManifest.xml", "classes.dex"))
        try {
            assertFalse(file.isSplitApkContainer())
        } finally {
            file.delete()
        }
    }

    @Test
    fun `a non-zip apk is not treated as a split container`() {
        val file = File.createTempFile("split-scan", ".apk")
        try {
            file.writeText("not a zip")
            assertFalse(file.isSplitApkContainer())
        } finally {
            file.delete()
        }
    }

    @Test
    fun `a plain apk is standalone whatever its extension says`() {
        val file = File.createTempFile("split-scan", ".apkm")
        try {
            ZipOutputStream(file.outputStream()).use { zip ->
                listOf("AndroidManifest.xml", "classes.dex").forEach { name ->
                    zip.putNextEntry(ZipEntry(name))
                    zip.write("placeholder".toByteArray())
                    zip.closeEntry()
                }
            }
            assertTrue(file.isStandaloneApkArchive())
        } finally {
            file.delete()
        }
    }

    @Test
    fun `a split container is not a standalone apk`() {
        val file = zipWithEntries(listOf("base.apk", "split_config.arm64_v8a.apk"))
        try {
            assertFalse(file.isStandaloneApkArchive())
        } finally {
            file.delete()
        }
    }

    @Test
    fun `a split container named apk is given the bundle extension`() {
        val file = zipWithEntries(listOf("base.apk", "split_config.arm64_v8a.apk"))
        try {
            assertEquals("apkm", file.normalizedArchiveExtension())
        } finally {
            file.delete()
        }
    }

    @Test
    fun `a split container keeps a real bundle extension`() {
        val file = File.createTempFile("split-scan", ".apks")
        try {
            ZipOutputStream(file.outputStream()).use { zip ->
                listOf("base.apk", "split_config.arm64_v8a.apk").forEach { name ->
                    zip.putNextEntry(ZipEntry(name))
                    zip.write("placeholder".toByteArray())
                    zip.closeEntry()
                }
            }
            assertNull(file.normalizedArchiveExtension())
        } finally {
            file.delete()
        }
    }

    @Test
    fun `a plain apk served as download php is given the apk extension`() {
        val file = File.createTempFile("split-scan", ".php")
        try {
            ZipOutputStream(file.outputStream()).use { zip ->
                listOf("AndroidManifest.xml", "classes.dex").forEach { name ->
                    zip.putNextEntry(ZipEntry(name))
                    zip.write("placeholder".toByteArray())
                    zip.closeEntry()
                }
            }
            assertEquals("apk", file.normalizedArchiveExtension())
        } finally {
            file.delete()
        }
    }

    private fun apkBytesWithLibs(vararg abis: String): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            abis.forEach { abi ->
                zip.putNextEntry(ZipEntry("lib/$abi/libdemo.so"))
                zip.write("lib".toByteArray())
                zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry("AndroidManifest.xml"))
            zip.write(byteArrayOf(0))
            zip.closeEntry()
        }
        return out.toByteArray()
    }

    @Test
    fun `a split container named apk reports abis from its nested base apk`() {
        val file = File.createTempFile("nested-abi-scan", ".apk")
        try {
            ZipOutputStream(file.outputStream()).use { zip ->
                zip.putNextEntry(ZipEntry("base.apk"))
                zip.write(apkBytesWithLibs("armeabi-v7a"))
                zip.closeEntry()
            }
            assertTrue(file.isSplitApkContainer())
            ZipFile(file).use { zip ->
                assertEquals(listOf("armeabi-v7a"), zip.collectArchiveAbis().toList())
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun `a split container reports split file names and survives a bad nested apk`() {
        val file = zipWithEntries(listOf("base.apk", "split_config.arm64_v8a.apk"))
        try {
            ZipFile(file).use { zip ->
                assertEquals(listOf("arm64-v8a"), zip.collectArchiveAbis().toList())
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun `a standalone apk reports the abis of its own native libraries`() {
        val file = File.createTempFile("standalone-abi-scan", ".apk")
        try {
            file.writeBytes(apkBytesWithLibs("x86_64", "x86"))
            ZipFile(file).use { zip ->
                assertEquals(listOf("x86_64", "x86"), zip.collectArchiveAbis().toList())
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun `archive names only count abi tokens, not package text`() {
        assertEquals(setOf("arm64-v8a"), "split_config.arm64_v8a.apk".namedAbis())
        assertEquals(setOf("armeabi-v7a"), "config.armeabi-v7a.apk".namedAbis())
        assertEquals(setOf("x86_64"), "split_config.x86_64.apk".namedAbis())
        assertEquals(setOf("x86"), "split_config.x86.apk".namedAbis())
        assertEquals(
            setOf("arm64-v8a", "armeabi-v7a"),
            "standalone-arm64_v8a_armeabi_v7a.apk".namedAbis()
        )
        assertTrue("com.example.x86tester.apk".namedAbis().isEmpty())
        assertTrue("base.apk".namedAbis().isEmpty())
    }

    @Test
    fun `a nested apk with several abis in its name reports all of them`() {
        val file = zipWithEntries(listOf("split_config.arm64_v8a_armeabi_v7a.apk"))
        try {
            ZipFile(file).use { zip ->
                assertEquals(
                    listOf("arm64-v8a", "armeabi-v7a"),
                    zip.collectArchiveAbis().toList()
                )
            }
        } finally {
            file.delete()
        }
    }

    @Test
    fun `packageSplitArchive stores split APK files and deletes staged files`() {
        val split1 = File.createTempFile("stage-base", ".part")
        val split2 = File.createTempFile("stage-config", ".part")
        val outputFile = File.createTempFile("test-splits", ".apks")
        try {
            split1.writeText("base apk content payload")
            split2.writeText("config split content payload")

            packageSplitArchive(
                outputFile = outputFile,
                stagedFiles = listOf(
                    split1 to "base.apk",
                    split2 to "split_config.arm64_v8a.apk"
                )
            )

            assertFalse("Staged file 1 should be deleted after packaging", split1.exists())
            assertFalse("Staged file 2 should be deleted after packaging", split2.exists())
            assertTrue("Output package should exist", outputFile.exists())
            assertTrue("Should be recognized as a split container", outputFile.isSplitApkContainer())

            java.util.zip.ZipFile(outputFile).use { zip ->
                val baseEntry = zip.getEntry("base.apk")
                val splitEntry = zip.getEntry("split_config.arm64_v8a.apk")
                assertTrue(baseEntry != null)
                assertTrue(splitEntry != null)

                val baseContent = zip.getInputStream(baseEntry).bufferedReader().readText()
                val splitContent = zip.getInputStream(splitEntry).bufferedReader().readText()
                assertEquals("base apk content payload", baseContent)
                assertEquals("config split content payload", splitContent)
            }
        } finally {
            split1.delete()
            split2.delete()
            outputFile.delete()
        }
    }
}

