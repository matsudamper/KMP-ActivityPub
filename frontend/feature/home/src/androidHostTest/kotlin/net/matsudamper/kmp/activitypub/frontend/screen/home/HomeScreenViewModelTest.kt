package net.matsudamper.kmp.activitypub.frontend.screen.home

import androidx.compose.ui.state.ToggleableState
import androidx.lifecycle.viewModelScope
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import com.apollographql.apollo.ApolloClient
import com.apollographql.apollo.api.ApolloRequest
import com.apollographql.apollo.api.ApolloResponse
import com.apollographql.apollo.api.Operation
import com.apollographql.apollo.api.http.HttpRequest
import com.apollographql.apollo.api.http.HttpResponse
import com.apollographql.apollo.api.json.jsonReader
import com.apollographql.apollo.api.parseResponse
import com.apollographql.apollo.network.NetworkTransport
import com.apollographql.apollo.network.http.HttpEngine
import net.matsudamper.kmp.activitypub.frontend.logic.GraphQlClient
import net.matsudamper.kmp.activitypub.frontend.logic.GraphQlClientSource
import net.matsudamper.kmp.activitypub.frontend.logic.language.LanguageSetting
import net.matsudamper.kmp.activitypub.frontend.logic.language.LanguageSettingStore
import net.matsudamper.kmp.activitypub.frontend.logic.language.LanguageTag
import net.matsudamper.kmp.activitypub.frontend.logic.language.TextTranslator
import net.matsudamper.kmp.activitypub.frontend.logic.timeline.ColumnWidthStore
import net.matsudamper.kmp.activitypub.frontend.logic.timeline.TimelineColumnSetting
import net.matsudamper.kmp.activitypub.frontend.logic.timeline.TimelineColumnSettingStore
import net.matsudamper.kmp.activitypub.frontend.logic.timeline.TimelineFontSize
import net.matsudamper.kmp.activitypub.frontend.logic.timeline.TimelineSource
import net.matsudamper.kmp.activitypub.frontend.logic.user.UserApi
import net.matsudamper.kmp.activitypub.frontend.screen.CreateOpenOriginalMenuItemsUseCase
import net.matsudamper.kmp.activitypub.frontend.screen.PostedAtRefreshTicker
import net.matsudamper.kmp.activitypub.frontend.screen.SensitiveImageBlurStore
import net.matsudamper.kmp.activitypub.frontend.ui.PostItemUiState
import net.matsudamper.kmp.activitypub.frontend.ui.TimelineItemUiState
import okio.Buffer

@OptIn(ExperimentalCoroutinesApi::class)
class HomeScreenViewModelTest {
    private val arrivals = Channel<String>(Channel.UNLIMITED)
    private val subscriptionRejected = MutableStateFlow(false)
    private val mainColumn = TimelineColumnSetting(id = "main", name = "メイン", sources = setOf(TimelineSource.MainGroup), fontSize = TimelineFontSize.Medium)
    private val newsColumn = TimelineColumnSetting(id = "news", name = "ニュース", sources = setOf(TimelineSource.FollowingGroup("1")), fontSize = TimelineFontSize.Medium)
    private val allColumn = TimelineColumnSetting(id = "all", name = "全部", sources = setOf(TimelineSource.MainGroup, TimelineSource.FollowingGroup("1")), fontSize = TimelineFontSize.Medium)
    private val columnSettingStore = FakeTimelineColumnSettingStore(listOf(mainColumn))
    private var followingGroupsResponse = """{"errors":[{"message":"購読の仕分け先は見ない"}]}"""
    private var myProfileResponse = """{"errors":[{"message":"プロフィールは見ない"}]}"""
    private lateinit var userApi: UserApi

    @Test
    fun postsAreSplitIntoColumnsByCheckedSources() = withViewModel { viewModel, engine ->
        columnSettingStore.columns.value = listOf(mainColumn, newsColumn, allColumn)
        followingGroupsResponse = NEWS_GROUP_RESPONSE
        engine.responses.send { timelinePage(listOf(post(id = "a", followingGroupId = null, sortedAt = "2026-11-01T00:00:02Z")), null) }
        engine.groupResponses.send { timelinePage(listOf(post(id = "b", followingGroupId = "1", sortedAt = "2026-11-01T00:00:01Z")), null) }
        viewModel.uiStateFlow.value.listener.onScreenShown()

        val uiState = viewModel.uiStateFlow.first { it.timelineColumns.size == 3 && it.timelineColumns[2].items.size == 2 }
        assertEquals(listOf("メイン", "ニュース", "全部"), uiState.timelineColumns.map { it.title })
        assertEquals(listOf("a"), uiState.timelineColumns[0].items.posts().map { it.body.text.text })
        assertEquals(listOf("b"), uiState.timelineColumns[1].items.posts().map { it.body.text.text })
        assertEquals(listOf("a", "b"), uiState.timelineColumns[2].items.posts().map { it.body.text.text })
    }

    @Test
    fun contentWarningPostIsFoldedUntilOpened() = withViewModel { viewModel, engine ->
        engine.responses.send { timelinePage(listOf(post("a").replace(""""summary":null,"sensitive":false""", """"summary":"ネタバレ","sensitive":true""")), null) }
        viewModel.uiStateFlow.value.listener.onScreenShown()

        val folded = viewModel.uiStateFlow.first { it.mainColumnItems().isNotEmpty() }.mainColumnItems().single()
        assertEquals("ネタバレ", folded.contentWarning?.text?.text?.text)
        assertFalse(folded.bodyVisible)

        folded.contentWarning?.listener?.onClickToggle()
        val opened = viewModel.uiStateFlow.first { it.mainColumnItems().single().bodyVisible }.mainColumnItems().single()
        assertEquals("隠す", opened.contentWarning?.toggleButtonText)

        opened.contentWarning?.listener?.onClickToggle()
        viewModel.uiStateFlow.first { !it.mainColumnItems().single().bodyVisible }
    }

    @Test
    fun movingColumnSavesNewOrder() = withViewModel { viewModel, _ ->
        columnSettingStore.columns.value = listOf(mainColumn, newsColumn, allColumn)
        viewModel.uiStateFlow.first { it.timelineColumns.size == 3 }

        viewModel.uiStateFlow.value.listener.onMoveTimelineColumn(fromIndex = 0, toIndex = 2)
        val movedRight = viewModel.uiStateFlow.first { it.timelineColumns.firstOrNull()?.title == "ニュース" }
        assertEquals(listOf("ニュース", "全部", "メイン"), movedRight.timelineColumns.map { it.title })
        // 動かす前に見ていた先頭のメインを見続ける
        assertEquals("メイン", movedRight.timelineColumns.single { it.selected }.title)

        viewModel.uiStateFlow.value.listener.onMoveTimelineColumn(fromIndex = 2, toIndex = 1)
        val movedLeft = viewModel.uiStateFlow.first { it.timelineColumns.getOrNull(1)?.title == "メイン" }
        assertEquals(listOf("ニュース", "メイン", "全部"), movedLeft.timelineColumns.map { it.title })
        assertEquals(listOf(newsColumn, mainColumn, allColumn), columnSettingStore.columns.value)
    }

    @Test
    fun addingColumnSavesNameAndCheckedSources() = withViewModel { viewModel, _ ->
        followingGroupsResponse = NEWS_GROUP_RESPONSE
        val home = viewModel.uiStateFlow.first { it.timelineColumns.isNotEmpty() }.timelineColumns.single()
        home.listener.onClickDelete()
        val deleteDialog = viewModel.uiStateFlow.first { it.timelineColumnDeleteDialog != null }
        assertEquals(1, deleteDialog.timelineColumns.size)
        deleteDialog.timelineColumnDeleteDialog?.listener?.onClickDelete()
        val emptied = viewModel.uiStateFlow.first { it.timelineColumns.isEmpty() }
        assertEquals(listOf(), columnSettingStore.columns.value)
        assertTrue(emptied.timelineColumnsEmptyMessage != null)
        assertTrue(emptied.addTimelineColumnButtonEnabled)

        emptied.listener.onClickAddTimelineColumn()
        val dialog = viewModel.uiStateFlow.first { it.timelineColumnEditDialog?.sources?.size == 3 }.timelineColumnEditDialog
        assertEquals(listOf("メイン", "ニュース", "通知"), dialog?.sources?.map { it.name })
        assertEquals(ToggleableState.Off, dialog?.allSourcesCheckState)
        assertFalse(dialog?.saveButtonEnabled ?: true)

        dialog?.listener?.onNameChanged("まとめ")
        dialog?.listener?.onClickAllSources()
        val allChecked = viewModel.uiStateFlow.first { it.timelineColumnEditDialog?.allSourcesCheckState == ToggleableState.On }.timelineColumnEditDialog
        assertEquals(listOf(true, true, true), allChecked?.sources?.map { it.checked })
        allChecked?.sources?.first { it.name == "メイン" }?.listener?.onClick()
        val partlyChecked = viewModel.uiStateFlow.first { it.timelineColumnEditDialog?.allSourcesCheckState == ToggleableState.Indeterminate }
        assertTrue(partlyChecked.timelineColumnEditDialog?.saveButtonEnabled ?: false)
        partlyChecked.timelineColumnEditDialog?.listener?.onClickSave()

        val restored = viewModel.uiStateFlow.first { it.timelineColumns.isNotEmpty() }
        assertEquals(listOf("まとめ"), restored.timelineColumns.map { it.title })
        assertEquals(null, restored.timelineColumnsEmptyMessage)
        assertEquals(null, restored.timelineColumnEditDialog)
        val saved = columnSettingStore.columns.value.single()
        assertEquals("まとめ", saved.name)
        assertEquals(setOf(TimelineSource.FollowingGroup("1"), TimelineSource.Notifications), saved.sources)
    }

    @Test
    fun editingColumnKeepsIdAndUpdatesNameAndSources() = withViewModel { viewModel, _ ->
        followingGroupsResponse = NEWS_GROUP_RESPONSE
        columnSettingStore.columns.value = listOf(mainColumn, newsColumn)
        val news = viewModel.uiStateFlow.first { it.timelineColumns.size == 2 }.timelineColumns[1]

        news.listener.onClickEdit()
        val dialog = viewModel.uiStateFlow.first { it.timelineColumnEditDialog?.sources?.size == 3 }.timelineColumnEditDialog
        assertEquals("ニュース", dialog?.name)
        assertEquals(listOf(false, true, false), dialog?.sources?.map { it.checked })
        dialog?.listener?.onNameChanged("ニュースとメイン")
        dialog?.sources?.first { it.name == "メイン" }?.listener?.onClick()
        viewModel.uiStateFlow.first { uiState -> uiState.timelineColumnEditDialog?.sources?.map { it.checked } == listOf(true, true, false) }
            .timelineColumnEditDialog?.listener?.onClickSave()

        viewModel.uiStateFlow.first { it.timelineColumnEditDialog == null && it.timelineColumns[1].title == "ニュースとメイン" }
        assertEquals(
            listOf(mainColumn, newsColumn.copy(name = "ニュースとメイン", sources = setOf(TimelineSource.MainGroup, TimelineSource.FollowingGroup("1")))),
            columnSettingStore.columns.value,
        )
    }

    @Test
    fun arrivedPostsArePrependedAndKeptAcrossRefresh() = withViewModel { viewModel, engine ->
        engine.responses.send { page(listOf("a"), null) }
        viewModel.uiStateFlow.value.listener.onScreenShown()
        viewModel.uiStateFlow.first { it.mainColumnItems().isNotEmpty() && !it.timelineRefreshing }
        arrivals.send(postArrived("b"))
        viewModel.uiStateFlow.first { it.mainColumnItems().size == 2 }
        assertEquals(listOf("b", "a"), viewModel.uiStateFlow.value.mainColumnItems().map { it.body.text.text })

        val pending = CompletableDeferred<HttpResponse>()
        engine.responses.send { pending.await() }
        viewModel.uiStateFlow.value.listener.onRefreshTimeline()
        runCurrent()
        engine.started.first { it == 2 }
        arrivals.send(postArrived("c"))
        viewModel.uiStateFlow.first { it.mainColumnItems().size == 3 }
        pending.complete(page(listOf("b", "a"), null))
        viewModel.uiStateFlow.first { !it.timelineRefreshing && it.mainColumnItems().size == 3 }
        assertEquals(listOf("c", "b", "a"), viewModel.uiStateFlow.value.mainColumnItems().map { it.body.text.text })
    }

    @Test
    fun appendHasItsOwnLoadingIndicatorAndDeduplicatesPageBoundary() = withViewModel { viewModel, engine ->
        engine.responses.send { page(listOf("a", "b"), "next") }
        viewModel.uiStateFlow.value.listener.onRefreshTimeline()
        viewModel.uiStateFlow.first { it.mainColumnItems().isNotEmpty() && !it.timelineRefreshing }
        val pending = CompletableDeferred<HttpResponse>()
        engine.responses.send { pending.await() }
        viewModel.uiStateFlow.value.timelineColumns.first().listener.onScrolledToEnd()
        runCurrent()
        engine.started.first { it == 2 }
        assertEquals(HomeScreenUiState.TimelineFooter.Loading, viewModel.uiStateFlow.value.mainColumnFooter())
        assertFalse(viewModel.uiStateFlow.value.timelineRefreshing)
        viewModel.uiStateFlow.value.timelineColumns.first().listener.onScrolledToEnd()
        assertEquals(2, engine.requests)
        pending.complete(page(listOf("b", "c"), null))
        viewModel.uiStateFlow.first { it.mainColumnItems().size == 3 }
        assertEquals(listOf("a", "b", "c"), viewModel.uiStateFlow.value.mainColumnItems().map { it.body.text.text })
        viewModel.uiStateFlow.value.timelineColumns.first().listener.onScrolledToEnd()
        advanceUntilIdle()
        assertEquals(2, engine.requests)
    }

    @Test
    fun screenShownAgainKeepsLoadedPagesBelowFreshFirstPage() = withViewModel { viewModel, engine ->
        engine.responses.send { page(listOf("a", "b"), "next") }
        viewModel.uiStateFlow.value.listener.onScreenShown()
        viewModel.uiStateFlow.first { it.mainColumnItems().size == 2 }
        // 読み込み中は続きを読まないので、読み終えるのを待つ
        advanceUntilIdle()
        engine.responses.send { page(listOf("c", "d"), null) }
        viewModel.uiStateFlow.value.timelineColumns.first().listener.onScrolledToEnd()
        viewModel.uiStateFlow.first { it.mainColumnItems().size == 4 }

        engine.responses.send { page(listOf("new", "a"), "next") }
        viewModel.uiStateFlow.value.listener.onScreenShown()
        viewModel.uiStateFlow.first { it.mainColumnItems().size == 5 }
        assertEquals(listOf("new", "a", "b", "c", "d"), viewModel.uiStateFlow.value.mainColumnItems().map { it.body.text.text })
    }

    @Test
    fun screenShownAgainReplacesLoadedPagesWhenFirstPageDoesNotReachThem() = withViewModel { viewModel, engine ->
        engine.responses.send { page(listOf("a", "b"), "next") }
        viewModel.uiStateFlow.value.listener.onScreenShown()
        viewModel.uiStateFlow.first { it.mainColumnItems().size == 2 && !it.timelineRefreshing }

        engine.responses.send { page(listOf("x", "y"), "next") }
        viewModel.uiStateFlow.value.listener.onScreenShown()
        viewModel.uiStateFlow.first { it.mainColumnItems().firstOrNull()?.body?.text?.text == "x" }
        assertEquals(listOf("x", "y"), viewModel.uiStateFlow.value.mainColumnItems().map { it.body.text.text })
    }

    @Test
    fun appendFailureStopsAutomaticRetryUntilRetryButtonIsPressed() = withViewModel { viewModel, engine ->
        engine.responses.send { page(listOf("a"), "next") }
        viewModel.uiStateFlow.value.listener.onRefreshTimeline()
        viewModel.uiStateFlow.first { it.mainColumnItems().isNotEmpty() && !it.timelineRefreshing }
        engine.responses.send { response("""{"errors":[{"message":"追加取得失敗"}]}""") }
        viewModel.uiStateFlow.value.timelineColumns.first().listener.onScrolledToEnd()
        viewModel.uiStateFlow.first { it.mainColumnFooter() is HomeScreenUiState.TimelineFooter.Error }
        assertTrue(viewModel.uiStateFlow.value.mainColumnFooter() is HomeScreenUiState.TimelineFooter.Error)
        viewModel.uiStateFlow.value.timelineColumns.first().listener.onScrolledToEnd()
        advanceUntilIdle()
        assertEquals(2, engine.requests)
        engine.responses.send { page(listOf("b"), null) }
        viewModel.uiStateFlow.value.timelineColumns.first().listener.onClickRetryLoadMore()
        viewModel.uiStateFlow.first { it.mainColumnItems().size == 2 }
        assertEquals(listOf("a", "b"), viewModel.uiStateFlow.value.mainColumnItems().map { it.body.text.text })
        assertEquals(HomeScreenUiState.TimelineFooter.None, viewModel.uiStateFlow.value.mainColumnFooter())
    }

    @Test
    fun refreshCancelsAppendAndReplacesTheFirstPage() = withViewModel { viewModel, engine ->
        engine.responses.send { page(listOf("a"), "next") }
        viewModel.uiStateFlow.value.listener.onRefreshTimeline()
        viewModel.uiStateFlow.first { it.mainColumnItems().isNotEmpty() && !it.timelineRefreshing }
        val pending = CompletableDeferred<HttpResponse>()
        val cancelled = CompletableDeferred<Unit>()
        engine.responses.send {
            try {
                pending.await()
            } finally {
                cancelled.complete(Unit)
            }
        }
        viewModel.uiStateFlow.value.timelineColumns.first().listener.onScrolledToEnd()
        runCurrent()
        engine.started.first { it == 2 }
        engine.responses.send { page(listOf("fresh"), null) }
        viewModel.uiStateFlow.value.listener.onRefreshTimeline()
        viewModel.uiStateFlow.first { it.timelineRefreshing }
        assertEquals(HomeScreenUiState.TimelineFooter.None, viewModel.uiStateFlow.value.mainColumnFooter())
        viewModel.uiStateFlow.first { it.mainColumnItems().singleOrNull()?.body?.text?.text == "fresh" && !it.timelineRefreshing }
        assertTrue(cancelled.isCompleted)
        pending.complete(page(listOf("stale"), null))
        advanceUntilIdle()
        assertEquals(listOf("fresh"), viewModel.uiStateFlow.value.mainColumnItems().map { it.body.text.text })
        assertFalse(viewModel.uiStateFlow.value.timelineRefreshing)
    }

    @Test
    fun streamGivesUpAfterConsecutiveFailuresAndReconnectIconRestartsIt() = withViewModel { viewModel, engine ->
        subscriptionRejected.value = true
        val reconnectResponseAllowed = CompletableDeferred<Unit>()
        // 最初と自動でつなぎ直す 4 回の読み込みは、応答を取る前に次の読み込みで打ち切られることがあり、使う応答の数は決まらない。
        // 余った応答を再接続の読み直しが取ってもよいよう、どちらの応答かは応答の時点で決める
        repeat(6) {
            engine.responses.send {
                if (subscriptionRejected.value) {
                    page(listOf("a"), null)
                } else {
                    reconnectResponseAllowed.await()
                    page(listOf("b", "a"), null)
                }
            }
        }
        viewModel.uiStateFlow.value.listener.onScreenShown()
        assertFalse(viewModel.uiStateFlow.value.timelineRefreshing)
        viewModel.uiStateFlow.first { it.timelineStreamStatus == HomeScreenUiState.TimelineStreamStatus.Disconnected }

        subscriptionRejected.value = false
        viewModel.uiStateFlow.value.listener.onClickTimelineStreamStatus()
        runCurrent()
        // 再接続の読み直しは引っ張って更新したときの表示を出さず、アイコンで再接続中を見せる
        assertFalse(viewModel.uiStateFlow.value.timelineRefreshing)
        assertEquals(HomeScreenUiState.TimelineStreamStatus.WaitingToReconnect, viewModel.uiStateFlow.value.timelineStreamStatus)
        reconnectResponseAllowed.complete(Unit)
        viewModel.uiStateFlow.first { it.mainColumnItems().size == 2 }
        arrivals.send(postArrived("c"))
        viewModel.uiStateFlow.first { it.mainColumnItems().size == 3 }
        assertEquals(listOf("c", "b", "a"), viewModel.uiStateFlow.value.mainColumnItems().map { it.body.text.text })
        assertEquals(HomeScreenUiState.TimelineStreamStatus.Receiving, viewModel.uiStateFlow.value.timelineStreamStatus)
    }

    @Test
    fun automaticReconnectReloadsTimelineToFillPostsMissedWhileDisconnected() = withViewModel { viewModel, engine ->
        subscriptionRejected.value = true
        // 最初の読み込みとつなぎ直したときの読み直しのどちらが先に応答を取るかは決まらないので、切れていた間に "b" が届いたことを応答の時点で決める
        repeat(2) { engine.responses.send { page(if (subscriptionRejected.value) listOf("a") else listOf("b", "a"), null) } }
        viewModel.uiStateFlow.value.listener.onScreenShown()
        viewModel.uiStateFlow.first { it.timelineStreamStatus == HomeScreenUiState.TimelineStreamStatus.WaitingToReconnect }

        subscriptionRejected.value = false
        viewModel.uiStateFlow.first { it.mainColumnItems().size == 2 && it.timelineStreamStatus == HomeScreenUiState.TimelineStreamStatus.Receiving }
        assertEquals(listOf("b", "a"), viewModel.uiStateFlow.value.mainColumnItems().map { it.body.text.text })
        assertEquals(HomeScreenUiState.TimelineStreamStatus.Receiving, viewModel.uiStateFlow.value.timelineStreamStatus)
    }

    @Test
    fun pressingStatusWhileReceivingStopsStreamUntilPressedAgain() = withViewModel { viewModel, engine ->
        engine.responses.send { page(listOf("a"), null) }
        viewModel.uiStateFlow.value.listener.onScreenShown()
        viewModel.uiStateFlow.first { it.mainColumnItems().isNotEmpty() && !it.timelineRefreshing }
        viewModel.uiStateFlow.value.listener.onClickTimelineStreamStatus()
        viewModel.uiStateFlow.first { it.timelineStreamStatus == HomeScreenUiState.TimelineStreamStatus.Disconnected }

        // 画面に戻ってきても、自分で切った購読はつなぎ直さない
        engine.responses.send { page(listOf("a"), null) }
        viewModel.uiStateFlow.value.listener.onScreenShown()
        viewModel.uiStateFlow.first { !it.timelineRefreshing }
        arrivals.send(postArrived("b"))
        advanceUntilIdle()
        assertEquals(HomeScreenUiState.TimelineStreamStatus.Disconnected, viewModel.uiStateFlow.value.timelineStreamStatus)
        assertEquals(listOf("a"), viewModel.uiStateFlow.value.mainColumnItems().map { it.body.text.text })

        engine.responses.send { page(listOf("b", "a"), null) }
        viewModel.uiStateFlow.value.listener.onClickTimelineStreamStatus()
        viewModel.uiStateFlow.first { it.timelineStreamStatus == HomeScreenUiState.TimelineStreamStatus.Receiving }
        viewModel.uiStateFlow.first { it.mainColumnItems().size == 2 && !it.timelineRefreshing }
    }

    @Test
    fun deletedPostKeepsItsContentWithDeletedLabelAcrossRefresh() = withViewModel { viewModel, engine ->
        engine.responses.send { page(listOf("a", "b"), null) }
        viewModel.uiStateFlow.value.listener.onScreenShown()
        viewModel.uiStateFlow.first { it.mainColumnItems().size == 2 }
        assertEquals(listOf(false, false), viewModel.uiStateFlow.value.mainColumnItems().map { it.deletedLabelVisible })

        val pending = CompletableDeferred<HttpResponse>()
        engine.responses.send { pending.await() }
        viewModel.uiStateFlow.value.listener.onRefreshTimeline()
        runCurrent()
        engine.started.first { it == 2 }
        arrivals.send(postsDeleted(listOf("b", "not-loaded")))
        viewModel.uiStateFlow.first { uiState -> uiState.mainColumnItems().any { it.deletedLabelVisible } }
        // 読み直しの結果は削除より前のものなので、削除済みの印を引き継ぐ
        pending.complete(page(listOf("a", "b"), null))
        viewModel.uiStateFlow.first { !it.timelineRefreshing }
        advanceUntilIdle()

        val items = viewModel.uiStateFlow.value.mainColumnItems()
        assertEquals(listOf("a", "b"), items.map { it.body.text.text })
        assertEquals(listOf(false, true), items.map { it.deletedLabelVisible })
    }

    @Test
    fun updatedPostReplacesTheLoadedRowWithEditedLabelAndStamps() = withViewModel { viewModel, engine ->
        engine.responses.send { page(listOf("a", "b"), null) }
        viewModel.uiStateFlow.value.listener.onScreenShown()
        viewModel.uiStateFlow.first { it.mainColumnItems().size == 2 }

        arrivals.send(postUpdated(id = "not-loaded", content = "載せていない行"))
        arrivals.send(postUpdated(id = "b", content = "編集後"))

        val items = viewModel.uiStateFlow.first { uiState -> uiState.mainColumnItems().any { it.editedLabel != null } }.mainColumnItems()
        assertEquals(listOf("a", "編集後"), items.map { it.body.text.text })
        assertEquals(listOf(false, true), items.map { it.editedLabel != null })
        assertEquals(listOf(listOf(), listOf("👍")), items.map { item -> item.stamps.map { it.emoji } })
    }

    @Test
    fun postDeletedWhileItsPageIsBeingLoadedGetsTheDeletedLabel() = withViewModel { viewModel, engine ->
        engine.responses.send { page(listOf("a"), "next") }
        viewModel.uiStateFlow.value.listener.onScreenShown()
        viewModel.uiStateFlow.first { it.mainColumnItems().size == 1 }
        val pending = CompletableDeferred<HttpResponse>()
        engine.responses.send { pending.await() }
        viewModel.uiStateFlow.value.timelineColumns.first().listener.onScrolledToEnd()
        runCurrent()
        engine.started.first { it == 2 }
        // まだ読み込んでいない行の削除が先に届く。後から届く続きのページは削除より前の内容
        arrivals.send(postsDeleted(listOf("b")))
        arrivals.send(postArrived("marker"))
        viewModel.uiStateFlow.first { it.mainColumnItems().size == 2 }
        pending.complete(page(listOf("b"), null))

        val items = viewModel.uiStateFlow.first { uiState -> uiState.mainColumnItems().size == 3 && uiState.mainColumnItems().last().deletedLabelVisible }.mainColumnItems()
        assertEquals(listOf("marker", "a", "b"), items.map { it.body.text.text })
        assertEquals(listOf(false, false, true), items.map { it.deletedLabelVisible })
    }

    @Test
    fun notificationsColumnShowsLoadedAndArrivedNotificationsWithTheActors() = withViewModel { viewModel, engine ->
        columnSettingStore.columns.value = listOf(TimelineColumnSetting(id = "notifications", name = "通知", sources = setOf(TimelineSource.Notifications), fontSize = TimelineFontSize.Medium))
        engine.notificationResponses.send {
            response(
                """{"data":{"userInfo":{"__typename":"UserInfo","notifications":{"__typename":"NotificationPage",""" +
                    """"notifications":[${notification(id = "1", kind = "FAVOURITE", actorNames = listOf("Bob"), postId = "mine", updatedAt = "2026-11-01T00:00:01Z")}],"nextCursor":null}}}}""",
            )
        }
        viewModel.uiStateFlow.value.listener.onScreenShown()
        viewModel.uiStateFlow.first { it.mainColumnRows().size == 1 }
        arrivals.send(notificationUpdated(notification(id = "2", kind = "FOLLOW", actorNames = listOf("Carol"), postId = null, updatedAt = "2026-11-01T00:00:02Z")))
        viewModel.uiStateFlow.first { it.mainColumnRows().size == 2 }
        // 同じ項目に新しい相手が加わったら、置き換えて先頭へ移す
        arrivals.send(notificationUpdated(notification(id = "1", kind = "FAVOURITE", actorNames = listOf("Erin", "Bob"), postId = "mine", updatedAt = "2026-11-01T00:00:03Z")))

        val rows = viewModel.uiStateFlow.first { it.mainColumnRows().firstOrNull() is TimelineItemUiState.Post }.mainColumnRows()
        assertEquals(
            listOf("Erin ほか 1 人がお気に入り", "Carol にフォローされました"),
            rows.map { row ->
                val label = when (row) {
                    is TimelineItemUiState.Post -> checkNotNull(row.uiState.actorLabel)
                    is TimelineItemUiState.ActorOnly -> row.label
                }
                "${label.actorName.text.text} ${label.actionText}"
            },
        )
        assertEquals(listOf("mine"), rows.posts().map { it.body.text.text })
    }

    @Test
    fun mixedColumnHidesRowsOlderThanTheNewestUnreadTailUntilMoreIsLoaded() = withViewModel { viewModel, engine ->
        columnSettingStore.columns.value = listOf(allColumn)
        engine.responses.send {
            timelinePage(
                listOf(
                    post(id = "h3", followingGroupId = null, sortedAt = "2026-11-01T00:00:03Z"),
                    post(id = "h1", followingGroupId = null, sortedAt = "2026-11-01T00:00:01Z"),
                ),
                null,
            )
        }
        engine.groupResponses.send { timelinePage(listOf(post(id = "g2", followingGroupId = "1", sortedAt = "2026-11-01T00:00:02Z")), "next") }
        viewModel.uiStateFlow.value.listener.onScreenShown()

        // グループの続きに h1 より新しい投稿があるかもしれないので、h1 はまだ出さない
        viewModel.uiStateFlow.first { uiState -> uiState.mainColumnItems().map { it.body.text.text } == listOf("h3", "g2") }

        engine.groupResponses.send { timelinePage(listOf(post(id = "g0", followingGroupId = "1", sortedAt = "2026-11-01T00:00:00Z")), null) }
        viewModel.uiStateFlow.value.timelineColumns.first().listener.onScrolledToEnd()
        viewModel.uiStateFlow.first { it.mainColumnItems().size == 4 }
        assertEquals(listOf("h3", "g2", "h1", "g0"), viewModel.uiStateFlow.value.mainColumnItems().map { it.body.text.text })
        // 続きを読んだのはグループだけ
        assertEquals(3, engine.requests)
    }

    @Test
    fun lateArrivalOfAnOlderPostIsPlacedByItsTimeInsteadOfAtTheTop() = withViewModel { viewModel, engine ->
        engine.responses.send {
            timelinePage(
                listOf(
                    post(id = "a", followingGroupId = null, sortedAt = "2026-11-01T00:00:03Z"),
                    post(id = "b", followingGroupId = null, sortedAt = "2026-11-01T00:00:01Z"),
                ),
                "next",
            )
        }
        viewModel.uiStateFlow.value.listener.onScreenShown()
        viewModel.uiStateFlow.first { it.mainColumnItems().size == 2 }

        arrivals.send(postArrivedEvent(post(id = "c", followingGroupId = null, sortedAt = "2026-11-01T00:00:02Z")))
        viewModel.uiStateFlow.first { it.mainColumnItems().size == 3 }
        assertEquals(listOf("a", "c", "b"), viewModel.uiStateFlow.value.mainColumnItems().map { it.body.text.text })

        // 読み込み済みの末尾より古い投稿は、まだ読んでいない続きのページに入るので足さない。足すと間の行を飛ばすことになる
        arrivals.send(postArrivedEvent(post(id = "old", followingGroupId = null, sortedAt = "2026-11-01T00:00:00Z")))
        arrivals.send(postArrivedEvent(post(id = "d", followingGroupId = null, sortedAt = "2026-11-01T00:00:04Z")))
        viewModel.uiStateFlow.first { it.mainColumnItems().size == 4 }
        assertEquals(listOf("d", "a", "c", "b"), viewModel.uiStateFlow.value.mainColumnItems().map { it.body.text.text })
    }

    @Test
    fun scrollingToTheEndDuringRefreshDoesNotLoadMoreFromTheOldTail() = withViewModel { viewModel, engine ->
        engine.responses.send { page(listOf("a"), "next") }
        viewModel.uiStateFlow.value.listener.onRefreshTimeline()
        viewModel.uiStateFlow.first { it.mainColumnItems().isNotEmpty() && !it.timelineRefreshing }

        val pending = CompletableDeferred<HttpResponse>()
        engine.responses.send { pending.await() }
        viewModel.uiStateFlow.value.listener.onRefreshTimeline()
        runCurrent()
        engine.started.first { it == 2 }
        viewModel.uiStateFlow.value.timelineColumns.first().listener.onScrolledToEnd()
        runCurrent()
        assertEquals(2, engine.requests)
        assertEquals(HomeScreenUiState.TimelineFooter.None, viewModel.uiStateFlow.value.mainColumnFooter())

        pending.complete(page(listOf("fresh"), "next"))
        viewModel.uiStateFlow.first { it.mainColumnItems().singleOrNull()?.body?.text?.text == "fresh" && !it.timelineRefreshing }
        // 読み直しが終われば続きを読める
        engine.responses.send { page(listOf("older"), null) }
        viewModel.uiStateFlow.value.timelineColumns.first().listener.onScrolledToEnd()
        viewModel.uiStateFlow.first { it.mainColumnItems().size == 2 }
        assertEquals(listOf("fresh", "older"), viewModel.uiStateFlow.value.mainColumnItems().map { it.body.text.text })
    }

    @Test
    fun headerChangedWhileHomeIsShownReplacesProfileHeaderWithoutReload() = withViewModel { viewModel, _ ->
        myProfileResponse = myProfile(headerUrl = "https://example.com/h1")
        viewModel.uiStateFlow.value.listener.onScreenShown()
        viewModel.uiStateFlow.first { it.profileHeaderUrl() == "https://example.com/h1" }
        myProfileResponse = """{"errors":[{"message":"読み直さない"}]}"""

        userApi.updateProfileHeader(header = byteArrayOf())

        viewModel.uiStateFlow.first { it.profileHeaderUrl() == "https://example.com/h2" }
    }

    @Test
    fun pressingSelectedTabAgainScrollsToTopInsteadOfNavigating() = withViewModel { viewModel, _ ->
        val receivedEvents = Channel<String>(Channel.UNLIMITED)
        val collectJob = backgroundScope.launch {
            viewModel.eventHandler.collect(RecordingEvent(receivedEvents))
        }
        viewModel.uiStateFlow.first { uiState -> uiState.timelineColumns.any { it.selected } }
        viewModel.uiStateFlow.value.listener.onClickTab(HomeScreenUiState.Tab.Home)
        assertEquals("scrollTimelineColumnToTop:main", receivedEvents.receive())
        viewModel.uiStateFlow.value.listener.onClickTab(HomeScreenUiState.Tab.Search)
        assertEquals("navigateToTab:Search", receivedEvents.receive())
        collectJob.cancel()
    }

    @Test
    fun searchingPostUrlSwitchesToPostsAndShowsThePost() = withViewModel { viewModel, engine ->
        viewModel.uiStateFlow.value.listener.onSearchQueryChanged("https://remote.example/@alice/1")
        engine.responses.send { response("""{"data":{"resolvePost":${post("found")}}}""") }

        viewModel.uiStateFlow.value.listener.onSearch()

        val search = viewModel.uiStateFlow.first { it.search.result is HomeScreenUiState.SearchResult.PostsLoaded }.search
        assertEquals("投稿", search.targets.single { it.selected }.label)
        val result = search.result as HomeScreenUiState.SearchResult.PostsLoaded
        assertEquals(listOf("found"), result.items.map { it.body.text.text })
    }

    @Test
    fun choosingUsersAfterPostUrlSearchDoesNotSwitchBackToPosts() = withViewModel { viewModel, engine ->
        viewModel.uiStateFlow.value.listener.onSearchQueryChanged("https://remote.example/@alice/1")
        engine.responses.send { response("""{"data":{"resolvePost":${post("found")}}}""") }
        viewModel.uiStateFlow.value.listener.onSearch()
        viewModel.uiStateFlow.first { it.search.result is HomeScreenUiState.SearchResult.PostsLoaded }
        engine.responses.send { response("""{"data":{"resolveUser":null}}""") }

        viewModel.uiStateFlow.value.search.targets.single { it.label == "ユーザー" }.listener.onClick()

        val search = viewModel.uiStateFlow.first { it.search.result is HomeScreenUiState.SearchResult.Loaded }.search
        assertEquals("ユーザー", search.targets.single { it.selected }.label)
    }

    private class RecordingEvent(
        private val receivedEvents: Channel<String>,
    ) : HomeScreenViewModel.Event {
        override fun navigateToTab(tab: HomeScreenUiState.Tab) {
            receivedEvents.trySend("navigateToTab:${tab.name}")
        }

        override fun scrollTabToTop(tab: HomeScreenUiState.Tab) {
            receivedEvents.trySend("scrollTabToTop:${tab.name}")
        }

        override fun scrollTimelineColumnToTop(listStateKey: String) {
            receivedEvents.trySend("scrollTimelineColumnToTop:$listStateKey")
        }

        override fun navigateToPost() = Unit

        override fun navigateToSettings() = Unit

        override fun navigateToUserProfile(username: String) = Unit

        override fun navigateToProfileEdit() = Unit

        override fun navigateToFollowing() = Unit

        override fun navigateToFollowers() = Unit

        override fun showMessage(message: String) = Unit

        override fun openUrl(url: String) = Unit

        override fun shareUrl(url: String) = Unit

        override fun navigateToImage(urls: List<String>, index: Int) = Unit

        override fun navigateToPostDetail(postId: String) = Unit

        override fun navigateToQuotePost(postId: String) = Unit

        override fun openReply(postId: String) = Unit

        override fun openEdit(noteId: String) = Unit
    }

    private fun withViewModel(block: suspend TestScope.(HomeScreenViewModel, QueueEngine) -> Unit) = runTest {
        val testDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(testDispatcher)
        val engine = QueueEngine()
        val apolloClient = GraphQlClient.builder("https://example.com/graphql", ArrivalTransport())
            .httpEngine(engine)
            .dispatcher(testDispatcher)
            .build()
        val source = object : GraphQlClientSource {
            override val client = MutableStateFlow<ApolloClient?>(apolloClient)
            override suspend fun awaitLoadedClient(): ApolloClient? = client.value
        }
        userApi = UserApi(source)
        val viewModel = HomeScreenViewModel(
            HomeScreenUiState.Tab.Home,
            userApi,
            object : PostedAtRefreshTicker {
                override val ticks: Flow<Unit> = emptyFlow()
            },
            CreateOpenOriginalMenuItemsUseCase(),
            columnSettingStore,
            FakeColumnWidthStore(),
            FakeLanguageSettingStore(),
            FakeTextTranslator(),
            SensitiveImageBlurStore(),
        )
        try {
            block(viewModel, engine)
        } finally {
            viewModel.viewModelScope.coroutineContext[Job]?.cancelAndJoin()
            apolloClient.close()
            Dispatchers.resetMain()
        }
    }

    private fun page(ids: List<String>, cursor: String?): HttpResponse =
        timelinePage(ids.map { id -> post(id) }, cursor)

    private fun timelinePage(posts: List<String>, cursor: String?): HttpResponse {
        val next = if (cursor == null) "null" else "\"${cursor}\""
        return response(
            """{"data":{"userInfo":{"__typename":"UserInfo","timeline":{"__typename":"TimelinePage","posts":[${posts.joinToString(",")}],"nextCursor":$next}}}}""",
        )
    }

    private fun post(id: String): String = post(id = id, followingGroupId = null, sortedAt = "2026-11-01T00:00:00Z")

    private fun post(id: String, followingGroupId: String?, sortedAt: String): String {
        val groupId = if (followingGroupId == null) "null" else "\"$followingGroupId\""
        return """{"__typename":"TimelinePost","id":"$id","deleted":false,"boostUndone":false,"sortedAt":"$sortedAt","content":"$id","language":null,"publishedAt":"2026-11-01",""" +
            """"author":${actor("Alice")},"summary":null,"sensitive":false,"linkUrls":[],"linkObjectUrl":null,"mentions":[],"deletableNoteId":null,"pinnableNoteId":null,"pinned":false,""" +
            """"images":[],"videos":[],"emojis":[],"favouriteCount":null,"boostCount":null,"boostedBy":null,"stamps":[],"url":null,"likedByMe":false,""" +
            """"boostedByMe":null,"reactionPostId":"$id","followingGroupId":$groupId,"hasReplyTarget":false,"hasQuoteTarget":false,"edited":false,"replyCount":0,"stampCountsReceived":true}"""
    }

    private fun actor(displayName: String): String =
        """{"__typename":"Actor","username":"${displayName.lowercase()}","host":"remote.example","displayName":"$displayName","displayNameEmojis":[],"iconUrl":null}"""

    private fun notification(id: String, kind: String, actorNames: List<String>, postId: String?, updatedAt: String): String {
        val recentActors = actorNames.joinToString(",") { """{"__typename":"NotificationActor","actor":${actor(it)},"reaction":null}""" }
        val post = postId?.let { post(it) } ?: "null"
        return """{"__typename":"NotificationGroup","id":"$id","kind":"$kind","post":$post,"recentActors":[$recentActors],""" +
            """"actorCount":${actorNames.size},"updatedAt":"$updatedAt"}"""
    }

    private fun notificationUpdated(notification: String): String =
        """{"__typename":"AccountEvent","timelinePostArrived":null,"timelinePostsDeleted":null,"notificationGroupUpdated":$notification,"timelinePostUpdated":null}"""

    private fun postArrived(id: String): String = postArrivedEvent(post(id))

    private fun postArrivedEvent(post: String): String =
        """{"__typename":"AccountEvent","timelinePostArrived":$post,"timelinePostsDeleted":null,"notificationGroupUpdated":null,"timelinePostUpdated":null}"""

    private fun postUpdated(id: String, content: String): String {
        val updated = post(id)
            .replace(""""content":"$id"""", """"content":"$content"""")
            .replace(""""edited":false""", """"edited":true""")
            .replace(""""stamps":[]""", """"stamps":[{"__typename":"PostStamp","emoji":"👍","imageUrl":null,"count":1,"customEmojiShortcode":null}]""")
        return """{"__typename":"AccountEvent","timelinePostArrived":null,"timelinePostsDeleted":null,"notificationGroupUpdated":null,"timelinePostUpdated":$updated}"""
    }

    private fun postsDeleted(ids: List<String>): String {
        val postIds = ids.joinToString(",") { "\"$it\"" }
        return """{"__typename":"AccountEvent","timelinePostArrived":null,""" +
            """"timelinePostsDeleted":{"__typename":"TimelinePostsDeleted","postIds":[$postIds],"boostUndonePostIds":[]},"notificationGroupUpdated":null,"timelinePostUpdated":null}"""
    }

    private fun myProfile(headerUrl: String): String =
        """{"data":{"profile":{"__typename":"Profile","username":"me","displayName":null,"iconUrl":null,"headerUrl":"$headerUrl","summary":null,"links":[],"likesPublic":false,"followingCount":0,"followersCount":0}}}"""

    private fun HomeScreenUiState.profileHeaderUrl(): String? = (profile as? HomeScreenUiState.Profile.Loaded)?.headerUrl

    private fun HomeScreenUiState.mainColumnItems(): List<PostItemUiState> = mainColumnRows().posts()

    private fun HomeScreenUiState.mainColumnRows(): List<TimelineItemUiState> = timelineColumns.firstOrNull()?.items.orEmpty()

    private fun List<TimelineItemUiState>.posts(): List<PostItemUiState> = filterIsInstance<TimelineItemUiState.Post>().map { it.uiState }

    private fun HomeScreenUiState.mainColumnFooter(): HomeScreenUiState.TimelineFooter? = timelineColumns.firstOrNull()?.footer

    private class FakeLanguageSettingStore : LanguageSettingStore {
        override val languageSettingFlow: Flow<LanguageSetting> = emptyFlow()

        override suspend fun save(languageTag: LanguageTag, translateButtonVisible: Boolean): Boolean = true
    }

    private class FakeTextTranslator : TextTranslator {
        override val supported: Boolean = false

        override suspend fun translate(text: String, sourceLanguageTag: String, targetLanguage: LanguageTag): String? = null
    }

    private class FakeTimelineColumnSettingStore(initialColumns: List<TimelineColumnSetting>) : TimelineColumnSettingStore {
        val columns = MutableStateFlow(initialColumns)

        override val columnsFlow: Flow<List<TimelineColumnSetting>> = columns

        override suspend fun save(columns: List<TimelineColumnSetting>): Boolean {
            this.columns.value = columns
            return true
        }
    }

    private class FakeColumnWidthStore : ColumnWidthStore {
        override val widthsFlow: Flow<Map<String, Float>> = MutableStateFlow(mapOf())

        override suspend fun save(widths: Map<String, Float>): Boolean = true
    }

    private fun response(json: String): HttpResponse = HttpResponse.Builder(200).body(Buffer().writeUtf8(json)).build()

    private inner class QueueEngine : HttpEngine {
        val started = MutableStateFlow(0)
        val responses = Channel<suspend () -> HttpResponse>(Channel.UNLIMITED)

        /**
         * グループ 1 のタイムラインの応答。購読先ごとに同時に読むので、メインの応答と取り合わないよう分ける
         */
        val groupResponses = Channel<suspend () -> HttpResponse>(Channel.UNLIMITED)
        val notificationResponses = Channel<suspend () -> HttpResponse>(Channel.UNLIMITED)
        val requests: Int get() = started.value

        override suspend fun execute(request: HttpRequest): HttpResponse {
            // タイムラインと同時に読むので、並べた応答を取り合わないよう別に返す
            val body = Buffer().also { request.body?.writeTo(it) }.readUtf8()
            if (body.contains("\"operationName\":\"MyProfile\"")) {
                return HttpResponse.Builder(200).body(Buffer().writeUtf8(myProfileResponse)).build()
            }
            if (body.contains("\"operationName\":\"UpdateProfileHeader\"")) {
                return response(UPDATED_HEADER_RESPONSE)
            }
            if (body.contains("\"operationName\":\"FollowingGroups\"")) {
                return HttpResponse.Builder(200).body(Buffer().writeUtf8(followingGroupsResponse)).build()
            }
            started.update { it + 1 }
            val queue = when {
                body.contains("\"operationName\":\"Notifications\"") -> notificationResponses
                body.contains("\"followingGroupId\":\"1\"") -> groupResponses
                else -> responses
            }
            return queue.receive().invoke()
        }

        override fun close() = Unit
    }

    private inner class ArrivalTransport : NetworkTransport {
        override fun <D : Operation.Data> execute(request: ApolloRequest<D>): Flow<ApolloResponse<D>> =
            if (subscriptionRejected.value) {
                emptyFlow()
            } else {
                arrivals.receiveAsFlow().map { event ->
                    request.operation.parseResponse(Buffer().writeUtf8("""{"data":{"accountEvents":$event}}""").jsonReader())
                }
            }

        override fun dispose() = Unit
    }
}

private const val NEWS_GROUP_RESPONSE = """{"data":{"userInfo":{"__typename":"UserInfo","id":"me","followingGroups":[{"__typename":"FollowingGroup","id":"1","name":"ニュース"}],"mainGroupName":"メイン"}}}"""
private const val UPDATED_HEADER_RESPONSE =
    """{"data":{"user":{"__typename":"UserMutation","updateProfileHeader":{"__typename":"UpdateProfileHeaderResult","headerUrl":"https://example.com/h2","failure":null}}}}"""
