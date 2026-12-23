package xyz.ggeorge.fisesms.framework.ui.viewmodels

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import xyz.ggeorge.core.domain.Fise
import xyz.ggeorge.fisesms.data.Balance
import xyz.ggeorge.fisesms.data.CouponSearch
import xyz.ggeorge.fisesms.data.FiseRepository

enum class HistorySection { COUPONS, BALANCE }

data class HistoryUiState(
    /** Los que cumplen la búsqueda, o todos si no se busca nada. */
    val coupons: List<Fise.Processed> = emptyList(),
    /** Del saldo más antiguo al más reciente. */
    val balances: List<Balance> = emptyList(),
    val hasCoupons: Boolean = false,
    val isSearching: Boolean = false,
    val section: HistorySection = HistorySection.COUPONS,
    val isLoading: Boolean = true
)

class HistoryViewModel(repository: FiseRepository) : ViewModel() {

    /** Lo escrito en el buscador. Va aparte del estado, como el formulario, para no mover el cursor. */
    var query by mutableStateOf("")
        private set

    private val search = MutableStateFlow("")
    private val section = MutableStateFlow(HistorySection.COUPONS)

    val uiState: StateFlow<HistoryUiState> = combine(
        repository.processedCoupons, repository.balanceHistory, search, section
    ) { coupons, balances, text, section ->
        val search = CouponSearch(text)
        HistoryUiState(
            coupons = search.find(coupons),
            balances = balances,
            hasCoupons = coupons.isNotEmpty(),
            isSearching = !search.isEmpty,
            section = section,
            isLoading = false
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HistoryUiState())

    /** Vacío muestra todos. También lo usa el agente, así que deja a la vista los vales. */
    fun onSearch(text: String) {
        query = text
        search.value = text
        if (text.isNotEmpty()) section.value = HistorySection.COUPONS
    }

    fun onSectionChange(value: HistorySection) {
        section.value = value
    }
}
