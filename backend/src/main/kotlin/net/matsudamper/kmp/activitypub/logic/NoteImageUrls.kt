package net.matsudamper.kmp.activitypub.logic

import net.matsudamper.kmp.activitypub.shared.NoteImagePublicId

/**
 * 投稿に付けた画像の URL。他のサーバーにも画面にも同じものを見せる。
 * 相手は投稿を受け取った後に画像を取りに来るので、期限の付く置き場の URL は使わない
 */
class NoteImageUrls(
    private val domain: String,
    private val thumbnailAvailable: Boolean,
) {
    fun url(publicId: NoteImagePublicId): String = "https://$domain$PATH_PREFIX/${publicId.value}"

    /**
     * 画面で小さく出すための URL。サムネイルを作れなければ元の画像の URL
     */
    fun thumbnailUrl(publicId: NoteImagePublicId): String =
        if (thumbnailAvailable) "https://$domain${thumbnailPath(publicId)}" else url(publicId)

    companion object {
        const val PATH_PREFIX: String = "/media"
        const val THUMBNAIL_PATH_SUFFIX: String = "/thumbnail"

        fun thumbnailPath(publicId: NoteImagePublicId): String = "$PATH_PREFIX/${publicId.value}$THUMBNAIL_PATH_SUFFIX"
    }
}
