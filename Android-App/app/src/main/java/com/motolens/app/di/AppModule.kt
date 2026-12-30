package com.motolens.app.di

import android.content.Context
import com.motolens.app.core.AppLogger
import com.motolens.app.core.ErrorSanitizer
import com.motolens.app.core.IoDispatcher
import com.motolens.app.data.local.SessionManager
import com.motolens.app.data.remote.MotoLensApiService
import com.motolens.app.data.remote.RetrofitClient
import com.motolens.app.data.repository.InspectionMediaRepository
import com.motolens.app.data.repository.MotoLensRepository
import com.motolens.app.domain.repository.InspectionMediaGateway
import com.motolens.app.domain.repository.MotoLensGateway
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import javax.inject.Singleton

/**
 * Core Hilt DI module providing lazy, JVM-safe infrastructure dependencies.
 */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideDefaultWorkerDispatcher(): CoroutineDispatcher = Dispatchers.Default

    @Provides
    @Singleton
    @IoDispatcher
    fun provideIoDispatcher(): CoroutineDispatcher = Dispatchers.IO

    @Provides
    @Singleton
    fun provideAppLogger(): AppLogger = AppLogger

    @Provides
    @Singleton
    fun provideErrorSanitizer(): ErrorSanitizer = ErrorSanitizer

    @Provides
    @Singleton
    fun provideSessionManager(@ApplicationContext context: Context): SessionManager =
        SessionManager(context)

    @Provides
    @Singleton
    fun provideMotoLensApiService(sessionManager: SessionManager): MotoLensApiService =
        RetrofitClient.createApiService(sessionManager)
}

/**
 * Hilt `@Binds` module wiring `@Inject constructor` repositories to domain gateways.
 */
@Module
@InstallIn(SingletonComponent::class)
abstract class RepositoryBindingsModule {

    @Binds
    @Singleton
    abstract fun bindMotoLensGateway(impl: MotoLensRepository): MotoLensGateway

    @Binds
    @Singleton
    abstract fun bindInspectionMediaGateway(impl: InspectionMediaRepository): InspectionMediaGateway
}
