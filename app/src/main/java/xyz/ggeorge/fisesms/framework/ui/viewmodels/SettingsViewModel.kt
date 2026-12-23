package xyz.ggeorge.fisesms.framework.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import xyz.ggeorge.fisesms.data.settings.AppSettings
import xyz.ggeorge.fisesms.data.settings.SettingsRepository

class SettingsViewModel(private val repository: SettingsRepository) : ViewModel() {

    val settings: StateFlow<AppSettings> = repository.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    fun setCouponScanEnabled(enabled: Boolean) {
        viewModelScope.launch { repository.setCouponScanEnabled(enabled) }
    }

    fun setAlias(alias: String) {
        viewModelScope.launch { repository.setAlias(alias) }
    }

    fun setServiceNumber(serviceNumber: String) {
        viewModelScope.launch { repository.setServiceNumber(serviceNumber) }
    }

    fun setSimSubscriptionId(id: Int) {
        viewModelScope.launch { repository.setSimSubscriptionId(id) }
    }
}
