package com.hiosdra.hreader.bootstrap.di

import com.hiosdra.hreader.core.application.usecase.settings.SmartFeaturesUseCase
import com.hiosdra.hreader.adapter.preferences.SmartFeaturesPreferencesStore
import com.hiosdra.hreader.core.application.port.out.SmartFeaturesPreferences
import com.hiosdra.hreader.adapter.persistence.FeedContentAdvisor
import com.hiosdra.hreader.core.application.port.out.FeedBackend
import androidx.room.Room
import com.hiosdra.hreader.R
import com.hiosdra.hreader.adapter.persistence.room.AppDatabase
import com.hiosdra.hreader.adapter.persistence.room.APP_MIGRATIONS
import com.hiosdra.hreader.adapter.persistence.history.ReadingHistoryRepository
import com.hiosdra.hreader.adapter.persistence.CurationArticleRepository
import com.hiosdra.hreader.adapter.persistence.StoryRepository
import com.hiosdra.hreader.adapter.ai.embedding.EmbeddingGemmaEmbedder
import com.hiosdra.hreader.adapter.ai.embedding.EmbeddingModelManager
import com.hiosdra.hreader.core.application.port.out.StoryStore
import com.hiosdra.hreader.core.application.port.out.TextEmbedder
import com.hiosdra.hreader.core.application.usecase.story.RelatedSourcesUseCase
import com.hiosdra.hreader.core.application.usecase.story.StoryGroupingUseCase
import com.hiosdra.hreader.entrypoint.worker.FeedIconWorker
import com.hiosdra.hreader.entrypoint.worker.ReadStatusUploadWorker
import com.hiosdra.hreader.entrypoint.worker.StoryGroupingWorker
import com.hiosdra.hreader.adapter.persistence.FeedIconRepository
import com.hiosdra.hreader.core.application.port.out.FeedIconStore
import com.hiosdra.hreader.adapter.preferences.CurationPreferencesStore
import com.hiosdra.hreader.core.application.port.out.CurationArticleSource
import com.hiosdra.hreader.core.application.port.out.CurationAssistant
import com.hiosdra.hreader.core.application.port.out.CurationStore
import com.hiosdra.hreader.core.application.usecase.curation.CurationUseCase
import com.hiosdra.hreader.entrypoint.worker.FeedCurationWorker
import com.hiosdra.hreader.presentation.curation.CurationViewModel
import com.hiosdra.hreader.adapter.persistence.FeedBoilerplateRepository
import com.hiosdra.hreader.adapter.persistence.FeedBoilerplateSource
import com.hiosdra.hreader.adapter.persistence.history.room.READING_HISTORY_DATABASE_NAME
import com.hiosdra.hreader.adapter.persistence.history.room.ReadingHistoryDatabase
import com.hiosdra.hreader.adapter.persistence.history.room.READING_HISTORY_MIGRATION_1_2
import com.hiosdra.hreader.adapter.preferences.ReadingHistoryPreferencesStore
import com.hiosdra.hreader.core.application.port.out.ReadingHistoryPreferences
import com.hiosdra.hreader.core.application.port.out.ReadingHistoryStore
import com.hiosdra.hreader.core.application.usecase.history.ReadingHistoryUseCase
import com.hiosdra.hreader.presentation.settings.ReadingHistoryViewModel
import com.hiosdra.hreader.adapter.persistence.ArticleContentRepository
import com.hiosdra.hreader.adapter.persistence.ArticleContentPrefetchService
import com.hiosdra.hreader.adapter.persistence.ArticleContentPreparationService
import com.hiosdra.hreader.adapter.persistence.ArticleContentReader
import com.hiosdra.hreader.adapter.persistence.ArticleContentService
import com.hiosdra.hreader.adapter.persistence.ArticleAiOverviewPrefetchRepository
import com.hiosdra.hreader.adapter.persistence.ArticleAiOverviewRepository
import com.hiosdra.hreader.adapter.persistence.ArticleAiSummaryRepository
import com.hiosdra.hreader.adapter.persistence.ArticleImageDownloadCoordinator
import com.hiosdra.hreader.adapter.persistence.ArticleImageFileStore
import com.hiosdra.hreader.adapter.persistence.ArticleImageIndex
import com.hiosdra.hreader.adapter.persistence.ArticleImageMaintenance
import com.hiosdra.hreader.adapter.persistence.ArticleImageRemoteDownloader
import com.hiosdra.hreader.adapter.persistence.ArticleImageRepository
import com.hiosdra.hreader.adapter.persistence.OfflineImageDownloadService
import com.hiosdra.hreader.adapter.persistence.ArticleMaintenanceRepository
import com.hiosdra.hreader.adapter.persistence.ArticleMutationRepository
import com.hiosdra.hreader.adapter.persistence.ArticlePageRepository
import com.hiosdra.hreader.adapter.persistence.ArticlePageArchiver
import com.hiosdra.hreader.adapter.persistence.ArticlePageCacheMaintenance
import com.hiosdra.hreader.adapter.persistence.ArticlePageFileStore
import com.hiosdra.hreader.adapter.persistence.ArticleQueryRepository
import com.hiosdra.hreader.adapter.persistence.ArticleRetentionRepository
import com.hiosdra.hreader.adapter.persistence.CacheDataCleaner
import com.hiosdra.hreader.adapter.persistence.CacheMaintenanceRepository
import com.hiosdra.hreader.adapter.persistence.RemoteResourcePolicyAdapter
import com.hiosdra.hreader.adapter.persistence.ArticleReadingPositionRepository
import com.hiosdra.hreader.adapter.persistence.ArticleSyncEngine
import com.hiosdra.hreader.adapter.persistence.ArticleSyncPersistence
import com.hiosdra.hreader.adapter.persistence.PendingArticleStatusUploader
import com.hiosdra.hreader.adapter.persistence.OfflineBacklogTopUp
import com.hiosdra.hreader.adapter.persistence.ArticleRetentionCoordinator
import com.hiosdra.hreader.adapter.persistence.PendingChangeRepository
import com.hiosdra.hreader.adapter.persistence.RoomStorageDatabaseStatsStore
import com.hiosdra.hreader.adapter.persistence.CredibilityRepository
import com.hiosdra.hreader.adapter.persistence.OfflineReadinessRepository
import com.hiosdra.hreader.adapter.paywall.PaywallBypassService
import com.hiosdra.hreader.adapter.preferences.AiPreferencesStore
import com.hiosdra.hreader.adapter.preferences.AiModelCatalogCacheStore
import com.hiosdra.hreader.adapter.preferences.BackendPreferencesStore
import com.hiosdra.hreader.adapter.preferences.PerformancePreferencesStore
import com.hiosdra.hreader.adapter.preferences.PreferenceStorage
import com.hiosdra.hreader.adapter.preferences.ReaderPreferencesStore
import com.hiosdra.hreader.adapter.preferences.SentryPreferencesStore
import com.hiosdra.hreader.adapter.preferences.SecretPreferences
import com.hiosdra.hreader.adapter.preferences.SyncHealthPreferencesStore
import com.hiosdra.hreader.adapter.preferences.SyncPreferencesStore
import com.hiosdra.hreader.adapter.preferences.TtsPreferencesStore
import com.hiosdra.hreader.adapter.image.ArticleImageShareService
import com.hiosdra.hreader.adapter.image.ArticleImageDownloadService
import com.hiosdra.hreader.adapter.persistence.FeedRepository
import com.hiosdra.hreader.adapter.persistence.CacheOwnershipCoordinator
import com.hiosdra.hreader.adapter.storage.StorageRepository
import com.hiosdra.hreader.adapter.tts.ArticleTtsController
import com.hiosdra.hreader.adapter.tts.NeuralTtsEngine
import com.hiosdra.hreader.adapter.tts.NeuralTtsEngineRegistry
import com.hiosdra.hreader.adapter.tts.SherpaTtsEngine
import com.hiosdra.hreader.adapter.tts.TtsModelManager
import com.hiosdra.hreader.adapter.tts.npu.AcceleratedTtsEngine
import com.hiosdra.hreader.adapter.tts.npu.TtsBackendBenchmarkRunner
import com.hiosdra.hreader.entrypoint.tts.ArticleTtsPlaybackServiceLauncher
import com.hiosdra.hreader.presentation.article.ArticleViewModel
import com.hiosdra.hreader.presentation.feeds.FeedsViewModel
import com.hiosdra.hreader.presentation.feeds.add.AddFeedViewModel
import com.hiosdra.hreader.presentation.main.ArticlePagingProvider
import com.hiosdra.hreader.presentation.main.MainViewModel
import com.hiosdra.hreader.presentation.story.RelatedSourcesViewModel
import com.hiosdra.hreader.presentation.settings.SettingsViewModel
import com.hiosdra.hreader.presentation.sync.SyncHealthViewModel
import com.hiosdra.hreader.adapter.observability.ErrorReportingManager
import com.hiosdra.hreader.adapter.image.ImageLoader
import com.hiosdra.hreader.adapter.system.NetworkMonitor
import com.hiosdra.hreader.adapter.observability.SyncPerformanceLogger
import com.hiosdra.hreader.core.application.port.out.AiModelCatalog
import com.hiosdra.hreader.core.application.port.out.AiModelCatalogCache
import com.hiosdra.hreader.core.application.port.out.AiPreferences
import com.hiosdra.hreader.core.application.port.out.ArticleAiGateway
import com.hiosdra.hreader.core.application.port.out.ArticleAiOverviewStore
import com.hiosdra.hreader.core.application.port.out.ArticleAiSummaryStore
import com.hiosdra.hreader.core.application.port.out.ArticleAiOverviewPrefetchStore
import com.hiosdra.hreader.core.application.port.out.ArticleContentStore
import com.hiosdra.hreader.core.application.port.out.ArticleImageLoader
import com.hiosdra.hreader.core.application.port.out.ArticleImageSharer
import com.hiosdra.hreader.core.application.port.out.ArticleImageDownloader
import com.hiosdra.hreader.core.application.port.out.ArticleImageStore
import com.hiosdra.hreader.core.application.port.out.OfflineImageStore
import com.hiosdra.hreader.core.application.port.out.ArticlePageStore
import com.hiosdra.hreader.core.application.port.out.ArticleReadingPositionStore
import com.hiosdra.hreader.core.application.port.out.ArticleMaintenanceStore
import com.hiosdra.hreader.core.application.port.out.ArticleMutationStore
import com.hiosdra.hreader.core.application.port.out.ArticleQueryStore
import com.hiosdra.hreader.core.application.port.out.ArticleRetentionStore
import com.hiosdra.hreader.core.application.port.out.ArticleSyncStore
import com.hiosdra.hreader.core.application.port.out.ArticleTtsPlayer
import com.hiosdra.hreader.core.application.port.out.ArticleTtsPlaybackServiceControl
import com.hiosdra.hreader.core.application.port.out.BackendPreferences
import com.hiosdra.hreader.core.domain.model.BackendType
import com.hiosdra.hreader.adapter.backend.demo.DemoFeedBackend
import com.hiosdra.hreader.core.application.port.out.BackendSessionStore
import com.hiosdra.hreader.core.application.port.out.CacheStore
import com.hiosdra.hreader.core.application.port.out.CacheMaintenanceStore
import com.hiosdra.hreader.core.application.port.out.CredibilityStore
import com.hiosdra.hreader.core.application.port.out.ErrorReporter
import com.hiosdra.hreader.core.application.port.out.FeedStore
import com.hiosdra.hreader.core.application.port.out.GemmaModelDownloadRequester
import com.hiosdra.hreader.core.application.port.out.GemmaModelGateway
import com.hiosdra.hreader.core.application.port.out.GemmaModelLifecycle
import com.hiosdra.hreader.core.application.port.out.LocalNetworkAccess
import com.hiosdra.hreader.core.application.port.out.NetworkStatus
import com.hiosdra.hreader.core.application.port.out.OfflineReadinessStore
import com.hiosdra.hreader.core.application.port.out.PaywallBypass
import com.hiosdra.hreader.core.application.port.out.PerformancePreferences
import com.hiosdra.hreader.core.application.port.out.PendingChangeStore
import com.hiosdra.hreader.core.application.port.out.PreferenceWriteBarrier
import com.hiosdra.hreader.core.application.port.out.RemoteResourcePolicy
import com.hiosdra.hreader.core.application.port.out.ReaderPreferences
import com.hiosdra.hreader.core.application.port.out.SentryPreferences
import com.hiosdra.hreader.core.application.port.out.SyncPreferences
import com.hiosdra.hreader.core.application.port.out.SyncHealthStore
import com.hiosdra.hreader.core.application.port.out.TtsBackendBenchmarker
import com.hiosdra.hreader.core.application.port.out.TtsModelDownloadRequester
import com.hiosdra.hreader.core.application.port.out.TtsModelGateway
import com.hiosdra.hreader.core.application.port.out.TtsPreferences
import com.hiosdra.hreader.core.application.port.out.SyncRequester
import com.hiosdra.hreader.core.application.port.out.SyncPerformanceTracker
import com.hiosdra.hreader.core.application.port.out.StorageDatabaseStatsStore
import com.hiosdra.hreader.core.application.port.out.StorageStore
import com.hiosdra.hreader.core.application.usecase.article.ArticleReaderUseCase
import com.hiosdra.hreader.core.application.usecase.article.ArticleDisplayPreferencesUseCase
import com.hiosdra.hreader.core.application.usecase.feeds.FeedUseCase
import com.hiosdra.hreader.core.application.usecase.main.MainReaderUseCase
import com.hiosdra.hreader.core.application.usecase.settings.SettingsUseCase
import com.hiosdra.hreader.core.application.usecase.settings.SettingsPreferenceUseCase
import com.hiosdra.hreader.core.application.usecase.settings.GemmaSettingsUseCase
import com.hiosdra.hreader.adapter.system.LocalNetworkAccessAdapter
import com.hiosdra.hreader.presentation.network.LocalNetworkAccessViewModel
import com.hiosdra.hreader.core.application.usecase.settings.LocalNetworkAccessUseCase
import com.hiosdra.hreader.core.application.usecase.settings.NetworkStatusUseCase
import com.hiosdra.hreader.core.application.usecase.settings.StorageUseCase
import com.hiosdra.hreader.core.application.usecase.sync.SyncHealthUseCase
import com.hiosdra.hreader.entrypoint.worker.ArticleContentSyncWorker
import com.hiosdra.hreader.entrypoint.worker.ArticleImageWorker
import com.hiosdra.hreader.entrypoint.worker.ArticleAiOverviewPreloadWorker
import com.hiosdra.hreader.entrypoint.worker.ContentSyncWorker
import com.hiosdra.hreader.entrypoint.worker.CacheMaintenanceWorker
import com.hiosdra.hreader.entrypoint.worker.FullPageSyncWorker
import com.hiosdra.hreader.core.application.port.out.EmbeddingModelDownloadRequester
import com.hiosdra.hreader.core.application.port.out.EmbeddingModelGateway
import com.hiosdra.hreader.entrypoint.worker.EmbeddingModelDownloadScheduler
import com.hiosdra.hreader.entrypoint.worker.EmbeddingModelDownloadWorker
import com.hiosdra.hreader.entrypoint.worker.GemmaModelDownloadScheduler
import com.hiosdra.hreader.entrypoint.worker.GemmaModelDownloadWorker
import com.hiosdra.hreader.entrypoint.worker.SyncScheduler
import com.hiosdra.hreader.entrypoint.worker.SyncRunGate
import com.hiosdra.hreader.entrypoint.worker.TtsModelDownloadWorker
import com.hiosdra.hreader.entrypoint.worker.TtsModelDownloadScheduler
import org.koin.android.ext.koin.androidApplication
import org.koin.androidx.workmanager.dsl.worker
import org.koin.core.qualifier.named
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import java.io.File

val appModule = module {
    single(named("applicationScope")) { CoroutineScope(SupervisorJob() + Dispatchers.Default) }
    single {
        Room.databaseBuilder(
                androidApplication(),
                AppDatabase::class.java,
                "hreader-db"
            ).addMigrations(*APP_MIGRATIONS)
            .addCallback(AppDatabase.ftsTriggerCallback)
            .fallbackToDestructiveMigration(false)
            .build()
    }
    single {
        Room.databaseBuilder(
            androidApplication(),
            ReadingHistoryDatabase::class.java,
            READING_HISTORY_DATABASE_NAME
        ).addMigrations(READING_HISTORY_MIGRATION_1_2).build()
    }
    single { get<ReadingHistoryDatabase>().readingHistoryDao() }
    single { get<AppDatabase>().articleHistorySourceDao() }
    single { get<AppDatabase>().feedBoilerplateDao() }
    single { get<AppDatabase>().articleStoryDao() }
    single<StoryStore> { StoryRepository(get()) }
    single { EmbeddingModelManager(androidApplication(), get()) }
    single<EmbeddingModelGateway> { get<EmbeddingModelManager>() }
    single<EmbeddingModelDownloadRequester> {
        EmbeddingModelDownloadScheduler(androidApplication(), get<EmbeddingModelGateway>())
    }
    single<TextEmbedder> { EmbeddingGemmaEmbedder(get()) }
    single { RelatedSourcesUseCase(get<StoryStore>(), get<SmartFeaturesPreferences>()) }
    single { StoryGroupingUseCase(get<StoryStore>(), get<TextEmbedder>(), get<SmartFeaturesPreferences>()) }
    single { FeedBoilerplateRepository(get()) }
    single<FeedBoilerplateSource> { get<FeedBoilerplateRepository>() }
    single<ReadingHistoryStore> { ReadingHistoryRepository(get(), get()) }
    single { get<AppDatabase>().articleQueryDao() }
    single { get<AppDatabase>().articleRecordDao() }
    single { get<AppDatabase>().articleStatsDao() }
    single { get<AppDatabase>().articleMutationDao() }
    single { get<AppDatabase>().pendingChangeDao() }
    single { get<AppDatabase>().articleMaintenanceDao() }
    single { get<AppDatabase>().articleRetentionDao() }
    single { get<AppDatabase>().feedDao() }
    single { get<AppDatabase>().articleContentDao() }
    single { get<AppDatabase>().articleImageDao() }
    single { get<AppDatabase>().articleCredibilityDao() }
    single { get<AppDatabase>().articleAiOverviewDao() }
    single { get<AppDatabase>().articleAiSummaryDao() }
    single { get<AppDatabase>().articlePageSnapshotDao() }
    single { get<AppDatabase>().stagingDao() }
    single { RemoteResourcePolicyAdapter(get<BackendSessionStore>()) }
    single<RemoteResourcePolicy> { get<RemoteResourcePolicyAdapter>() }
    single { get<AppDatabase>().articleReadingPositionDao() }
    single {
        ArticleSyncPersistence(
            articleRecordDao = get(),
            articleContentDao = get(),
            feedDao = get(),
            stagingDao = get(),
            db = get(),
            imageStore = get(),
            credibilityStore = get(),
            boilerplate = get(),
            curation = get(),
            backgroundScope = get(named("applicationScope"))
        )
    }
    single { PendingArticleStatusUploader(api = get(), backendIdentity = get(), pendingChanges = get()) }
    single {
        OfflineBacklogTopUp(
            articleStats = get(),
            articleRecordDao = get(),
            api = get(),
            persistence = get(),
            preferences = get(),
            performance = get(),
            backendIdentity = get()
        )
    }
    single { ArticleRetentionCoordinator(get<ArticleRetentionStore>()) }
    single {
        ArticleSyncEngine(
            persistence = get(),
            pendingStatusUploader = get(),
            offlineBacklogTopUp = get(),
            retentionCoordinator = get(),
            api = get(),
            preferences = get(),
            performance = get(),
            backendIdentity = get(),
            afterPublish = {
                if (get<BackendSessionStore>().getBackendConfiguration().backendType == BackendType.DEMO) {
                    get<SmartFeaturesUseCase>().refreshDemoStories()
                }
            }
        )
    }
    single {
        ArticleQueryRepository(
            articleQueryDao = get(),
            feedDao = get(),
            invalidationTracker = get<AppDatabase>().invalidationTracker,
            observerScope = get(named("applicationScope"))
        )
    }
    single<ArticleQueryStore> { get<ArticleQueryRepository>() }
    single<ArticleMutationStore> { ArticleMutationRepository(get(), get(), get()) }
    single<ArticleSyncStore> { get<ArticleSyncEngine>() }
    single { ArticleMaintenanceRepository(get()) }
    single<ArticleMaintenanceStore> { get<ArticleMaintenanceRepository>() }
    single { ArticleRetentionRepository(get()) }
    single<ArticleRetentionStore> { get<ArticleRetentionRepository>() }
    single<PendingChangeStore> { PendingChangeRepository(get()) }
    single<ArticleAiOverviewPrefetchStore> { ArticleAiOverviewPrefetchRepository(get()) }
    single<ArticlePagingProvider> {
        ArticlePagingProvider { query -> get<ArticleQueryRepository>().pageArticles(query) }
    }
    single { ArticleImageFileStore(androidApplication()) }
    single { ArticleImageIndex(get()) }
    single { ArticleImageRemoteDownloader(get(), get()) }
    single { ArticleImageRepository(get(), get(), get(), get()) }
    single<ArticleImageStore> { get<ArticleImageRepository>() }
    single { ArticleImageMaintenance(get(), get(), get()) }
    single<OfflineImageStore> { OfflineImageDownloadService(get(), get(), get()) }
    single<coil3.ImageLoader> {
        val okHttpClient = get<okhttp3.OkHttpClient>().newBuilder()
            .apply { interceptors().clear() }
            .build()
        coil3.ImageLoader.Builder(androidApplication())
            .components {
                add(OkHttpNetworkFetcherFactory(okHttpClient))
            }
            .build()
    }
    single { CredibilityRepository(get(), get()) }
    single<CredibilityStore> { get<CredibilityRepository>() }
    single {
        ArticleContentReader(
            backend = get(),
            articleContentDao = get(),
            articleRecordDao = get(),
            contentPolicy = get<FeedContentAdvisor>()
        )
    }
    single {
        ArticleContentPreparationService(
            embeddedMediaLabel = { androidApplication().getString(R.string.article_open_embedded_media) },
            articleRecordDao = get(),
            boilerplate = get()
        )
    }
    single { ArticleImageDownloadCoordinator(get(), get(named("applicationScope"))) }
    single {
        ArticleContentService(
            reader = get(),
            preparation = get(),
            articleContentDao = get(),
            articleRecordDao = get(),
            articleImageStore = get(),
            credibilityStore = get(),
            imageDownloads = get()
        )
    }
    single { ArticleContentPrefetchService(get(), get(), get()) }
    single { ArticleContentRepository(get(), get(), get()) }
    single<ArticleContentStore> { get<ArticleContentRepository>() }
    single { ArticlePageFileStore(androidApplication()) }
    single { ArticlePageArchiver(get(), get(), get()) }
    single { ArticlePageRepository(get(), get(), get(), get()) }
    single<ArticlePageStore> { get<ArticlePageRepository>() }
    single { ArticlePageCacheMaintenance(get(), get(), get()) }
    single { ArticleReadingPositionRepository(get()) }
    single<ArticleReadingPositionStore> { get<ArticleReadingPositionRepository>() }
    single { OfflineReadinessRepository(get(), get(), get(), get(), get()) }
    single<OfflineReadinessStore> { get<OfflineReadinessRepository>() }
    single { FeedContentAdvisor(get(), get()) }
    single<FeedRepository> { FeedRepository(get(), get(), get(), get(), get(), get(), get()) }
    single<FeedStore> { get<FeedRepository>() }
    single {
        CacheDataCleaner(
            db = get(),
            imagesDir = File(androidApplication().filesDir, "article_images"),
            pagesDir = File(androidApplication().filesDir, "article_pages"),
            maintenance = get(),
            feedIcons = get(),
            clearFeedCaches = {
                get<FeedBoilerplateRepository>().clear()
                get<FeedContentAdvisor>().clear()
            }
        )
    }
    single<FeedIconStore> {
        FeedIconRepository(
            directory = File(androidApplication().filesDir, "feed_icons"),
            feeds = get(),
            backend = get(),
            scope = get(named("applicationScope"))
        )
    }
    single { CacheMaintenanceRepository(get(), get(), get(), get(), get(), get(), get()) }
    single<CacheMaintenanceStore> { get<CacheMaintenanceRepository>() }
    single {
        CacheOwnershipCoordinator(
            dataCleaner = get(),
            preferences = get(),
            syncHealth = get(),
            backendIdentity = get(),
            preferenceWrites = get(),
            repairScope = get(named("applicationScope"))
        )
    }
    single<CacheStore> { get<CacheOwnershipCoordinator>() }
    single { ArticleAiOverviewRepository(get()) }
    single<ArticleAiOverviewStore> { get<ArticleAiOverviewRepository>() }
    single { ArticleAiSummaryRepository(get()) }
    single<ArticleAiSummaryStore> { get<ArticleAiSummaryRepository>() }
    single { PaywallBypassService() }
    single<PaywallBypass> { get<PaywallBypassService>() }
    single { PreferenceStorage(androidApplication()) }
    single { SecretPreferences(get()) }
    single<PreferenceWriteBarrier> { get<PreferenceStorage>() }
    single<AiModelCatalogCache> { AiModelCatalogCacheStore(get()) }
    single<BackendPreferences> { BackendPreferencesStore(get(), get()) }
    single<AiPreferences> { AiPreferencesStore(get(), get()) }
    single<ReaderPreferences> { ReaderPreferencesStore(get()) }
    single<ReadingHistoryPreferences> { ReadingHistoryPreferencesStore(get()) }
    single {
        ReadingHistoryUseCase(
            store = get<ReadingHistoryStore>(),
            preferences = get<ReadingHistoryPreferences>(),
            isDemo = { get<BackendSessionStore>().getBackendConfiguration().backendType == BackendType.DEMO },
            scope = get(named("applicationScope"))
        )
    }
    single<SmartFeaturesPreferences> { SmartFeaturesPreferencesStore(get()) }
    single<SentryPreferences> { SentryPreferencesStore(get()) }
    single<PerformancePreferences> { PerformancePreferencesStore(get(), get()) }
    single<CurationStore> { CurationPreferencesStore(get(), get()) }
    single<CurationArticleSource> { CurationArticleRepository(get(), get()) }
    single {
        CurationUseCase(
            store = get<CurationStore>(),
            articles = get<CurationArticleSource>(),
            assistant = get<CurationAssistant>(),
            history = get<ReadingHistoryStore>(),
            smartFeatures = get<SmartFeaturesPreferences>()
        )
    }
    single<SyncPreferences> { SyncPreferencesStore(get()) }
    single<SyncHealthStore> { SyncHealthPreferencesStore(get(), get()) }
    single<TtsPreferences> { TtsPreferencesStore(get()) }
    single { ErrorReportingManager(androidApplication(), get()) }
    single<ErrorReporter> { get<ErrorReportingManager>() }
    single { TtsModelManager(androidApplication(), get()) }
    single<TtsModelGateway> { get<TtsModelManager>() }
    single<ArticleTtsPlaybackServiceControl> { ArticleTtsPlaybackServiceLauncher(androidApplication()) }
    single { TtsModelDownloadScheduler(androidApplication(), get()) }
    single<TtsModelDownloadRequester> { get<TtsModelDownloadScheduler>() }
    single {
        GemmaModelDownloadScheduler(
            context = androidApplication(),
            modelManager = get<GemmaModelGateway>(),
            aiPreferences = get<AiPreferences>()
        )
    }
    single<GemmaModelDownloadRequester> { get<GemmaModelDownloadScheduler>() }
    single { SherpaTtsEngine(get()) }
    single { AcceleratedTtsEngine(androidApplication(), get<SherpaTtsEngine>(), preferences = get<TtsPreferences>()) }
    single<TtsBackendBenchmarker> { TtsBackendBenchmarkRunner(androidApplication(), get(), get()) }
    single<NeuralTtsEngine> { NeuralTtsEngineRegistry(listOf(get<AcceleratedTtsEngine>())) }
    single { ArticleTtsController(androidApplication(), get(), get(), get(), get()) }
    single<ArticleTtsPlayer> { get<ArticleTtsController>() }
    single<StorageDatabaseStatsStore> {
        RoomStorageDatabaseStatsStore(
            articleStatsDao = get(),
            feedDao = get(),
            articleContentDao = get(),
            articleReadingPositionDao = get(),
            articleImageDao = get(),
            articlePageSnapshotDao = get()
        )
    }
    single {
        StorageRepository(
            context = androidApplication(),
            databaseStats = get(),
            images = get(),
            pages = get(),
            ttsModels = get(),
            ttsDownloads = get(),
            gemmaModel = get(),
            gemmaDownloads = get(),
            gemmaLifecycle = get(),
            ttsPlayer = get()
        )
    }
    single<StorageStore> { get<StorageRepository>() }
    single { SyncPerformanceLogger(get(), get(), get()) }
    single<SyncPerformanceTracker> { get<SyncPerformanceLogger>() }
    single { ImageLoader(get<ArticleImageStore>(), get()) }
    single<ArticleImageLoader> { get<ImageLoader>() }
    single<ArticleImageSharer> { ArticleImageShareService(androidApplication(), get(), get()) }
    single<ArticleImageDownloader> {
        ArticleImageDownloadService(androidApplication(), get(), get())
    }
    single { NetworkMonitor(androidApplication()) }
    single<NetworkStatus> { get<NetworkMonitor>() }
    single {
        SyncScheduler(
            context = androidApplication(),
            backendPreferences = get(),
            syncPreferences = get(),
            networkMonitor = get(),
            aiPreferences = get(),
            smartFeatures = get<SmartFeaturesPreferences>(),
            scope = get(named("applicationScope"))
        )
    }
    single<SyncRequester> { get<SyncScheduler>() }
    single { SyncRunGate() }
    single {
        ArticleReaderUseCase(
            articles = get<ArticleQueryStore>(),
            articleMutations = get<ArticleMutationStore>(),
            positions = get<ArticleReadingPositionStore>(),
            content = get<ArticleContentStore>(),
            pages = get<ArticlePageStore>(),
            ai = get<ArticleAiGateway>(),
            overviews = get<ArticleAiOverviewStore>(),
            summaries = get<ArticleAiSummaryStore>(),
            credibility = get<CredibilityStore>(),
            preferences = get<ReaderPreferences>(),
            aiPreferences = get<AiPreferences>(),
            images = get<ArticleImageLoader>(),
            smartFeatures = get<SmartFeaturesPreferences>(),
            relatedSources = get<RelatedSourcesUseCase>(),
            network = get<NetworkStatus>()
        )
    }
    single {
        ArticleDisplayPreferencesUseCase(
            reader = get<ReaderPreferences>(),
            tts = get<TtsPreferences>()
        )
    }
    single {
        MainReaderUseCase(
            articles = get<ArticleQueryStore>(),
            articleMutations = get<ArticleMutationStore>(),
            cache = get<CacheStore>(),
            aiModels = get<AiModelCatalog>(),
            syncHealth = get<SyncHealthStore>(),
            sync = get<SyncRequester>(),
            backend = get<FeedBackend>(),
            demoActive = { get<BackendSessionStore>().getBackendConfiguration().backendType == BackendType.DEMO },
            smartFeatures = get<SmartFeaturesPreferences>(),
            network = get<NetworkStatus>()
        )
    }
    single {
        FeedUseCase(get<FeedStore>(), get<NetworkStatus>(), get<SmartFeaturesPreferences>()) {
            get<BackendSessionStore>().getBackendConfiguration().backendType == BackendType.DEMO
        }
    }
    single {
        SettingsUseCase(
            backendSession = get<BackendSessionStore>(),
            aiPreferences = get<AiPreferences>(),
            syncPreferences = get<SyncPreferences>(),
            feeds = get<FeedStore>(),
            aiModels = get<AiModelCatalog>(),
            cache = get<CacheStore>(),
            offlineReadiness = get<OfflineReadinessStore>(),
            sync = get<SyncRequester>(),
            preferenceWrites = get()
        )
    }
    single {
        SettingsPreferenceUseCase(
            reader = get<ReaderPreferences>(),
            tts = get<TtsPreferences>(),
            ai = get<AiPreferences>(),
            errors = get<ErrorReporter>(),
            performance = get<PerformancePreferences>(),
            smartFeatures = get()
        )
    }
    single {
        SmartFeaturesUseCase(
            preferences = get<SmartFeaturesPreferences>(),
            work = get<SyncRequester>(),
            stories = get<StoryStore>(),
            gemmaDownloads = get<GemmaModelDownloadRequester>(),
            gemma = get<GemmaModelLifecycle>(),
            scope = get(named("applicationScope")),
            refreshDemoLinks = {
                if (get<BackendSessionStore>().getBackendConfiguration().backendType == BackendType.DEMO) {
                    get<DemoFeedBackend>().linkStories(get<StoryStore>())
                }
            }
        )
    }
    single {
        GemmaSettingsUseCase(
            model = get<GemmaModelGateway>(),
            downloads = get<GemmaModelDownloadRequester>(),
            lifecycle = get<GemmaModelLifecycle>()
        )
    }
    single<LocalNetworkAccess> { LocalNetworkAccessAdapter(androidApplication()) }
    single { LocalNetworkAccessUseCase(get(), get()) }
    viewModel { LocalNetworkAccessViewModel(get()) }
    single { NetworkStatusUseCase(get<NetworkStatus>()) }
    single { StorageUseCase(get<StorageStore>(), get<SyncRequester>()) }
    worker { ContentSyncWorker(get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
    worker { ArticleContentSyncWorker(get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
    worker { ArticleAiOverviewPreloadWorker(get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
    worker { CacheMaintenanceWorker(get(), get(), get(), get(), get(), get(), get()) }
    worker { FullPageSyncWorker(get(), get(), get(), get(), get(), get(), get(), get()) }
    worker { TtsModelDownloadWorker(get(), get(), get(), get()) }
    worker { GemmaModelDownloadWorker(get(), get(), get(), get()) }
    worker { FeedCurationWorker(get(), get(), get()) }
    worker { StoryGroupingWorker(get(), get(), get(), get()) }
    worker { EmbeddingModelDownloadWorker(get(), get(), get(), get()) }
    worker { ArticleImageWorker(get(), get(), get(), get(), get(), get(), get()) }
    worker { FeedIconWorker(get(), get(), get()) }
    worker { ReadStatusUploadWorker(get(), get(), get()) }
    viewModel { CurationViewModel(get()) }
    viewModel { MainViewModel(get(), get(), get(), get()) }
    viewModel { RelatedSourcesViewModel(get(), get()) }
    viewModel { FeedsViewModel(get(), get<SyncHealthUseCase>().observeSyncActivity()) }
    viewModel { ArticleViewModel(get(), get(), get()) }
    viewModel { AddFeedViewModel(get()) }
    viewModel { SettingsViewModel(get(), get(), get(), get(), get(), get()) }
    viewModel { ReadingHistoryViewModel(get()) }
    single { SyncHealthUseCase(get(), get(), get(), get(), get()) }
    viewModel { SyncHealthViewModel(get(), get()) }
}
