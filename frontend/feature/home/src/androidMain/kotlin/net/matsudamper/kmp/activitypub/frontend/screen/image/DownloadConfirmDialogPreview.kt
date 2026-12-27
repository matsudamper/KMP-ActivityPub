package net.matsudamper.kmp.activitypub.frontend.screen.image

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import net.matsudamper.kmp.activitypub.frontend.screen.theme.AppTheme

@Preview
@Composable
private fun DownloadConfirmDialogPreview() {
    AppTheme(darkTheme = false) {
        DownloadConfirmDialog(
            onClickDownload = {},
            onDismiss = {},
        )
    }
}
