package dev.rushi.apkdownloadhelper

import dev.rushi.apkdownloadhelper.storage.ManualSourceEntry
import dev.rushi.apkdownloadhelper.storage.PinnedSourcesStore
import dev.rushi.apkdownloadhelper.storage.PinnedSourcesStore.OrderItem
import dev.rushi.apkdownloadhelper.storage.compactPinnedPosition
import dev.rushi.apkdownloadhelper.ui.model.DownloadSource
import org.junit.Assert.assertEquals
import org.junit.Test

class PinnedSourcesStoreTest {

    private val providers = listOf(DownloadSource.APK_MIRROR, DownloadSource.UPTODOWN)

    private fun manual(id: String, position: Int) = ManualSourceEntry(
        id = id,
        appName = id,
        packageName = "com.example.app",
        downloadUrl = "https://example.com/$id.apk",
        positionIndex = position,
        createdAt = when (id) {
            "m1" -> 1L
            "m2" -> 2L
            else -> 3L
        }
    )

    @Test
    fun `pinned entries keep their shared settings order with providers`() {
        val m1 = manual("m1", 0)
        val m2 = manual("m2", 2)

        assertEquals(
            listOf(
                OrderItem.Manual(m1),
                OrderItem.Provider(DownloadSource.APK_MIRROR),
                OrderItem.Manual(m2),
                OrderItem.Provider(DownloadSource.UPTODOWN)
            ),
            PinnedSourcesStore.interleaveOrder(providers, listOf(m1, m2), null)
        )
    }

    @Test
    fun `deleting or moving the first pinned entry compacts the rest`() {
        val m1 = manual("m1", 0)
        val m2 = manual("m2", 2)

        val compactedM2 = m2.copy(
            positionIndex = compactPinnedPosition(m2.positionIndex, listOf(m1.positionIndex))
        )

        assertEquals(
            listOf(
                OrderItem.Provider(DownloadSource.APK_MIRROR),
                OrderItem.Manual(compactedM2),
                OrderItem.Provider(DownloadSource.UPTODOWN)
            ),
            PinnedSourcesStore.interleaveOrder(providers, listOf(compactedM2), null)
        )
    }

    @Test
    fun `compacting shifts entries only past each removed slot`() {
        assertEquals(0, compactPinnedPosition(0, listOf(0)))
        assertEquals(1, compactPinnedPosition(2, listOf(0)))
        assertEquals(2, compactPinnedPosition(4, listOf(0, 2)))
        assertEquals(0, compactPinnedPosition(1, listOf(0, 2)))
    }
}
