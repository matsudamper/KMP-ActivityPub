package net.matsudamper.kmp.activitypub.imagestorage

import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.URI
import java.time.Clock
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator
import com.nimbusds.jwt.SignedJWT
import com.sun.net.httpserver.HttpServer
import net.matsudamper.kmp.activitypub.imagestorage.resizer.S3ImageResizerThumbnailRenderer
import net.matsudamper.kmp.activitypub.oidc.OidcIssuer
import net.matsudamper.kmp.activitypub.oidc.OidcSigningKey
import net.matsudamper.kmp.activitypub.oidc.WebIdentityTokenIssuer
import net.matsudamper.kmp.activitypub.shared.AccountId

@Suppress("RemoveRedundantBackticks", "NonAsciiCharacters")
class S3ImageResizerThumbnailRendererTest {
    private var status = 200
    private val requests = mutableListOf<ReceivedRequest>()
    private val server =
        HttpServer.create(InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0).apply {
            createContext("/") { exchange ->
                requests += ReceivedRequest(
                    uri = exchange.requestURI.toString(),
                    token = exchange.requestHeaders.getFirst("Authorization").removePrefix("Bearer "),
                    body = exchange.requestBody.readBytes(),
                )
                exchange.sendResponseHeaders(status, RESPONSE.size.toLong())
                exchange.responseBody.use { it.write(RESPONSE) }
            }
            start()
        }
    private val renderer =
        S3ImageResizerThumbnailRenderer(
            endpoint = URI("http://${server.address.hostString}:${server.address.port}"),
            bucket = "bucket",
            audience = "audience",
            tokenIssuer = WebIdentityTokenIssuer(
                signingKey = OidcSigningKey(RSAKeyGenerator(2048).keyID("key").generate().toJSONString()),
                issuer = OidcIssuer("https://example.com"),
                clock = Clock.systemUTC(),
            ),
        )

    @AfterTest
    fun tearDown() {
        server.stop(0)
    }

    @Test
    fun `置いた画像は場所を伝え、持ち主のトークンで縮小させる`() {
        val result = runBlocking { renderer.renderStoredImage(ownerAccountId = AccountId(7), path = ImagePath("2026/a")) }

        assertContentEquals(RESPONSE, assertIs<ThumbnailResult.Success>(result).webpBytes)
        val request = requests.single()
        assertEquals("/v1/render/s3", request.uri)
        assertEquals(
            Json.parseToJsonElement(
                """{"source":{"bucket":"bucket","key":"img/2026/a"},"resize":{"shortSide":600,"maxLongSide":600},"output":{"format":"webp","quality":60}}""",
            ),
            Json.parseToJsonElement(request.body.decodeToString()),
        )
        val claims = SignedJWT.parse(request.token).jwtClaimsSet
        assertEquals("7", claims.subject)
        assertEquals(listOf("audience"), claims.audience)
    }

    @Test
    fun `渡した画像は本文で送って縮小させる`() {
        val image = byteArrayOf(1, 2, 3)

        val result = runBlocking { renderer.renderImage(image) }

        assertIs<ThumbnailResult.Success>(result)
        val request = requests.single()
        assertEquals("/v1/render/body?shortSide=600&maxLongSide=600&quality=60", request.uri)
        assertContentEquals(image, request.body)
    }

    @Test
    fun `元の画像が無いことと、それ以外の失敗を分ける`() {
        status = 404
        assertIs<ThumbnailResult.SourceNotFound>(runBlocking { renderer.renderStoredImage(ownerAccountId = AccountId(7), path = ImagePath("a")) })

        status = 503
        assertIs<ThumbnailResult.Failure>(runBlocking { renderer.renderImage(byteArrayOf(1)) })
    }

    private class ReceivedRequest(
        val uri: String,
        val token: String,
        val body: ByteArray,
    )

    private companion object {
        val RESPONSE = "webp".encodeToByteArray()
    }
}
