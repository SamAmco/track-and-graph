/*
 *  This file is part of Track & Graph
 *
 *  Track & Graph is free software: you can redistribute it and/or modify
 *  it under the terms of the GNU General Public License as published by
 *  the Free Software Foundation, either version 3 of the License, or
 *  (at your option) any later version.
 *
 *  Track & Graph is distributed in the hope that it will be useful,
 *  but WITHOUT ANY WARRANTY; without even the implied warranty of
 *  MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 *  GNU General Public License for more details.
 *
 *  You should have received a copy of the GNU General Public License
 *  along with Track & Graph.  If not, see <https://www.gnu.org/licenses/>.
 */

package com.samco.trackandgraph.di

import android.content.ContentResolver
import android.content.Context
import androidx.biometric.BiometricManager
import com.samco.trackandgraph.BuildConfig
import com.samco.trackandgraph.adddatapoint.SuggestedValueHelper
import com.samco.trackandgraph.adddatapoint.SuggestedValueHelperImpl
import com.samco.trackandgraph.applock.AppLockRepository
import com.samco.trackandgraph.applock.AppLockRepositoryImpl
import com.samco.trackandgraph.backupandrestore.BackupRestoreInteractor
import com.samco.trackandgraph.backupandrestore.BackupRestoreInteractorImpl
import com.samco.trackandgraph.deeplinkhandler.DeepLinkHandler
import com.samco.trackandgraph.deeplinkhandler.DeepLinkHandlerImpl
import com.samco.trackandgraph.downloader.FileDownloader
import com.samco.trackandgraph.downloader.FileDownloaderImpl
import com.samco.trackandgraph.graphstatview.functions.aggregation.GlobalAggregationPreferences
import com.samco.trackandgraph.graphstatview.functions.helpers.TimeHelper
import com.samco.trackandgraph.localisation.AndroidAppLocaleProvider
import com.samco.trackandgraph.localisation.AppLocaleProvider
import com.samco.trackandgraph.navigation.PendingIntentProvider
import com.samco.trackandgraph.navigation.PendingIntentProviderImpl
import com.samco.trackandgraph.reminders.ReminderInteractor
import com.samco.trackandgraph.reminders.ReminderInteractorImpl
import com.samco.trackandgraph.remoteconfig.RemoteConfigProvider
import com.samco.trackandgraph.remoteconfig.RemoteConfigProviderImpl
import com.samco.trackandgraph.remoteconfig.UrlNavigator
import com.samco.trackandgraph.remoteconfig.UrlNavigatorImpl
import com.samco.trackandgraph.settings.TngSettings
import com.samco.trackandgraph.settings.TngSettingsImpl
import com.samco.trackandgraph.storage.FileCache
import com.samco.trackandgraph.storage.FileCacheImpl
import com.samco.trackandgraph.reminders.PlatformScheduler
import com.samco.trackandgraph.reminders.androidplatform.AndroidPlatformScheduler
import com.samco.trackandgraph.reminders.LegacyReminderPrefs
import com.samco.trackandgraph.reminders.LegacyReminderPrefsImpl
import com.samco.trackandgraph.timers.TimerServiceInteractor
import com.samco.trackandgraph.timers.TimerServiceInteractorImpl
import com.samco.trackandgraph.functions.repository.FunctionsRepository
import com.samco.trackandgraph.graphstatinput.catalog.GraphCatalogRepository
import com.samco.trackandgraph.graphstatinput.catalog.DebugGraphCatalogRepository
import com.samco.trackandgraph.graphstatinput.catalog.ProductionGraphCatalogRepository
import com.samco.trackandgraph.functions.repository.FunctionsRepositoryImpl
import com.samco.trackandgraph.functions.service.FunctionsService
import com.samco.trackandgraph.functions.service.DebugFunctionsService
import com.samco.trackandgraph.functions.service.ProductionFunctionsService
import com.samco.trackandgraph.releasenotes.ReleaseNotesRepository
import com.samco.trackandgraph.releasenotes.ReleaseNotesRepositoryImpl
import com.samco.trackandgraph.reminders.scheduling.ReminderScheduler
import com.samco.trackandgraph.reminders.scheduling.ReminderSchedulerImpl
import com.samco.trackandgraph.versionprovider.VersionProvider
import com.samco.trackandgraph.versionprovider.VersionProviderImpl
import com.samco.trackandgraph.storage.PrefsPersistenceProvider
import com.samco.trackandgraph.storage.PrefsPersistenceProviderImpl
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
class AppModule {
    @Provides
    fun getContentResolver(@ApplicationContext context: Context): ContentResolver =
        context.contentResolver

    @Provides
    fun provideBiometricManager(@ApplicationContext context: Context): BiometricManager =
        BiometricManager.from(context)

    @Provides
    @Singleton
    fun provideAppLockRepository(impl: AppLockRepositoryImpl): AppLockRepository = impl

    @Provides
    fun getPendingIntentProvider(impl: PendingIntentProviderImpl): PendingIntentProvider = impl

    @Provides
    fun getSuggestedValueHelper(impl: SuggestedValueHelperImpl): SuggestedValueHelper = impl

    @Provides
    @Singleton
    fun getTngSettings(impl: TngSettingsImpl): TngSettings = impl

    @Provides
    fun getTimerHelper(): TimeHelper = TimeHelper(GlobalAggregationPreferences)

    @Provides
    @Singleton
    //Must be singleton because it is a dependency of work manager worker
    fun getBackupRestoreInteractor(impl: BackupRestoreInteractorImpl): BackupRestoreInteractor = impl

    @Provides
    @Singleton
    fun provideDeepLinkHandler(impl: DeepLinkHandlerImpl): DeepLinkHandler = impl

    @Provides
    fun provideFileDownloader(impl: FileDownloaderImpl): FileDownloader = impl

    @Provides
    @Singleton
    fun provideFileStore(impl: FileCacheImpl): FileCache = impl

    @Provides
    @Singleton
    fun provideUrlNavigator(impl: UrlNavigatorImpl): UrlNavigator = impl

    @Provides
    @Singleton
    fun provideRemoteConfigProvider(impl: RemoteConfigProviderImpl): RemoteConfigProvider = impl

    @Provides
    @Singleton
    fun provideFunctionsService(
        debugService: DebugFunctionsService,
        productionService: ProductionFunctionsService
    ): FunctionsService = if (BuildConfig.DEBUG) debugService else productionService

    @Provides
    @Singleton
    fun provideFunctionsRepository(impl: FunctionsRepositoryImpl): FunctionsRepository = impl

    @Provides
    @Singleton
    fun provideGraphCatalogRepository(
        debug: DebugGraphCatalogRepository,
        production: ProductionGraphCatalogRepository,
    ): GraphCatalogRepository = if (BuildConfig.DEBUG) debug else production

    @Provides
    fun provideAppLocaleProvider(impl: AndroidAppLocaleProvider): AppLocaleProvider = impl

    @Provides
    internal fun getAlarmInteractor(impl: ReminderInteractorImpl): ReminderInteractor = impl

    @Provides
    internal fun getServiceManager(impl: TimerServiceInteractorImpl): TimerServiceInteractor = impl

    @Singleton
    @Provides
    internal fun getLegacyReminderPrefs(impl: LegacyReminderPrefsImpl): LegacyReminderPrefs = impl

    @Provides
    @Singleton
    internal fun alarmManager(impl: AndroidPlatformScheduler): PlatformScheduler = impl

    @Provides
    @Singleton
    fun provideJson(): Json = Json {
        ignoreUnknownKeys = !BuildConfig.DEBUG
        isLenient = !BuildConfig.DEBUG
    }

    @Singleton
    @Provides
    internal fun getReleaseNotesRepository(impl: ReleaseNotesRepositoryImpl): ReleaseNotesRepository = impl

    @Singleton
    @Provides
    internal fun getPropertiesPersistenceProvider(impl: PrefsPersistenceProviderImpl): PrefsPersistenceProvider = impl

    @Provides
    fun provideVersionProvider(impl: VersionProviderImpl): VersionProvider = impl

    @Provides
    internal fun getAlarmScheduler(impl: ReminderSchedulerImpl): ReminderScheduler = impl
}
