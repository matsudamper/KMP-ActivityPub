package net.matsudamper.kmp.activitypub.logic

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.URI
import java.security.MessageDigest
import java.time.Instant
import java.util.Base64
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import net.matsudamper.kmp.activitypub.imagestorage.ThumbnailRenderer
import net.matsudamper.kmp.activitypub.imagestorage.ThumbnailResult
import org.slf4j.LoggerFactory

/**
 * 他のサーバーの画像を、このサーバーを通して配る。
 * 画面から相手のサーバーへ直接取りに行くと、Web では CORS を返さないサーバーの画像を読めない。
 *
 * このサーバーが発行した URL だけを中継する。誰の指定でも取りに行くと、このサーバーを踏み台にされる
 *
 * @param origin `https://example.com` の形。末尾に / を付けない
 */
class RemoteImageProxy(
    private val origin: String,
    private val signingKey: ByteArray,
    private val fetcher: RemoteImageFetcher,
    private val thumbnailRenderer: ThumbnailRenderer?,
) {
    private val logger = LoggerFactory.getLogger(RemoteImageProxy::class.java)

    /**
     * 画像を丸ごとメモリに載せるので、同時に扱う数を絞る
     */
    private val thumbnailLimit = Semaphore(MAX_CONCURRENT_THUMBNAILS)

    /**
     * http と https 以外は取りに行けないので null
     */
    fun proxyUrlOf(remoteUrl: String): String? = proxyUrlOf(remoteUrl = remoteUrl, updatedAt = null)

    fun proxyUrlOf(remoteUrl: String, updatedAt: Instant?): String? {
        if (!isHttpUrl(remoteUrl)) return null
        val encodedUrl = base64Url.encodeToString(remoteUrl.encodeToByteArray())
        val version = if (updatedAt == null) "" else "?v=${base64Url.encodeToString(updatedAt.toString().encodeToByteArray())}"
        return "$origin$PATH_PREFIX/$encodedUrl/${sign(remoteUrl)}$PATH_SUFFIX$version"
    }

    /**
     * 画面で小さく出すための URL。サムネイルを作れなければ [proxyUrlOf] と同じ
     */
    fun thumbnailUrlOf(remoteUrl: String): String? {
        if (thumbnailRenderer == null) return proxyUrlOf(remoteUrl)
        if (!isHttpUrl(remoteUrl)) return null
        val encodedUrl = base64Url.encodeToString(remoteUrl.encodeToByteArray())
        return origin + thumbnailPath(encodedUrl = encodedUrl, signature = signThumbnail(encodedUrl))
    }

    suspend fun renderThumbnail(
        encodedUrl: String,
        signature: String,
    ): RemoteImageThumbnailResult {
        val renderer = thumbnailRenderer ?: return RemoteImageThumbnailResult.NotIssued
        val signatureMatches = MessageDigest.isEqual(signThumbnail(encodedUrl).encodeToByteArray(), signature.encodeToByteArray())
        if (!signatureMatches) return RemoteImageThumbnailResult.NotIssued
        val remoteUrl = Base64.getUrlDecoder().decode(encodedUrl).decodeToString()

        return thumbnailLimit.withPermit {
            // 少しずつしか返さない相手に枠を占有させない
            val image = withTimeoutOrNull(THUMBNAIL_FETCH_TIMEOUT) { readImage(remoteUrl) } ?: return@withPermit RemoteImageThumbnailResult.Unavailable
            when (val result = renderer.renderImage(image)) {
                is ThumbnailResult.Success -> RemoteImageThumbnailResult.Found(result.webpBytes)

                ThumbnailResult.SourceNotFound -> RemoteImageThumbnailResult.Unavailable

                is ThumbnailResult.Failure -> {
                    logger.warn("他のサーバーの画像のサムネイルを作れなかった: $remoteUrl", result.cause)
                    RemoteImageThumbnailResult.Unavailable
                }
            }
        }
    }

    private suspend fun readImage(remoteUrl: String): ByteArray? {
        val body = fetcher.open(remoteUrl) ?: return null
        return body.use {
            try {
                when (val image = inspect(body)) {
                    is RemoteImageProxyResult.Found -> {
                        val output = ByteArrayOutputStream()
                        image.copyTo { buffer, length -> output.write(buffer, 0, length) }
                        output.toByteArray()
                    }

                    RemoteImageProxyResult.NotIssued, RemoteImageProxyResult.Unavailable -> null
                }
            } catch (_: IOException) {
                null
            }
        }
    }

    private fun isHttpUrl(url: String): Boolean {
        val scheme = runCatching { URI(url).scheme }.getOrNull()?.lowercase()
        return scheme == "http" || scheme == "https"
    }

    suspend fun <T> fetch(
        encodedUrl: String,
        signature: String,
        respond: suspend (RemoteImageProxyResult) -> T,
    ): T {
        val remoteUrl =
            runCatching { Base64.getUrlDecoder().decode(encodedUrl).decodeToString() }.getOrNull()
                ?: return respond(RemoteImageProxyResult.NotIssued)
        val signatureMatches = MessageDigest.isEqual(sign(remoteUrl).encodeToByteArray(), signature.encodeToByteArray())
        if (!signatureMatches) return respond(RemoteImageProxyResult.NotIssued)

        val body = fetcher.open(remoteUrl) ?: return respond(RemoteImageProxyResult.Unavailable)
        return body.use {
            // 応答を書き始める前の失敗なので、取れなかったこととして返せる
            val result =
                try {
                    inspect(body)
                } catch (_: IOException) {
                    RemoteImageProxyResult.Unavailable
                }
            respond(result)
        }
    }

    /**
     * 応答を書き始めた後は失敗を返せないので、形式と大きさは先頭を読んだ時点で確かめる
     */
    private suspend fun inspect(body: RemoteImageBody): RemoteImageProxyResult {
        val contentLength = body.contentLength
        if (contentLength != null && contentLength > MAX_IMAGE_BYTES) return RemoteImageProxyResult.Unavailable
        val head = body.readHead(ImageFormat.SIGNATURE_BYTES)
        val contentType = ImageFormat.detect(head)?.contentType
            ?: ICO_CONTENT_TYPE.takeIf { head.isIco() }
            ?: return RemoteImageProxyResult.Unavailable
        return RemoteImageProxyResult.Found(
            contentType = contentType,
            contentLength = contentLength,
            head = head,
            rest = body,
            maxBytes = MAX_IMAGE_BYTES,
        )
    }

    /**
     * favicon は ICO が多いので中継では通す。投稿やプロフィールの画像としては受け付けないので [ImageFormat] には入れない
     */
    private fun ByteArray.isIco(): Boolean =
        size >= ICO_SIGNATURE.size && ICO_SIGNATURE.indices.all { index -> this[index] == ICO_SIGNATURE[index] }

    /**
     * 元の画像を中継する URL の署名をサムネイルに使い回せないよう、用途も署名に含める
     */
    private fun signThumbnail(encodedUrl: String): String = sign("thumbnail:$encodedUrl")

    private fun sign(value: String): String {
        val mac = Mac.getInstance(HMAC_ALGORITHM)
        mac.init(SecretKeySpec(signingKey, HMAC_ALGORITHM))
        return base64Url.encodeToString(mac.doFinal(value.encodeToByteArray()))
    }

    companion object {
        const val PATH_PREFIX: String = "/proxy/image"
        const val THUMBNAIL_PATH_PREFIX: String = "/proxy/thumbnail"

        /**
         * Cloudflare は拡張子でキャッシュするかを決める。.bin は既定でキャッシュする拡張子に入っていて、画像の形式を名乗らずに済む
         */
        const val PATH_SUFFIX: String = ".bin"

        fun thumbnailPath(
            encodedUrl: String,
            signature: String,
        ): String = "$THUMBNAIL_PATH_PREFIX/$encodedUrl/$signature$PATH_SUFFIX"

        private const val MAX_CONCURRENT_THUMBNAILS = 8
        private val THUMBNAIL_FETCH_TIMEOUT = 15.seconds
        private const val HMAC_ALGORITHM = "HmacSHA256"
        private const val ICO_CONTENT_TYPE = "image/x-icon"
        private val ICO_SIGNATURE = byteArrayOf(0x00, 0x00, 0x01, 0x00)

        /**
         * 同じ実装の別のサーバーが配る投稿の画像も表示できるよう、こちらで受け付ける投稿の画像の上限に揃える
         */
        private const val MAX_IMAGE_BYTES = NotePostService.MAX_IMAGE_BYTES
        private val base64Url = Base64.getUrlEncoder().withoutPadding()
    }
}

sealed interface RemoteImageThumbnailResult {
    class Found(
        val webpBytes: ByteArray,
    ) : RemoteImageThumbnailResult

    /**
     * このサーバーが発行していない URL
     */
    data object NotIssued : RemoteImageThumbnailResult

    /**
     * 相手から取れないか、縮小できない
     */
    data object Unavailable : RemoteImageThumbnailResult
}

fun interface RemoteImageFetcher {
    /**
     * 取れなければ null。返した本文は呼び出し側が閉じる
     */
    suspend fun open(url: String): RemoteImageBody?
}

interface RemoteImageBody : AutoCloseable {
    /**
     * 相手が名乗った大きさ。名乗っていなければ null
     */
    val contentLength: Long?

    /**
     * [buffer] に読んだバイト数。終わりなら -1
     */
    suspend fun read(buffer: ByteArray): Int
}

private suspend fun RemoteImageBody.readHead(size: Int): ByteArray {
    var head = ByteArray(0)
    while (head.size < size) {
        val chunk = ByteArray(size - head.size)
        val read = read(chunk)
        if (read < 0) break
        head += chunk.copyOf(read)
    }
    return head
}

sealed interface RemoteImageProxyResult {
    /**
     * 本文は相手から読みながら流す。画像を丸ごとメモリに載せない
     */
    class Found(
        val contentType: String,
        val contentLength: Long?,
        private val head: ByteArray,
        private val rest: RemoteImageBody,
        private val maxBytes: Int,
    ) : RemoteImageProxyResult {
        /**
         * 上限を超えたら [IOException] で打ち切る。応答を書き始めた後なので、接続を切るしかない
         */
        suspend fun copyTo(write: suspend (buffer: ByteArray, length: Int) -> Unit) {
            write(head, head.size)
            var total = head.size.toLong()
            val buffer = ByteArray(COPY_BUFFER_BYTES)
            while (true) {
                val read = rest.read(buffer)
                if (read < 0) return
                total += read
                if (total > maxBytes) throw IOException("画像が上限 $maxBytes バイトを超えた")
                write(buffer, read)
            }
        }

        private companion object {
            const val COPY_BUFFER_BYTES = 64 * 1024
        }
    }

    /**
     * このサーバーが発行していない URL
     */
    data object NotIssued : RemoteImageProxyResult

    /**
     * 相手から取れないか、受け付ける画像の形式ではない
     */
    data object Unavailable : RemoteImageProxyResult
}
