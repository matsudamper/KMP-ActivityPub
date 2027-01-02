package net.matsudamper.kmp.activitypub.frontend.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import net.matsudamper.kmp.activitypub.frontend.screen.theme.AppTheme

@Preview
@Composable
private fun ReactionChangeDialogPreview() {
    Box(modifier = Modifier.fillMaxSize()) {
        AppTheme(darkTheme = false) {
            ReactionConfirmDialog(
                uiState = ReactionConfirmDialogUiState(
                    title = "リアクションを変更",
                    confirmButtonText = "変える",
                    current = ReactionConfirmDialogUiState.Emoji(emoji = "👍", imageUrl = null),
                    next = ReactionConfirmDialogUiState.Next.ToEmoji(ReactionConfirmDialogUiState.Emoji(emoji = "🎉", imageUrl = null)),
                    listener = AndroidPreviewListener,
                ),
            )
        }
    }
}

@Preview
@Composable
private fun ReactionRemoveDialogPreview() {
    Box(modifier = Modifier.fillMaxSize()) {
        AppTheme(darkTheme = false) {
            ReactionConfirmDialog(
                uiState = ReactionConfirmDialogUiState(
                    title = "リアクションを外す",
                    confirmButtonText = "外す",
                    current = ReactionConfirmDialogUiState.Emoji(emoji = "👍", imageUrl = null),
                    next = null,
                    listener = AndroidPreviewListener,
                ),
            )
        }
    }
}

@Preview
@Composable
private fun ReactionToLikeDialogPreview() {
    Box(modifier = Modifier.fillMaxSize()) {
        AppTheme(darkTheme = false) {
            ReactionConfirmDialog(
                uiState = ReactionConfirmDialogUiState(
                    title = "リアクションを変更",
                    confirmButtonText = "変える",
                    current = ReactionConfirmDialogUiState.Emoji(emoji = "👍", imageUrl = null),
                    next = ReactionConfirmDialogUiState.Next.ToLike,
                    listener = AndroidPreviewListener,
                ),
            )
        }
    }
}

private object AndroidPreviewListener : ReactionConfirmDialogUiState.Listener {
    override fun onConfirm() = Unit

    override fun onDismiss() = Unit
}
