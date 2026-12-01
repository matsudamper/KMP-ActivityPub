package net.matsudamper.kmp.activitypub.frontend.screen.home

import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlin.uuid.Uuid
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import net.matsudamper.kmp.activitypub.frontend.event.EventSender
import net.matsudamper.kmp.activitypub.frontend.following.FollowMenuController
import net.matsudamper.kmp.activitypub.frontend.graphql.HomeScreenSearchUsersQuery
import net.matsudamper.kmp.activitypub.frontend.graphql.NotificationsQuery
import net.matsudamper.kmp.activitypub.frontend.logic.CursorPagingModel
import net.matsudamper.kmp.activitypub.frontend.logic.UpdateOperationResponseResult
import net.matsudamper.kmp.activitypub.frontend.logic.language.LanguageSettingStore
import net.matsudamper.kmp.activitypub.frontend.logic.language.TextTranslator
import net.matsudamper.kmp.activitypub.frontend.logic.timeline.ColumnWidthStore
import net.matsudamper.kmp.activitypub.frontend.logic.timeline.TimelineColumnSetting
import net.matsudamper.kmp.activitypub.frontend.logic.timeline.TimelineColumnSettingStore
import net.matsudamper.kmp.activitypub.frontend.logic.timeline.TimelineFontSize
import net.matsudamper.kmp.activitypub.frontend.logic.timeline.TimelineSource
import net.matsudamper.kmp.activitypub.frontend.logic.user.AccountStreamEvent
import net.matsudamper.kmp.activitypub.frontend.logic.user.UserApi
import net.matsudamper.kmp.activitypub.frontend.logic.user.UserFollowingGroup
import net.matsudamper.kmp.activitypub.frontend.logic.user.UserHomeTimelineResult
import net.matsudamper.kmp.activitypub.frontend.logic.user.UserLikeState
import net.matsudamper.kmp.activitypub.frontend.logic.user.UserLinkPreviewsResult
import net.matsudamper.kmp.activitypub.frontend.logic.user.UserMyProfileResult
import net.matsudamper.kmp.activitypub.frontend.logic.user.UserNotificationsPageResult
import net.matsudamper.kmp.activitypub.frontend.logic.user.UserNotificationsResult
import net.matsudamper.kmp.activitypub.frontend.logic.user.UserPostBody
import net.matsudamper.kmp.activitypub.frontend.logic.user.UserPostResolveResult
import net.matsudamper.kmp.activitypub.frontend.logic.user.UserPostSearchResult
import net.matsudamper.kmp.activitypub.frontend.logic.user.UserPostStamp
import net.matsudamper.kmp.activitypub.frontend.logic.user.UserProfileLikesResult
import net.matsudamper.kmp.activitypub.frontend.logic.user.UserProfilePostsResult
import net.matsudamper.kmp.activitypub.frontend.logic.user.UserProfileResult
import net.matsudamper.kmp.activitypub.frontend.logic.user.UserReaction
import net.matsudamper.kmp.activitypub.frontend.logic.user.UserResolveResult
import net.matsudamper.kmp.activitypub.frontend.logic.user.UserSearchResult
import net.matsudamper.kmp.activitypub.frontend.logic.user.likeState
import net.matsudamper.kmp.activitypub.frontend.logic.user.needsReloadForPin
import net.matsudamper.kmp.activitypub.frontend.logic.user.toUserNotificationsResult
import net.matsudamper.kmp.activitypub.frontend.logic.user.toUserSearchResult
import net.matsudamper.kmp.activitypub.frontend.logic.user.withBoosted
import net.matsudamper.kmp.activitypub.frontend.logic.user.withFollowing
import net.matsudamper.kmp.activitypub.frontend.logic.user.withLikeState
import net.matsudamper.kmp.activitypub.frontend.logic.user.withLiked
import net.matsudamper.kmp.activitypub.frontend.logic.user.withNextPage
import net.matsudamper.kmp.activitypub.frontend.logic.user.withPinned
import net.matsudamper.kmp.activitypub.frontend.logic.user.withPosts
import net.matsudamper.kmp.activitypub.frontend.logic.user.withUpdatedPost
import net.matsudamper.kmp.activitypub.frontend.logic.user.withoutNote
import net.matsudamper.kmp.activitypub.frontend.screen.AuthorTapAction
import net.matsudamper.kmp.activitypub.frontend.screen.CreateOpenOriginalMenuItemsUseCase
import net.matsudamper.kmp.activitypub.frontend.screen.MEDIA_AUTO_LOAD_PAGE_LIMIT_WITHOUT_MEDIA
import net.matsudamper.kmp.activitypub.frontend.screen.NoteDeletionState
import net.matsudamper.kmp.activitypub.frontend.screen.POST_TRANSLATION_FAILED_MESSAGE
import net.matsudamper.kmp.activitypub.frontend.screen.PostActorLabel
import net.matsudamper.kmp.activitypub.frontend.screen.PostTapAction
import net.matsudamper.kmp.activitypub.frontend.screen.PostTranslationSource
import net.matsudamper.kmp.activitypub.frontend.screen.PostTranslationState
import net.matsudamper.kmp.activitypub.frontend.screen.PostTranslations
import net.matsudamper.kmp.activitypub.frontend.screen.PostedAtRefreshTicker
import net.matsudamper.kmp.activitypub.frontend.screen.QuoteLoad
import net.matsudamper.kmp.activitypub.frontend.screen.ReactionChange
import net.matsudamper.kmp.activitypub.frontend.screen.ReactionConfirmation
import net.matsudamper.kmp.activitypub.frontend.screen.ReactionDecision
import net.matsudamper.kmp.activitypub.frontend.screen.ReactionPickerTarget
import net.matsudamper.kmp.activitypub.frontend.screen.ReplyTargetAuthorLoad
import net.matsudamper.kmp.activitypub.frontend.screen.confirm
import net.matsudamper.kmp.activitypub.frontend.screen.containsProfileMedia
import net.matsudamper.kmp.activitypub.frontend.screen.createActorLabelUiState
import net.matsudamper.kmp.activitypub.frontend.screen.createNoteMenuItems
import net.matsudamper.kmp.activitypub.frontend.screen.createPinMenuItems
import net.matsudamper.kmp.activitypub.frontend.screen.createPostItemQuote
import net.matsudamper.kmp.activitypub.frontend.screen.createPostItemReplyLabel
import net.matsudamper.kmp.activitypub.frontend.screen.createPostItemUiState
import net.matsudamper.kmp.activitypub.frontend.screen.createProfileMedia
import net.matsudamper.kmp.activitypub.frontend.screen.createTextWithEmojis
import net.matsudamper.kmp.activitypub.frontend.screen.createUrlLinkedText
import net.matsudamper.kmp.activitypub.frontend.screen.decideLikeTap
import net.matsudamper.kmp.activitypub.frontend.screen.decidePickedReaction
import net.matsudamper.kmp.activitypub.frontend.screen.decideStampTap
import net.matsudamper.kmp.activitypub.frontend.screen.dismiss
import net.matsudamper.kmp.activitypub.frontend.screen.loadQuote
import net.matsudamper.kmp.activitypub.frontend.screen.loadReplyTargetAuthor
import net.matsudamper.kmp.activitypub.frontend.screen.theme.AppFontSize
import net.matsudamper.kmp.activitypub.frontend.screen.toDialogUiState
import net.matsudamper.kmp.activitypub.frontend.screen.toLikeState
import net.matsudamper.kmp.activitypub.frontend.screen.withBlurToggled
import net.matsudamper.kmp.activitypub.frontend.ui.DeleteNoteDialogUiState
import net.matsudamper.kmp.activitypub.frontend.ui.PostItemUiState
import net.matsudamper.kmp.activitypub.frontend.ui.ProfileContentTab
import net.matsudamper.kmp.activitypub.frontend.ui.ProfileLinkUiState
import net.matsudamper.kmp.activitypub.frontend.ui.TimelineItemUiState
import org.koin.core.annotation.InjectedParam
import org.koin.core.annotation.KoinViewModel

@KoinViewModel
internal class HomeScreenViewModel(
    @InjectedParam private val selectedTab: HomeScreenUiState.Tab,
    private val userApi: UserApi,
    private val postedAtRefreshTicker: PostedAtRefreshTicker,
    private val createOpenOriginalMenuItems: CreateOpenOriginalMenuItemsUseCase,
    private val timelineColumnSettingStore: TimelineColumnSettingStore,
    private val columnWidthStore: ColumnWidthStore,
    private val languageSettingStore: LanguageSettingStore,
    private val textTranslator: TextTranslator,
) : ViewModel() {
    private val events = EventSender<Event>()
    internal val eventHandler = events.asHandler()
    private val postTranslations = PostTranslations(
        translator = textTranslator,
        languageSettingStore = languageSettingStore,
        coroutineScope = viewModelScope,
        onFailed = { viewModelScope.launch { events.send { it.showMessage(POST_TRANSLATION_FAILED_MESSAGE) } } },
    )
    private val viewModelStateFlow: MutableStateFlow<ViewModelState> =
        MutableStateFlow(
            ViewModelState(
                translation = PostTranslationState(viewerLanguage = null, translatorSupported = false, progressBySource = mapOf()),
                openedContentWarningPostIds = setOf(),
                selectedTab = selectedTab,
                openedColumn = null,
                columnWidths = mapOf(),
                timeline = TimelineState(
                    pullToRefreshIndicatorShowing = false,
                ),
                timelineStream = TimelineStreamState(
                    connection = TimelineStreamConnection.Receiving,
                    catchingUpAfterReconnect = false,
                ),
                linkPreviews = mapOf(),
                quotes = mapOf(),
                replyTargetAuthors = mapOf(),
                imageBlur = ImageBlurState(
                    sensitiveImagesBlurred = true,
                    toggledImageUrls = setOf(),
                ),
                notifications = NotificationsState.Loading,
                search = SearchState(
                    query = "",
                    target = SearchTarget.Users,
                    result = SearchResultState.NotSearched,
                ),
                profile = ProfileState.Loading,
                myPosts = MyPostsState.Loading,
                noteDeletion = NoteDeletionState.None,
                reactionPicker = null,
                reactionConfirmation = null,
                userContentTab = ProfileContentTab.Posts,
                timelineColumns = TimelineColumnsState(
                    settings = null,
                    mainGroupName = userApi.currentMainGroupName(),
                    followingGroups = listOf(),
                    selectedId = null,
                    editor = null,
                    deletingId = null,
                ),
            ),
        )
    private val timelineFeeds = TimelineFeeds(scope = viewModelScope, userApi = userApi)
    private var searchPaging: CursorPagingModel<HomeScreenSearchUsersQuery.Data>? = null
    private var searchJob: Job? = null
    private var searchWatchJob: Job? = null
    private var profileJob: Job? = null
    private var myPostsRetryJob: Job? = null
    private var myPostsLoadMoreJob: Job? = null
    private var myLikesLoadMoreJob: Job? = null
    private var timelineJob: Job? = null
    private var timelineLoadRequested = false
    private var pullToRefreshIndicatorJob: Job? = null
    private var timelineArrivalsJob: Job? = null
    private var notificationsJob: Job? = null
    private val followMenuController = FollowMenuController(
        scope = viewModelScope,
        userApi = userApi,
        showMessage = { message -> events.send { it.showMessage(message) } },
    )

    /**
     * 表示には使わないので ViewModelState に入れない。入れると失敗時の削除で投稿の listener が作り直され、即座に取り直しを繰り返す
     */
    private var linkPreviewRequestedPostIds = setOf<String>()

    /**
     * 返事を待たずに表示を切り替えるので、押している間かどうかは表示に使わない。続けて押されたときに送り違えないよう、返事までは受け付けない
     */
    private var likeChangingPostIds = setOf<String>()
    private var reactionPickerOpenCount = 0
    private var boostChangingPostIds = setOf<String>()

    /**
     * 続けて押されたときに送り違えないよう、返事までは受け付けない
     */
    private var pinChangingNoteIds = setOf<String>()

    private val listener = object : HomeScreenUiState.Listener {
        override fun onClickPost() {
            viewModelScope.launch {
                events.send { it.navigateToPost() }
            }
        }

        override fun onClickSettings() {
            viewModelScope.launch {
                events.send { it.navigateToSettings() }
            }
        }

        override fun onClickTab(tab: HomeScreenUiState.Tab) {
            val reselected = viewModelStateFlow.value.selectedTab == tab
            val selectedTimelineColumn = viewModelStateFlow.value.timelineColumns.selectedColumn()
            viewModelScope.launch {
                when {
                    !reselected -> events.send { it.navigateToTab(tab) }

                    // 縦並びでは選んでいるカラムのリストしか出ていない。出ていないリストはスクロールが終わらないので、選んでいるカラムだけ戻す
                    tab == HomeScreenUiState.Tab.Home -> {
                        if (selectedTimelineColumn != null) {
                            events.send { it.scrollTimelineColumnToTop(selectedTimelineColumn.id) }
                        }
                    }

                    else -> events.send { it.scrollTabToTop(tab) }
                }
            }
        }

        override fun onClickRailItem(column: HomeScreenUiState.Column) {
            viewModelStateFlow.update { it.copy(openedColumn = if (it.openedColumn == column) null else column) }
            if (viewModelStateFlow.value.openedColumn == HomeScreenUiState.Column.Notifications) loadNotifications()
        }

        override fun onClickCloseColumn(column: HomeScreenUiState.Column) {
            viewModelStateFlow.update { if (it.openedColumn == column) it.copy(openedColumn = null) else it }
        }

        override fun onResizeOpenedColumn(delta: Dp) {
            val openedColumn = viewModelStateFlow.value.openedColumn ?: return
            resizeColumn(columnKey = openedColumn.widthKey, delta = delta)
        }

        override fun onResizeOpenedColumnEnd() {
            saveColumnWidths()
        }

        override fun onClickColumnHeader(tab: HomeScreenUiState.Tab) {
            viewModelScope.launch {
                events.send { it.scrollTabToTop(tab) }
            }
        }

        override fun onPostColumnTargetChanged() {
            viewModelStateFlow.update { it.copy(openedColumn = HomeScreenUiState.Column.Post) }
        }

        override fun onPostColumnFinished() {
            onClickCloseColumn(HomeScreenUiState.Column.Post)
            // 単独の投稿画面から戻るときはホームの再表示で読み直すが、カラムではホームが出たままなので、ここで同じものを読み直す。
            // 新着受信を止めている間は流れてこないので、タイムラインも読み直さないと自分の投稿が出ない
            loadProfile()
            loadTimeline(TimelineLoadTrigger.ScreenShown)
        }

        override fun onTabChanged(tab: HomeScreenUiState.Tab) {
            viewModelStateFlow.update { it.copy(selectedTab = tab) }
            if (tab == HomeScreenUiState.Tab.Notifications) loadNotifications()
        }

        override fun onRefreshTimeline() {
            loadFollowingGroups()
            loadTimeline(TimelineLoadTrigger.PullToRefresh)
        }

        override fun onClickTimelineStreamStatus() {
            when (viewModelStateFlow.value.timelineStream.status()) {
                HomeScreenUiState.TimelineStreamStatus.Receiving,
                HomeScreenUiState.TimelineStreamStatus.WaitingToReconnect,
                -> stopTimelineArrivals()

                HomeScreenUiState.TimelineStreamStatus.Disconnected -> {
                    collectTimelineArrivals()
                    // 切れていた間の投稿は流れてこないので、読み直して埋める
                    loadTimeline(TimelineLoadTrigger.Reconnect)
                }
            }
        }

        override fun onClickSensitiveImagesVisibility() {
            viewModelStateFlow.update {
                it.copy(
                    imageBlur = ImageBlurState(
                        sensitiveImagesBlurred = !it.imageBlur.sensitiveImagesBlurred,
                        toggledImageUrls = setOf(),
                    ),
                )
            }
        }

        override fun onRefreshNotifications() {
            loadNotifications()
        }

        override fun onClickRetryNotifications() {
            loadNotifications()
        }

        override fun onScrolledToNotificationsEnd() {
            loadMoreNotifications()
        }

        override fun onClickRetryLoadMoreNotifications() {
            updateLoadedNotifications { it.copy(append = TimelineFeeds.Append.None) }
            loadMoreNotifications()
        }

        override fun onSearchQueryChanged(query: String) {
            updateSearch { it.copy(query = query) }
        }

        override fun onSearch() {
            search(query = viewModelStateFlow.value.search.query, switchesTargetByUrl = true)
        }

        override fun onClickLoadMoreSearchResult() {
            loadMoreSearchResult()
        }

        override fun onClickEditProfile() {
            viewModelScope.launch {
                events.send { it.navigateToProfileEdit() }
            }
        }

        override fun onClickRetryProfile() {
            loadProfile()
        }

        override fun onClickRetryUserPosts() {
            retryMyPosts()
        }

        override fun onClickUserContentTab(tab: ProfileContentTab) {
            viewModelStateFlow.update { it.copy(userContentTab = tab) }
        }

        override fun onScrolledToUserContentEnd() {
            // 失敗した後に自動で読み直すと、末尾にいる間は失敗を繰り返すので、ボタンを押したときだけ読み直す
            val loaded = viewModelStateFlow.value.myPosts as? MyPostsState.Loaded ?: return
            if (viewModelStateFlow.value.userContentTab == ProfileContentTab.Likes) {
                if (loaded.likes.loadErrorMessage != null) return
                loadMoreMyLikes()
            } else {
                if (loaded.posts.loadErrorMessage != null) return
                if (viewModelStateFlow.value.userContentTab == ProfileContentTab.Media && loaded.posts.mediaAutoLoadPaused) return
                loadMoreMyPosts()
            }
        }

        override fun onClickRetryLoadMoreUserContent() {
            if (viewModelStateFlow.value.userContentTab == ProfileContentTab.Likes) loadMoreMyLikes() else loadMoreMyPosts()
        }

        override fun onClickLoadMoreUserMedia() {
            updateMyPostsPages { it.copy(pagesWithoutMedia = 0) }
            loadMoreMyPosts()
        }

        override fun onClickFollowing() {
            viewModelScope.launch {
                events.send { it.navigateToFollowing() }
            }
        }

        override fun onClickFollowers() {
            viewModelScope.launch {
                events.send { it.navigateToFollowers() }
            }
        }

        override fun onClickAddTimelineColumn() {
            if (viewModelStateFlow.value.timelineColumns.settings == null) return
            updateTimelineColumns { it.copy(editor = TimelineColumnEditorState(editingId = null, name = "", sources = setOf())) }
            // 別の画面でグループを作っていることがあるので、候補を出す前に読み直す
            loadFollowingGroups()
        }

        override fun onMoveTimelineColumn(fromIndex: Int, toIndex: Int) {
            moveTimelineColumn(fromIndex = fromIndex, toIndex = toIndex)
        }

        override fun onScreenShown() {
            loadProfile()
            // 読めなかったときは空になり、グループのカラムが消えたままになるので、戻るたびに読み直す
            loadFollowingGroups()
            // 読み込みより先に購読を始め、読み込み結果との間で投稿を取りこぼしにくくする
            if (viewModelStateFlow.value.timelineStream.connection != TimelineStreamConnection.StoppedByUser) {
                collectTimelineArrivals()
            }
            loadTimeline(TimelineLoadTrigger.ScreenShown)
            val state = viewModelStateFlow.value
            if (state.selectedTab == HomeScreenUiState.Tab.Notifications || state.openedColumn == HomeScreenUiState.Column.Notifications) {
                loadNotifications()
            }
        }
    }

    private val timelineColumnEditDialogListener = object : HomeScreenUiState.TimelineColumnEditDialog.Listener {
        override fun onNameChanged(name: String) {
            updateTimelineColumnEditor { it.copy(name = name) }
        }

        override fun onClickAllSources() {
            updateTimelineColumns { state ->
                val editor = state.editor ?: return@updateTimelineColumns state
                val selectableSources = state.selectableSources()
                val allChecked = editor.sources.containsAll(selectableSources)
                state.copy(editor = editor.copy(sources = if (allChecked) editor.sources - selectableSources.toSet() else editor.sources + selectableSources))
            }
        }

        override fun onClickSave() {
            saveEditingTimelineColumn()
        }

        override fun onDismiss() {
            updateTimelineColumns { it.copy(editor = null) }
        }
    }

    private val timelineColumnDeleteDialogListener = object : HomeScreenUiState.TimelineColumnDeleteDialog.Listener {
        override fun onClickDelete() {
            val state = viewModelStateFlow.value.timelineColumns
            val column = state.settings.orEmpty().firstOrNull { it.id == state.deletingId }
            updateTimelineColumns { it.copy(deletingId = null) }
            if (column != null) {
                removeTimelineColumn(column)
            }
        }

        override fun onDismiss() {
            updateTimelineColumns { it.copy(deletingId = null) }
        }
    }

    private val searchTargetListeners: Map<SearchTarget, HomeScreenUiState.SearchTargetListener> = SearchTarget.entries.associateWith { target ->
        object : HomeScreenUiState.SearchTargetListener {
            override fun onClick() {
                changeSearchTarget(target)
            }
        }
    }

    private val deleteNoteDialogListener = object : DeleteNoteDialogUiState.Listener {
        override fun onClickDelete() {
            deleteNote()
        }

        override fun onDismiss() {
            viewModelStateFlow.update { it.copy(noteDeletion = it.noteDeletion.dismiss()) }
        }
    }

    val uiStateFlow: StateFlow<HomeScreenUiState> =
        MutableStateFlow(createUiState(viewModelStateFlow.value, followMenuController.initialSnapshot, timelineFeeds.feeds.value)).also { uiStateFlow ->
            viewModelScope.launch {
                combine(
                    viewModelStateFlow,
                    followMenuController.snapshots,
                    timelineFeeds.feeds,
                    postedAtRefreshTicker.ticks.onStart { emit(Unit) },
                ) { viewModelState, followMenu, feeds, _ ->
                    createUiState(viewModelState, followMenu, feeds)
                }.collect { uiState ->
                    uiStateFlow.value = uiState
                }
            }
        }.asStateFlow()

    init {
        viewModelScope.launch {
            // プロフィール編集で変えた内容は、ホームを出したままでも読み直さずにここで反映する
            userApi.watchMyProfile().collect { profile ->
                viewModelStateFlow.update { state ->
                    val myPosts = state.myPosts
                    state.copy(
                        profile = if (state.profile is ProfileState.Loaded) ProfileState.Loaded(profile) else state.profile,
                        myPosts = if (myPosts is MyPostsState.Loaded) myPosts.copy(owner = profile) else myPosts,
                    )
                }
            }
        }
        viewModelScope.launch {
            userApi.deletedNoteIds.collect { noteId -> removeDeletedNote(noteId) }
        }
        viewModelScope.launch {
            // タイムラインの行は購読で届く行で差し替わるが、自分の投稿の一覧は読み直す
            userApi.editedNoteIds.collect {
                val myPosts = viewModelStateFlow.value.myPosts as? MyPostsState.Loaded
                if (myPosts != null) loadMyPosts(myPosts.owner)
            }
        }
        viewModelScope.launch {
            // プロフィール画面や個別投稿画面で変えたブーストもここで反映する
            userApi.boostChanges.collect { change ->
                applyBoosted(postId = change.reactionPostId, boosted = change.boosted)
                // 自分のブーストは自分の投稿に並ぶので、付けたら読み直して加える
                val myPosts = viewModelStateFlow.value.myPosts as? MyPostsState.Loaded
                if (change.boosted && myPosts != null) loadMyPosts(myPosts.owner)
            }
        }
        viewModelScope.launch {
            // プロフィール画面や個別投稿画面で変えた固定もここで反映する
            userApi.pinChanges.collect { change ->
                timelineFeeds.updatePosts { it.withPinned(pinnableNoteId = change.noteId, pinned = change.pinned) }
                updateLoadedNotifications { it.copy(data = it.data.withPosts { post -> post.withPinned(pinnableNoteId = change.noteId, pinned = change.pinned) }) }
                updateSearchedPosts { posts -> posts.map { post -> if (post.pinnableNoteId == change.noteId) post.copy(pinned = change.pinned) else post } }
                val myPosts = viewModelStateFlow.value.myPosts as? MyPostsState.Loaded
                if (myPosts != null && myPosts.posts.posts.needsReloadForPin(pinnableNoteId = change.noteId, pinned = change.pinned)) {
                    loadMyPosts(myPosts.owner)
                } else {
                    updateMyPosts { posts -> posts.withPinned(pinnableNoteId = change.noteId, pinned = change.pinned) }
                }
            }
        }
        viewModelScope.launch {
            userApi.followingChanges.collect { change ->
                // 購読の数が変わる。自分の投稿は変わらないので読み直さない
                loadProfile(reloadsMyPosts = false)
                // 読み込み済みの投稿は前の購読先のまま振り分けられるので、読み直して今の購読先に振り分ける
                loadTimeline(TimelineLoadTrigger.FollowingChanged)
                searchPaging?.updateCache { it.withFollowing(change) }
                updateSearchResult { result ->
                    if (result is SearchResultState.Loaded) {
                        result.copy(
                            users = result.users.map { user ->
                                if (user.actorUri == change.actorUri) user.copy(following = change.following, followingGroupId = change.groupId) else user
                            },
                        )
                    } else {
                        result
                    }
                }
            }
        }
        viewModelScope.launch {
            columnWidthStore.widthsFlow.collect { widths ->
                viewModelStateFlow.update { it.copy(columnWidths = widths) }
            }
        }
        viewModelScope.launch {
            postTranslations.stateFlow.collect { translation ->
                viewModelStateFlow.update { it.copy(translation = translation) }
            }
        }
        viewModelScope.launch {
            timelineColumnSettingStore.columnsFlow.collect { settings ->
                updateTimelineColumns { it.copy(settings = settings) }
                retainTimelineSources(settings)
            }
        }
        viewModelScope.launch {
            userApi.followingGroups.collect { groups ->
                updateTimelineColumns { it.copy(followingGroups = groups) }
            }
        }
        viewModelScope.launch {
            userApi.mainGroupName.collect { mainGroupName ->
                updateTimelineColumns { it.copy(mainGroupName = mainGroupName) }
            }
        }
    }

    private fun loadFollowingGroups() {
        viewModelScope.launch { userApi.loadFollowingGroups() }
    }

    private fun updateTimelineColumns(transform: (TimelineColumnsState) -> TimelineColumnsState) {
        viewModelStateFlow.update { it.copy(timelineColumns = transform(it.timelineColumns)) }
    }

    private fun updateTimelineColumnEditor(transform: (TimelineColumnEditorState) -> TimelineColumnEditorState) {
        updateTimelineColumns { state ->
            val editor = state.editor
            if (editor == null) state else state.copy(editor = transform(editor))
        }
    }

    private fun editTimelineColumn(column: TimelineColumnSetting) {
        updateTimelineColumns {
            it.copy(editor = TimelineColumnEditorState(editingId = column.id, name = column.name, sources = column.sources))
        }
        // 別の画面でグループを作っていることがあるので、候補を出す前に読み直す
        loadFollowingGroups()
    }

    private fun saveEditingTimelineColumn() {
        val state = viewModelStateFlow.value.timelineColumns
        val settings = state.settings ?: return
        val editor = state.editor ?: return
        if (!state.editorSaveEnabled()) return
        val editingColumn = settings.firstOrNull { it.id == editor.editingId }
        val savedColumn = TimelineColumnSetting(
            id = editingColumn?.id ?: Uuid.random().toString(),
            name = editor.name.trim(),
            sources = editor.sources,
            fontSize = editingColumn?.fontSize ?: TimelineFontSize.Medium,
        )
        updateTimelineColumns { it.copy(selectedId = savedColumn.id, editor = null) }
        saveTimelineColumns(
            if (editingColumn == null) settings + savedColumn else settings.map { if (it.id == savedColumn.id) savedColumn else it },
        )
    }

    /**
     * 小さい画面で選んでいたタブを消したときは、隣のタブに移す
     */
    private fun removeTimelineColumn(column: TimelineColumnSetting) {
        val state = viewModelStateFlow.value.timelineColumns
        val settings = state.settings ?: return
        if (state.selectedColumn()?.id == column.id) {
            val removedIndex = settings.indexOfFirst { it.id == column.id }
            val remaining = settings.filterNot { it.id == column.id }
            updateTimelineColumns { it.copy(selectedId = remaining.getOrNull(removedIndex.coerceAtMost(remaining.lastIndex))?.id) }
        }
        saveTimelineColumns(settings.filterNot { it.id == column.id })
    }

    private fun moveTimelineColumn(fromIndex: Int, toIndex: Int) {
        val state = viewModelStateFlow.value.timelineColumns
        val settings = state.settings ?: return
        val movedColumn = settings.getOrNull(fromIndex) ?: return
        if (settings.getOrNull(toIndex) == null || fromIndex == toIndex) return
        // 選んでいないときは先頭を選んでいる扱いなので、並びが変わっても見ているタブが変わらないよう選んだことにする
        updateTimelineColumns { it.copy(selectedId = state.selectedColumn()?.id) }
        val withoutMoved = settings.filterIndexed { index, _ -> index != fromIndex }
        saveTimelineColumns(withoutMoved.take(toIndex) + movedColumn + withoutMoved.drop(toIndex))
    }

    private fun changeTimelineColumnFontSize(columnId: String, fontSize: TimelineFontSize) {
        val settings = viewModelStateFlow.value.timelineColumns.settings ?: return
        saveTimelineColumns(settings.map { if (it.id == columnId) it.copy(fontSize = fontSize) else it })
    }

    /**
     * 端末への書き込みは後から届くので、続けて並べ替えたときに前の並べ替えを失わないよう、先に表示へ反映する
     */
    private fun saveTimelineColumns(settings: List<TimelineColumnSetting>) {
        updateTimelineColumns { it.copy(settings = settings) }
        retainTimelineSources(settings)
        viewModelScope.launch {
            if (!timelineColumnSettingStore.save(settings)) {
                events.send { it.showMessage(TIMELINE_COLUMNS_NOT_SAVED_MESSAGE) }
            }
        }
    }

    private fun resizeColumn(columnKey: String, delta: Dp) {
        viewModelStateFlow.update { state ->
            val resized = (state.columnWidth(columnKey) + delta).coerceIn(COLUMN_MIN_WIDTH, COLUMN_MAX_WIDTH)
            state.copy(columnWidths = state.columnWidths + (columnKey to resized.value))
        }
    }

    /**
     * 動かしている間に毎回書き込むと重いので、離したときにまとめて書き込む。消したカラムの幅は残さない
     */
    private fun saveColumnWidths() {
        val state = viewModelStateFlow.value
        val existingKeys = state.timelineColumns.settings.orEmpty().map { it.id }.toSet() + HomeScreenUiState.Column.entries.map { it.widthKey }
        val widths = state.columnWidths.filterKeys { it in existingKeys }
        viewModelScope.launch {
            if (!columnWidthStore.save(widths)) {
                events.send { it.showMessage(COLUMN_WIDTHS_NOT_SAVED_MESSAGE) }
            }
        }
    }

    private fun loadProfile() {
        loadProfile(reloadsMyPosts = true)
    }

    private fun loadProfile(reloadsMyPosts: Boolean) {
        profileJob?.cancel()
        // 出している内容は読み直しの間も残す。戻るたびに読み込み中へ切り替わると画面がちらつく
        viewModelStateFlow.update {
            if (it.profile is ProfileState.Loaded) it else it.copy(profile = ProfileState.Loading)
        }
        profileJob = viewModelScope.launch {
            when (val result = userApi.myProfile()) {
                is UserMyProfileResult.Found -> {
                    viewModelStateFlow.update { it.copy(profile = ProfileState.Loaded(result)) }
                    if (reloadsMyPosts || viewModelStateFlow.value.myPosts !is MyPostsState.Loaded) loadMyPosts(result)
                }

                UserMyProfileResult.NotLoggedIn -> {
                    viewModelStateFlow.update { it.copy(profile = ProfileState.Failed(NOT_LOGGED_IN_MESSAGE)) }
                }

                is UserMyProfileResult.Failure -> {
                    viewModelStateFlow.update { it.copy(profile = ProfileState.Failed(result.message)) }
                }
            }
        }
    }

    private fun retryMyPosts() {
        val failed = viewModelStateFlow.value.myPosts as? MyPostsState.LoadFailed ?: return
        if (profileJob?.isActive == true || myPostsRetryJob?.isActive == true) return
        myPostsRetryJob = viewModelScope.launch { loadMyPosts(failed.owner) }
    }

    private suspend fun loadMyPosts(owner: UserMyProfileResult.Found) {
        viewModelStateFlow.update {
            if (it.myPosts is MyPostsState.LoadFailed) it.copy(myPosts = MyPostsState.Loading) else it
        }
        // 名前やアイコンは自分のプロフィールで読んでいるので、投稿だけを読む
        when (val result = userApi.userProfilePosts(acct = owner.username, after = null)) {
            is UserProfilePostsResult.Success -> {
                val likesResult = userApi.userProfileLikes(acct = owner.username, after = null)
                viewModelStateFlow.update { state ->
                    val current = state.myPosts as? MyPostsState.Loaded
                    state.copy(
                        myPosts = MyPostsState.Loaded(
                            owner = owner,
                            posts = current?.posts.withFirstPageReloaded(firstPage = result.posts, nextCursor = result.nextCursor, idOf = { it.postId }, isPinned = { it.pinned }),
                            likes = when (likesResult) {
                                is UserProfileLikesResult.Success ->
                                    current?.likes.withFirstPageReloaded(firstPage = likesResult.posts, nextCursor = likesResult.nextCursor, idOf = { it.id }, isPinned = { false })

                                UserProfileLikesResult.Hidden -> MyPostsPages(posts = listOf(), next = NextMyPostsPage.End, loadErrorMessage = null, pagesWithoutMedia = 0)

                                is UserProfileLikesResult.Failure -> if (current == null || current.likes.next == NextMyPostsPage.FirstPage) {
                                    MyPostsPages(posts = listOf(), next = NextMyPostsPage.FirstPage, loadErrorMessage = likesResult.message, pagesWithoutMedia = 0)
                                } else {
                                    current.likes
                                }
                            },
                        ),
                    )
                }
            }

            is UserProfilePostsResult.Failure -> myPostsFailed(owner, result.message)
        }
    }

    private fun loadMoreMyPosts() {
        if (myPostsLoadMoreJob?.isActive == true) return
        val loaded = viewModelStateFlow.value.myPosts as? MyPostsState.Loaded ?: return
        val next = loaded.posts.next
        if (next == NextMyPostsPage.End) return
        updateMyPostsPages { it.copy(loadErrorMessage = null) }
        myPostsLoadMoreJob = viewModelScope.launch { loadMyPostsPage(username = loaded.owner.username, next = next) }
    }

    /**
     * 続きが空でもまだ先があれば、続けて読む。固定した投稿だけのページなどは表示が増えず、画面の末尾の見張りでは読み進められない
     */
    private tailrec suspend fun loadMyPostsPage(username: String, next: NextMyPostsPage) {
        val result = userApi.userProfilePosts(acct = username, after = (next as? NextMyPostsPage.After)?.cursor)
        updateMyPostsPages { current ->
            // 読んでいる間に読み直していたら、読み直した一覧に古い続きを足さない
            if (current.next != next) {
                current
            } else {
                when (result) {
                    is UserProfilePostsResult.Success -> {
                        // 最初のページで固定していた投稿は、読んだ後に固定を外すと続きのページにも出る
                        val loadedPostIds = current.posts.map { it.postId }.toSet()
                        current.copy(
                            posts = current.posts + result.posts.filterNot { it.postId in loadedPostIds },
                            next = result.nextCursor.toNextMyPostsPageAfter(next),
                            pagesWithoutMedia = if (result.posts.containsProfileMedia()) 0 else current.pagesWithoutMedia + 1,
                        )
                    }

                    is UserProfilePostsResult.Failure -> current.copy(loadErrorMessage = result.message)
                }
            }
        }
        val nextCursor = (result as? UserProfilePostsResult.Success)?.takeIf { it.posts.isEmpty() }?.nextCursor ?: return
        val continuation = nextCursor.toNextMyPostsPageAfter(next) as? NextMyPostsPage.After ?: return
        val state = viewModelStateFlow.value
        val posts = (state.myPosts as? MyPostsState.Loaded)?.posts ?: return
        if (posts.next != continuation) return
        if (state.userContentTab == ProfileContentTab.Media && posts.mediaAutoLoadPaused) return
        loadMyPostsPage(username = username, next = continuation)
    }

    private fun loadMoreMyLikes() {
        if (myLikesLoadMoreJob?.isActive == true) return
        val loaded = viewModelStateFlow.value.myPosts as? MyPostsState.Loaded ?: return
        val next = loaded.likes.next
        if (next == NextMyPostsPage.End) return
        updateMyLikesPages { it.copy(loadErrorMessage = null) }
        myLikesLoadMoreJob = viewModelScope.launch { loadMyLikesPage(username = loaded.owner.username, next = next) }
    }

    /**
     * 続きが空でもまだ先があれば、続けて読む。開けない投稿だけのページは表示が増えず、画面の末尾の見張りでは読み進められない
     */
    private tailrec suspend fun loadMyLikesPage(username: String, next: NextMyPostsPage) {
        val result = userApi.userProfileLikes(acct = username, after = (next as? NextMyPostsPage.After)?.cursor)
        updateMyLikesPages { current ->
            // 読んでいる間に読み直していたら、読み直した一覧に古い続きを足さない
            if (current.next != next) {
                current
            } else {
                when (result) {
                    is UserProfileLikesResult.Success -> current.copy(posts = current.posts + result.posts, next = result.nextCursor.toNextMyPostsPageAfter(next))
                    UserProfileLikesResult.Hidden -> current.copy(next = NextMyPostsPage.End)
                    is UserProfileLikesResult.Failure -> current.copy(loadErrorMessage = result.message)
                }
            }
        }
        val nextCursor = (result as? UserProfileLikesResult.Success)?.takeIf { it.posts.isEmpty() }?.nextCursor ?: return
        val continuation = nextCursor.toNextMyPostsPageAfter(next) as? NextMyPostsPage.After ?: return
        val applied = (viewModelStateFlow.value.myPosts as? MyPostsState.Loaded)?.likes?.next == continuation
        if (applied) loadMyLikesPage(username = username, next = continuation)
    }

    private fun updateMyPostsPages(transform: (MyPostsPages<UserProfileResult.Post>) -> MyPostsPages<UserProfileResult.Post>) {
        viewModelStateFlow.update {
            val loaded = it.myPosts as? MyPostsState.Loaded ?: return@update it
            it.copy(myPosts = loaded.copy(posts = transform(loaded.posts)))
        }
    }

    private fun updateMyLikesPages(transform: (MyPostsPages<UserHomeTimelineResult.Post>) -> MyPostsPages<UserHomeTimelineResult.Post>) {
        viewModelStateFlow.update {
            val loaded = it.myPosts as? MyPostsState.Loaded ?: return@update it
            it.copy(myPosts = loaded.copy(likes = transform(loaded.likes)))
        }
    }

    private fun updateMyPosts(transform: (List<UserProfileResult.Post>) -> List<UserProfileResult.Post>) {
        updateMyPostsPages { it.copy(posts = transform(it.posts)) }
    }

    private fun updateMyLikes(transform: (List<UserHomeTimelineResult.Post>) -> List<UserHomeTimelineResult.Post>) {
        updateMyLikesPages { it.copy(posts = transform(it.posts)) }
    }

    /**
     * 出している投稿は読み直しに失敗しても残す
     */
    private suspend fun myPostsFailed(owner: UserMyProfileResult.Found, message: String) {
        viewModelStateFlow.update {
            if (it.myPosts is MyPostsState.Loaded) it else it.copy(myPosts = MyPostsState.LoadFailed(owner))
        }
        events.send { it.showMessage(message) }
    }

    /**
     * 新着を購読しないので、開くたびに 1 ページ目から読み直す。読み込み済みの通知は読み終えるまで出したままにする
     */
    private fun loadNotifications() {
        notificationsJob?.cancel()
        viewModelStateFlow.update {
            val notifications = it.notifications
            it.copy(
                notifications = if (notifications is NotificationsState.Loaded) {
                    notifications.copy(refreshing = true, append = TimelineFeeds.Append.None)
                } else {
                    NotificationsState.Loading
                },
            )
        }
        notificationsJob = viewModelScope.launch {
            when (val result = userApi.fetchNotificationsPage(after = null)) {
                is UserNotificationsPageResult.Success -> {
                    viewModelStateFlow.update { it.copy(notifications = result.data.toNotificationsState()) }
                }

                is UserNotificationsPageResult.Failure -> {
                    val loaded = viewModelStateFlow.value.notifications as? NotificationsState.Loaded
                    if (loaded == null) {
                        viewModelStateFlow.update { it.copy(notifications = NotificationsState.Failed(result.message)) }
                    } else {
                        updateLoadedNotifications { it.copy(refreshing = false) }
                        events.send { it.showMessage(result.message) }
                    }
                }
            }
        }
    }

    private fun loadMoreNotifications() {
        val loaded = viewModelStateFlow.value.notifications as? NotificationsState.Loaded ?: return
        if (loaded.refreshing || loaded.append != TimelineFeeds.Append.None) return
        val cursor = loaded.data.userInfo?.notifications?.nextCursor ?: return
        updateLoadedNotifications { it.copy(append = TimelineFeeds.Append.Loading) }
        notificationsJob = viewModelScope.launch {
            when (val result = userApi.fetchNotificationsPage(after = cursor)) {
                is UserNotificationsPageResult.Success -> updateLoadedNotifications { current ->
                    val joined = current.data.withNextPage(result.data)
                    if (joined == null) {
                        current.copy(append = TimelineFeeds.Append.Failed(NOT_LOGGED_IN_MESSAGE))
                    } else {
                        current.copy(data = joined, append = TimelineFeeds.Append.None)
                    }
                }

                is UserNotificationsPageResult.Failure -> updateLoadedNotifications { it.copy(append = TimelineFeeds.Append.Failed(result.message)) }
            }
        }
    }

    private fun updateLoadedNotifications(transform: (NotificationsState.Loaded) -> NotificationsState.Loaded) {
        viewModelStateFlow.update {
            val loaded = it.notifications as? NotificationsState.Loaded ?: return@update it
            it.copy(notifications = transform(loaded))
        }
    }

    private fun NotificationsQuery.Data.toNotificationsState(): NotificationsState {
        if (userInfo?.notifications == null) return NotificationsState.Failed(NOT_LOGGED_IN_MESSAGE)
        return NotificationsState.Loaded(data = this, refreshing = false, append = TimelineFeeds.Append.None)
    }

    private fun createNotifications(viewModelState: ViewModelState): HomeScreenUiState.Notifications {
        return when (val notifications = viewModelState.notifications) {
            NotificationsState.Loading -> HomeScreenUiState.Notifications.Loading

            is NotificationsState.Failed -> HomeScreenUiState.Notifications.Error(notifications.message)

            is NotificationsState.Loaded -> {
                val items = when (val result = notifications.data.toUserNotificationsResult()) {
                    is UserNotificationsResult.Success -> result.notifications.map { notification ->
                        createTimelineItem(viewModelState, TimelineFeeds.Entry.Notification(notification), translatesAutomatically = false)
                    }

                    UserNotificationsResult.NotLoggedIn -> listOf()
                }
                HomeScreenUiState.Notifications.Loaded(
                    items = items,
                    emptyMessage = if (items.isEmpty()) NOTIFICATIONS_EMPTY_MESSAGE else null,
                    refreshing = notifications.refreshing,
                    footer = createTimelineFooter(notifications.append),
                )
            }
        }
    }

    /**
     * @param switchesTargetByUrl URL が投稿を指していたら投稿の検索に切り替えるか。種類を選び直したときに切り替え返さないよう、入力して探すときだけ true にする
     */
    private fun search(query: String, switchesTargetByUrl: Boolean) {
        val trimmedQuery = query.trim()
        searchJob?.cancel()
        searchWatchJob?.cancel()
        searchPaging = null
        if (trimmedQuery.isEmpty()) {
            updateSearchResult { SearchResultState.NotSearched }
            return
        }
        updateSearchResult { SearchResultState.Loading }
        val target = viewModelStateFlow.value.search.target
        if (isUrlQuery(trimmedQuery) && (switchesTargetByUrl || target == SearchTarget.Posts)) {
            searchJob = viewModelScope.launch { resolveUrl(url = trimmedQuery, target = target) }
            return
        }
        if (target == SearchTarget.Posts) {
            searchJob = viewModelScope.launch { searchPosts(trimmedQuery) }
            return
        }
        if (isResolveQuery(trimmedQuery)) {
            searchJob = viewModelScope.launch { resolveUser(trimmedQuery) }
            return
        }
        val paging = userApi.searchUsersPaging(trimmedQuery)
        searchPaging = paging
        searchWatchJob = viewModelScope.launch {
            paging.watch().collect { applySearchResult(trimmedQuery, it.toUserSearchResult()) }
        }
        searchJob = viewModelScope.launch {
            when (val result = paging.refresh()) {
                is UpdateOperationResponseResult.Success -> {
                    val data = result.result.data
                    if (data != null) applySearchResult(trimmedQuery, data.toUserSearchResult())
                }

                is UpdateOperationResponseResult.Error -> {
                    searchWatchJob?.cancel()
                    updateSearchResult { SearchResultState.NotSearched }
                    events.send { it.showMessage(result.e?.message ?: NETWORK_ERROR_MESSAGE) }
                }

                is UpdateOperationResponseResult.NoHasMore -> Unit
            }
        }
    }

    private fun updateSearch(transform: (SearchState) -> SearchState) {
        viewModelStateFlow.update { it.copy(search = transform(it.search)) }
    }

    private fun updateSearchResult(transform: (SearchResultState) -> SearchResultState) {
        updateSearch { it.copy(result = transform(it.result)) }
    }

    private fun collectTimelineArrivals() {
        if (timelineArrivalsJob?.isActive == true) return
        timelineArrivalsJob = viewModelScope.launch {
            userApi.accountEventStream().collect { event ->
                when (event) {
                    AccountStreamEvent.Subscribing -> {
                        val resubscribing = viewModelStateFlow.value.timelineStream.connection == TimelineStreamConnection.WaitingToReconnect
                        updateTimelineStreamConnection(TimelineStreamConnection.Receiving)
                        // 切れていた間の投稿は流れてこないので、つなぎ直したら読み直して埋める
                        if (resubscribing) loadTimeline(TimelineLoadTrigger.Reconnect)
                    }

                    is AccountStreamEvent.PostArrived -> timelineFeeds.onPostArrived(event.post)

                    is AccountStreamEvent.PostsRemoved -> timelineFeeds.onPostsRemoved(event.removals)

                    is AccountStreamEvent.PostUpdated -> {
                        timelineFeeds.onPostUpdated(event.post)
                        updateLoadedNotifications { it.copy(data = it.data.withPosts { post -> post.withUpdatedPost(event.post) }) }
                    }

                    is AccountStreamEvent.NotificationArrived -> timelineFeeds.onNotificationArrived(event.notification)

                    AccountStreamEvent.WaitingToReconnect -> {
                        updateTimelineStreamConnection(TimelineStreamConnection.WaitingToReconnect)
                    }

                    AccountStreamEvent.GaveUp -> {
                        updateTimelineStreamConnection(TimelineStreamConnection.GaveUp)
                        // 受け手が居ないと送り終わらず購読の Job が残り、再接続で始め直せなくなる
                        viewModelScope.launch { events.send { it.showMessage(TIMELINE_STREAM_DISCONNECTED_MESSAGE) } }
                    }
                }
            }
        }
    }

    private fun stopTimelineArrivals() {
        timelineArrivalsJob?.cancel()
        updateTimelineStreamConnection(TimelineStreamConnection.StoppedByUser)
    }

    private fun updateTimelineStreamConnection(connection: TimelineStreamConnection) {
        viewModelStateFlow.update { it.copy(timelineStream = it.timelineStream.copy(connection = connection)) }
    }

    private fun updateTimelineCatchingUpAfterReconnect(catchingUp: Boolean) {
        viewModelStateFlow.update {
            it.copy(timelineStream = it.timelineStream.copy(catchingUpAfterReconnect = catchingUp))
        }
    }

    private fun updateTimeline(transform: (TimelineState) -> TimelineState) {
        viewModelStateFlow.update { it.copy(timeline = transform(it.timeline)) }
    }

    /**
     * 同じ内容を書き込んだときは watch が流れないので、取得結果はここでも反映する
     */
    private fun applySearchResult(
        query: String,
        result: UserSearchResult.Success,
    ) {
        updateSearchResult {
            SearchResultState.Loaded(query = query, users = result.users, nextCursor = result.nextCursor)
        }
    }

    /**
     * `@user@host` と URL は名前の一部ではなく、1 人を指す書き方として引く
     */
    private fun isResolveQuery(query: String): Boolean =
        isUrlQuery(query) || query.removePrefix("@").contains('@')

    private fun isUrlQuery(query: String): Boolean =
        query.startsWith("https://") || query.startsWith("http://")

    /**
     * URL が投稿を指していれば投稿の検索に切り替えて出す。投稿でなければ、ユーザーの検索ならユーザーとして引く
     */
    private suspend fun resolveUrl(url: String, target: SearchTarget) {
        when (val result = userApi.resolvePost(url)) {
            is UserPostResolveResult.Found -> {
                updateSearch {
                    it.copy(
                        target = SearchTarget.Posts,
                        result = SearchResultState.PostsLoaded(query = url, posts = listOf(result.post), nextCursor = null),
                    )
                }
            }

            UserPostResolveResult.NotFound -> {
                when (target) {
                    SearchTarget.Users -> resolveUser(url)
                    SearchTarget.Posts -> updateSearchResult { SearchResultState.PostsLoaded(query = url, posts = listOf(), nextCursor = null) }
                }
            }

            is UserPostResolveResult.Failure -> {
                when (target) {
                    // 投稿の取得に失敗しても、ユーザーの URL なら引ける
                    SearchTarget.Users -> resolveUser(url)

                    SearchTarget.Posts -> {
                        updateSearchResult { SearchResultState.NotSearched }
                        events.send { it.showMessage(result.message) }
                    }
                }
            }
        }
    }

    private suspend fun resolveUser(query: String) {
        when (val result = userApi.resolveUser(query)) {
            is UserResolveResult.Found -> {
                updateSearchResult { SearchResultState.Loaded(query = query, users = listOf(result.user), nextCursor = null) }
            }

            UserResolveResult.NotFound -> {
                updateSearchResult { SearchResultState.Loaded(query = query, users = listOf(), nextCursor = null) }
            }

            is UserResolveResult.Failure -> {
                updateSearchResult { SearchResultState.NotSearched }
                events.send { it.showMessage(result.message) }
            }
        }
    }

    private suspend fun searchPosts(query: String) {
        when (val result = userApi.searchPosts(query = query, after = null)) {
            is UserPostSearchResult.Success -> {
                updateSearchResult { SearchResultState.PostsLoaded(query = query, posts = result.posts, nextCursor = result.nextCursor) }
            }

            is UserPostSearchResult.Failure -> {
                updateSearchResult { SearchResultState.NotSearched }
                events.send { it.showMessage(result.message) }
            }
        }
    }

    private suspend fun loadMoreSearchedPosts(loaded: SearchResultState.PostsLoaded, after: String) {
        when (val result = userApi.searchPosts(query = loaded.query, after = after)) {
            is UserPostSearchResult.Success -> updateSearchResult { current ->
                // 読んでいる間に付けたいいねなどを落とさないよう、今の一覧に足す
                if (current is SearchResultState.PostsLoaded && current.query == loaded.query && current.nextCursor == after) {
                    current.copy(posts = current.posts + result.posts, nextCursor = result.nextCursor)
                } else {
                    current
                }
            }

            is UserPostSearchResult.Failure -> events.send { it.showMessage(result.message) }
        }
    }

    private fun updateSearchedPosts(transform: (List<UserHomeTimelineResult.Post>) -> List<UserHomeTimelineResult.Post>) {
        updateSearchResult { result ->
            if (result is SearchResultState.PostsLoaded) result.copy(posts = transform(result.posts)) else result
        }
    }

    private fun changeSearchTarget(target: SearchTarget) {
        if (viewModelStateFlow.value.search.target == target) return
        updateSearch { it.copy(target = target) }
        // 前の種類の結果を残さないよう、同じ文字で探し直す
        search(query = viewModelStateFlow.value.search.query, switchesTargetByUrl = false)
    }

    private fun loadMoreSearchResult() {
        if (searchJob?.isActive == true) return
        val searchedPosts = viewModelStateFlow.value.search.result as? SearchResultState.PostsLoaded
        if (searchedPosts != null) {
            val after = searchedPosts.nextCursor ?: return
            searchJob = viewModelScope.launch { loadMoreSearchedPosts(loaded = searchedPosts, after = after) }
            return
        }
        val paging = searchPaging ?: return
        val loaded = viewModelStateFlow.value.search.result as? SearchResultState.Loaded ?: return
        if (loaded.nextCursor == null) return
        searchJob = viewModelScope.launch {
            when (val result = paging.fetchNext()) {
                is UpdateOperationResponseResult.Success -> {
                    val data = result.result.data
                    if (data != null) applySearchResult(loaded.query, data.toUserSearchResult())
                }

                is UpdateOperationResponseResult.Error -> {
                    events.send { it.showMessage(result.e?.message ?: NETWORK_ERROR_MESSAGE) }
                }

                is UpdateOperationResponseResult.NoHasMore -> Unit
            }
        }
    }

    /**
     * カラムに流している購読先をすべて先頭から読み直す
     */
    private fun loadTimeline(trigger: TimelineLoadTrigger) {
        timelineJob?.cancel()
        pullToRefreshIndicatorJob?.cancel()
        // 読み直しを別の読み直しで打ち切ったときに、再接続中の表示が残らないようにする
        updateTimelineCatchingUpAfterReconnect(trigger == TimelineLoadTrigger.Reconnect)
        updateTimeline { it.copy(pullToRefreshIndicatorShowing = trigger == TimelineLoadTrigger.PullToRefresh) }
        // カラムの設定を読み終える前なら空。読み終えたときに retainTimelineSources が読むので、ここで待って二重に読まない
        val sources = viewModelStateFlow.value.timelineColumns.shownSources()
        timelineLoadRequested = true
        timelineFeeds.prepareRefresh(sources)
        timelineJob = viewModelScope.launch {
            val startMark = TimeSource.Monotonic.markNow()
            try {
                val failure = timelineFeeds.refresh(
                    sources = sources,
                    // 1 ページ目だけにすると、続きまで読んでいたカラムが戻ってきたときやつなぎ直したときに位置を保てず、読み直しからやり直しになる
                    keepLoadedPages = trigger == TimelineLoadTrigger.ScreenShown || trigger == TimelineLoadTrigger.Reconnect,
                )
                showTimelineRefreshFailure(failure)
            } finally {
                if (currentCoroutineContext().isActive) {
                    if (trigger == TimelineLoadTrigger.PullToRefresh) keepPullToRefreshIndicator(startMark)
                    if (trigger == TimelineLoadTrigger.Reconnect) updateTimelineCatchingUpAfterReconnect(false)
                }
            }
        }
    }

    /**
     * カラムの購読先が変わったら、読む購読先を合わせる。足された購読先はまだ何も読んでいないので、ここで読む
     */
    private fun retainTimelineSources(settings: List<TimelineColumnSetting>) {
        val addedSources = timelineFeeds.retain(settings.flatMap { it.sources }.toSet())
        // 画面を出す前は、出したときの loadTimeline がまとめて読むので、二重に読まない
        if (addedSources.isEmpty() || !timelineLoadRequested) return
        viewModelScope.launch {
            showTimelineRefreshFailure(timelineFeeds.refresh(sources = addedSources, keepLoadedPages = false))
        }
    }

    private suspend fun showTimelineRefreshFailure(failure: TimelineFeeds.RefreshFailure?) {
        when (failure) {
            null -> Unit
            TimelineFeeds.RefreshFailure.NotLoggedIn -> events.send { it.showMessage(NOT_LOGGED_IN_MESSAGE) }
            is TimelineFeeds.RefreshFailure.Failed -> events.send { it.showMessage(failure.message ?: NETWORK_ERROR_MESSAGE) }
        }
    }

    /**
     * 取得ジョブの中で待つと、その間の追加読み込みが取得中として破棄されるので、表示の維持は取得と別のジョブ・状態で行う
     */
    private fun keepPullToRefreshIndicator(startMark: TimeMark) {
        pullToRefreshIndicatorJob = viewModelScope.launch {
            val remaining = PULL_TO_REFRESH_MIN_DURATION - startMark.elapsedNow()
            if (remaining.isPositive()) delay(remaining)
            updateTimeline { it.copy(pullToRefreshIndicatorShowing = false) }
        }
    }

    private fun toggleContentWarning(postId: String) {
        viewModelStateFlow.update {
            val opened = it.openedContentWarningPostIds
            it.copy(openedContentWarningPostIds = if (postId in opened) opened - postId else opened + postId)
        }
    }

    private fun toggleImageBlur(imageUrls: List<String>, toggled: Boolean) {
        viewModelStateFlow.update {
            val urls = it.imageBlur.toggledImageUrls.withBlurToggled(imageUrls, toggled)
            it.copy(imageBlur = it.imageBlur.copy(toggledImageUrls = urls))
        }
    }

    private fun loadLinkPreviews(postId: String) {
        if (postId in linkPreviewRequestedPostIds) return
        linkPreviewRequestedPostIds = linkPreviewRequestedPostIds + postId
        viewModelScope.launch {
            when (val result = userApi.linkPreviews(postId)) {
                is UserLinkPreviewsResult.Success -> {
                    viewModelStateFlow.update { it.copy(linkPreviews = it.linkPreviews + (postId to result.previews)) }
                }

                // カードは URL だけでも出ているので、取れなくても知らせない。次に画面に入ったときに取り直す
                is UserLinkPreviewsResult.Failure,
                -> linkPreviewRequestedPostIds = linkPreviewRequestedPostIds - postId
            }
        }
    }

    /**
     * @param body 押す前の状態
     */
    private fun toggleLike(postId: String, body: UserPostBody) {
        if (body.likedByMe == null) return
        if (postId in likeChangingPostIds) return
        val confirmation = decideLikeTap(postId, body)
        if (confirmation != null) {
            viewModelStateFlow.update { it.copy(reactionConfirmation = confirmation) }
            return
        }
        val liked = body.plainLikedByMe
        changeLikeState(postId = postId, current = body.likeState(), next = body.withLiked(!liked).likeState()) {
            userApi.setLiked(postId = postId, liked = !liked)
        }
    }

    /**
     * @param body 開いたときの状態
     */
    private fun openReactionPicker(postId: String, body: UserPostBody) {
        if (body.likedByMe == null) return
        // 送っている途中の状態を開いたときの状態として持つと、両方失敗したときに送れていない状態へ戻してしまう
        if (postId in likeChangingPostIds) return
        reactionPickerOpenCount++
        val target = ReactionPickerTarget(reactionPostId = postId, current = body.likeState(), requestKey = "reaction-picker-$reactionPickerOpenCount")
        viewModelStateFlow.update { it.copy(reactionPicker = target) }
    }

    /**
     * ピッカーで選んだとき
     */
    private fun pickReaction(target: ReactionPickerTarget, reaction: UserReaction) {
        viewModelStateFlow.update { it.copy(reactionPicker = null) }
        handleReactionDecision(decidePickedReaction(target.reactionPostId, target.current, reaction))
    }

    /**
     * ピッカーの「リアクションを外す」を押したとき
     */
    private fun requestReactionRemoval(target: ReactionPickerTarget) {
        val current = target.current as? UserLikeState.Reacted
        viewModelStateFlow.update {
            it.copy(
                reactionPicker = null,
                reactionConfirmation = current?.let { reacted -> ReactionConfirmation(target.reactionPostId, reacted, ReactionChange.Remove) },
            )
        }
    }

    /**
     * @param body 押したときの状態
     */
    private fun clickStamp(reactionPostId: String, body: UserPostBody, stamp: UserPostStamp) {
        if (reactionPostId in likeChangingPostIds) return
        handleReactionDecision(decideStampTap(reactionPostId, body, stamp))
    }

    private fun handleReactionDecision(decision: ReactionDecision) {
        when (decision) {
            is ReactionDecision.Apply -> sendReaction(decision.reactionPostId, decision.current, decision.reaction)
            is ReactionDecision.Confirm -> viewModelStateFlow.update { it.copy(reactionConfirmation = decision.confirmation) }
            ReactionDecision.None -> Unit
        }
    }

    private fun confirmReaction(confirmation: ReactionConfirmation) {
        viewModelStateFlow.update { it.copy(reactionConfirmation = null) }
        val reactionPostId = confirmation.reactionPostId
        when (val next = confirmation.next) {
            ReactionChange.Remove -> sendReaction(reactionPostId, confirmation.current, reaction = null)

            is ReactionChange.React -> sendReaction(reactionPostId, confirmation.current, next.reaction)

            ReactionChange.PlainLike -> changeLikeState(reactionPostId, confirmation.current, UserLikeState.Liked) {
                userApi.setLiked(postId = reactionPostId, liked = true)
            }
        }
    }

    /**
     * @param reaction null なら外す
     */
    private fun sendReaction(reactionPostId: String, current: UserLikeState, reaction: UserReaction?) {
        changeLikeState(reactionPostId, current, reaction.toLikeState()) {
            userApi.setReaction(postId = reactionPostId, reaction = reaction)
        }
    }

    /**
     * 返事を待たずに表示を切り替え、送れなかったら戻す。
     * 自分の投稿はタイムラインと自分のタブの両方に出るので、両方を切り替える
     *
     * @param send 失敗したときに見せる文言を返す
     */
    private fun changeLikeState(postId: String, current: UserLikeState, next: UserLikeState, send: suspend () -> String?) {
        if (postId in likeChangingPostIds) return
        likeChangingPostIds = likeChangingPostIds + postId
        viewModelScope.launch {
            try {
                applyLikeState(postId = postId, state = next)
                val error = send()
                if (error != null) {
                    applyLikeState(postId = postId, state = current)
                    events.send { it.showMessage(error) }
                }
            } finally {
                likeChangingPostIds = likeChangingPostIds - postId
            }
        }
    }

    private fun setPinned(pinnableNoteId: String, pinned: Boolean) {
        if (pinnableNoteId in pinChangingNoteIds) return
        pinChangingNoteIds = pinChangingNoteIds + pinnableNoteId
        viewModelScope.launch {
            try {
                val error = userApi.setPinned(noteId = pinnableNoteId, pinned = pinned)
                if (error != null) events.send { it.showMessage(error) }
            } finally {
                pinChangingNoteIds = pinChangingNoteIds - pinnableNoteId
            }
        }
    }

    private suspend fun applyLikeState(postId: String, state: UserLikeState) {
        timelineFeeds.updatePosts { it.withLikeState(reactionPostId = postId, state = state) }
        updateLoadedNotifications { it.copy(data = it.data.withPosts { post -> post.withLikeState(reactionPostId = postId, state = state) }) }
        updateMyPosts { posts -> posts.withLikeState(reactionPostId = postId, state = state) }
        updateMyLikes { likes -> likes.map { post -> if (post.reactionPostId == postId) post.copy(body = post.body.withLikeState(state)) else post } }
        updateSearchedPosts { posts -> posts.map { post -> if (post.reactionPostId == postId) post.copy(body = post.body.withLikeState(state)) else post } }
    }

    /**
     * @param boostedByMe 押す前の状態
     */
    private fun toggleBoost(postId: String, boostedByMe: Boolean) {
        if (postId in boostChangingPostIds) return
        boostChangingPostIds = boostChangingPostIds + postId
        viewModelScope.launch {
            try {
                applyBoosted(postId = postId, boosted = !boostedByMe)
                val error = userApi.setBoosted(postId = postId, boosted = !boostedByMe)
                if (error != null) {
                    applyBoosted(postId = postId, boosted = boostedByMe)
                    events.send { it.showMessage(error) }
                }
            } finally {
                boostChangingPostIds = boostChangingPostIds - postId
            }
        }
    }

    private suspend fun applyBoosted(postId: String, boosted: Boolean) {
        timelineFeeds.updatePosts { it.withBoosted(reactionPostId = postId, boosted = boosted) }
        updateLoadedNotifications { it.copy(data = it.data.withPosts { post -> post.withBoosted(reactionPostId = postId, boosted = boosted) }) }
        updateMyPosts { posts -> posts.withBoosted(reactionPostId = postId, boosted = boosted) }
        updateMyLikes { likes -> likes.map { post -> if (post.reactionPostId == postId) post.copy(body = post.body.withBoosted(boosted)) else post } }
        updateSearchedPosts { posts -> posts.map { post -> if (post.reactionPostId == postId) post.copy(body = post.body.withBoosted(boosted)) else post } }
    }

    private fun deleteNote() {
        val confirming = viewModelStateFlow.value.noteDeletion as? NoteDeletionState.Confirming ?: return
        val noteId = confirming.noteId
        viewModelStateFlow.update { it.copy(noteDeletion = NoteDeletionState.Deleting(noteId)) }
        viewModelScope.launch {
            try {
                val error = userApi.deleteNote(noteId)
                if (error == null) {
                    events.send { it.showMessage("投稿を削除しました") }
                } else {
                    events.send { it.showMessage(error) }
                }
            } finally {
                viewModelStateFlow.update { it.copy(noteDeletion = NoteDeletionState.None) }
            }
        }
    }

    /**
     * 個別投稿画面など、ほかの画面で消した投稿もここで外す
     */
    private suspend fun removeDeletedNote(noteId: String) {
        timelineFeeds.removeNote(noteId)
        updateLoadedNotifications { it.copy(data = it.data.withoutNote(noteId)) }
        updateMyPosts { posts -> posts.filterNot { post -> post.deletableNoteId == noteId } }
        updateMyLikes { likes -> likes.filterNot { post -> post.deletableNoteId == noteId } }
        updateSearchedPosts { posts -> posts.filterNot { post -> post.deletableNoteId == noteId } }
    }

    private fun createUiState(
        viewModelState: ViewModelState,
        followMenu: FollowMenuController.Snapshot,
        feeds: Map<TimelineSource, TimelineFeeds.Feed>,
    ): HomeScreenUiState {
        val profile = viewModelState.profile
        return HomeScreenUiState(
            selectedTab = viewModelState.selectedTab,
            timelineColumns = createTimelineColumns(viewModelState, feeds),
            timelineColumnsEmptyMessage = if (viewModelState.timelineColumns.settings?.isEmpty() == true) TIMELINE_COLUMNS_EMPTY_MESSAGE else null,
            addTimelineColumnButtonEnabled = viewModelState.timelineColumns.settings != null,
            timelineColumnEditDialog = createTimelineColumnEditDialog(viewModelState.timelineColumns),
            timelineColumnDeleteDialog = createTimelineColumnDeleteDialog(viewModelState.timelineColumns),
            timelineRefreshing = viewModelState.timeline.pullToRefreshIndicatorShowing,
            timelineStreamStatus = viewModelState.timelineStream.status(),
            sensitiveImagesBlurred = viewModelState.imageBlur.sensitiveImagesBlurred,
            notifications = createNotifications(viewModelState),
            search = HomeScreenUiState.Search(
                query = viewModelState.search.query,
                queryLabel = "検索",
                targets = SearchTarget.entries.map { target ->
                    HomeScreenUiState.SearchTarget(
                        label = when (target) {
                            SearchTarget.Users -> "ユーザー"
                            SearchTarget.Posts -> "投稿"
                        },
                        selected = target == viewModelState.search.target,
                        listener = searchTargetListeners.getValue(target),
                    )
                },
                result = createSearchResult(viewModelState, followMenu),
            ),
            profile = createProfile(profile),
            userContentTab = viewModelState.userContentTab,
            userPosts = createUserPosts(viewModelState),
            userTabIconUrl = (profile as? ProfileState.Loaded)?.profile?.iconUrl,
            openedColumn = viewModelState.openedColumn,
            openedColumnWidth = viewModelState.openedColumn?.let { viewModelState.columnWidth(it.widthKey) } ?: COLUMN_DEFAULT_WIDTH,
            railItems = HomeScreenUiState.Column.entries.map { column ->
                HomeScreenUiState.RailItem(column = column, selected = column == viewModelState.openedColumn)
            },
            deleteNoteDialog = viewModelState.noteDeletion.toDialogUiState(deleteNoteDialogListener),
            reactionPickerDialog = viewModelState.reactionPicker?.let { target ->
                target.toDialogUiState(
                    onPick = { reaction -> pickReaction(target, reaction) },
                    onRemove = { requestReactionRemoval(target) },
                    onDismiss = { viewModelStateFlow.update { it.copy(reactionPicker = null) } },
                )
            },
            reactionConfirmDialog = viewModelState.reactionConfirmation?.let { confirmation ->
                confirmation.toDialogUiState(
                    onConfirm = { confirmReaction(confirmation) },
                    onDismiss = { viewModelStateFlow.update { it.copy(reactionConfirmation = null) } },
                )
            },
            addFollowingGroupDialog = followMenuController.addGroupDialog(followMenu),
            listener = listener,
        )
    }

    private fun createTimelineFooter(append: TimelineFeeds.Append): HomeScreenUiState.TimelineFooter {
        return when (append) {
            is TimelineFeeds.Append.Failed -> HomeScreenUiState.TimelineFooter.Error(append.message ?: NETWORK_ERROR_MESSAGE)
            TimelineFeeds.Append.Loading -> HomeScreenUiState.TimelineFooter.Loading
            TimelineFeeds.Append.None -> HomeScreenUiState.TimelineFooter.None
        }
    }

    private fun createProfile(profile: ProfileState): HomeScreenUiState.Profile {
        return when (profile) {
            ProfileState.Loading -> HomeScreenUiState.Profile.Loading

            is ProfileState.Loaded -> HomeScreenUiState.Profile.Loaded(
                headerUrl = profile.profile.headerUrl,
                iconUrl = profile.profile.iconUrl,
                displayName = profile.profile.displayName ?: profile.profile.username,
                acct = "@${profile.profile.username}",
                summary = profile.profile.summary?.let { summary ->
                    createUrlLinkedText(content = summary) { url -> viewModelScope.launch { events.send { it.openUrl(url) } } }
                },
                links = profile.profile.links.map { link ->
                    ProfileLinkUiState(
                        name = link.name,
                        url = link.url,
                        listener = object : ProfileLinkUiState.Listener {
                            override fun onClick() {
                                viewModelScope.launch { events.send { it.openUrl(link.url) } }
                            }
                        },
                    )
                },
                followingCount = profile.profile.followingCount.toString(),
                followersCount = profile.profile.followersCount.toString(),
            )

            is ProfileState.Failed -> HomeScreenUiState.Profile.Error(profile.message)
        }
    }

    private fun createUserPosts(viewModelState: ViewModelState): HomeScreenUiState.UserPosts {
        return when (val myPosts = viewModelState.myPosts) {
            MyPostsState.Loading -> HomeScreenUiState.UserPosts.Loading

            is MyPostsState.LoadFailed -> HomeScreenUiState.UserPosts.LoadFailed

            is MyPostsState.Loaded -> {
                val profile = myPosts.owner
                val displayName = profile.displayName ?: profile.username
                // ブーストした他の人の投稿の画像は、自分のメディアに含めない
                val posts = myPosts.posts
                val likes = myPosts.likes
                val media = createProfileMedia(
                    posts = posts.posts.filter { it.boostedNoteAuthor == null },
                    sensitiveImagesBlurred = viewModelState.imageBlur.sensitiveImagesBlurred,
                    onOpenPost = ::navigateToPostDetail,
                )
                HomeScreenUiState.UserPosts.Loaded(
                    items = posts.posts.map { post ->
                        val boostedNoteAuthor = post.boostedNoteAuthor
                        createPostItemUiState(
                            replyLabel = null,
                            pinned = post.pinned,
                            deleted = false,
                            boostUndone = false,
                            actorLabel = if (boostedNoteAuthor == null) {
                                null
                            } else {
                                PostActorLabel.Boost(
                                    actor = UserHomeTimelineResult.Actor(
                                        username = profile.username,
                                        host = null,
                                        displayName = displayName,
                                        displayNameEmojis = listOf(),
                                        iconUrl = profile.iconUrl,
                                    ),
                                    byViewer = true,
                                    navigateToProfile = null,
                                )
                            },
                            iconUrl = if (boostedNoteAuthor == null) profile.iconUrl else boostedNoteAuthor.iconUrl,
                            displayName = boostedNoteAuthor?.displayName ?: displayName,
                            displayNameEmojis = boostedNoteAuthor?.displayNameEmojis.orEmpty(),
                            acct = if (boostedNoteAuthor == null) "@${profile.username}" else "@${boostedNoteAuthor.username}@${boostedNoteAuthor.host}",
                            body = post.body,
                            linkPreviews = viewModelState.linkPreviews[post.postId].orEmpty(),
                            quote = createPostItemQuote(
                                hasQuoteTarget = post.hasQuoteTarget,
                                load = viewModelState.quotes[post.postId],
                                sensitiveImagesBlurred = viewModelState.imageBlur.sensitiveImagesBlurred,
                                blurToggledImageUrls = viewModelState.imageBlur.toggledImageUrls,
                                onOpenPostDetail = ::navigateToPostDetail,
                                onOpenUrl = { url -> viewModelScope.launch { events.send { it.openUrl(url) } } },
                                onOpenProfile = { acct -> viewModelScope.launch { events.send { it.navigateToUserProfile(acct) } } },
                                onOpenImage = { urls, index -> viewModelScope.launch { events.send { it.navigateToImage(urls, index) } } },
                                onToggleImageBlur = { imageUrls, toggled -> toggleImageBlur(imageUrls, toggled) },
                            ),
                            sensitiveImagesBlurred = viewModelState.imageBlur.sensitiveImagesBlurred,
                            translation = viewModelState.translation,
                            contentWarningOpened = post.postId in viewModelState.openedContentWarningPostIds,
                            onToggleTranslation = postTranslations::toggle,
                            onToggleContentWarning = { toggleContentWarning(post.postId) },
                            blurToggledImageUrls = viewModelState.imageBlur.toggledImageUrls,
                            authorTapAction = if (boostedNoteAuthor == null) {
                                AuthorTapAction.AlreadyOnAuthorProfile
                            } else {
                                AuthorTapAction.OpenProfile {
                                    viewModelScope.launch {
                                        events.send { it.navigateToUserProfile("${boostedNoteAuthor.username}@${boostedNoteAuthor.host}") }
                                    }
                                }
                            },
                            menuItems =
                            createOpenOriginalMenuItems(post.body.shareUrl) { url -> viewModelScope.launch { events.send { it.openUrl(url) } } } +
                                createPinMenuItems(post.pinnableNoteId, post.pinned, ::setPinned) +
                                createNoteMenuItems(post.deletableNoteId, onClickEdit = ::openEdit, onClickDelete = ::confirmNoteDeletion),
                            postTapAction = PostTapAction.OpenPostDetail(postId = post.postId, navigate = ::navigateToPostDetail),
                            onOpenUrl = { url -> viewModelScope.launch { events.send { it.openUrl(url) } } },
                            onOpenProfile = { acct -> viewModelScope.launch { events.send { it.navigateToUserProfile(acct) } } },
                            onOpenImage = { urls, index -> viewModelScope.launch { events.send { it.navigateToImage(urls, index) } } },
                            onToggleImageBlur = { imageUrls, toggled -> toggleImageBlur(imageUrls, toggled) },
                            onShare = { url -> viewModelScope.launch { events.send { it.shareUrl(url) } } },
                            onToggleLike = {
                                val reactionPostId = post.reactionPostId
                                if (reactionPostId != null) toggleLike(postId = reactionPostId, body = post.body)
                            },
                            onToggleBoost = {
                                val reactionPostId = post.reactionPostId
                                val boostedByMe = post.body.boostedByMe
                                if (reactionPostId != null && boostedByMe != null) toggleBoost(postId = reactionPostId, boostedByMe = boostedByMe)
                            },
                            onReply = { openReply(post.postId) },
                            onQuote = { navigateToQuotePost(post.postId) },
                            onOpenReactionPicker = {
                                val reactionPostId = post.reactionPostId
                                if (reactionPostId != null) openReactionPicker(postId = reactionPostId, body = post.body)
                            },
                            onClickStamp = { stamp ->
                                val reactionPostId = post.reactionPostId
                                if (reactionPostId != null) clickStamp(reactionPostId = reactionPostId, body = post.body, stamp = stamp)
                            },
                            onOpenRevisions = null,
                            onVisible = {
                                if (post.body.linkUrls.isNotEmpty()) {
                                    loadLinkPreviews(post.postId)
                                }
                                if (post.hasQuoteTarget) {
                                    loadQuote(post.postId)
                                }
                            },
                        )
                    },
                    emptyMessage = if (posts.posts.isEmpty() && posts.next == NextMyPostsPage.End) "表示できる投稿はありません" else null,
                    postsFooter = createUserPostsFooter(posts),
                    media = media,
                    mediaLoadMoreButtonVisible = posts.mediaAutoLoadPaused,
                    mediaFooter = if (posts.mediaAutoLoadPaused) HomeScreenUiState.TimelineFooter.None else createUserPostsFooter(posts),
                    mediaEmptyMessage = if (media.isEmpty() && posts.next == NextMyPostsPage.End) "表示できるメディアはありません" else null,
                    likes = likes.posts.map { post -> createMyLikedPostItem(post, viewModelState) },
                    likesEmptyMessage = if (likes.posts.isEmpty() && likes.next == NextMyPostsPage.End) "表示できるいいねはありません" else null,
                    likesFooter = createUserPostsFooter(likes),
                )
            }
        }
    }

    private fun createUserPostsFooter(pages: MyPostsPages<*>): HomeScreenUiState.TimelineFooter {
        val loadErrorMessage = pages.loadErrorMessage
        return when {
            loadErrorMessage != null -> HomeScreenUiState.TimelineFooter.Error(loadErrorMessage)
            pages.next != NextMyPostsPage.End -> HomeScreenUiState.TimelineFooter.Loading
            else -> HomeScreenUiState.TimelineFooter.None
        }
    }

    /**
     * いいねした投稿は他の人の投稿のことがあるので、投稿者のプロフィールを開けるようにする
     */
    private fun createMyLikedPostItem(post: UserHomeTimelineResult.Post, viewModelState: ViewModelState): PostItemUiState {
        val host = post.host
        val profileAcct = if (host == null) post.username else "${post.username}@$host"
        return createPostItemUiState(
            replyLabel = null,
            pinned = false,
            deleted = post.deleted,
            boostUndone = false,
            actorLabel = null,
            iconUrl = post.iconUrl,
            displayName = post.displayName,
            displayNameEmojis = post.displayNameEmojis,
            acct = "@$profileAcct",
            body = post.body,
            linkPreviews = viewModelState.linkPreviews[post.id].orEmpty(),
            quote = createQuote(post, viewModelState),
            sensitiveImagesBlurred = viewModelState.imageBlur.sensitiveImagesBlurred,
            translation = viewModelState.translation,
            contentWarningOpened = post.id in viewModelState.openedContentWarningPostIds,
            onToggleTranslation = postTranslations::toggle,
            onToggleContentWarning = { toggleContentWarning(post.id) },
            blurToggledImageUrls = viewModelState.imageBlur.toggledImageUrls,
            authorTapAction = AuthorTapAction.OpenProfile {
                viewModelScope.launch { events.send { it.navigateToUserProfile(profileAcct) } }
            },
            menuItems = createOpenOriginalMenuItems(post.body.shareUrl) { url -> viewModelScope.launch { events.send { it.openUrl(url) } } },
            postTapAction = PostTapAction.OpenPostDetail(postId = post.id, navigate = ::navigateToPostDetail),
            onOpenUrl = { url -> viewModelScope.launch { events.send { it.openUrl(url) } } },
            onOpenProfile = { acct -> viewModelScope.launch { events.send { it.navigateToUserProfile(acct) } } },
            onOpenImage = { urls, index -> viewModelScope.launch { events.send { it.navigateToImage(urls, index) } } },
            onToggleImageBlur = { imageUrls, toggled -> toggleImageBlur(imageUrls, toggled) },
            onShare = { url -> viewModelScope.launch { events.send { it.shareUrl(url) } } },
            onToggleLike = { toggleLike(postId = post.reactionPostId, body = post.body) },
            onToggleBoost = {
                val boostedByMe = post.body.boostedByMe
                if (boostedByMe != null) toggleBoost(postId = post.reactionPostId, boostedByMe = boostedByMe)
            },
            onReply = { openReply(post.id) },
            onQuote = { navigateToQuotePost(post.id) },
            onOpenReactionPicker = { openReactionPicker(postId = post.reactionPostId, body = post.body) },
            onClickStamp = { stamp -> clickStamp(reactionPostId = post.reactionPostId, body = post.body, stamp = stamp) },
            onOpenRevisions = null,
            onVisible = {
                if (post.body.linkUrls.isNotEmpty()) {
                    loadLinkPreviews(post.id)
                }
                if (post.hasQuoteTarget) {
                    loadQuote(post.id)
                }
            },
        )
    }

    private fun navigateToPostDetail(postId: String) {
        viewModelScope.launch { events.send { it.navigateToPostDetail(postId) } }
    }

    private fun navigateToQuotePost(postId: String) {
        viewModelScope.launch { events.send { it.navigateToQuotePost(postId) } }
    }

    private fun openReply(postId: String) {
        viewModelScope.launch { events.send { it.openReply(postId) } }
    }

    private fun openEdit(noteId: String) {
        viewModelScope.launch { events.send { it.openEdit(noteId) } }
    }

    private fun loadQuote(postId: String) {
        if (postId in viewModelStateFlow.value.quotes) return
        viewModelStateFlow.update { it.copy(quotes = it.quotes + (postId to QuoteLoad.Loading)) }
        viewModelScope.launch {
            val load = userApi.loadQuote(postId)
            viewModelStateFlow.update { state ->
                state.copy(quotes = state.quotes + (postId to load))
            }
        }
    }

    private fun loadReplyTargetAuthor(postId: String) {
        if (postId in viewModelStateFlow.value.replyTargetAuthors) return
        viewModelStateFlow.update { it.copy(replyTargetAuthors = it.replyTargetAuthors + (postId to ReplyTargetAuthorLoad.Loading)) }
        viewModelScope.launch {
            val load = userApi.loadReplyTargetAuthor(postId)
            viewModelStateFlow.update { state ->
                state.copy(replyTargetAuthors = state.replyTargetAuthors + (postId to load))
            }
        }
    }

    private fun createQuote(
        post: UserHomeTimelineResult.Post,
        viewModelState: ViewModelState,
    ): PostItemUiState.Quote? =
        createPostItemQuote(
            hasQuoteTarget = post.hasQuoteTarget,
            load = viewModelState.quotes[post.id],
            sensitiveImagesBlurred = viewModelState.imageBlur.sensitiveImagesBlurred,
            blurToggledImageUrls = viewModelState.imageBlur.toggledImageUrls,
            onOpenPostDetail = ::navigateToPostDetail,
            onOpenUrl = { url -> viewModelScope.launch { events.send { it.openUrl(url) } } },
            onOpenProfile = { acct -> viewModelScope.launch { events.send { it.navigateToUserProfile(acct) } } },
            onOpenImage = { urls, index -> viewModelScope.launch { events.send { it.navigateToImage(urls, index) } } },
            onToggleImageBlur = { imageUrls, toggled -> toggleImageBlur(imageUrls, toggled) },
        )

    private fun createTimelineColumns(viewModelState: ViewModelState, feeds: Map<TimelineSource, TimelineFeeds.Feed>): List<HomeScreenUiState.TimelineColumn> {
        val columnsState = viewModelState.timelineColumns
        val selectedColumn = columnsState.selectedColumn()
        return columnsState.settings.orEmpty().map { column ->
            HomeScreenUiState.TimelineColumn(
                title = column.name,
                listStateKey = column.id,
                items = feeds.mergedEntries(column.sources).map { entry -> createTimelineItem(viewModelState, entry, translatesAutomatically = true) },
                footer = createTimelineFooter(feeds.appendOf(column.sources)),
                selected = column.id == selectedColumn?.id,
                fontSize = column.fontSize.toAppFontSize(),
                fontSizeMenuItems = TimelineFontSize.entries.map { fontSize ->
                    HomeScreenUiState.FontSizeMenuItem(
                        label = when (fontSize) {
                            TimelineFontSize.Small -> "小"
                            TimelineFontSize.Medium -> "中"
                            TimelineFontSize.Large -> "大"
                        },
                        checked = fontSize == column.fontSize,
                        listener = object : HomeScreenUiState.FontSizeMenuItemListener {
                            override fun onClick() {
                                changeTimelineColumnFontSize(columnId = column.id, fontSize = fontSize)
                            }
                        },
                    )
                },
                width = viewModelState.columnWidth(column.id),
                listener = object : HomeScreenUiState.TimelineColumnListener {
                    override fun onResize(delta: Dp) {
                        resizeColumn(columnKey = column.id, delta = delta)
                    }

                    override fun onResizeEnd() {
                        saveColumnWidths()
                    }

                    override fun onClickTab() {
                        if (viewModelStateFlow.value.timelineColumns.selectedColumn()?.id == column.id) {
                            viewModelScope.launch { events.send { it.scrollTimelineColumnToTop(column.id) } }
                        } else {
                            updateTimelineColumns { it.copy(selectedId = column.id) }
                        }
                    }

                    override fun onClickHeader() {
                        viewModelScope.launch { events.send { it.scrollTimelineColumnToTop(column.id) } }
                    }

                    override fun onClickEdit() {
                        editTimelineColumn(column)
                    }

                    override fun onClickDelete() {
                        updateTimelineColumns { it.copy(deletingId = column.id) }
                    }

                    override fun onScrolledToEnd() {
                        // 失敗した後に自動で読み直すと、末尾にいる間は失敗を繰り返すので、ボタンを押すまで続きを読まない
                        if (timelineFeeds.feeds.value.appendOf(column.sources) is TimelineFeeds.Append.Failed) return
                        timelineFeeds.loadMore(column.sources)
                    }

                    override fun onClickRetryLoadMore() {
                        timelineFeeds.loadMore(column.sources)
                    }
                },
            )
        }
    }

    private fun createTimelineColumnDeleteDialog(columnsState: TimelineColumnsState): HomeScreenUiState.TimelineColumnDeleteDialog? {
        val column = columnsState.settings.orEmpty().firstOrNull { it.id == columnsState.deletingId } ?: return null
        return HomeScreenUiState.TimelineColumnDeleteDialog(
            message = "「${column.name}」のカラムを削除する",
            listener = timelineColumnDeleteDialogListener,
        )
    }

    private fun createTimelineColumnEditDialog(columnsState: TimelineColumnsState): HomeScreenUiState.TimelineColumnEditDialog? {
        val editor = columnsState.editor ?: return null
        val selectableSources = columnsState.selectableSources()
        val checkedCount = selectableSources.count { it in editor.sources }
        return HomeScreenUiState.TimelineColumnEditDialog(
            title = if (editor.editingId == null) ADD_TIMELINE_COLUMN_DIALOG_TITLE else EDIT_TIMELINE_COLUMN_DIALOG_TITLE,
            name = editor.name,
            allSourcesCheckState = when (checkedCount) {
                0 -> ToggleableState.Off
                selectableSources.size -> ToggleableState.On
                else -> ToggleableState.Indeterminate
            },
            sources = selectableSources.map { source ->
                HomeScreenUiState.TimelineColumnEditDialog.Source(
                    name = columnsState.nameOf(source),
                    checked = source in editor.sources,
                    listener = object : HomeScreenUiState.TimelineColumnEditDialog.SourceListener {
                        override fun onClick() {
                            updateTimelineColumnEditor { it.copy(sources = if (source in it.sources) it.sources - source else it.sources + source) }
                        }
                    },
                )
            },
            saveButtonEnabled = columnsState.editorSaveEnabled(),
            listener = timelineColumnEditDialogListener,
        )
    }

    private fun createTimelineItem(
        viewModelState: ViewModelState,
        entry: TimelineFeeds.Entry,
        translatesAutomatically: Boolean,
    ): TimelineItemUiState {
        val navigateToProfile: (username: String) -> Unit = { username ->
            viewModelScope.launch { events.send { it.navigateToUserProfile(username) } }
        }
        return when (entry) {
            is TimelineFeeds.Entry.Post -> TimelineItemUiState.Post(
                createTimelinePostItem(
                    viewModelState = viewModelState,
                    post = entry.post,
                    translatesAutomatically = translatesAutomatically,
                    actorLabel = entry.post.boostedBy?.let { booster ->
                        // このサーバーのアカウントのブーストでタイムラインに載るのは、自分のブーストだけ
                        PostActorLabel.Boost(actor = booster, byViewer = booster.host == null, navigateToProfile = navigateToProfile)
                    },
                ),
            )

            is TimelineFeeds.Entry.Notification -> {
                val notification = entry.notification
                val actorLabel = PostActorLabel.Notification(
                    kind = notification.kind,
                    actors = notification.actors,
                    actorCount = notification.actorCount,
                    navigateToProfile = navigateToProfile,
                )
                val post = notification.post
                if (post == null) {
                    TimelineItemUiState.ActorOnly(createActorLabelUiState(label = actorLabel, cancelledLabelVisible = false))
                } else {
                    TimelineItemUiState.Post(createTimelinePostItem(viewModelState = viewModelState, post = post, actorLabel = actorLabel, translatesAutomatically = translatesAutomatically))
                }
            }
        }
    }

    private fun createTimelinePostItem(
        viewModelState: ViewModelState,
        post: UserHomeTimelineResult.Post,
        actorLabel: PostActorLabel?,
        translatesAutomatically: Boolean,
    ): PostItemUiState {
        return createPostItemUiState(
            replyLabel = createPostItemReplyLabel(
                hasReplyTarget = post.hasReplyTarget,
                load = viewModelState.replyTargetAuthors[post.id],
                onOpenProfile = { acct -> viewModelScope.launch { events.send { it.navigateToUserProfile(acct) } } },
            ),
            pinned = false,
            deleted = post.deleted,
            boostUndone = post.boostUndone,
            actorLabel = actorLabel,
            iconUrl = post.iconUrl,
            displayName = post.displayName,
            displayNameEmojis = post.displayNameEmojis,
            acct = if (post.host == null) "@${post.username}" else "@${post.username}@${post.host}",
            body = post.body,
            linkPreviews = viewModelState.linkPreviews[post.id].orEmpty(),
            quote = createQuote(post, viewModelState),
            sensitiveImagesBlurred = viewModelState.imageBlur.sensitiveImagesBlurred,
            translation = viewModelState.translation,
            contentWarningOpened = post.id in viewModelState.openedContentWarningPostIds,
            onToggleTranslation = postTranslations::toggle,
            onToggleContentWarning = { toggleContentWarning(post.id) },
            blurToggledImageUrls = viewModelState.imageBlur.toggledImageUrls,
            authorTapAction = AuthorTapAction.OpenProfile {
                val host = post.host
                viewModelScope.launch {
                    events.send { it.navigateToUserProfile(if (host == null) post.username else "${post.username}@$host") }
                }
            },
            menuItems =
            createOpenOriginalMenuItems(post.body.shareUrl) { url -> viewModelScope.launch { events.send { it.openUrl(url) } } } +
                createPinMenuItems(post.pinnableNoteId, post.pinned, ::setPinned) +
                createNoteMenuItems(post.deletableNoteId, onClickEdit = ::openEdit, onClickDelete = ::confirmNoteDeletion),
            postTapAction = PostTapAction.OpenPostDetail(postId = post.id, navigate = ::navigateToPostDetail),
            onOpenUrl = { url -> viewModelScope.launch { events.send { it.openUrl(url) } } },
            onOpenProfile = { acct -> viewModelScope.launch { events.send { it.navigateToUserProfile(acct) } } },
            onOpenImage = { urls, index -> viewModelScope.launch { events.send { it.navigateToImage(urls, index) } } },
            onToggleImageBlur = { imageUrls, toggled -> toggleImageBlur(imageUrls, toggled) },
            onShare = { url -> viewModelScope.launch { events.send { it.shareUrl(url) } } },
            onToggleLike = { toggleLike(postId = post.reactionPostId, body = post.body) },
            onToggleBoost = {
                val boostedByMe = post.body.boostedByMe
                if (boostedByMe != null) toggleBoost(postId = post.reactionPostId, boostedByMe = boostedByMe)
            },
            onReply = { openReply(post.id) },
            onQuote = { navigateToQuotePost(post.id) },
            onOpenReactionPicker = { openReactionPicker(postId = post.reactionPostId, body = post.body) },
            onClickStamp = { stamp -> clickStamp(reactionPostId = post.reactionPostId, body = post.body, stamp = stamp) },
            onOpenRevisions = null,
            onVisible = {
                if (post.body.linkUrls.isNotEmpty()) {
                    loadLinkPreviews(post.id)
                }
                if (post.hasQuoteTarget) {
                    loadQuote(post.id)
                }
                if (post.hasReplyTarget) {
                    loadReplyTargetAuthor(post.id)
                }
                val language = post.body.language
                if (translatesAutomatically && language != null) {
                    postTranslations.translateAutomatically(PostTranslationSource(text = post.body.content, languageTag = language))
                }
            },
        )
    }

    private fun confirmNoteDeletion(noteId: String) {
        viewModelStateFlow.update { it.copy(noteDeletion = it.noteDeletion.confirm(noteId)) }
    }

    private fun createSearchResult(viewModelState: ViewModelState, followMenu: FollowMenuController.Snapshot): HomeScreenUiState.SearchResult {
        return when (val result = viewModelState.search.result) {
            SearchResultState.NotSearched -> HomeScreenUiState.SearchResult.NotSearched

            SearchResultState.Loading -> HomeScreenUiState.SearchResult.Loading

            is SearchResultState.Loaded -> HomeScreenUiState.SearchResult.Loaded(
                accounts = result.users.map { user ->
                    createSearchAccount(user, followMenu)
                },
                loadMoreButtonVisible = result.nextCursor != null,
            )

            is SearchResultState.PostsLoaded -> HomeScreenUiState.SearchResult.PostsLoaded(
                items = result.posts.map { post -> createTimelinePostItem(viewModelState = viewModelState, post = post, actorLabel = null, translatesAutomatically = false) },
                emptyMessage = if (result.posts.isEmpty()) SEARCH_EMPTY_MESSAGE else null,
                loadMoreButtonVisible = result.nextCursor != null,
            )
        }
    }

    private fun createSearchAccount(
        user: UserSearchResult.User,
        followMenu: FollowMenuController.Snapshot,
    ): HomeScreenUiState.SearchAccount {
        return HomeScreenUiState.SearchAccount(
            followMenu = user.actorUri?.let { actorUri ->
                followMenuController.menu(
                    snapshot = followMenu,
                    actorUri = actorUri,
                    receivedFollowing = user.following,
                    receivedGroupId = user.followingGroupId,
                )
            },
            iconUrl = user.iconUrl,
            displayName = createTextWithEmojis(text = user.displayName, emojis = user.displayNameEmojis),
            acct = if (user.isLocal) "@${user.username}" else "@${user.username}@${user.host}",
            listener =
            object : HomeScreenUiState.SearchAccountListener {
                override fun onClick() {
                    viewModelScope.launch {
                        events.send { it.navigateToUserProfile(if (user.isLocal) user.username else "${user.username}@${user.host}") }
                    }
                }
            },
        )
    }

    /**
     * 再接続直後は購読がつながっていても切れていた間の投稿を読み直し終えるまでは追いついていないので、再接続中として見せる
     */
    private fun TimelineStreamState.status(): HomeScreenUiState.TimelineStreamStatus {
        return when (connection) {
            TimelineStreamConnection.Receiving -> if (catchingUpAfterReconnect) {
                HomeScreenUiState.TimelineStreamStatus.WaitingToReconnect
            } else {
                HomeScreenUiState.TimelineStreamStatus.Receiving
            }

            TimelineStreamConnection.WaitingToReconnect -> HomeScreenUiState.TimelineStreamStatus.WaitingToReconnect

            TimelineStreamConnection.GaveUp,
            TimelineStreamConnection.StoppedByUser,
            -> HomeScreenUiState.TimelineStreamStatus.Disconnected
        }
    }

    internal interface Event {
        fun navigateToTab(tab: HomeScreenUiState.Tab)

        fun scrollTabToTop(tab: HomeScreenUiState.Tab)

        fun scrollTimelineColumnToTop(listStateKey: String)

        fun navigateToPost()

        fun navigateToSettings()

        fun navigateToUserProfile(username: String)

        fun navigateToProfileEdit()

        fun navigateToFollowing()

        fun navigateToFollowers()

        fun showMessage(message: String)

        fun openUrl(url: String)

        fun shareUrl(url: String)

        fun navigateToImage(urls: List<String>, index: Int)

        fun navigateToPostDetail(postId: String)

        fun navigateToQuotePost(postId: String)

        /**
         * 投稿カラムを出せる幅なら投稿カラムで、出せなければ投稿の画面で返信を書く
         */
        fun openReply(postId: String)

        /**
         * 投稿カラムを出せる幅なら投稿カラムで、出せなければ投稿の画面で自分の投稿を編集する
         *
         * @param noteId 編集する投稿の deletableNoteId
         */
        fun openEdit(noteId: String)
    }

    private companion object {
        val PULL_TO_REFRESH_MIN_DURATION = 600.milliseconds
        val COLUMN_DEFAULT_WIDTH = 400.dp
        val COLUMN_MIN_WIDTH = 240.dp
        val COLUMN_MAX_WIDTH = 800.dp

        /**
         * レールから開くカラムの幅の保存キー。タイムラインのカラムの id と重ならない
         */
        private val HomeScreenUiState.Column.widthKey: String
            get() = when (this) {
                HomeScreenUiState.Column.Post -> "opened:post"
                HomeScreenUiState.Column.Notifications -> "opened:notifications"
                HomeScreenUiState.Column.Search -> "opened:search"
                HomeScreenUiState.Column.User -> "opened:user"
            }
        const val COLUMN_WIDTHS_NOT_SAVED_MESSAGE = "カラムの幅を端末に保存できませんでした"
        const val NOT_LOGGED_IN_MESSAGE = "ログインしていません"
        const val NETWORK_ERROR_MESSAGE = "ネットワークエラー"
        const val TIMELINE_STREAM_DISCONNECTED_MESSAGE = "新着投稿の受信が切れました"
        const val TIMELINE_COLUMNS_EMPTY_MESSAGE = "表示するカラムがありません"
        const val ADD_TIMELINE_COLUMN_DIALOG_TITLE = "カラムを追加"
        const val EDIT_TIMELINE_COLUMN_DIALOG_TITLE = "カラムを編集"
        const val TIMELINE_COLUMNS_NOT_SAVED_MESSAGE = "カラムの設定を端末に保存できませんでした"
        const val NOTIFICATIONS_SOURCE_NAME = "通知"
        const val NOTIFICATIONS_EMPTY_MESSAGE = "通知はありません"
        const val SEARCH_EMPTY_MESSAGE = "検索結果はありません"
    }

    private enum class TimelineLoadTrigger {
        PullToRefresh,
        ScreenShown,
        FollowingChanged,
        Reconnect,
    }

    private data class ViewModelState(
        val translation: PostTranslationState,
        /**
         * 閲覧注意の本文を開いている投稿の id
         */
        val openedContentWarningPostIds: Set<String>,
        val selectedTab: HomeScreenUiState.Tab,
        /**
         * 横に広い画面でタイムラインの左に開くカラム。開いていなければ null
         */
        val openedColumn: HomeScreenUiState.Column?,
        /**
         * カラムの鍵ごとの幅（dp）。幅を変えていないカラムは含まない
         */
        val columnWidths: Map<String, Float>,
        val timeline: TimelineState,
        val timelineStream: TimelineStreamState,
        val linkPreviews: Map<String, List<UserLinkPreviewsResult.LinkPreview>>,
        /**
         * 投稿の id ごとの引用先
         */
        val quotes: Map<String, QuoteLoad>,
        /**
         * 投稿の id ごとの返信先の投稿者
         */
        val replyTargetAuthors: Map<String, ReplyTargetAuthorLoad>,
        val imageBlur: ImageBlurState,
        val notifications: NotificationsState,
        val search: SearchState,
        val profile: ProfileState,
        val myPosts: MyPostsState,
        val noteDeletion: NoteDeletionState,
        val reactionPicker: ReactionPickerTarget?,
        val reactionConfirmation: ReactionConfirmation?,
        val userContentTab: ProfileContentTab,
        val timelineColumns: TimelineColumnsState,
    ) {
        fun columnWidth(columnKey: String): Dp = columnWidths[columnKey]?.dp ?: COLUMN_DEFAULT_WIDTH
    }

    /**
     * @param settings 端末から読み終えるまでは null
     * @param followingGroups 読めていないグループは名前を出せないので、編集のダイアログに並べない
     * @param selectedId 小さい画面で選んでいるタブ。消えていれば先頭を選んでいるものとして扱う
     * @param editor 編集のダイアログを出していなければ null
     * @param deletingId 削除を確かめるダイアログを出していなければ null
     */
    private data class TimelineColumnsState(
        val settings: List<TimelineColumnSetting>?,
        val mainGroupName: String,
        val followingGroups: List<UserFollowingGroup>,
        val selectedId: String?,
        val editor: TimelineColumnEditorState?,
        val deletingId: String?,
    ) {
        fun selectedColumn(): TimelineColumnSetting? {
            val columns = settings.orEmpty()
            return columns.firstOrNull { it.id == selectedId } ?: columns.firstOrNull()
        }

        fun selectableSources(): List<TimelineSource> =
            listOf(TimelineSource.MainGroup) + followingGroups.map { TimelineSource.FollowingGroup(it.id) } + TimelineSource.Notifications

        fun nameOf(source: TimelineSource): String =
            when (source) {
                TimelineSource.MainGroup -> mainGroupName
                is TimelineSource.FollowingGroup -> followingGroups.firstOrNull { it.id == source.groupId }?.name.orEmpty()
                TimelineSource.Notifications -> NOTIFICATIONS_SOURCE_NAME
            }

        /**
         * どれかのカラムに流している購読先
         */
        fun shownSources(): Set<TimelineSource> = settings.orEmpty().flatMap { it.sources }.toSet()

        /**
         * 端末から読み終えるまでは、保存した結果で読み終えた内容を上書きしないよう保存できない
         */
        fun editorSaveEnabled(): Boolean {
            val currentEditor = editor ?: return false
            return settings != null && currentEditor.name.isNotBlank() && currentEditor.sources.isNotEmpty()
        }
    }

    /**
     * @param editingId 新しく足すときは null
     * @param sources 名前を読めていないグループはチェックを出さないが、外したことにはせずここに残す
     */
    private data class TimelineColumnEditorState(
        val editingId: String?,
        val name: String,
        val sources: Set<TimelineSource>,
    )

    private data class TimelineState(
        val pullToRefreshIndicatorShowing: Boolean,
    )

    private data class TimelineStreamState(
        val connection: TimelineStreamConnection,
        val catchingUpAfterReconnect: Boolean,
    )

    private enum class TimelineStreamConnection {
        Receiving,
        WaitingToReconnect,
        GaveUp,

        /**
         * 自分で切ったときは、画面に戻ってきてもつなぎ直さない
         */
        StoppedByUser,
    }

    /**
     * @param toggledImageUrls 一括で切り替えたら、画像ごとに開け閉めした分は捨てて揃える
     */
    private data class ImageBlurState(
        val sensitiveImagesBlurred: Boolean,
        val toggledImageUrls: Set<String>,
    )

    private sealed interface NotificationsState {
        data object Loading : NotificationsState

        data class Failed(
            val message: String,
        ) : NotificationsState

        /**
         * @param refreshing 開き直して 1 ページ目を読み直している間
         */
        data class Loaded(
            val data: NotificationsQuery.Data,
            val refreshing: Boolean,
            val append: TimelineFeeds.Append,
        ) : NotificationsState
    }

    private data class SearchState(
        val query: String,
        val target: SearchTarget,
        val result: SearchResultState,
    )

    private enum class SearchTarget {
        Users,
        Posts,
    }

    private sealed interface SearchResultState {
        data object NotSearched : SearchResultState

        data object Loading : SearchResultState

        data class Loaded(
            val query: String,
            val users: List<UserSearchResult.User>,
            val nextCursor: String?,
        ) : SearchResultState

        /**
         * @param query 続きを読むときに渡す、検索したときの文字
         */
        data class PostsLoaded(
            val query: String,
            val posts: List<UserHomeTimelineResult.Post>,
            val nextCursor: String?,
        ) : SearchResultState
    }

    private sealed interface ProfileState {
        data object Loading : ProfileState

        data class Loaded(
            val profile: UserMyProfileResult.Found,
        ) : ProfileState

        data class Failed(
            val message: String,
        ) : ProfileState
    }

    private sealed interface MyPostsState {
        data object Loading : MyPostsState

        /**
         * @param owner 投稿の主。名前やアイコンを出す
         * @param likes いいねした投稿。最初のページを読めなかった間は [NextMyPostsPage.FirstPage] のまま
         */
        data class Loaded(
            val owner: UserMyProfileResult.Found,
            val posts: MyPostsPages<UserProfileResult.Post>,
            val likes: MyPostsPages<UserHomeTimelineResult.Post>,
        ) : MyPostsState

        /**
         * @param owner 再試行で読み直す相手
         */
        data class LoadFailed(
            val owner: UserMyProfileResult.Found,
        ) : MyPostsState
    }

    /**
     * @param next 次に読むページ
     * @param loadErrorMessage 続きを読めなかったときの理由。読めていれば null
     * @param pagesWithoutMedia メディアのタブに出る画像の無いページが、最後に画像のあったページから続けて何ページあったか。いいねの一覧では使わない
     */
    private data class MyPostsPages<T>(
        val posts: List<T>,
        val next: NextMyPostsPage,
        val loadErrorMessage: String?,
        val pagesWithoutMedia: Int,
    ) {
        val mediaAutoLoadPaused: Boolean
            get() = loadErrorMessage == null && next != NextMyPostsPage.End && pagesWithoutMedia >= MEDIA_AUTO_LOAD_PAGE_LIMIT_WITHOUT_MEDIA
    }

    private sealed interface NextMyPostsPage {
        data object FirstPage : NextMyPostsPage

        data class After(val cursor: String) : NextMyPostsPage

        data object End : NextMyPostsPage
    }

    private fun String?.toNextMyPostsPage(): NextMyPostsPage = if (this == null) NextMyPostsPage.End else NextMyPostsPage.After(this)

    /**
     * 読んだページと同じ続きが返ってきたら、読み進めても同じページを繰り返すだけなので、そこで終わりにする
     */
    private fun String?.toNextMyPostsPageAfter(requested: NextMyPostsPage): NextMyPostsPage =
        if (this != null && requested == NextMyPostsPage.After(this)) NextMyPostsPage.End else toNextMyPostsPage()

    /**
     * 画面に戻るたびに最初のページを読み直すので、読み進めた続きは捨てずに残す。捨てると戻るたびに読み進めた位置を失う。
     * 最初のページから外れた投稿（消した投稿など）を残さないよう、続きは最初のページと重なる最後の投稿より後ろだけにする。
     * 固定した投稿は古くても最初のページの先頭に来るので、重なりの位置には使わない。使うと間の投稿を捨ててしまう。
     * 重なりまでの投稿が最初のページから消えていたら（固定を外した古い投稿など）、続きの位置が合わないので読み直す
     */
    private fun <T> MyPostsPages<T>?.withFirstPageReloaded(
        firstPage: List<T>,
        nextCursor: String?,
        idOf: (T) -> String,
        isPinned: (T) -> Boolean,
    ): MyPostsPages<T> {
        val firstPageIds = firstPage.map(idOf).toSet()
        val overlapIds = firstPage.filterNot(isPinned).map(idOf).toSet()
        val loadedPosts = this?.posts.orEmpty()
        val overlapEnd = loadedPosts.indexOfLast { idOf(it) in overlapIds } + 1
        val firstPageOverlapsLoaded = overlapEnd > 0
        val loadedHeadKept = loadedPosts.take(overlapEnd).all { idOf(it) in firstPageIds }
        val loadedContinuation = loadedPosts.drop(overlapEnd).filterNot { idOf(it) in firstPageIds }
        val continuationExists = nextCursor != null
        return if (this != null && firstPageOverlapsLoaded && loadedHeadKept && continuationExists && loadedContinuation.isNotEmpty()) {
            copy(posts = firstPage + loadedContinuation)
        } else {
            MyPostsPages(posts = firstPage, next = nextCursor.toNextMyPostsPage(), loadErrorMessage = null, pagesWithoutMedia = 0)
        }
    }
}

private fun TimelineFontSize.toAppFontSize(): AppFontSize =
    when (this) {
        TimelineFontSize.Small -> AppFontSize.Small
        TimelineFontSize.Medium -> AppFontSize.Medium
        TimelineFontSize.Large -> AppFontSize.Large
    }
