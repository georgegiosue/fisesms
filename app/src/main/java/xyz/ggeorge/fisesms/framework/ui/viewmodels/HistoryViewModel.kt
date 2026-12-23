package xyz.ggeorge.fisesms.framework.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import xyz.ggeorge.core.domain.Fise
import xyz.ggeorge.fisesms.data.Balance
import xyz.ggeorge.fisesms.data.FiseRepository

data class HistoryUiState(
    val coupons: List<Fise.Processed> = emptyList(),
    /** Del saldo más antiguo al más reciente. */
    val balances: List<Balance> = emptyList(),
    val isLoading: Boolean = true
)

class HistoryViewModel(repository: FiseRepository) : ViewModel() {

    val uiState: StateFlow<HistoryUiState> =
        combine(repository.processedCoupons, repository.balanceHistory) { coupons, balances ->
            HistoryUiState(coupons, balances, isLoading = false)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryUiState())
}
