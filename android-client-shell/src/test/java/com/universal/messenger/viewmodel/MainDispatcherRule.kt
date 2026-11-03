package com.universal.messenger.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.viewmodel.CreationExtras
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import kotlin.reflect.KClass

/**
 * Installs a test Main dispatcher and owns a [ViewModelStore] for the ViewModels a test creates.
 *
 * Tests register ViewModels with [track]. In [finished] the store is cleared first, which cancels every
 * `viewModelScope` while the test dispatcher is still Main. Only then is Main reset. Without this, work a
 * ViewModel started (for example a Ktor call running on an engine thread) can resume after the test and
 * race `Dispatchers.resetMain()` ("Dispatchers.Main is used concurrently with setting it").
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    val dispatcher: TestDispatcher = StandardTestDispatcher()
) : TestWatcher() {
    private val viewModelStore = ViewModelStore()
    private var tracked = 0

    fun <T : ViewModel> track(viewModel: T): T {
        val factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <V : ViewModel> create(modelClass: KClass<V>, extras: CreationExtras): V = viewModel as V
        }
        return ViewModelProvider.create(viewModelStore, factory)["tracked-${tracked++}", viewModel::class]
    }

    override fun starting(description: Description) {
        Dispatchers.setMain(dispatcher)
    }

    override fun finished(description: Description) {
        try {
            viewModelStore.clear()
        } finally {
            Dispatchers.resetMain()
        }
    }
}
