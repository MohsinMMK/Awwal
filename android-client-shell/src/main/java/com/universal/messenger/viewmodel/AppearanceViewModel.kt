package com.universal.messenger.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.universal.messenger.prefs.AppearancePreferences
import com.universal.messenger.prefs.AppearanceSettings
import com.universal.messenger.prefs.ThemeMode
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * T5-F4: exposes the appearance DataStore to the UI (DataStore guide: "Expose DataStore through a
 * ViewModel"). [settings] is null until the first DataStore read so the activity can wait instead
 * of flashing the brand palette before the dynamic one (or light before dark).
 */
class AppearanceViewModel(
    private val prefs: AppearancePreferences,
    private val nightModeApplier: (ThemeMode) -> Unit
) : ViewModel() {
    val settings: StateFlow<AppearanceSettings?> =
        prefs.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Persists first, then tells the platform (API 31+) so the next launch window matches. */
    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch {
            prefs.setThemeMode(mode)
            nightModeApplier(mode)
        }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { prefs.setDynamicColor(enabled) }
    }
}

class AppearanceViewModelFactory(
    private val prefs: AppearancePreferences,
    private val nightModeApplier: (ThemeMode) -> Unit
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T {
        if (modelClass.isAssignableFrom(AppearanceViewModel::class.java)) {
            return AppearanceViewModel(prefs, nightModeApplier) as T
        }
        throw IllegalArgumentException("Unknown ViewModel class ${modelClass.name}")
    }
}
