package net.matsudamper.kmp.activitypub.federation

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.RangeUnits
import io.ktor.http.contentRangeHeaderValue
import io.ktor.http.parseRangesSpecifier
import io.ktor.server.request.header
import io.ktor.server.request.uri
import io.ktor.server.response.header
import io.ktor.server.response.respondBytes
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingCall
import io.ktor.server.routing.get
import net.matsudamper.kmp.activitypub.imagestorage.ImagePath
import net.matsudamper.kmp.activitypub.imagestorage.ImageStorage
import net.matsudamper.kmp.activitypub.imagestorage.ThumbnailRenderer
import net.matsudamper.kmp.activitypub.imagestorage.ThumbnailResult
import net.matsudamper.kmp.activitypub.logic.NoteImageUrls
import net.matsudamper.kmp.activitypub.repository.NoteRepository
import net.matsudamper.kmp.activitypub.shared.NoteImagePublicId
import net.matsudamper.kmp.activitypub.telemetry.withOpenTelemetryContext
import org.slf4j.LoggerFactory

/**
 * 投稿に付けた画像や動画を返す。他のサーバーは投稿を受け取った後にここへ取りに来る
 */
internal class NoteImageFiles(
    private val noteRepository: NoteRepository,
    private val imageStorage: ImageStorage,
    private val thumbnailRenderer: ThumbnailRenderer?,
) {
    private val logger = LoggerFactory.getLogger(NoteImageFiles::class.java)

    suspend fun find(publicId: String): NoteImageFile = withOpenTelemetryContext {
        val stored = noteRepository.findImage(NoteImagePublicId(publicId)) ?: return@withOpenTelemetryContext NoteImageFile.NotFound
        val request = ImageStorage.GetRequest(ownerAccountId = stored.ownerAccountId, path = ImagePath(stored.image.path))
        when (val result = imageStorage.get(request)) {
            // 置き場の申告ではなく、受け付けたときに判定した形式で返す
            is ImageStorage.GetResult.Success -> NoteImageFile.Found(bytes = result.bytes, contentType = stored.image.contentType)

            ImageStorage.GetResult.NotFound -> NoteImageFile.NotFound

            is ImageStorage.GetResult.Failure -> {
                logger.error("投稿の画像を取れなかった: ${stored.image.path}", result.cause)
                NoteImageFile.Unavailable
            }
        }
    }

    suspend fun findThumbnail(publicId: String): NoteImageFile = withOpenTelemetryContext {
        val renderer = thumbnailRenderer ?: return@withOpenTelemetryContext NoteImageFile.NotFound
        val stored = noteRepository.findImage(NoteImagePublicId(publicId)) ?: return@withOpenTelemetryContext NoteImageFile.NotFound
        if (!stored.image.contentType.startsWith("image/")) return@withOpenTelemetryContext NoteImageFile.NotFound
        when (val result = renderer.renderStoredImage(ownerAccountId = stored.ownerAccountId, path = ImagePath(stored.image.path))) {
            is ThumbnailResult.Success -> NoteImageFile.Found(bytes = result.webpBytes, contentType = "image/webp")

            ThumbnailResult.SourceNotFound -> NoteImageFile.NotFound

            is ThumbnailResult.Failure -> {
                logger.error("投稿の画像のサムネイルを作れなかった: ${stored.image.path}", result.cause)
                NoteImageFile.Unavailable
            }
        }
    }
}

internal sealed interface NoteImageFile {
    class Found(
        val bytes: ByteArray,
        val contentType: String,
    ) : NoteImageFile

    data object NotFound : NoteImageFile

    data object Unavailable : NoteImageFile
}

/**
 * 画像は差し替えないので、URL ごとに長く覚えさせてよい
 */
internal fun Route.noteImageRoutes(files: NoteImageFiles) {
    get("${NoteImageUrls.PATH_PREFIX}/{publicId}") {
        call.response.header(CONTENT_TYPE_OPTIONS_HEADER, "nosniff")
        when (val file = files.find(call.parameters["publicId"].orEmpty())) {
            is NoteImageFile.Found -> {
                call.response.header(HttpHeaders.CacheControl, "public, max-age=31536000, immutable")
                call.response.header(HttpHeaders.AcceptRanges, "bytes")
                call.respondFile(file)
            }

            // 投稿が消えれば画像も出さなくなるので、見つからないことは覚えさせない
            NoteImageFile.NotFound -> {
                call.response.header(HttpHeaders.CacheControl, "no-store")
                call.respondBytes(bytes = byteArrayOf(), status = HttpStatusCode.NotFound)
            }

            NoteImageFile.Unavailable -> {
                call.response.header(HttpHeaders.CacheControl, "no-store")
                call.respondBytes(bytes = byteArrayOf(), status = HttpStatusCode.ServiceUnavailable)
            }
        }
    }
}

/**
 * 縮小は重いので Cloudflare に edge でキャッシュさせる。キャッシュを避けて繰り返し縮小させられないよう、発行した形そのままの URL だけを受け付ける
 */
internal fun Route.noteImageThumbnailRoutes(files: NoteImageFiles) {
    get("${NoteImageUrls.PATH_PREFIX}/{publicId}${NoteImageUrls.THUMBNAIL_PATH_SUFFIX}") {
        call.response.header(CONTENT_TYPE_OPTIONS_HEADER, "nosniff")
        val publicId = NoteImagePublicId(call.parameters["publicId"].orEmpty())
        val file = if (call.request.uri == NoteImageUrls.thumbnailPath(publicId)) files.findThumbnail(publicId.value) else NoteImageFile.NotFound
        when (file) {
            is NoteImageFile.Found -> {
                call.response.header(HttpHeaders.CacheControl, "public, max-age=31536000, immutable")
                call.respondBytes(bytes = file.bytes, contentType = ContentType.parse(file.contentType), status = HttpStatusCode.OK)
            }

            NoteImageFile.NotFound -> {
                call.response.header(HttpHeaders.CacheControl, "no-store")
                call.respondBytes(bytes = byteArrayOf(), status = HttpStatusCode.NotFound)
            }

            NoteImageFile.Unavailable -> {
                call.response.header(HttpHeaders.CacheControl, "no-store")
                call.respondBytes(bytes = byteArrayOf(), status = HttpStatusCode.BadGateway)
            }
        }
    }
}

/**
 * Safari は動画を Range で少しずつ読み、206 が返らないと再生しない。範囲は 1 つだけ受け付け、複数なら全体を返す
 */
private suspend fun RoutingCall.respondFile(file: NoteImageFile.Found) {
    val contentType = ContentType.parse(file.contentType)
    val rangeHeader = request.header(HttpHeaders.Range)
    if (rangeHeader == null) {
        respondBytes(bytes = file.bytes, contentType = contentType, status = HttpStatusCode.OK)
        return
    }
    val totalLength = file.bytes.size.toLong()
    val ranges = parseRangesSpecifier(rangeHeader)?.takeIf { it.unit == RangeUnits.Bytes.unitToken }?.merge(totalLength)
    when {
        ranges == null || ranges.size > 1 -> respondBytes(bytes = file.bytes, contentType = contentType, status = HttpStatusCode.OK)

        ranges.isEmpty() -> {
            response.header(HttpHeaders.ContentRange, contentRangeHeaderValue(range = null, fullLength = totalLength, unit = RangeUnits.Bytes))
            respondBytes(bytes = byteArrayOf(), status = HttpStatusCode.RequestedRangeNotSatisfiable)
        }

        else -> {
            val range = ranges.single()
            response.header(HttpHeaders.ContentRange, contentRangeHeaderValue(range = range, fullLength = totalLength, unit = RangeUnits.Bytes))
            respondBytes(
                bytes = file.bytes.copyOfRange(range.first.toInt(), range.last.toInt() + 1),
                contentType = contentType,
                status = HttpStatusCode.PartialContent,
            )
        }
    }
}

private const val CONTENT_TYPE_OPTIONS_HEADER = "X-Content-Type-Options"
