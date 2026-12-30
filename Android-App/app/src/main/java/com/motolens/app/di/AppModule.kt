package com.motolens.app.di

import com.motolens.app.core.AppLogger
import com.motolens.app.core.DefaultDispatcher
import com.motolens.app.core.ErrorSanitizer
import com.motolens.app.core.IoDispatcher
import com.motolens.app.data.local.LocalInspectionStore
import com.motolens.app.data.local.SessionManager
import com.motolens.app.data.remote.MotoLensApiService
import com.motolens.app.data.remote.RetrofitClient
import com.motolens.app.data.repository.InspectionMediaRepository
import com.motolens.app.data.repository.MotoLensRepository
import com.motolens.app.domain.repository.DamageInferenceEngine
import com.motolens.app.domain.repository.InspectionMediaGateway
import com.motolens.app.domain.repository.InspectionStoreContract
import com.motolens.app.domain.repository.MotoLensGateway
import com.motolens.app.domain.repository.OnnxRuntimeExecutor
import com.motolens.app.ml.AndroidOnnxRuntimeExecutor
import com.motolens.app.ml.ContractDamageInferenceEngine
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import javax.inject.Singleton

/**
 * Hilt module providing unambiguous CPU (`@DefaultDispatcher`) and I/O (`@IoDispatcher`) dispatchers.
 */
@Module
@InstallIn(SingletonComponent::class)
object DispatcherModule {

    @Provides
    @Singleton
    @DefaultDispatcher
    fun provideDefaultDispatcher(): CoroutineDispatcher = Dispatchers.Default

    @Provides
    @Singleton
    @IoDispatcher
    fun provideIoDispatcher(): CoroutineDispatcher = Dispatchers.IO
}

/**
 * Hilt module providing external/framework infrastructure singletons including [MotoLensApiService].
 */
@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    @Provides
    @Singleton
    fun provideAppLogger(): AppLogger = AppLogger

    @Provides
    @Singleton
    fun provideErrorSanitizer(): ErrorSanitizer = ErrorSanitizer

    @Provides
    @Singleton
    fun provideMotoLensApiService(sessionManager: SessionManager): MotoLensApiService =
        RetrofitClient.createApiService(sessionManager)
}

/**
 * Hilt `@Binds` module wiring all `@Inject constructor` implementations in `data/` and `ml/`
 * to their corresponding domain service/repository interfaces.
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

    @Binds
    @Singleton
    abstract fun bindInspectionStoreContract(impl: LocalInspectionStore): InspectionStoreContract

    @Binds
    @Singleton
    abstract fun bindDamageInferenceEngine(impl: ContractDamageInferenceEngine): DamageInferenceEngine

    @Binds
    @Singleton
    abstract fun bindOnnxRuntimeExecutor(impl: AndroidOnnxRuntimeExecutor): OnnxRuntimeExecutor
}
