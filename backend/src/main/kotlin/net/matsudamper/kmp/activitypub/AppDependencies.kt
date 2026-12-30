package net.matsudamper.kmp.activitypub

import java.time.Clock
import kotlin.concurrent.thread
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.Dispatchers
import net.matsudamper.kmp.activitypub.federation.Federation
import net.matsudamper.kmp.activitypub.imagestorage.ImageStorage
import net.matsudamper.kmp.activitypub.imagestorage.ThumbnailRenderer
import net.matsudamper.kmp.activitypub.imagestorage.resizer.S3ImageResizerThumbnailRenderer
import net.matsudamper.kmp.activitypub.imagestorage.s3.S3ImageStorage
import net.matsudamper.kmp.activitypub.imagestorage.s3.StsCredentialProvider
import net.matsudamper.kmp.activitypub.logic.AccountService
import net.matsudamper.kmp.activitypub.logic.ActorBlockService
import net.matsudamper.kmp.activitypub.logic.BlockLists
import net.matsudamper.kmp.activitypub.logic.DeletedRemoteNoteService
import net.matsudamper.kmp.activitypub.logic.DeliveryTargetLimitService
import net.matsudamper.kmp.activitypub.logic.FailedDeliveryService
import net.matsudamper.kmp.activitypub.logic.FollowListService
import net.matsudamper.kmp.activitypub.logic.FollowingGroupService
import net.matsudamper.kmp.activitypub.logic.FollowingService
import net.matsudamper.kmp.activitypub.logic.NotePinService
import net.matsudamper.kmp.activitypub.logic.NotificationService
import net.matsudamper.kmp.activitypub.logic.PasskeyService
import net.matsudamper.kmp.activitypub.logic.PostSearchService
import net.matsudamper.kmp.activitypub.logic.ProfileLikesService
import net.matsudamper.kmp.activitypub.logic.ServerBlockService
import net.matsudamper.kmp.activitypub.logic.UnknownObjectTypeService
import net.matsudamper.kmp.activitypub.logic.UserProfileService
import net.matsudamper.kmp.activitypub.logic.UserSearchService
import net.matsudamper.kmp.activitypub.oidc.OidcSigningKey
import net.matsudamper.kmp.activitypub.oidc.WebIdentityTokenIssuer
import net.matsudamper.kmp.activitypub.repository.DatabaseConfig
import net.matsudamper.kmp.activitypub.repository.Repositories
import net.matsudamper.kmp.activitypub.session.LoginFailureStore
import net.matsudamper.kmp.activitypub.session.LoginThrottle
import net.matsudamper.kmp.activitypub.session.PasskeyChallengeStore
import net.matsudamper.kmp.activitypub.session.UserSessionService
import net.matsudamper.kmp.activitypub.session.UserSessionStore
import net.matsudamper.kmp.activitypub.session.ValkeyLoginFailureStore
import net.matsudamper.kmp.activitypub.session.ValkeyPasskeyChallengeStore
import net.matsudamper.kmp.activitypub.session.ValkeyUserSessionStore
import net.matsudamper.kmp.activitypub.staticfiles.StaticFiles
import net.matsudamper.kmp.activitypub.telemetry.OpenTelemetryInitializer
import net.matsudamper.kmp.activitypub.timeline.AccountEvents
import net.matsudamper.kmp.activitypub.timeline.TimelineFanoutWorker
import net.matsudamper.kmp.activitypub.timeline.TimelineService
import net.matsudamper.kmp.activitypub.timeline.TimelineStore
import net.matsudamper.kmp.activitypub.timeline.ValkeyTimelineStore

class AppDependencies(
    val repositories: Repositories,
    private val sessionStore: UserSessionStore,
    private val timelineStore: TimelineStore,
    private val passkeyChallengeStore: PasskeyChallengeStore,
    private val loginFailureStore: LoginFailureStore,
    val env: ServerEnv,
) {
    val staticFiles: StaticFiles? = env.staticSrcDir?.let { StaticFiles(it) }?.takeIf { it.isAvailable() }

    val accountService: AccountService = AccountService(accountRepository = repositories.accountRepository)
    val accountEvents = AccountEvents(repositories.timelineRepository)
    val blockLists = BlockLists(
        serverBlocks = repositories.serverBlockRepository,
        actorBlocks = repositories.actorBlockRepository,
    )
    val timelineService = TimelineService(
        repository = repositories.timelineRepository,
        groups = repositories.followingGroupRepository,
        blockLists = blockLists,
        store = timelineStore,
        events = accountEvents,
        clock = Clock.systemUTC(),
    )
    val notificationService = NotificationService(
        notifications = repositories.notificationRepository,
        timeline = repositories.timelineRepository,
        blockLists = blockLists,
        events = accountEvents,
    )
    val failedDeliveryService: FailedDeliveryService = FailedDeliveryService(repository = repositories.failedDeliveryRepository)
    val deletedRemoteNoteService: DeletedRemoteNoteService = DeletedRemoteNoteService(repository = repositories.deletedRemoteNoteRepository)
    val unknownObjectTypeService: UnknownObjectTypeService = UnknownObjectTypeService(repository = repositories.unknownObjectTypeRepository)
    val deliveryTargetLimitService: DeliveryTargetLimitService = DeliveryTargetLimitService(
        maxPerHost = MAX_DELIVERY_TARGETS_PER_HOST,
        followers = repositories.followerRepository,
    )
    val followListService: FollowListService = FollowListService(
        accounts = repositories.accountRepository,
        following = repositories.followingRepository,
        followers = repositories.followerRepository,
    )

    val oidcSigningKey: OidcSigningKey? = env.s3?.let { OidcSigningKey(it.oidc.privateJwkJson) }

    private val webIdentityTokenIssuer: WebIdentityTokenIssuer? =
        env.s3?.let { s3 ->
            WebIdentityTokenIssuer(
                signingKey = checkNotNull(oidcSigningKey),
                issuer = s3.oidc.issuer,
                clock = Clock.systemUTC(),
            )
        }

    /**
     * ENABLE_S3 が false なら画像を置けない
     */
    val imageStorage: ImageStorage? =
        env.s3?.let { s3 ->
            S3ImageStorage(
                stsCredentialProvider = StsCredentialProvider(
                    tokenIssuer = checkNotNull(webIdentityTokenIssuer),
                    config = s3.imageStorage,
                ),
                config = s3.imageStorage,
            )
        }

    private val thumbnailRenderer: ThumbnailRenderer? =
        env.s3?.let { s3 ->
            s3.imageResizerEndpoint?.let { endpoint ->
                S3ImageResizerThumbnailRenderer(
                    endpoint = endpoint,
                    bucket = s3.imageStorage.bucket,
                    audience = s3.imageStorage.audience,
                    tokenIssuer = checkNotNull(webIdentityTokenIssuer),
                )
            }
        }

    /**
     * DOMAIN が無いと他のサーバーから見つけられないので作らない
     */
    internal val federation: Federation? =
        env.domain?.let { domain ->
            Federation(
                domain = domain,
                accountService = accountService,
                accountRepository = repositories.accountRepository,
                followerRepository = repositories.followerRepository,
                followingRepository = repositories.followingRepository,
                deliveryQueueRepository = repositories.deliveryQueueRepository,
                noteRepository = repositories.noteRepository,
                notePinRepository = repositories.notePinRepository,
                timelineRepository = repositories.timelineRepository,
                timeline = timelineService,
                notificationService = notificationService,
                remoteActorRepository = repositories.remoteActorRepository,
                favouriteRepository = repositories.favouriteRepository,
                likeRepository = repositories.likeRepository,
                accountBoostRepository = repositories.accountBoostRepository,
                stampRepository = repositories.stampRepository,
                boostRepository = repositories.boostRepository,
                customEmojiRepository = repositories.customEmojiRepository,
                blockLists = blockLists,
                actorBlockRepository = repositories.actorBlockRepository,
                noteCountRepository = repositories.noteCountRepository,
                pollRepository = repositories.pollRepository,
                imageStorage = imageStorage,
                thumbnailRenderer = thumbnailRenderer,
                instanceActorKeyRepository = repositories.instanceActorKeyRepository,
                unknownObjectTypeRepository = repositories.unknownObjectTypeRepository,
                deliveryTargetLimitService = deliveryTargetLimitService,
                remoteIconProxySigningKey = env.remoteIconProxySecret.encodeToByteArray(),
                openTelemetry = OpenTelemetryInitializer.get(),
            )
        }

    val followingService: FollowingService = FollowingService(
        accounts = repositories.accountRepository,
        following = repositories.followingRepository,
        blockLists = blockLists,
        delivery = checkNotNull(federation).followDelivery,
        invalidator = timelineService,
        localDomain = checkNotNull(env.domain),
        clock = Clock.systemUTC(),
    )

    val serverBlockService: ServerBlockService = ServerBlockService(
        accounts = repositories.accountRepository,
        serverBlocks = repositories.serverBlockRepository,
        following = followingService,
        delivery = checkNotNull(federation).blockDelivery,
        clock = Clock.systemUTC(),
    )

    val followingGroupService: FollowingGroupService = FollowingGroupService(
        accounts = repositories.accountRepository,
        groups = repositories.followingGroupRepository,
        following = repositories.followingRepository,
        followingService = followingService,
        invalidator = timelineService,
        clock = Clock.systemUTC(),
    )

    val userSearchService: UserSearchService =
        UserSearchService(
            accountRepository = repositories.accountRepository,
            remoteActorRepository = repositories.remoteActorRepository,
            remoteUserLookup = federation?.remoteUserLookup,
            localDomain = checkNotNull(env.domain) { "DOMAIN を指定すること" },
        )

    val postSearchService: PostSearchService = PostSearchService(
        timeline = repositories.timelineRepository,
        blockLists = blockLists,
    )

    val userProfileService: UserProfileService = UserProfileService(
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
        following = followingService,
        remoteProfiles = federation?.remoteUserProfiles,
        localDomain = checkNotNull(env.domain),
        remoteFetchDispatcher = Dispatchers.IO,
    )

    val actorBlockService: ActorBlockService = ActorBlockService(
        accounts = repositories.accountRepository,
        actorBlocks = repositories.actorBlockRepository,
        profiles = userProfileService,
        following = followingService,
        delivery = checkNotNull(federation).blockDelivery,
        clock = Clock.systemUTC(),
    )

    val profileLikesService: ProfileLikesService = ProfileLikesService(
        accounts = repositories.accountRepository,
        remoteActors = repositories.remoteActorRepository,
        timeline = repositories.timelineRepository,
        remoteProfiles = federation?.remoteUserProfiles,
        remoteLikes = federation?.remoteLikedCollections,
        unsavedNotes = federation?.unsavedRemoteNotes,
        localDomain = checkNotNull(env.domain),
        remoteFetchDispatcher = Dispatchers.IO,
    )

    val notePinService: NotePinService = NotePinService(
        accounts = repositories.accountRepository,
        pins = repositories.notePinRepository,
        clock = Clock.systemUTC(),
    )

    val sessionService: UserSessionService = UserSessionService(
        sessionStore = sessionStore,
        ttl = 30.days,
        clock = Clock.systemUTC(),
    )

    /**
     * ENABLE_PASSKEY が false なら作らない
     */
    val passkeyService: PasskeyService? =
        env.passkeyRelyingParty?.let { relyingParty ->
            PasskeyService(
                relyingParty = relyingParty,
                passkeyRepository = repositories.passkeyRepository,
                challengeStore = passkeyChallengeStore,
                clock = Clock.systemUTC(),
            )
        }
    val loginThrottle: LoginThrottle = LoginThrottle(
        failureStore = loginFailureStore,
        maxFailures = 5,
        lockDuration = 30.days,
    )

    val timelineWorker = TimelineFanoutWorker(repositories.timelineRepository, timelineStore, accountEvents, Clock.systemUTC())

    /**
     * 順に閉じると、どれかの close が返らないときに後ろが閉じられない。
     * SQLite の close が走らないと -wal が畳まれずに残る
     */
    fun closeIndependently() {
        listOfNotNull(timelineStore, passkeyChallengeStore, federation, sessionStore, loginFailureStore, repositories)
            .map { closeable -> thread { closeable.close() } }
            .forEach { it.join() }
    }

    companion object {
        fun create(env: ServerEnv): AppDependencies =
            AppDependencies(
                repositories = Repositories.create(DatabaseConfig(path = env.dbPath)),
                sessionStore = ValkeyUserSessionStore(uri = env.valkeyUri),
                timelineStore = ValkeyTimelineStore(env.valkeyUri),
                passkeyChallengeStore = ValkeyPasskeyChallengeStore(uri = env.valkeyUri),
                loginFailureStore = ValkeyLoginFailureStore(uri = env.valkeyUri),
                env = env,
            )
    }
}

/**
 * 同じホストからのフォローで配る先の上限。Mastodon などの普通のサーバーは sharedInbox で 1 か所にまとまるので、
 * 効いてくるのは sharedInbox を持たない実装だけ
 */
private const val MAX_DELIVERY_TARGETS_PER_HOST = 20
