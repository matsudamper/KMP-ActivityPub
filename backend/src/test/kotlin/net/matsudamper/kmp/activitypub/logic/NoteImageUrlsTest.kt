package net.matsudamper.kmp.activitypub.logic

import kotlin.test.Test
import kotlin.test.assertEquals
import net.matsudamper.kmp.activitypub.shared.NoteImagePublicId

@Suppress("RemoveRedundantBackticks", "NonAsciiCharacters")
class NoteImageUrlsTest {
    @Test
    fun `サムネイルを作れるなら専用の URL を返す`() {
        val urls = NoteImageUrls(domain = "example.com", thumbnailAvailable = true)

        assertEquals("https://example.com/media/image/thumbnail", urls.thumbnailUrl(NoteImagePublicId("image")))
    }

    @Test
    fun `サムネイルを作れなければ元の画像の URL を返す`() {
        val urls = NoteImageUrls(domain = "example.com", thumbnailAvailable = false)

        assertEquals("https://example.com/media/image", urls.thumbnailUrl(NoteImagePublicId("image")))
    }
}
