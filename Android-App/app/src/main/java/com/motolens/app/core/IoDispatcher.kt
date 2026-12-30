package com.motolens.app.core

import javax.inject.Qualifier

/**
 * Hilt qualifier for the IO [kotlinx.coroutines.CoroutineDispatcher] used by repositories.
 */
@Qualifier
@Retention(AnnotationRetention.BINARY)
annotation class IoDispatcher
