package com.jdluu.flexinsight.testing

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jdluu.flexinsight.core.dispatchers.DispatcherProvider
import com.jdluu.flexinsight.core.dispatchers.TestDispatcherProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/**
 * Binds `Dispatchers.Main` to [dispatcher] for one test. `runTest` picks up the same scheduler,
 * so view-model delays and assertions share one virtual clock.
 *
 * View models built through [track] have their scope cancelled before Main is unbound. Without
 * that, a coroutine left running by one test can dispatch to Main while the next test rebinds
 * it, which fails with "Dispatchers.Main is used concurrently with setting it".
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    val dispatcher: TestDispatcher = UnconfinedTestDispatcher()
) : TestWatcher() {

    /** Every dispatcher routed to [dispatcher], for classes that take a [DispatcherProvider]. */
    val dispatchers: DispatcherProvider = TestDispatcherProvider(dispatcher)

    private val viewModels = mutableListOf<ViewModel>()

    fun <T : ViewModel> track(viewModel: T): T = viewModel.also { viewModels += it }

    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
    }

    override fun finished(description: Description) {
        viewModels.forEach { it.viewModelScope.cancel() }
        viewModels.clear()
        Dispatchers.resetMain()
    }
}
