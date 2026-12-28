package net.matsudamper.kmp.activitypub.frontend.screen.user

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.tooling.preview.Preview
import coil3.ColorImage
import coil3.annotation.ExperimentalCoilApi
import coil3.compose.AsyncImagePreviewHandler
import coil3.compose.LocalAsyncImagePreviewHandler
import net.matsudamper.kmp.activitypub.frontend.screen.UserProfileDialogFrame
import net.matsudamper.kmp.activitypub.frontend.screen.createPostBodyText
import net.matsudamper.kmp.activitypub.frontend.screen.createTextWithEmojis
import net.matsudamper.kmp.activitypub.frontend.screen.createUrlLinkedText
import net.matsudamper.kmp.activitypub.frontend.screen.theme.AppTheme
import net.matsudamper.kmp.activitypub.frontend.ui.PostItemUiState
import net.matsudamper.kmp.activitypub.frontend.ui.ProfileContentTab
import net.matsudamper.kmp.activitypub.frontend.ui.ProfileLinkUiState
import net.matsudamper.kmp.activitypub.frontend.ui.ProfileMediaUiState
import net.matsudamper.kmp.activitypub.frontend.ui.previewBoostButton
import net.matsudamper.kmp.activitypub.frontend.ui.previewFollowMenu

@OptIn(ExperimentalCoilApi::class)
@Preview
@Composable
private fun UserProfileContentPreview() {
    AppTheme(darkTheme = false) {
        CompositionLocalProvider(
            LocalInspectionMode provides true,
            LocalAsyncImagePreviewHandler provides AsyncImagePreviewHandler { ColorImage(0xFF5C6BC0.toInt()) },
        ) {
            UserProfileContent(
                uiState = UserProfileScreenUiState(
                    content = UserProfileScreenUiState.Content.Loaded(
                        acct = "@alice@example.social",
                        iconUrl = null,
                        headerUrl = "https://example.social/header.png",
                        displayName = createTextWithEmojis(text = "Alice", emojis = listOf()),
                        biography = createUrlLinkedText(content = "Kotlin と写真が好きです。\n日々のことを投稿しています。https://blog.example/alice", onOpenUrl = {}),
                        links = listOf(),
                        followMenu = previewFollowMenu(destinationName = null),
                        tabs = listOf(ProfileContentTab.Posts, ProfileContentTab.Media, ProfileContentTab.Likes),
                        selectedTab = ProfileContentTab.Posts,
                        posts = listOf(
                            PostItemUiState(
                                replyLabel = null,
                                pinnedLabelVisible = true,
                                deletedLabelVisible = false,
                                actorLabel = null,
                                iconUrl = null,
                                displayName = createTextWithEmojis(text = "Alice", emojis = listOf()),
                                acct = "@alice@example.social",
                                contentWarning = null,
                                bodyVisible = true,
                                body = createPostBodyText(content = "今日はプロフィール画面を作っています。 https://kotlinlang.org/", mentions = listOf(), emojis = listOf(), onOpenUrl = {}, onOpenProfile = {}),
                                postedAt = "2026-11-01T12:00:00Z",
                                fullPostedAt = "2026/11/01 21:00",
                                editedLabel = null,
                                linkPreviews = listOf(
                                    PostItemUiState.LinkPreview(
                                        title = "Kotlin Programming Language",
                                        siteName = "Kotlin",
                                        imageUrl = null,
                                        faviconUrl = null,
                                        linkObjectLabelVisible = false,
                                        listener = AndroidPreviewLinkPreviewListener,
                                    ),
                                ),
                                images = listOf(),
                                poll = null,
                                videos = listOf(),
                                replyCountText = "2",
                                replyListener = null,
                                quote = null,
                                favouriteCountText = "12",
                                boostCountText = "4",
                                favouriteButton = PostItemUiState.FavouriteButton(iconHighlighted = true, listener = AndroidPreviewFavouriteButtonListener),
                                boostButton = previewBoostButton(boosted = false),
                                reactionButton = null,
                                stamps = listOf(PostItemUiState.Stamp(emoji = "❤️", imageUrl = null, countText = "4", selected = false, listener = null)),
                                authorListener = null,
                                translateButton = null,
                                menuItems = listOf(PostItemUiState.MenuItem(label = "共有", listener = AndroidPreviewMenuItemListener)),
                                postListener = null,
                                shareListener = null,
                                listener = AndroidPreviewPostItemListener,
                            ),
                            PostItemUiState(
                                replyLabel = null,
                                pinnedLabelVisible = false,
                                deletedLabelVisible = false,
                                actorLabel = PostItemUiState.ActorLabel(
                                    icon = PostItemUiState.ActorLabelIcon.Boost,
                                    actorName = createTextWithEmojis(text = "Alice", emojis = listOf()),
                                    actionText = "がブースト",
                                    actors = listOf(PostItemUiState.ActorLabelActor(iconUrl = null, reaction = null)),
                                    cancelledLabelVisible = true,
                                    listener = null,
                                ),
                                iconUrl = null,
                                displayName = createTextWithEmojis(text = "Bob", emojis = listOf()),
                                acct = "@bob@remote.example",
                                contentWarning = null,
                                bodyVisible = true,
                                body = createPostBodyText(content = "フォローしていない人の投稿もブーストできます", mentions = listOf(), emojis = listOf(), onOpenUrl = {}, onOpenProfile = {}),
                                postedAt = "2026-11-01T13:00:00Z",
                                fullPostedAt = "2026/11/01 22:00",
                                editedLabel = null,
                                linkPreviews = listOf(),
                                images = listOf(),
                                poll = null,
                                videos = listOf(),
                                replyCountText = null,
                                replyListener = null,
                                quote = null,
                                favouriteCountText = null,
                                boostCountText = null,
                                favouriteButton = PostItemUiState.FavouriteButton(iconHighlighted = false, listener = AndroidPreviewFavouriteButtonListener),
                                boostButton = previewBoostButton(boosted = false),
                                reactionButton = null,
                                stamps = listOf(),
                                authorListener = null,
                                translateButton = null,
                                menuItems = listOf(PostItemUiState.MenuItem(label = "共有", listener = AndroidPreviewMenuItemListener)),
                                postListener = null,
                                shareListener = null,
                                listener = AndroidPreviewPostItemListener,
                            ),
                        ),
                        postsEmptyMessage = null,
                        postsFooter = UserProfileScreenUiState.PostsFooter.Loading,
                        media = listOf(),
                        mediaEmptyMessage = "表示できるメディアはありません",
                        mediaLoadMoreButtonVisible = false,
                        mediaFooter = UserProfileScreenUiState.PostsFooter.Loading,
                        likes = listOf(),
                        likesEmptyMessage = null,
                        likesFooter = UserProfileScreenUiState.PostsFooter.Loading,
                    ),
                    deleteNoteDialog = null,
                    reactionPickerDialog = null,
                    reactionConfirmDialog = null,
                    addFollowingGroupDialog = null,
                    blockDialog = null,
                    openOriginalMenuItemVisible = true,
                    sensitiveImagesVisibilityButtonVisible = true,
                    sensitiveImagesBlurred = true,
                    blockMenuItemsVisible = true,
                    postFabVisible = true,
                    listener = AndroidPreviewUserProfileListener,
                ),
                snackbarHostState = SnackbarHostState(),
            )
        }
    }
}

/**
 * いいねを公開しているユーザーの「いいね」のタブ。並ぶのは他の人の投稿
 */
@Preview
@Composable
private fun UserProfileContentLikesPreview() {
    AppTheme(darkTheme = false) {
        UserProfileContent(
            uiState = LocalUserUiState.copy(
                content = LocalUserContent.copy(
                    selectedTab = ProfileContentTab.Likes,
                    likes = listOf(
                        PostItemUiState(
                            replyLabel = null,
                            pinnedLabelVisible = false,
                            deletedLabelVisible = false,
                            actorLabel = null,
                            iconUrl = null,
                            displayName = createTextWithEmojis(text = "Carol", emojis = listOf()),
                            acct = "@carol@remote.example",
                            contentWarning = null,
                            bodyVisible = true,
                            body = createPostBodyText(content = "いいねした他のサーバーの投稿です", mentions = listOf(), emojis = listOf(), onOpenUrl = {}, onOpenProfile = {}),
                            postedAt = "2026-11-02T09:00:00Z",
                            fullPostedAt = "2026/11/02 18:00",
                            editedLabel = null,
                            linkPreviews = listOf(),
                            images = listOf(),
                            poll = null,
                            videos = listOf(),
                            replyCountText = null,
                            replyListener = null,
                            quote = null,
                            favouriteCountText = null,
                            boostCountText = null,
                            favouriteButton = PostItemUiState.FavouriteButton(iconHighlighted = false, listener = AndroidPreviewFavouriteButtonListener),
                            boostButton = previewBoostButton(boosted = false),
                            reactionButton = null,
                            stamps = listOf(),
                            authorListener = null,
                            translateButton = null,
                            menuItems = listOf(PostItemUiState.MenuItem(label = "共有", listener = AndroidPreviewMenuItemListener)),
                            postListener = null,
                            shareListener = null,
                            listener = AndroidPreviewPostItemListener,
                        ),
                        PostItemUiState(
                            replyLabel = null,
                            pinnedLabelVisible = false,
                            deletedLabelVisible = false,
                            actorLabel = null,
                            iconUrl = null,
                            displayName = createTextWithEmojis(text = "Alice", emojis = listOf()),
                            acct = "@alice",
                            contentWarning = null,
                            bodyVisible = true,
                            body = createPostBodyText(content = "このサーバーの人の投稿にもいいねしています", mentions = listOf(), emojis = listOf(), onOpenUrl = {}, onOpenProfile = {}),
                            postedAt = "2026-11-01T12:00:00Z",
                            fullPostedAt = "2026/11/01 21:00",
                            editedLabel = null,
                            linkPreviews = listOf(),
                            images = listOf(),
                            poll = null,
                            videos = listOf(),
                            replyCountText = null,
                            replyListener = null,
                            quote = null,
                            favouriteCountText = "3",
                            boostCountText = null,
                            favouriteButton = PostItemUiState.FavouriteButton(iconHighlighted = false, listener = AndroidPreviewFavouriteButtonListener),
                            boostButton = previewBoostButton(boosted = false),
                            reactionButton = null,
                            stamps = listOf(),
                            authorListener = null,
                            translateButton = null,
                            menuItems = listOf(PostItemUiState.MenuItem(label = "共有", listener = AndroidPreviewMenuItemListener)),
                            postListener = null,
                            shareListener = null,
                            listener = AndroidPreviewPostItemListener,
                        ),
                    ),
                ),
            ),
            snackbarHostState = SnackbarHostState(),
        )
    }
}

@Preview
@Composable
private fun UserProfileContentLocalUserPreview() {
    AppTheme(darkTheme = false) {
        UserProfileContent(
            uiState = LocalUserUiState,
            snackbarHostState = SnackbarHostState(),
        )
    }
}

@Preview(widthDp = 1200, heightDp = 800)
@Composable
private fun UserProfileDialogPreview() {
    AppTheme(darkTheme = false) {
        Box(
            modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)),
            contentAlignment = Alignment.Center,
        ) {
            UserProfileDialogFrame {
                UserProfileContent(
                    uiState = LocalUserUiState,
                    snackbarHostState = SnackbarHostState(),
                )
            }
        }
    }
}

@Preview
@Composable
private fun UserProfileContentMediaPreview() {
    AppTheme(darkTheme = false) {
        UserProfileContent(
            uiState = UserProfileScreenUiState(
                content = UserProfileScreenUiState.Content.Loaded(
                    acct = "@alice@example.social",
                    iconUrl = null,
                    headerUrl = null,
                    displayName = createTextWithEmojis(text = "Alice", emojis = listOf()),
                    biography = null,
                    links = listOf(),
                    followMenu = previewFollowMenu(destinationName = null),
                    tabs = listOf(ProfileContentTab.Posts, ProfileContentTab.Media),
                    selectedTab = ProfileContentTab.Media,
                    posts = listOf(),
                    postsEmptyMessage = "表示できる投稿はありません",
                    postsFooter = UserProfileScreenUiState.PostsFooter.None,
                    media = List(7) { index ->
                        ProfileMediaUiState(
                            url = "https://example.social/media/$index.png",
                            description = null,
                            blurred = index == 1,
                            listener = AndroidPreviewMediaListener,
                        )
                    },
                    mediaEmptyMessage = null,
                    mediaLoadMoreButtonVisible = false,
                    mediaFooter = UserProfileScreenUiState.PostsFooter.None,
                    likes = listOf(),
                    likesEmptyMessage = null,
                    likesFooter = UserProfileScreenUiState.PostsFooter.None,
                ),
                deleteNoteDialog = null,
                reactionPickerDialog = null,
                reactionConfirmDialog = null,
                addFollowingGroupDialog = null,
                blockDialog = null,
                openOriginalMenuItemVisible = true,
                sensitiveImagesVisibilityButtonVisible = true,
                sensitiveImagesBlurred = true,
                blockMenuItemsVisible = true,
                postFabVisible = true,
                listener = AndroidPreviewUserProfileListener,
            ),
            snackbarHostState = SnackbarHostState(),
        )
    }
}

/**
 * プロフィールを先に出し、投稿を読んでいる間
 */
@Preview
@Composable
private fun UserProfileContentPostsLoadingPreview() {
    AppTheme(darkTheme = false) {
        UserProfileContent(
            uiState = LocalUserUiState.copy(
                content = LocalUserContent.copy(
                    postsEmptyMessage = null,
                    postsFooter = UserProfileScreenUiState.PostsFooter.Loading,
                    mediaEmptyMessage = null,
                    mediaLoadMoreButtonVisible = false,
                    mediaFooter = UserProfileScreenUiState.PostsFooter.Loading,
                ),
            ),
            snackbarHostState = SnackbarHostState(),
        )
    }
}

@Preview
@Composable
private fun UserProfileContentLoadMoreErrorPreview() {
    AppTheme(darkTheme = false) {
        UserProfileContent(
            uiState = LocalUserUiState.copy(
                content = LocalUserContent.copy(
                    postsEmptyMessage = null,
                    postsFooter = UserProfileScreenUiState.PostsFooter.Error("相手のサーバーから投稿を読めなかった"),
                ),
            ),
            snackbarHostState = SnackbarHostState(),
        )
    }
}

@Preview
@Composable
private fun UserProfileContentNotFoundPreview() {
    AppTheme(darkTheme = false) {
        UserProfileContent(
            uiState = UserProfileScreenUiState(
                content = UserProfileScreenUiState.Content.NotFound,
                deleteNoteDialog = null,
                reactionPickerDialog = null,
                reactionConfirmDialog = null,
                addFollowingGroupDialog = null,
                blockDialog = null,
                openOriginalMenuItemVisible = false,
                sensitiveImagesVisibilityButtonVisible = false,
                sensitiveImagesBlurred = true,
                blockMenuItemsVisible = false,
                postFabVisible = false,
                listener = AndroidPreviewUserProfileListener,
            ),
            snackbarHostState = SnackbarHostState(),
        )
    }
}

@Preview
@Composable
private fun UserProfileBlockDialogPreview() {
    AppTheme(darkTheme = false) {
        UserProfileContent(
            uiState = LocalUserUiState.copy(
                blockDialog = UserProfileScreenUiState.BlockDialog(
                    title = "アカウントをブロック",
                    message = "@alice@example.social の投稿・ブースト・通知を表示しなくなります。設定のアカウントブロックから解除できます",
                    buttonsEnabled = true,
                    listener = AndroidPreviewBlockDialogListener,
                ),
            ),
            snackbarHostState = SnackbarHostState(),
        )
    }
}

@Preview
@Composable
private fun UserProfileBlockServerDialogPreview() {
    AppTheme(darkTheme = false) {
        UserProfileContent(
            uiState = LocalUserUiState.copy(
                blockDialog = UserProfileScreenUiState.BlockDialog(
                    title = "サーバーをブロック",
                    message = "example.social のユーザーの投稿・ブースト・通知を表示しなくなります。設定のサーバーブロックから解除できます",
                    buttonsEnabled = true,
                    listener = AndroidPreviewBlockDialogListener,
                ),
            ),
            snackbarHostState = SnackbarHostState(),
        )
    }
}

/**
 * DropdownMenu はポップアップで出してスナップショットに写らないので、項目だけを並べる
 */
@Preview
@Composable
private fun UserProfileTopBarMenuPreview() {
    AppTheme(darkTheme = false) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainer) {
            TopBarMenuItems(
                blockMenuItemsVisible = true,
                listener = AndroidPreviewUserProfileListener,
                onItemClick = {},
            )
        }
    }
}

private object AndroidPreviewBlockDialogListener : UserProfileScreenUiState.BlockDialogListener {
    override fun onClickBlock() = Unit

    override fun onDismiss() = Unit
}

private val LocalUserContent = UserProfileScreenUiState.Content.Loaded(
    acct = "@bob@local.example",
    iconUrl = null,
    headerUrl = null,
    displayName = createTextWithEmojis(text = "Bob", emojis = listOf()),
    biography = createUrlLinkedText(content = "ローカルのユーザーです。", onOpenUrl = {}),
    links = listOf(
        ProfileLinkUiState(name = "GitHub", url = "https://github.com/bob", listener = AndroidPreviewProfileLinkListener),
        ProfileLinkUiState(name = "Blog", url = "https://blog.example/bob/very/long/path/to/the/article", listener = AndroidPreviewProfileLinkListener),
    ),
    followMenu = null,
    tabs = listOf(ProfileContentTab.Posts, ProfileContentTab.Media, ProfileContentTab.Likes),
    selectedTab = ProfileContentTab.Posts,
    posts = listOf(),
    postsEmptyMessage = "表示できる投稿はありません",
    postsFooter = UserProfileScreenUiState.PostsFooter.None,
    media = listOf(),
    mediaEmptyMessage = "表示できるメディアはありません",
    mediaLoadMoreButtonVisible = false,
    mediaFooter = UserProfileScreenUiState.PostsFooter.None,
    likes = listOf(),
    likesEmptyMessage = null,
    likesFooter = UserProfileScreenUiState.PostsFooter.None,
)

private val LocalUserUiState = UserProfileScreenUiState(
    content = LocalUserContent,
    deleteNoteDialog = null,
    reactionPickerDialog = null,
    reactionConfirmDialog = null,
    addFollowingGroupDialog = null,
    blockDialog = null,
    openOriginalMenuItemVisible = true,
    sensitiveImagesVisibilityButtonVisible = true,
    sensitiveImagesBlurred = true,
    blockMenuItemsVisible = false,
    postFabVisible = true,
    listener = AndroidPreviewUserProfileListener,
)

private object AndroidPreviewUserProfileListener : UserProfileScreenUiState.Listener {
    override fun onClickRetry() = Unit

    override fun onClickClose() = Unit

    override fun onClickTab(tab: ProfileContentTab) = Unit

    override fun onClickOpenOriginal() = Unit

    override fun onClickBlockServer() = Unit

    override fun onClickBlockAccount() = Unit

    override fun onScrolledToEnd() = Unit

    override fun onClickRetryLoadMore() = Unit

    override fun onClickLoadMoreMedia() = Unit

    override fun onClickSensitiveImagesVisibility() = Unit

    override fun onClickPostFab() = Unit
}

private object AndroidPreviewMediaListener : ProfileMediaUiState.Listener {
    override fun onClick() = Unit
}

private object AndroidPreviewPostItemListener : PostItemUiState.Listener {
    override fun onVisible() = Unit
}

private object AndroidPreviewLinkPreviewListener : PostItemUiState.LinkPreviewListener {
    override fun onClick() = Unit
}

private object AndroidPreviewProfileLinkListener : ProfileLinkUiState.Listener {
    override fun onClick() = Unit
}

private object AndroidPreviewFavouriteButtonListener : PostItemUiState.FavouriteButtonListener {
    override fun onClick() = Unit
}

private object AndroidPreviewMenuItemListener : PostItemUiState.MenuItemListener {
    override fun onClick() = Unit
}
