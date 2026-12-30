package com.motolens.app.core

import javax.inject.Qualifier

/**
 * Hilt qualifier for the CPU-bound [kotlinx.coroutines.CoroutineDispatcher] (`Dispatchers.Default`).
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class DefaultDispatcher
