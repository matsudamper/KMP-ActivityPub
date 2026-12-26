package net.matsudamper.kmp.activitypub.federation

import java.io.IOException
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import net.matsudamper.kmp.activitypub.FakeThumbnailRenderer
import net.matsudamper.kmp.activitypub.imagestorage.ThumbnailResult
import net.matsudamper.kmp.activitypub.logic.ByteArrayRemoteImageBody
import net.matsudamper.kmp.activitypub.logic.RemoteImageProxy
import net.matsudamper.kmp.activitypub.logic.TestProfileIcons

@Suppress("RemoveRedundantBackticks", "NonAsciiCharacters")
class RemoteImageProxyRoutesTest {
    @Test
    fun `版があれば一年間の immutable とし版がなければ一日間キャッシュする`() =
        testApplication {
            val bytes = TestProfileIcons.read("400x400.png")
            val remoteUrl = "https://remote.example/icon.png"
            val proxy =
                RemoteImageProxy(
                    origin = "http://localhost",
                    signingKey = "test-key".encodeToByteArray(),
                    fetcher = { url ->
                        assertEquals(remoteUrl, url)
                        ByteArrayRemoteImageBody(bytes)
                    },
                    thumbnailRenderer = null,
                )
            application {
                routing { remoteImageProxyRoutes(proxy) }
            }

            val unversioned = checkNotNull(proxy.proxyUrlOf(remoteUrl))
            val versioned = checkNotNull(proxy.proxyUrlOf(remoteUrl, Instant.parse("2026-09-01T00:00:00Z")))
            for ((url, cacheControl) in listOf(
                unversioned to "public, max-age=86400",
                versioned to "public, max-age=31536000, immutable",
                "$unversioned?v=arbitrary" to "public, max-age=31536000, immutable",
            )) {
                val response = client.get(url)
                assertEquals(HttpStatusCode.OK, response.status)
                assertEquals(cacheControl, response.headers[HttpHeaders.CacheControl])
                assertEquals("nosniff", response.headers["X-Content-Type-Options"])
                assertContentEquals(bytes, response.bodyAsBytes())
            }
            val invalid = client.get("/proxy/image/invalid/invalid.bin?v=version")
            assertEquals(HttpStatusCode.NotFound, invalid.status)
            assertEquals("no-store", invalid.headers[HttpHeaders.CacheControl])
        }

    @Test
    fun `サムネイルは発行した URL だけに返してキャッシュさせ、クエリ付きは縮小しない`() =
        testApplication {
            val renderer = FakeThumbnailRenderer(ThumbnailResult.Success("webp".encodeToByteArray()))
            val proxy = createThumbnailProxy(renderer)
            application { routing { remoteImageThumbnailRoutes(proxy) } }
            val url = checkNotNull(proxy.thumbnailUrlOf("https://remote.example/icon.png"))

            for (rejectedUrl in listOf("$url?v=1", "http://localhost/proxy/thumbnail/invalid/invalid.bin", url.replace("aHR0", "%61HR0"))) {
                val rejected = client.get(rejectedUrl)
                assertEquals(HttpStatusCode.NotFound, rejected.status)
                assertEquals("no-store", rejected.headers[HttpHeaders.CacheControl])
            }
            assertEquals(listOf(), renderer.images)

            val response = client.get(url)
            assertEquals(HttpStatusCode.OK, response.status)
            assertEquals("image/webp", response.headers[HttpHeaders.ContentType])
            assertEquals("public, max-age=2592000", response.headers[HttpHeaders.CacheControl])
            assertEquals(1, renderer.images.size)
        }

    @Test
    fun `サムネイルを作れなかったことはキャッシュさせない`() =
        testApplication {
            val proxy = createThumbnailProxy(FakeThumbnailRenderer(ThumbnailResult.Failure(IOException("失敗"))))
            application { routing { remoteImageThumbnailRoutes(proxy) } }

            val response = client.get(checkNotNull(proxy.thumbnailUrlOf("https://remote.example/icon.png")))

            assertEquals(HttpStatusCode.BadGateway, response.status)
            assertEquals("no-store", response.headers[HttpHeaders.CacheControl])
        }

    private fun createThumbnailProxy(renderer: FakeThumbnailRenderer): RemoteImageProxy =
        RemoteImageProxy(
            origin = "http://localhost",
            signingKey = "test-key".encodeToByteArray(),
            fetcher = { ByteArrayRemoteImageBody(TestProfileIcons.read("400x400.png")) },
            thumbnailRenderer = renderer,
        )
}
