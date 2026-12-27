package net.matsudamper.kmp.activitypub.frontend.screen.logingate

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import net.matsudamper.kmp.activitypub.frontend.screen.theme.AppTheme

@Preview
@Composable
private fun LoginGateStatusContentLoadingPreview() {
    AppTheme(darkTheme = false) {
        LoginGateStatusContent(
            uiState = LoginGateUiState(
                content = LoginGateUiState.Content.Loading,
                listener = AndroidPreviewLoginGateListener,
            ),
        )
    }
}

@Preview
@Composable
private fun LoginGateStatusContentErrorPreview() {
    AppTheme(darkTheme = false) {
        LoginGateStatusContent(
            uiState = LoginGateUiState(
                content = LoginGateUiState.Content.Error(message = "ネットワークエラー"),
                listener = AndroidPreviewLoginGateListener,
            ),
        )
    }
}

@Preview
@Composable
private fun LoginGateStatusContentErrorLoginPreview() {
    AppTheme(darkTheme = false) {
        LoginGateStatusContent(
            uiState = LoginGateUiState(
                content = LoginGateUiState.Content.Error(message = "ネットワークエラー"),
                listener = AndroidPreviewLoginGateListener,
            ),
            onClickOpenLogin = {},
        )
    }
}

private object AndroidPreviewLoginGateListener : LoginGateUiState.Listener {
    override fun onLoggedIn() = Unit

    override fun onClickRetry() = Unit
}
