package com.repostzap.core.data.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.Room
import com.repostzap.core.data.local.db.CleanupHistoryDao
import com.repostzap.core.data.local.db.RepostZapDatabase
import com.repostzap.core.data.local.db.ScannedRepostDao
import com.repostzap.core.data.quota.SystemTimeProvider
import com.repostzap.core.data.quota.TimeProvider
import com.repostzap.core.data.repository.CleanupHistoryRepository
import com.repostzap.core.data.repository.DefaultCleanupHistoryRepository
import com.repostzap.core.data.repository.DefaultQuotaRepository
import com.repostzap.core.data.repository.DefaultScannedRepostRepository
import com.repostzap.core.data.repository.LocalReferralRepository
import com.repostzap.core.data.repository.QuotaRepository
import com.repostzap.core.data.repository.ReferralRepository
import com.repostzap.core.data.repository.ScannedRepostRepository
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Qualifier
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

private val Context.quotaPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "repostzap_quota_prefs",
)

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class IoDispatcher

@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DefaultDispatcher

@Module
@InstallIn(SingletonComponent::class)
object DispatchersModule {
    @Provides
    @IoDispatcher
    fun provideIoDispatcher(): CoroutineDispatcher = Dispatchers.IO

    @Provides
    @DefaultDispatcher
    fun provideDefaultDispatcher(): CoroutineDispatcher = Dispatchers.Default
}

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {
    @Provides
    @Singleton
    fun provideRepostZapDatabase(
        @ApplicationContext context: Context,
    ): RepostZapDatabase = Room.databaseBuilder(
        context = context,
        klass = RepostZapDatabase::class.java,
        name = RepostZapDatabase.DATABASE_NAME,
    )
        .addMigrations(*RepostZapDatabase.ALL_MIGRATIONS)
        .build()

    @Provides
    fun provideScannedRepostDao(db: RepostZapDatabase): ScannedRepostDao = db.scannedRepostDao()

    @Provides
    fun provideCleanupHistoryDao(db: RepostZapDatabase): CleanupHistoryDao = db.cleanupHistoryDao()

    @Provides
    @Singleton
    fun provideQuotaDataStore(
        @ApplicationContext context: Context,
    ): DataStore<Preferences> = context.quotaPreferencesDataStore
}

@Module
@InstallIn(SingletonComponent::class)
abstract class DataBindingsModule {
    @Binds
    @Singleton
    abstract fun bindTimeProvider(impl: SystemTimeProvider): TimeProvider

    @Binds
    @Singleton
    abstract fun bindScannedRepostRepository(
        impl: DefaultScannedRepostRepository,
    ): ScannedRepostRepository

    @Binds
    @Singleton
    abstract fun bindCleanupHistoryRepository(
        impl: DefaultCleanupHistoryRepository,
    ): CleanupHistoryRepository

    @Binds
    @Singleton
    abstract fun bindQuotaRepository(impl: DefaultQuotaRepository): QuotaRepository

    @Binds
    @Singleton
    abstract fun bindReferralRepository(impl: LocalReferralRepository): ReferralRepository
}
