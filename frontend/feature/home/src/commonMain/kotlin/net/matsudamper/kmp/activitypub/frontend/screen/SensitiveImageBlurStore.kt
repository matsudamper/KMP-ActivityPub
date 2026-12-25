package net.matsudamper.kmp.activitypub.frontend.screen

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.koin.core.annotation.Singleton

/**
 * 閲覧注意の画像の開け閉めを、すべての画面で共有する
 */
@Singleton
internal class SensitiveImageBlurStore {
    private val mutableStateFlow = MutableStateFlow(SensitiveImageBlur.Initial)
    val stateFlow: StateFlow<SensitiveImageBlur> = mutableStateFlow.asStateFlow()

    fun toggleAll() {
        mutableStateFlow.update {
            SensitiveImageBlur.Initial.copy(blurredByDefault = !it.blurredByDefault)
        }
    }

    fun setToggled(imageUrls: List<String>, toggled: Boolean) {
        mutableStateFlow.update {
            it.copy(toggledImageUrls = if (toggled) it.toggledImageUrls + imageUrls else it.toggledImageUrls - imageUrls.toSet())
        }
    }

    fun reset() {
        mutableStateFlow.value = SensitiveImageBlur.Initial
    }
}

/**
 * @param toggledImageUrls 一括の表示・非表示から、個別に開け閉めして逆にしている画像。一括で切り替えたら捨てて揃える
 * @param toggleable 見ている人が開け閉めできるか
 */
internal data class SensitiveImageBlur(
    val blurredByDefault: Boolean,
    val toggledImageUrls: Set<String>,
    val toggleable: Boolean,
) {
    fun isBlurred(imageUrl: String): Boolean = blurredByDefault != (imageUrl in toggledImageUrls)

    companion object {
        val Initial = SensitiveImageBlur(blurredByDefault = true, toggledImageUrls = setOf(), toggleable = true)

        /**
         * ログインしていない人には、どの画面でも閲覧注意の画像を開かせない
         */
        val Locked = Initial.copy(toggleable = false)
    }
}
