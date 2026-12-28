package net.matsudamper.kmp.activitypub.frontend.screen

import net.matsudamper.kmp.activitypub.frontend.logic.user.UserPostImage
import net.matsudamper.kmp.activitypub.frontend.ui.PostItemUiState

internal fun createPostImage(
    image: UserPostImage,
    sensitive: Boolean,
    sensitiveImageBlur: SensitiveImageBlur,
    onOpen: () -> Unit,
    onToggleBlur: (toggled: Boolean) -> Unit,
): PostItemUiState.Image {
    val blurred = sensitive && sensitiveImageBlur.isBlurred(image.url)
    val toggled = image.url !in sensitiveImageBlur.toggledImageUrls
    return PostItemUiState.Image(
        url = image.thumbnailUrl,
        description = image.description,
        blurToggleButtonVisible = sensitive && sensitiveImageBlur.toggleable,
        clickEnabled = !blurred || sensitiveImageBlur.toggleable,
        blurred = blurred,
        listener = object : PostItemUiState.ImageListener {
            override fun onClick() {
                if (blurred) {
                    onToggleBlur(toggled)
                } else {
                    onOpen()
                }
            }

            override fun onClickBlurToggle() {
                onToggleBlur(toggled)
            }
        },
    )
}
