package net.matsudamper.kmp.activitypub.logic

import java.time.Clock
import java.time.Instant
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import net.matsudamper.kmp.activitypub.FakeRepositories
import net.matsudamper.kmp.activitypub.repository.Note
import net.matsudamper.kmp.activitypub.repository.ProfileLink
import net.matsudamper.kmp.activitypub.repository.RemoteActorProfileFieldRecord
import net.matsudamper.kmp.activitypub.repository.RemoteActorProfileRecord
import net.matsudamper.kmp.activitypub.repository.RemoteActorRecord
import net.matsudamper.kmp.activitypub.repository.RemoteActorSearchRecord
import net.matsudamper.kmp.activitypub.repository.RemoteMediaKind
import net.matsudamper.kmp.activitypub.repository.RemoteNoteInput
import net.matsudamper.kmp.activitypub.repository.TimelineBooster
import net.matsudamper.kmp.activitypub.repository.TimelineNoteRef
import net.matsudamper.kmp.activitypub.repository.TimelinePosition
import net.matsudamper.kmp.activitypub.repository.TimelinePost
import net.matsudamper.kmp.activitypub.repository.TimelinePostImage
import net.matsudamper.kmp.activitypub.shared.AccountId
import net.matsudamper.kmp.activitypub.shared.PublicNoteId

@OptIn(ExperimentalCoroutinesApi::class)
class UserProfileServiceTest {
    private val repositories = FakeRepositories()
    private val viewer = repositories.accountRepository.add("alice", "hash", "type")
    private val actorUri = "https://remote.example/users/bob"
    private val following =
        FollowingService(
            repositories.accountRepository,
            repositories.followingRepository,
            BlockLists(repositories.serverBlockRepository, repositories.actorBlockRepository),
            NoOpFollowDelivery,
            TimelineInvalidator {
            },
            "local.example",
            Clock.systemUTC(),
        )
    private val requests = mutableListOf<String>()

    /**
     * 固定した投稿はどの経路でも取りに行くので、[requests] とは分けて数える
     */
    private val featuredRequests = mutableListOf<String>()

    /**
     * 最初のページで outbox と固定した投稿を読むために、相手のアクターを取りに行った回数
     */
    private val actorRequests = mutableListOf<String>()
    private var fields: List<RemoteProfileField> = listOf()
    private var featured: suspend () -> List<RemoteNoteInput> = { listOf() }
    private var outbox: suspend (from: OutboxPosition?) -> RemoteNotesPage? = {
        RemoteNotesPage(notes = listOf(remoteNote("<p>最新の投稿</p>", "https://remote.example/notes/1")), next = null)
    }
    private val remoteProfiles = object : RemoteUserProfiles {
        override suspend fun find(username: String, host: String): RemoteUserProfile {
            requests.add("profile")
            // 本物の引き方と同じく、引いたアクターを保存する
            repositories.remoteActorRepository.add(RemoteActorSearchRecord(actorUri, username, "Bob", null, listOf(), Instant.EPOCH))
            return RemoteUserProfile(RemoteUser(actorUri, username, "Bob", null, listOf()), "https://remote.example/header.png", "自己紹介", fields)
        }

        override suspend fun recentNotesPage(actorUri: String, from: OutboxPosition?): RemoteNotesPage? {
            requests.add("posts")
            return outbox(from)
        }

        override suspend fun postSources(actorUri: String): RemoteProfilePostSources {
            actorRequests.add(actorUri)
            return object : RemoteProfilePostSources {
                override suspend fun firstNotesPage(): RemoteNotesPage? {
                    requests.add("posts")
                    return outbox(null)
                }

                override suspend fun featuredNotes(): List<RemoteNoteInput> {
                    featuredRequests.add(actorUri)
                    return featured()
                }
            }
        }

        override suspend fun findByActorUri(actorUri: String): RemoteUserProfile {
            requests.add("profile:$actorUri")
            return RemoteUserProfile(RemoteUser(actorUri, "bob", "Bob", null, listOf()), "https://remote.example/header.png", "自己紹介", fields)
        }
    }
    private val testDispatcher = StandardTestDispatcher()
    private val service = UserProfileService(
        accounts = repositories.accountRepository,
        remoteActors = repositories.remoteActorRepository,
        notes = repositories.noteRepository,
        favourites = repositories.favouriteRepository,
        stamps = repositories.stampRepository,
        likes = repositories.likeRepository,
        boosts = repositories.boostRepository,
        accountBoosts = repositories.accountBoostRepository,
        timeline = repositories.timelineRepository,
        pins = repositories.notePinRepository,
        following = following,
        remoteProfiles = remoteProfiles,
        localDomain = "local.example",
        remoteFetchDispatcher = testDispatcher,
    )

    @Test
    fun unfollowedUserLoadsRemotePosts() = runTest(testDispatcher) {
        val profile = assertNotNull(service.profile("bob@remote.example", viewer))
        assertEquals(listOf("profile"), requests)
        assertEquals("自己紹介", profile.biography)
        assertEquals("https://remote.example/header.png", profile.headerUrl)
        assertEquals(false, profile.following)

        val posts = firstPage("bob@remote.example", viewer).posts
        assertEquals(listOf("profile", "posts"), requests)
        assertEquals("<p>最新の投稿</p>", posts.single().contentHtml)
    }

    @Test
    fun unfollowedUserProfileHasLinksFromFields() = runTest(testDispatcher) {
        fields = listOf(
            RemoteProfileField(
                name = "Web",
                htmlValue = """<a href="https://example.com/" rel="me nofollow noopener" target="_blank"><span class="invisible">https://</span><span class="">example.com/</span></a>""",
            ),
            RemoteProfileField(name = "場所", htmlValue = "東京"),
            RemoteProfileField(name = "危険", htmlValue = """<a href="javascript:alert(1)">押す</a>"""),
            RemoteProfileField(name = "Blog", htmlValue = "https://blog.example/"),
        )

        val profile = assertNotNull(service.profile("bob@remote.example", viewer))

        assertEquals(
            listOf(ProfileLink(name = "Web", url = "https://example.com/"), ProfileLink(name = "Blog", url = "https://blog.example/")),
            profile.links,
        )
    }

    @Test
    fun profileDoesNotWaitForOutbox() = runTest(testDispatcher) {
        outbox = {
            delay(1.minutes)
            null
        }

        assertNotNull(service.profile("bob@remote.example", viewer))

        assertEquals(0, currentTime)
        assertEquals(listOf(), featuredRequests)
        assertEquals(listOf("profile"), requests)
    }

    @Test
    fun storedPostKeepsReactionsButShowsTheLatestFetchedContent() = runTest(testDispatcher) {
        repositories.timelineRepository.storedFetchedNotes["https://remote.example/notes/1"] =
            storedPost("<p>保存した投稿</p>", summary = null, sensitive = false).copy(boostedByMe = false)

        val post = firstPage("bob@remote.example", viewer).posts.single()

        assertEquals("<p>最新の投稿</p>", post.contentHtml)
        assertEquals("r1", post.reactionPostId)
        assertEquals(false, post.likedByMe)
        assertEquals(false, post.boostedByMe)
        // フォローしていない相手の保存済みの投稿も、個別投稿画面で開ける
        assertEquals("r1", post.postId)
        assertTrue(post.linkPreviewsAvailable)
    }

    @Test
    fun storedQuoteKeepsQuoteTargetEvenIfOutboxDoesNotTellIt() = runTest(testDispatcher) {
        repositories.timelineRepository.storedFetchedNotes["https://remote.example/notes/1"] =
            storedPost("<p>保存した投稿</p>", summary = null, sensitive = false).copy(quoteUri = "https://other.example/notes/9")

        assertTrue(firstPage("bob@remote.example", viewer).posts.single().hasQuoteTarget)
    }

    @Test
    fun unsavedPostsAreNotStoredButCanBeLikedAndBoostedLater() = runTest(testDispatcher) {
        val post = firstPage("bob@remote.example", viewer).posts.single()

        val unsavedId = UnsavedRemoteNoteId.of("https://remote.example/notes/1")
        assertEquals("<p>最新の投稿</p>", post.contentHtml)
        assertEquals(unsavedId, post.reactionPostId)
        assertEquals(false, post.likedByMe)
        assertEquals(false, post.boostedByMe)
        assertEquals(unsavedId, post.postId)
        assertFalse(post.linkPreviewsAvailable)
        assertTrue(repositories.timelineRepository.storeRequests.isEmpty())
    }

    @Test
    fun followedUserHeaderComesFromStoredActor() = runTest(testDispatcher) {
        repositories.remoteActorRepository.save(
            RemoteActorRecord(actorUri, "$actorUri/inbox", null, "key", RemoteActorProfileRecord("bob", "Bob", null, null, "https://remote.example/stored-header.png", listOf(), null, listOf())),
            Instant.EPOCH,
        )
        following.setFollowing(viewer, actorUri, true)

        val profile = assertNotNull(service.profile("bob@remote.example", viewer))

        assertEquals(listOf(), requests)
        assertEquals("https://remote.example/stored-header.png", profile.headerUrl)
    }

    @Test
    fun followedUserBiographyAndLinksComeFromStoredActor() = runTest(testDispatcher) {
        val storedProfile = RemoteActorProfileRecord(
            preferredUsername = "bob",
            displayName = "Bob",
            profileUrl = null,
            iconUrl = null,
            headerUrl = null,
            emojis = listOf(),
            summary = "<p>保存した自己紹介</p>",
            fields = listOf(
                RemoteActorProfileFieldRecord(name = "Web", htmlValue = """<a href="https://example.com/">example.com</a>"""),
                RemoteActorProfileFieldRecord(name = "場所", htmlValue = "東京"),
            ),
        )
        repositories.remoteActorRepository.save(RemoteActorRecord(actorUri, "$actorUri/inbox", null, "key", storedProfile), Instant.EPOCH)
        following.setFollowing(viewer, actorUri, true)

        val profile = assertNotNull(service.profile("bob@remote.example", viewer))

        assertEquals(listOf(), requests)
        assertEquals("保存した自己紹介", profile.biography)
        assertEquals(listOf(ProfileLink(name = "Web", url = "https://example.com/")), profile.links)
    }

    @Test
    fun storedActorLoadsProfileByUriWithoutResolvingAcct() = runTest(testDispatcher) {
        repositories.remoteActorRepository.add(RemoteActorSearchRecord(actorUri, "bob", "保存済みの Bob", null, listOf(), Instant.EPOCH))
        val profile = assertNotNull(service.profile("bob@remote.example", viewer))
        val posts = firstPage("bob@remote.example", viewer).posts
        assertEquals(listOf("profile:$actorUri", "posts"), requests)
        assertEquals(actorUri, profile.user.actorUri)
        assertEquals("自己紹介", profile.biography)
        assertEquals("<p>最新の投稿</p>", posts.single().contentHtml)
    }

    @Test
    fun followedUserFallsBackToStoredPostsWhenOutboxCannotBeRead() = runTest(testDispatcher) {
        outbox = { null }
        repositories.timelineRepository.actorPosts.add(storedPost("<p>受け取った投稿</p>", summary = null, sensitive = false))
        repositories.timelineRepository.actorPosts.add(storedPost("<p>閲覧注意の本文</p>", summary = "注意書き", sensitive = true))
        repositories.remoteActorRepository.add(RemoteActorSearchRecord(actorUri, "bob", "保存済みの Bob", null, listOf(), Instant.EPOCH))
        following.setFollowing(viewer, actorUri, true)
        val profile = assertNotNull(service.profile("bob@remote.example", viewer))
        val page = firstPage("bob@remote.example", viewer)
        assertEquals(listOf("posts"), requests)
        assertNull(page.nextCursor)
        assertEquals("保存済みの Bob", profile.user.displayName)
        assertEquals(true, profile.following)
        assertEquals(listOf("<p>受け取った投稿</p>", "<p>閲覧注意の本文</p>"), page.posts.map { it.contentHtml })
        assertEquals(listOf(null, "注意書き"), page.posts.map { it.summary })
        assertEquals(listOf(false, true), page.posts.map { it.sensitive })
        assertEquals(listOf("r1", "r1"), page.posts.map { it.postId })
        assertEquals(listOf(listOf(image), listOf(image)), page.posts.map { it.images })
    }

    @Test
    fun followedUserBoostsHaveBoostedNoteAuthor() = runTest(testDispatcher) {
        val authorUri = "https://other.example/users/carol"
        repositories.timelineRepository.actorPosts.add(
            storedPost("<p>ブーストされた投稿</p>", summary = null, sensitive = false).copy(
                position = TimelinePosition(2, "b1"),
                actorUri = authorUri,
                username = "carol",
                displayName = "Carol",
                actorIconUrl = "https://other.example/carol.png",
                boostedBy = TimelineBooster(actorUri = actorUri, username = "bob", displayName = "Bob", iconUrl = null, updatedAt = Instant.EPOCH, emojis = listOf()),
            ),
        )
        repositories.timelineRepository.actorPosts.add(storedPost("<p>本人の投稿</p>", summary = null, sensitive = false))
        following.setFollowing(viewer, actorUri, true)
        repositories.remoteActorRepository.add(RemoteActorSearchRecord(actorUri, "bob", "Bob", null, listOf(), Instant.EPOCH))

        val posts = firstPage("bob@remote.example", viewer).posts
        assertEquals(listOf("b1", "r1"), posts.map { it.postId })
        val author = assertNotNull(posts.first().boostedNoteAuthor)
        assertEquals(authorUri, author.actorUri)
        assertEquals("carol", author.username)
        assertEquals("Carol", author.displayName)
        assertEquals("https://other.example/carol.png", author.iconUrl)
        assertNull(posts.last().boostedNoteAuthor)
    }

    @Test
    fun canonicalActorFollowingStillReadsOutbox() = runTest(testDispatcher) {
        following.setFollowing(viewer, actorUri, true)
        val profile = assertNotNull(service.profile("bob@remote.example", viewer))
        val posts = firstPage("bob@remote.example", viewer).posts
        assertEquals(listOf("profile", "posts"), requests)
        assertEquals(true, profile.following)
        assertEquals(listOf("<p>最新の投稿</p>"), posts.map { it.contentHtml })
    }

    @Test
    fun followedUserPostsMixOutboxAndStoredPostsAndContinueFromOutbox() = runTest(testDispatcher) {
        outbox = { from ->
            when (from) {
                null -> RemoteNotesPage(
                    notes = listOf(
                        remoteNote("<p>3</p>", "https://remote.example/notes/3", publishedAt = Instant.ofEpochSecond(30)),
                        remoteNote("<p>2</p>", "https://remote.example/notes/2", publishedAt = Instant.ofEpochSecond(20)),
                    ),
                    next = OutboxPosition(pageId = "page-2", itemOffset = 0),
                )

                OutboxPosition(pageId = "page-2", itemOffset = 0) -> RemoteNotesPage(
                    notes = listOf(remoteNote("<p>相手のサーバーの 1</p>", "https://remote.example/notes/1", publishedAt = Instant.ofEpochSecond(10))),
                    next = null,
                )

                else -> error("知らない位置: $from")
            }
        }
        // outbox に載らないフォロワー限定の投稿
        repositories.timelineRepository.actorPosts.add(
            storedPost("<p>フォロワー限定</p>", summary = null, sensitive = false).copy(
                position = TimelinePosition(25_000, "r9"),
                reactionMember = "r9",
                noteRef = TimelineNoteRef.Remote("https://remote.example/notes/9"),
            ),
        )
        repositories.timelineRepository.actorPosts.add(
            storedPost("<p>保存済みの 1</p>", summary = null, sensitive = false).copy(position = TimelinePosition(10_000, "r1")),
        )
        repositories.remoteActorRepository.add(RemoteActorSearchRecord(actorUri, "bob", "Bob", null, listOf(), Instant.EPOCH))
        following.setFollowing(viewer, actorUri, true)

        val profile = firstPage("bob@remote.example", viewer)
        assertEquals(listOf("<p>3</p>", "<p>フォロワー限定</p>", "<p>2</p>"), profile.posts.map { it.contentHtml })
        val cursor = assertNotNull(profile.nextCursor)
        assertEquals(cursor, ProfilePostCursor.decode(cursor.encode()))

        val next = assertIs<ProfilePostsResult.Found>(service.morePosts(viewer, cursor)).page
        assertEquals(listOf("<p>相手のサーバーの 1</p>"), next.posts.map { it.contentHtml })
        assertEquals(listOf("r1"), next.posts.map { it.postId })
        assertNull(next.nextCursor)
        assertTrue(repositories.timelineRepository.storeRequests.isEmpty())
    }

    @Test
    fun storedPostsOlderThanTheEndOfOutboxAreReadInPagesWithoutDuplicates() = runTest(testDispatcher) {
        outbox = { RemoteNotesPage(notes = listOf(remoteNote("<p>outbox</p>", "https://remote.example/notes/outbox", publishedAt = Instant.ofEpochSecond(100))), next = null) }
        // outbox に載らないブーストが 1 ページより多くある
        (1..25).reversed().forEach { index ->
            repositories.timelineRepository.actorPosts.add(
                storedPost("<p>ブースト $index</p>", summary = null, sensitive = false).copy(
                    position = TimelinePosition(index * 1_000L, "b$index"),
                    reactionMember = "r$index",
                    noteRef = TimelineNoteRef.Remote("https://other.example/notes/$index"),
                    boostedBy = TimelineBooster(actorUri = actorUri, username = "bob", displayName = "Bob", iconUrl = null, updatedAt = Instant.EPOCH, emojis = listOf()),
                ),
            )
        }
        repositories.remoteActorRepository.add(RemoteActorSearchRecord(actorUri, "bob", "Bob", null, listOf(), Instant.EPOCH))
        following.setFollowing(viewer, actorUri, true)

        val profile = firstPage("bob@remote.example", viewer)
        assertEquals(21, profile.posts.size)
        val next = assertIs<ProfilePostsResult.Found>(service.morePosts(viewer, assertNotNull(profile.nextCursor))).page
        val all = (profile.posts + next.posts).map { it.contentHtml }

        assertEquals(26, all.size)
        assertEquals(all.toSet().size, all.size)
        assertNull(next.nextCursor)
    }

    @Test
    fun oldPinnedPostIsNotRepeatedOnLaterPages() = runTest(testDispatcher) {
        featured = { listOf(remoteNote("<p>固定した古い投稿</p>", "https://remote.example/notes/old", publishedAt = Instant.ofEpochSecond(10))) }
        outbox = { from ->
            if (from == null) {
                RemoteNotesPage(
                    notes = listOf(remoteNote("<p>新しい投稿</p>", "https://remote.example/notes/new", publishedAt = Instant.ofEpochSecond(30))),
                    next = OutboxPosition(pageId = "page-2", itemOffset = 0),
                )
            } else {
                RemoteNotesPage(notes = listOf(remoteNote("<p>固定した古い投稿</p>", "https://remote.example/notes/old", publishedAt = Instant.ofEpochSecond(10))), next = null)
            }
        }

        val profile = firstPage("bob@remote.example", viewer)
        assertEquals(listOf("<p>固定した古い投稿</p>", "<p>新しい投稿</p>"), profile.posts.map { it.contentHtml })
        val cursor = assertNotNull(profile.nextCursor)
        val next = assertIs<ProfilePostsResult.Found>(service.morePosts(viewer, assertNotNull(ProfilePostCursor.decode(cursor.encode())))).page

        assertEquals(listOf(), next.posts)
    }

    @Test
    fun storedPostAtTheSameTimeAsPageBoundaryIsShownOnce() = runTest(testDispatcher) {
        outbox = { from ->
            if (from == null) {
                RemoteNotesPage(
                    notes = listOf(remoteNote("<p>境目</p>", "https://remote.example/notes/boundary", publishedAt = Instant.ofEpochSecond(20))),
                    next = OutboxPosition(pageId = "page-2", itemOffset = 0),
                )
            } else {
                RemoteNotesPage(notes = listOf(remoteNote("<p>同じ時刻</p>", "https://remote.example/notes/same-time", publishedAt = Instant.ofEpochSecond(20))), next = null)
            }
        }
        repositories.timelineRepository.actorPosts.add(
            storedPost("<p>同じ時刻</p>", summary = null, sensitive = false).copy(
                position = TimelinePosition(20_000, "r5"),
                reactionMember = "r5",
                noteRef = TimelineNoteRef.Remote("https://remote.example/notes/same-time"),
            ),
        )
        repositories.timelineRepository.actorPosts.add(
            storedPost("<p>境目</p>", summary = null, sensitive = false).copy(
                position = TimelinePosition(20_000, "r4"),
                reactionMember = "r4",
                noteRef = TimelineNoteRef.Remote("https://remote.example/notes/boundary"),
            ),
        )
        repositories.remoteActorRepository.add(RemoteActorSearchRecord(actorUri, "bob", "Bob", null, listOf(), Instant.EPOCH))
        following.setFollowing(viewer, actorUri, true)

        val profile = firstPage("bob@remote.example", viewer)
        val next = assertIs<ProfilePostsResult.Found>(service.morePosts(viewer, assertNotNull(profile.nextCursor))).page
        val all = (profile.posts + next.posts).map { it.contentHtml }

        assertEquals(listOf("<p>境目</p>", "<p>同じ時刻</p>"), all)
    }

    @Test
    fun storedPostAtTheBoundaryIsShownOnceAfterAnOutboxPageWithoutNotes() = runTest(testDispatcher) {
        outbox = { from ->
            when (from) {
                null -> RemoteNotesPage(
                    notes = listOf(remoteNote("<p>境目</p>", "https://remote.example/notes/boundary", publishedAt = Instant.ofEpochSecond(20))),
                    next = OutboxPosition(pageId = "page-2", itemOffset = 0),
                )

                // ブーストだけが並んだページは、投稿として読めるものが無い
                OutboxPosition(pageId = "page-2", itemOffset = 0) -> RemoteNotesPage(notes = listOf(), next = OutboxPosition(pageId = "page-3", itemOffset = 0))

                OutboxPosition(pageId = "page-3", itemOffset = 0) -> RemoteNotesPage(
                    notes = listOf(remoteNote("<p>古い投稿</p>", "https://remote.example/notes/old", publishedAt = Instant.ofEpochSecond(10))),
                    next = null,
                )

                else -> error("知らない位置: $from")
            }
        }
        repositories.timelineRepository.actorPosts.add(
            storedPost("<p>境目</p>", summary = null, sensitive = false).copy(
                position = TimelinePosition(20_000, "r4"),
                reactionMember = "r4",
                noteRef = TimelineNoteRef.Remote("https://remote.example/notes/boundary"),
            ),
        )
        repositories.remoteActorRepository.add(RemoteActorSearchRecord(actorUri, "bob", "Bob", null, listOf(), Instant.EPOCH))
        following.setFollowing(viewer, actorUri, true)

        val all = readAllProfilePosts().map { it.contentHtml }

        assertEquals(listOf("<p>境目</p>", "<p>古い投稿</p>"), all)
    }

    @Test
    fun storedPostAtTheBoundaryIsShownOnceWhenTheNextOutboxPageEndsAtTheSameTime() = runTest(testDispatcher) {
        outbox = { from ->
            when (from) {
                null -> RemoteNotesPage(
                    notes = listOf(remoteNote("<p>境目</p>", "https://remote.example/notes/boundary", publishedAt = Instant.ofEpochSecond(20))),
                    next = OutboxPosition(pageId = "page-2", itemOffset = 0),
                )

                OutboxPosition(pageId = "page-2", itemOffset = 0) -> RemoteNotesPage(
                    notes = listOf(remoteNote("<p>同じ時刻</p>", "https://remote.example/notes/same-time", publishedAt = Instant.ofEpochSecond(20))),
                    next = OutboxPosition(pageId = "page-3", itemOffset = 0),
                )

                OutboxPosition(pageId = "page-3", itemOffset = 0) -> RemoteNotesPage(
                    notes = listOf(remoteNote("<p>古い投稿</p>", "https://remote.example/notes/old", publishedAt = Instant.ofEpochSecond(10))),
                    next = null,
                )

                else -> error("知らない位置: $from")
            }
        }
        repositories.timelineRepository.actorPosts.add(
            storedPost("<p>境目</p>", summary = null, sensitive = false).copy(
                position = TimelinePosition(20_000, "r4"),
                reactionMember = "r4",
                noteRef = TimelineNoteRef.Remote("https://remote.example/notes/boundary"),
            ),
        )
        repositories.remoteActorRepository.add(RemoteActorSearchRecord(actorUri, "bob", "Bob", null, listOf(), Instant.EPOCH))
        following.setFollowing(viewer, actorUri, true)

        val all = readAllProfilePosts().map { it.contentHtml }

        assertEquals(listOf("<p>境目</p>", "<p>同じ時刻</p>", "<p>古い投稿</p>"), all)
    }

    @Test
    fun outboxPagesPointingBackToEachOtherEndWithoutRepeatingPosts() = runTest(testDispatcher) {
        val newest = remoteNote("<p>新しい</p>", "https://remote.example/notes/newest", publishedAt = Instant.ofEpochSecond(30))
        val middle = remoteNote("<p>真ん中</p>", "https://remote.example/notes/middle", publishedAt = Instant.ofEpochSecond(20))
        val oldest = remoteNote("<p>古い</p>", "https://remote.example/notes/oldest", publishedAt = Instant.ofEpochSecond(10))
        // 前のページより新しい投稿を混ぜ、2 つのページで互いを next に指す
        outbox = { from ->
            when (from?.pageId) {
                null -> RemoteNotesPage(notes = listOf(newest, middle), next = OutboxPosition(pageId = "page-a", itemOffset = 0))
                "page-a" -> RemoteNotesPage(notes = listOf(middle, oldest), next = OutboxPosition(pageId = "page-b", itemOffset = 0))
                else -> RemoteNotesPage(notes = listOf(newest, middle, oldest), next = OutboxPosition(pageId = "page-a", itemOffset = 0))
            }
        }

        val all = readAllProfilePosts().map { it.contentHtml }

        assertEquals(listOf("<p>新しい</p>", "<p>真ん中</p>", "<p>古い</p>"), all)
    }

    @Test
    fun outboxPagesWithOnlyShownPostsDoNotStopReadingLaterPages() = runTest(testDispatcher) {
        val newest = remoteNote("<p>新しい</p>", "https://remote.example/notes/newest", publishedAt = Instant.ofEpochSecond(30))
        val middle = remoteNote("<p>真ん中</p>", "https://remote.example/notes/middle", publishedAt = Instant.ofEpochSecond(20))
        val oldest = remoteNote("<p>古い</p>", "https://remote.example/notes/oldest", publishedAt = Instant.ofEpochSecond(10))
        outbox = { from ->
            when (from?.pageId) {
                null -> RemoteNotesPage(notes = listOf(newest, middle), next = OutboxPosition(pageId = "page-2", itemOffset = 0))
                "page-2" -> RemoteNotesPage(notes = listOf(middle), next = OutboxPosition(pageId = "page-3", itemOffset = 0))
                "page-3" -> RemoteNotesPage(notes = listOf(middle), next = OutboxPosition(pageId = "page-4", itemOffset = 0))
                "page-4" -> RemoteNotesPage(notes = listOf(middle), next = OutboxPosition(pageId = "page-5", itemOffset = 0))
                else -> RemoteNotesPage(notes = listOf(oldest), next = null)
            }
        }

        val all = readAllProfilePosts().map { it.contentHtml }

        assertEquals(listOf("<p>新しい</p>", "<p>真ん中</p>", "<p>古い</p>"), all)
    }

    @Test
    fun remotePostsContinuationNeedsLoginAndReportsUnreadableOutbox() = runTest(testDispatcher) {
        val cursor = ProfilePostCursor.Remote(
            actorUri = actorUri,
            outbox = OutboxPosition(pageId = "page-2", itemOffset = 0),
            storedBefore = null,
            pinnedObjectUris = listOf(),
            shownAtBoundary = listOf(),
        )
        assertEquals(ProfilePostsResult.NotLoggedIn, service.morePosts(null, cursor))

        outbox = { null }
        assertEquals(ProfilePostsResult.Unreachable, service.morePosts(viewer, cursor))
    }

    @Test
    fun localProfileContinuesNotesAndBoostsWithoutGapsOrPinnedDuplicates() = runTest(testDispatcher) {
        (1..25).forEach { index ->
            repositories.noteRepository.notes.add(
                Note(PublicNoteId("note-$index"), "alice", "<p>投稿 $index</p>", null, null, Instant.ofEpochSecond(index * 10L), null, listOf(), null, null, null, listOf(), sensitive = false),
            )
        }
        repositories.notePinRepository.pin(viewer, PublicNoteId("note-3"), Instant.EPOCH, NotePinService.MAX_PINS)
        repositories.timelineRepository.accountBoosts.add(
            storedPost("<p>ブースト</p>", summary = null, sensitive = false).copy(
                position = TimelinePosition(55_000, "a1"),
                boostedBy = TimelineBooster(actorUri = null, username = "alice", displayName = null, iconUrl = null, updatedAt = null, emojis = listOf()),
            ),
        )

        val first = firstPage("alice", viewer)
        val next = assertIs<ProfilePostsResult.Found>(service.morePosts(viewer, assertNotNull(first.nextCursor))).page
        val all = (first.posts + next.posts).map { it.contentHtml }

        assertEquals("<p>投稿 3</p>", all.first())
        assertEquals(26, all.size)
        assertEquals(all.toSet().size, all.size)
        assertTrue("<p>ブースト</p>" in all)
        assertNull(next.nextCursor)
    }

    @Test
    fun localProfileUsesStoredPosts() = runTest(testDispatcher) {
        repositories.noteRepository.notes.add(Note(PublicNoteId("note-1"), "alice", "<p>保存済みの投稿</p>", null, null, Instant.EPOCH, null, listOf(), null, null, null, listOf(), sensitive = false))
        val post = firstPage("alice", viewer).posts.single()
        assertEquals(listOf(), requests)
        assertEquals("<p>保存済みの投稿</p>", post.contentHtml)
        assertEquals("l-note-1", post.postId)
    }

    @Test
    fun localQuotePostHasQuoteTarget() = runTest(testDispatcher) {
        repositories.noteRepository.notes.add(
            Note(PublicNoteId("note-1"), "alice", "", null, null, Instant.EPOCH, null, listOf(), null, "https://remote.example/notes/9", null, listOf(), sensitive = false),
        )
        repositories.noteRepository.notes.add(
            Note(PublicNoteId("note-2"), "alice", "<p>普通の投稿</p>", null, null, Instant.EPOCH.plusSeconds(1), null, listOf(), null, null, null, listOf(), sensitive = false),
        )

        assertEquals(mapOf("l-note-1" to true, "l-note-2" to false), firstPage("alice", viewer).posts.associate { it.postId to it.hasQuoteTarget })
    }

    @Test
    fun ownLocalPostsHaveDeletableNoteIdButOthersDoNot() = runTest(testDispatcher) {
        repositories.accountRepository.add("carol", "hash", "type")
        repositories.noteRepository.notes.add(Note(PublicNoteId("note-alice"), "alice", "<p>自分の投稿</p>", null, null, Instant.EPOCH, null, listOf(), null, null, null, listOf(), sensitive = false))
        repositories.noteRepository.notes.add(Note(PublicNoteId("note-carol"), "carol", "<p>他の人の投稿</p>", null, null, Instant.EPOCH, null, listOf(), null, null, null, listOf(), sensitive = false))

        assertEquals("note-alice", firstPage("alice", viewer).posts.single().deletableNoteId)
        assertNull(firstPage("carol", viewer).posts.single().deletableNoteId)
    }

    @Test
    fun othersLocalPostsCanBeOpened() = runTest(testDispatcher) {
        repositories.accountRepository.add("carol", "hash", "type")
        repositories.noteRepository.notes.add(Note(PublicNoteId("note-carol"), "carol", "<p>他の人の投稿</p>", null, null, Instant.EPOCH, null, listOf(), null, null, null, listOf(), sensitive = false))

        val post = firstPage("carol", viewer).posts.single()

        assertEquals("l-note-carol", post.postId)
        assertEquals("l-note-carol", post.reactionPostId)
        assertTrue(post.linkPreviewsAvailable)
    }

    @Test
    fun localProfileShowsOwnBoostsAtTheTimeTheyWereBoosted() = runTest(testDispatcher) {
        repositories.noteRepository.notes.add(
            Note(PublicNoteId("note-alice"), "alice", "<p>自分の投稿</p>", null, null, Instant.ofEpochMilli(1_000), null, listOf(), null, null, null, listOf(), sensitive = false),
        )
        repositories.timelineRepository.accountBoosts.add(
            storedPost("<p>ブーストした投稿</p>", summary = null, sensitive = false).copy(
                position = TimelinePosition(2_000, "a1"),
                boostedBy = TimelineBooster(actorUri = null, username = "alice", displayName = null, iconUrl = null, updatedAt = null, emojis = listOf()),
            ),
        )
        repositories.timelineRepository.accountBoosts.add(
            storedPost("<p>古いブースト</p>", summary = null, sensitive = false).copy(
                position = TimelinePosition(500, "a2"),
                actorUri = null,
                username = "carol",
                reactionMember = "l9",
                noteRef = TimelineNoteRef.Local(PublicNoteId("note-carol")),
                boostedBy = TimelineBooster(actorUri = null, username = "alice", displayName = null, iconUrl = null, updatedAt = null, emojis = listOf()),
            ),
        )

        val ownPosts = firstPage("alice", viewer).posts
        assertEquals(listOf("<p>ブーストした投稿</p>", "<p>自分の投稿</p>", "<p>古いブースト</p>"), ownPosts.map { it.contentHtml })
        assertEquals(listOf("a1", "l-note-alice", "a2"), ownPosts.map { it.postId })
        assertEquals(listOf("remote.example", null, "local.example"), ownPosts.map { it.boostedNoteAuthor?.host })
        assertEquals(listOf("r1", "l9"), listOf(ownPosts[0].reactionPostId, ownPosts[2].reactionPostId))
        assertEquals(listOf(null, null), listOf(ownPosts[0].deletableNoteId, ownPosts[2].deletableNoteId))

        val anonymousPosts = firstPage("alice", null).posts
        assertEquals(listOf(null, null, null), anonymousPosts.map { it.reactionPostId })
        assertEquals("a1", anonymousPosts.first().postId)
        assertNull(anonymousPosts.first().likedByMe)
    }

    @Test
    fun pinnedPostsComeFirstWithoutDuplicates() = runTest(testDispatcher) {
        repositories.noteRepository.notes.add(Note(PublicNoteId("old"), "alice", "<p>古い投稿</p>", null, null, Instant.EPOCH, null, listOf(), null, null, null, listOf(), sensitive = false))
        repositories.noteRepository.notes.add(
            Note(PublicNoteId("new"), "alice", "<p>新しい投稿</p>", null, null, Instant.EPOCH.plusSeconds(1), null, listOf(), null, null, null, listOf(), sensitive = false),
        )
        repositories.notePinRepository.pin(viewer, PublicNoteId("old"), Instant.EPOCH, NotePinService.MAX_PINS)

        val posts = firstPage("alice", viewer).posts

        assertEquals(listOf("<p>古い投稿</p>", "<p>新しい投稿</p>"), posts.map { it.contentHtml })
        assertEquals(listOf(true, false), posts.map { it.pinned })
    }

    @Test
    fun onlyOwnProfilePostsHavePinnableNoteId() = runTest(testDispatcher) {
        val carol = repositories.accountRepository.add("carol", "hash", "type")
        repositories.noteRepository.notes.add(Note(PublicNoteId("note-carol"), "carol", "<p>他の人の投稿</p>", null, null, Instant.EPOCH, null, listOf(), null, null, null, listOf(), sensitive = false))

        assertEquals(listOf(null), firstPage("carol", viewer).posts.map { it.pinnableNoteId })
        assertEquals(listOf(PublicNoteId("note-carol")), firstPage("carol", carol).posts.map { it.pinnableNoteId })
    }

    @Test
    fun emptyUsernameDoesNotFetchRemoteProfile() = runTest(testDispatcher) {
        for (acct in listOf("", "@", "@@remote.example")) {
            assertNull(service.profile(acct, viewer))
            assertEquals(ProfilePostsResult.NotFound, service.firstPosts(acct, viewer))
        }
        assertEquals(listOf(), requests)
    }

    @Test
    fun emptyHostUsesLocalProfile() = runTest(testDispatcher) {
        val profile = assertNotNull(service.profile("alice@", viewer))
        assertEquals("alice", profile.user.username)
        assertEquals("local.example", profile.user.host)
        assertEquals(true, profile.user.isLocal)
        assertEquals(listOf(), requests)
    }

    @Test
    fun anonymousViewerDoesNotFetchRemoteProfile() = runTest(testDispatcher) {
        assertNull(service.profile("bob@remote.example", null))
        assertEquals(ProfilePostsResult.NotFound, service.firstPosts("bob@remote.example", null))
        assertEquals(listOf(), requests)
    }

    @Test
    fun anonymousViewerSeesStoredRemoteProfileAndPostsWithoutFetching() = runTest(testDispatcher) {
        repositories.remoteActorRepository.add(RemoteActorSearchRecord(actorUri, "bob", "保存済みの Bob", null, listOf(), Instant.EPOCH))
        repositories.timelineRepository.actorPosts.add(storedPost("<p>保存した投稿</p>", summary = null, sensitive = false))

        val profile = assertNotNull(service.profile("bob@remote.example", null))
        val posts = firstPage("bob@remote.example", null).posts

        assertEquals("保存済みの Bob", profile.user.displayName)
        assertFalse(profile.following)
        assertEquals(listOf("<p>保存した投稿</p>"), posts.map { it.contentHtml })
        assertNull(posts.single().likedByMe)
        assertNull(posts.single().reactionPostId)
        assertEquals(listOf(), requests)
        assertEquals(listOf(), featuredRequests)
    }

    @Test
    fun unfollowedUserFeaturedPostsComeFirstWithoutDuplicates() = runTest(testDispatcher) {
        featured = {
            listOf(
                remoteNote("<p>固定した投稿</p>", "https://remote.example/notes/pinned"),
                remoteNote("<p>最新の投稿</p>", "https://remote.example/notes/1"),
            )
        }

        val posts = firstPage("bob@remote.example", viewer).posts

        assertEquals(listOf(actorUri), featuredRequests)
        assertEquals(listOf("<p>固定した投稿</p>", "<p>最新の投稿</p>"), posts.map { it.contentHtml })
        assertEquals(listOf(true, true), posts.map { it.pinned })
    }

    @Test
    fun firstRemotePageFetchesActorOnceForOutboxAndFeaturedPosts() = runTest(testDispatcher) {
        featured = { listOf(remoteNote("<p>固定した投稿</p>", "https://remote.example/notes/pinned")) }

        val posts = firstPage("bob@remote.example", viewer).posts

        assertEquals(listOf(actorUri), actorRequests)
        assertEquals(listOf(actorUri), featuredRequests)
        assertEquals(listOf("profile", "posts"), requests)
        assertEquals(listOf("<p>固定した投稿</p>", "<p>最新の投稿</p>"), posts.map { it.contentHtml })
    }

    @Test
    fun followedUserFeaturedPostUsesStoredPost() = runTest(testDispatcher) {
        repositories.timelineRepository.actorPosts.add(storedPost("<p>受け取った投稿</p>", summary = null, sensitive = false))
        repositories.remoteActorRepository.add(RemoteActorSearchRecord(actorUri, "bob", "保存済みの Bob", null, listOf(), Instant.EPOCH))
        following.setFollowing(viewer, actorUri, true)
        featured = { listOf(remoteNote("<p>相手のサーバーの本文</p>", "https://remote.example/notes/1")) }

        val post = firstPage("bob@remote.example", viewer).posts.single()

        assertEquals("<p>相手のサーバーの本文</p>", post.contentHtml)
        assertEquals("r1", post.postId)
        assertEquals(true, post.pinned)
    }

    @Test
    fun featuredFailureStillShowsProfile() = runTest(testDispatcher) {
        featured = { error("相手のサーバーに接続できない") }

        val posts = firstPage("bob@remote.example", viewer).posts

        assertEquals(listOf("<p>最新の投稿</p>"), posts.map { it.contentHtml })
        assertEquals(listOf(false), posts.map { it.pinned })
    }

    @Test
    fun featuredRequestIgnoringCancellationDoesNotHoldProfile() = runTest(testDispatcher) {
        featured = {
            withContext(NonCancellable) { delay(1.minutes) }
            listOf()
        }

        val posts = firstPage("bob@remote.example", viewer).posts

        assertTrue(currentTime.milliseconds < 30.seconds)
        assertEquals(listOf("<p>最新の投稿</p>"), posts.map { it.contentHtml })
    }

    @Test
    fun slowFeaturedRequestDoesNotHoldProfile() = runTest(testDispatcher) {
        featured = {
            delay(1.minutes)
            listOf(remoteNote("<p>固定した投稿</p>", "https://remote.example/notes/pinned"))
        }

        val posts = firstPage("bob@remote.example", viewer).posts

        assertEquals(listOf("<p>最新の投稿</p>"), posts.map { it.contentHtml })
    }

    /**
     * bob のプロフィールの投稿を、続きが無くなるまで読む
     */
    private suspend fun readAllProfilePosts(): List<ProfilePost> {
        val first = firstPage("bob@remote.example", viewer)
        return readRemainingPosts(read = first.posts, cursor = first.nextCursor)
    }

    private tailrec suspend fun readRemainingPosts(read: List<ProfilePost>, cursor: ProfilePostCursor?): List<ProfilePost> {
        if (cursor == null) return read
        val page = assertIs<ProfilePostsResult.Found>(service.morePosts(viewer, cursor)).page
        return readRemainingPosts(read = read + page.posts, cursor = page.nextCursor)
    }

    private suspend fun firstPage(acct: String, viewer: AccountId?): ProfilePostPage =
        assertIs<ProfilePostsResult.Found>(service.firstPosts(acct, viewer)).page

    private fun remoteNote(contentHtml: String, noteUri: String): RemoteNoteInput = remoteNote(contentHtml, noteUri, Instant.EPOCH)

    private fun remoteNote(contentHtml: String, noteUri: String, publishedAt: Instant): RemoteNoteInput =
        RemoteNoteInput(
            objectUri = noteUri,
            actorUri = actorUri,
            contentHtml = contentHtml,
            language = null,
            visibility = "public",
            localRecipients = setOf(),
            inReplyTo = null,
            quoteUri = null,
            summary = null,
            sensitive = false,
            publishedAt = publishedAt,
            receivedAt = publishedAt,
            editedAt = null,
            images = listOf(),
            emojis = listOf(),
            linkHref = null,
            poll = null,
        )

    private fun storedPost(contentHtml: String, summary: String?, sensitive: Boolean): TimelinePost =
        TimelinePost(
            position = TimelinePosition(1, "r1"),
            contentHtml = contentHtml,
            language = null,
            publishedAt = Instant.EPOCH,
            actorUri = actorUri,
            username = "bob",
            displayName = "Bob",
            summary = summary,
            sensitive = sensitive,
            actorIconUrl = null,
            actorUpdatedAt = null,
            images = listOf(image),
            favouriteCount = null,
            stamps = listOf(),
            likedByMe = false,
            boostedByMe = null,
            reactionMember = "r1",
            noteRef = TimelineNoteRef.Remote("https://remote.example/notes/1"),
            boostCount = null,
            boostedBy = null,
            actorEmojis = listOf(),
            emojis = listOf(),
            deleted = false,
            boostUndone = false,
            inReplyTo = null,
            quoteUri = null,
            editedAt = null,
            linkHref = null,
        )

    private companion object {
        val image = TimelinePostImage.Remote(url = "https://remote.example/a.png", description = null, mediaKind = RemoteMediaKind.Image)
    }
}
