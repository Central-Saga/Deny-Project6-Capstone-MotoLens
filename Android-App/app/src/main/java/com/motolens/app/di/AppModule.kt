package com.motolens.app.di

import com.motolens.app.util.AppLogger
import com.motolens.app.util.ErrorSanitizer
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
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
    fun provideAppLogger(): AppLogger = AppLogger

    @Provides
    @Singleton
    fun provideErrorSanitizer(): ErrorSanitizer = ErrorSanitizer
}
