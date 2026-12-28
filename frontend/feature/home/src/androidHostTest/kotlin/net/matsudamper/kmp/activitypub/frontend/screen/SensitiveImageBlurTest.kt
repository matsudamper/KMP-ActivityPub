package net.matsudamper.kmp.activitypub.frontend.screen

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import net.matsudamper.kmp.activitypub.frontend.logic.user.UserPostImage
import net.matsudamper.kmp.activitypub.frontend.ui.PostItemUiState

class SensitiveImageBlurTest {
    private val store = SensitiveImageBlurStore()

    @Test
    fun `個別に開いた画像だけぼかしが外れ、もう一度押すと戻る`() {
        createImage(blur = store.stateFlow.value).listener.onClickBlurToggle()

        assertFalse(store.stateFlow.value.isBlurred(IMAGE_URL))
        assertTrue(store.stateFlow.value.isBlurred("https://example.com/other.png"))

        createImage(blur = store.stateFlow.value).listener.onClickBlurToggle()

        assertTrue(store.stateFlow.value.isBlurred(IMAGE_URL))
    }

    @Test
    fun `一括で切り替えると個別に開け閉めした分も揃う`() {
        store.setToggled(imageUrls = listOf(IMAGE_URL), toggled = true)

        store.toggleAll()
        assertFalse(store.stateFlow.value.isBlurred(IMAGE_URL))

        store.toggleAll()
        assertTrue(store.stateFlow.value.isBlurred(IMAGE_URL))
    }

    @Test
    fun `開け閉めできない人には、閲覧注意の画像を押せずボタンも出さない`() {
        val image = createImage(blur = SensitiveImageBlur.Locked)

        assertTrue(image.blurred)
        assertFalse(image.clickEnabled)
        assertFalse(image.blurToggleButtonVisible)
    }

    @Test
    fun `reset で最初の状態に戻る`() {
        store.toggleAll()
        store.setToggled(imageUrls = listOf(IMAGE_URL), toggled = true)

        store.reset()

        assertEquals(SensitiveImageBlur.Initial, store.stateFlow.value)
    }

    private fun createImage(blur: SensitiveImageBlur): PostItemUiState.Image = createPostImage(
        image = UserPostImage(url = IMAGE_URL, thumbnailUrl = IMAGE_URL, description = null),
        sensitive = true,
        sensitiveImageBlur = blur,
        onOpen = {},
        onToggleBlur = { toggled -> store.setToggled(imageUrls = listOf(IMAGE_URL), toggled = toggled) },
    )

    private companion object {
        const val IMAGE_URL = "https://example.com/image.png"
    }
}
