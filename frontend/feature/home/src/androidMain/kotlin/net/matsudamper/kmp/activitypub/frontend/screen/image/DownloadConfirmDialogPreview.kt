package net.matsudamper.kmp.activitypub.frontend.screen.image

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import net.matsudamper.kmp.activitypub.frontend.screen.theme.AppTheme

@Preview
@Composable
private fun DownloadConfirmDialogPreview() {
    Box(modifier = Modifier.fillMaxSize()) {
        AppTheme(darkTheme = false) {
            DownloadConfirmDialog(
                onClickDownload = {},
                onDismiss = {},
            )
        }
    }
}
