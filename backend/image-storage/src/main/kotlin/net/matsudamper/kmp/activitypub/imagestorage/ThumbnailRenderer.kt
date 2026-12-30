package net.matsudamper.kmp.activitypub.imagestorage

import net.matsudamper.kmp.activitypub.shared.AccountId

/**
 * 画像を決まった大きさの WebP に縮小する。結果はどこにも残さない
 */
interface ThumbnailRenderer {
    /**
     * [ImageStorage] に置いた画像を縮小する
     */
    suspend fun renderStoredImage(
        ownerAccountId: AccountId,
        path: ImagePath,
    ): ThumbnailResult

    suspend fun renderImage(bytes: ByteArray): ThumbnailResult
}

sealed interface ThumbnailResult {
    class Success(
        val webpBytes: ByteArray,
    ) : ThumbnailResult

    data object SourceNotFound : ThumbnailResult

    data class Failure(val cause: Throwable) : ThumbnailResult
}
