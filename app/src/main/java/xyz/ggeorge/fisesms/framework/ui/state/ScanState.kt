package xyz.ggeorge.fisesms.framework.ui.state

/** Lectura del vale a partir de una foto. Es independiente del envío del vale. */
sealed interface ScanState {
    data object Idle : ScanState
    data object Reading : ScanState
    data object Done : ScanState
    data class Failed(val message: String) : ScanState
}
