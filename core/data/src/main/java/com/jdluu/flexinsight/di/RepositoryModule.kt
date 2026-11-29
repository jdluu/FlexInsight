package com.jdluu.flexinsight.di

import android.content.Context
import com.jdluu.flexinsight.core.dispatchers.DefaultDispatcherProvider
import com.jdluu.flexinsight.core.dispatchers.DispatcherProvider
import com.jdluu.flexinsight.core.network.NetworkMonitor
import com.jdluu.flexinsight.data.api.FlexApiClient
import com.jdluu.flexinsight.data.cache.CacheManager
import com.jdluu.flexinsight.data.cache.CacheStrategy
import com.jdluu.flexinsight.data.cache.DefaultCacheCleaner
import com.jdluu.flexinsight.data.local.dao.ExerciseDao
import com.jdluu.flexinsight.data.local.dao.SetDao
import com.jdluu.flexinsight.data.local.dao.WorkoutDao
import com.jdluu.flexinsight.data.preferences.ApiKeyManager
import com.jdluu.flexinsight.data.repository.*
import com.jdluu.flexinsight.data.sync.HevySyncPipeline
import com.jdluu.flexinsight.data.sync.SyncManager
import com.jdluu.flexinsight.domain.cache.CacheCleaner
import com.jdluu.flexinsight.domain.preferences.ApiKeyStatusSource
import com.jdluu.flexinsight.domain.repository.ExerciseRepository
import com.jdluu.flexinsight.domain.repository.ProfileRepository
import com.jdluu.flexinsight.domain.repository.RoutineRepository
import com.jdluu.flexinsight.domain.repository.StatsMutationRepository
import com.jdluu.flexinsight.domain.repository.StatsQueryRepository
import com.jdluu.flexinsight.domain.repository.StatsRepository
import com.jdluu.flexinsight.domain.repository.WorkoutMutationRepository
import com.jdluu.flexinsight.domain.repository.WorkoutQueryRepository
import com.jdluu.flexinsight.domain.repository.WorkoutRepository
import com.jdluu.flexinsight.domain.sync.HevySyncSource
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object RepositoryModule {

    @Provides
    @Singleton
    fun provideDispatcherProvider(): DispatcherProvider {
        return DefaultDispatcherProvider()
    }

    @Provides
    @Singleton
    fun provideCacheManager(): CacheManager {
        return CacheManager()
    }

    @Provides
    @Singleton
    fun provideExerciseRepository(
        exerciseDao: ExerciseDao,
        apiKeyManager: ApiKeyManager,
        networkMonitor: NetworkMonitor,
        apiClient: FlexApiClient,
        cacheManager: CacheManager
    ): ExerciseRepository {
        return ExerciseRepositoryImpl(
            exerciseDao = exerciseDao,
            apiKeyManager = apiKeyManager,
            networkMonitor = networkMonitor,
            apiClient = apiClient,
            cacheManager = cacheManager
        )
    }

    @Provides
    @Singleton
    fun provideWorkoutMutationRepository(
        workoutDao: WorkoutDao,
        exerciseDao: ExerciseDao,
        setDao: SetDao,
        apiKeyManager: ApiKeyManager,
        networkMonitor: NetworkMonitor,
        apiClient: FlexApiClient,
        cacheManager: CacheManager,
        syncManager: SyncManager,
        syncPreferencesManager: com.jdluu.flexinsight.data.preferences.SyncPreferencesManager
    ): WorkoutMutationRepository {
        return WorkoutMutationRepositoryImpl(
            workoutDao = workoutDao,
            exerciseDao = exerciseDao,
            setDao = setDao,
            apiKeyManager = apiKeyManager,
            networkMonitor = networkMonitor,
            apiClient = apiClient,
            cacheManager = cacheManager,
            syncManager = syncManager,
            syncPreferencesManager = syncPreferencesManager
        )
    }

    @Provides
    @Singleton
    fun provideWorkoutQueryRepository(
        workoutDao: WorkoutDao,
        exerciseDao: ExerciseDao,
        setDao: SetDao,
        apiKeyManager: ApiKeyManager,
        networkMonitor: NetworkMonitor,
        apiClient: FlexApiClient,
        mutationRepository: WorkoutMutationRepository
    ): WorkoutQueryRepository {
        return WorkoutQueryRepositoryImpl(
            workoutDao = workoutDao,
            exerciseDao = exerciseDao,
            setDao = setDao,
            apiKeyManager = apiKeyManager,
            networkMonitor = networkMonitor,
            apiClient = apiClient,
            mutationRepository = mutationRepository
        )
    }

    @Provides
    @Singleton
    fun provideWorkoutRepository(
        queryRepository: WorkoutQueryRepository,
        mutationRepository: WorkoutMutationRepository
    ): WorkoutRepository {
        return WorkoutRepositoryImpl(
            queryRepository = queryRepository,
            mutationRepository = mutationRepository
        )
    }

    @Provides
    @Singleton
    fun provideRoutineRepository(
        apiKeyManager: ApiKeyManager,
        networkMonitor: NetworkMonitor,
        apiClient: FlexApiClient,
        cacheManager: CacheManager,
        exerciseRepository: ExerciseRepository
    ): RoutineRepository {
        return RoutineRepositoryImpl(
            apiKeyManager = apiKeyManager,
            networkMonitor = networkMonitor,
            apiClient = apiClient,
            cacheManager = cacheManager,
            exerciseRepository = exerciseRepository
        )
    }

    @Provides
    @Singleton
    fun provideStatsMutationRepository(cacheManager: CacheManager): StatsMutationRepository {
        return StatsMutationRepositoryImpl(cacheManager = cacheManager)
    }

    @Provides
    @Singleton
    fun provideStatsQueryRepository(
        workoutDao: WorkoutDao,
        exerciseDao: ExerciseDao,
        setDao: SetDao,
        exerciseRepository: ExerciseRepository,
        dispatcherProvider: DispatcherProvider,
        cacheStrategy: CacheStrategy
    ): StatsQueryRepository {
        return StatsQueryRepositoryImpl(
            workoutDao = workoutDao,
            exerciseDao = exerciseDao,
            setDao = setDao,
            exerciseRepository = exerciseRepository,
            dispatcherProvider = dispatcherProvider,
            cacheStrategy = cacheStrategy
        )
    }

    @Provides
    @Singleton
    fun provideStatsRepository(
        queryRepository: StatsQueryRepository,
        mutationRepository: StatsMutationRepository
    ): StatsRepository {
        return StatsRepositoryImpl(
            queryRepository = queryRepository,
            mutationRepository = mutationRepository
        )
    }

    @Provides
    @Singleton
    fun provideProfileRepository(
        apiKeyManager: ApiKeyStatusSource,
        workoutQueryRepository: WorkoutQueryRepository,
        statsQueryRepository: StatsQueryRepository
    ): ProfileRepository {
        return ProfileRepositoryImpl(
            apiKeyManager = apiKeyManager,
            workoutQueryRepository = workoutQueryRepository,
            statsQueryRepository = statsQueryRepository
        )
    }

    @Provides
    @Singleton
    fun provideCacheCleaner(
        cacheManager: CacheManager,
        statsMutationRepository: StatsMutationRepository
    ): CacheCleaner {
        return DefaultCacheCleaner(
            cacheManager = cacheManager,
            statsMutationRepository = statsMutationRepository
        )
    }

    @Provides
    @Singleton
    fun provideHevySyncSource(
        exerciseRepository: ExerciseRepository,
        workoutMutationRepository: WorkoutMutationRepository,
        routineRepository: RoutineRepository,
        statsMutationRepository: StatsMutationRepository
    ): HevySyncSource {
        return HevySyncPipeline(
            exerciseRepository = exerciseRepository,
            workoutMutationRepository = workoutMutationRepository,
            routineRepository = routineRepository,
            statsMutationRepository = statsMutationRepository
        )
    }

    @Provides
    @Singleton
    fun provideSyncManager(
        @ApplicationContext context: Context
    ): SyncManager {
        return SyncManager(context)
    }
}
