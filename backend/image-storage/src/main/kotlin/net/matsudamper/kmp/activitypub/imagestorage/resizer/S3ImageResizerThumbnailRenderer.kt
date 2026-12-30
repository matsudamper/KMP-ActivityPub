package net.matsudamper.kmp.activitypub.imagestorage.resizer

import java.io.IOException
import java.net.URI
import java.time.Duration
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import net.matsudamper.kmp.activitypub.imagestorage.ImagePath
import net.matsudamper.kmp.activitypub.imagestorage.ThumbnailRenderer
import net.matsudamper.kmp.activitypub.imagestorage.ThumbnailResult
import net.matsudamper.kmp.activitypub.imagestorage.s3.toS3ObjectKey
import net.matsudamper.kmp.activitypub.oidc.WebIdentityTokenIssuer
import net.matsudamper.kmp.activitypub.shared.AccountId
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * https://github.com/matsudamper/s3-image-resizer に縮小させる
 *
 * @param audience resizer の OIDC_AUDIENCE と揃える。resizer は受け取ったトークンをそのまま STS に渡すので、STS の Audience とも揃える
 */
class S3ImageResizerThumbnailRenderer(
    endpoint: URI,
    private val bucket: String,
    private val audience: String,
    private val tokenIssuer: WebIdentityTokenIssuer,
) : ThumbnailRenderer {
    private val renderS3Url: HttpUrl = endpoint.toString().toHttpUrl().newBuilder().addPathSegments("v1/render/s3").build()
    private val renderBodyUrl: HttpUrl =
        endpoint.toString().toHttpUrl().newBuilder()
            .addPathSegments("v1/render/body")
            .addQueryParameter("shortSide", MAX_SIDE_PIXELS.toString())
            .addQueryParameter("maxLongSide", MAX_SIDE_PIXELS.toString())
            .addQueryParameter("quality", QUALITY.toString())
            .build()

    /**
     * 空きを待つ間、resizer は本文を読まず応答も返さない。resizer の REQUEST_TIMEOUT より先に諦めないよう、個々の読み書きの時間では切らない
     */
    private val client: OkHttpClient =
        OkHttpClient.Builder()
            .connectTimeout(Duration.ofSeconds(5))
            .readTimeout(Duration.ZERO)
            .writeTimeout(Duration.ZERO)
            .callTimeout(Duration.ofSeconds(70))
            .build()

    /**
     * 待っている呼び出しが Dispatchers.IO のスレッドを使い切り、他の処理まで止まるのを防ぐ
     */
    private val callLimit = Semaphore(MAX_CONCURRENT_CALLS)

    override suspend fun renderStoredImage(
        ownerAccountId: AccountId,
        path: ImagePath,
    ): ThumbnailResult {
        val body =
            buildJsonObject {
                putJsonObject("source") {
                    put("bucket", bucket)
                    put("key", path.toS3ObjectKey())
                }
                putJsonObject("resize") {
                    put("shortSide", MAX_SIDE_PIXELS)
                    put("maxLongSide", MAX_SIDE_PIXELS)
                }
                putJsonObject("output") {
                    put("format", "webp")
                    put("quality", QUALITY)
                }
            }
        return call(
            url = renderS3Url,
            subject = ownerAccountId.value.toString(),
            body = body.toString().toRequestBody("application/json".toMediaType()),
        )
    }

    override suspend fun renderImage(bytes: ByteArray): ThumbnailResult = call(
        url = renderBodyUrl,
        subject = REMOTE_IMAGE_SUBJECT,
        body = bytes.toRequestBody("application/octet-stream".toMediaType()),
    )

    private suspend fun call(
        url: HttpUrl,
        subject: String,
        body: RequestBody,
    ): ThumbnailResult = callLimit.withPermit {
        try {
            runInterruptible(Dispatchers.IO) {
                val token = tokenIssuer.issue(subject = subject, name = subject, audience = audience, ttl = TOKEN_TTL)
                val request =
                    Request.Builder()
                        .url(url)
                        .header("Authorization", "Bearer $token")
                        .post(body)
                        .build()
                client.newCall(request).execute().use { response ->
                    when (response.code) {
                        200 -> ThumbnailResult.Success(response.body.bytes())
                        404 -> ThumbnailResult.SourceNotFound
                        else -> ThumbnailResult.Failure(IOException("resizer が ${response.code} を返した: ${response.body.string()}"))
                    }
                }
            }
        } catch (e: IOException) {
            ThumbnailResult.Failure(e)
        }
    }

    private companion object {
        const val MAX_SIDE_PIXELS = 600
        const val QUALITY = 60
        const val MAX_CONCURRENT_CALLS = 8

        /**
         * 他のサーバーの画像には持ち主のアカウントが無い
         */
        const val REMOTE_IMAGE_SUBJECT = "remote-image"

        /**
         * resizer は空きを待った後にも STS へ渡すので、待つ時間より長くする
         */
        val TOKEN_TTL: Duration = Duration.ofMinutes(5)
    }
}
