package net.matsudamper.kmp.activitypub

import net.matsudamper.kmp.activitypub.imagestorage.ImagePath
import net.matsudamper.kmp.activitypub.imagestorage.ThumbnailRenderer
import net.matsudamper.kmp.activitypub.imagestorage.ThumbnailResult
import net.matsudamper.kmp.activitypub.shared.AccountId

internal class FakeThumbnailRenderer(
    private val result: ThumbnailResult,
) : ThumbnailRenderer {
    val storedImages: MutableList<ImagePath> = mutableListOf()
    val images: MutableList<ByteArray> = mutableListOf()

    override suspend fun renderStoredImage(
        ownerAccountId: AccountId,
        path: ImagePath,
    ): ThumbnailResult {
        storedImages += path
        return result
    }

    override suspend fun renderImage(bytes: ByteArray): ThumbnailResult {
        images += bytes
        return result
    }
}
