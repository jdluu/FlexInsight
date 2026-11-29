package com.jdluu.flexinsight.core.dispatchers

import kotlinx.coroutines.CoroutineDispatcher

/** Routes every dispatcher to [dispatcher], so a test controls all of a class's coroutines. */
class TestDispatcherProvider(dispatcher: CoroutineDispatcher) : DispatcherProvider {
    override val main: CoroutineDispatcher = dispatcher
    override val io: CoroutineDispatcher = dispatcher
    override val default: CoroutineDispatcher = dispatcher
    override val unconfined: CoroutineDispatcher = dispatcher
}
