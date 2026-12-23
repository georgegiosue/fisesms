package xyz.ggeorge.theme

import androidx.compose.ui.graphics.Color

/** Colores con significado fijo. El verde se reserva para el dinero que entra. */
object SignalColors {
    /** Azul de la llama del gas: la app y sus acciones. */
    val Flame = Color(0xFF1B3FBF)
    val Money = Color(0xFF0B7A3B)
    val Caution = Color(0xFF9A5B00)

    /** Resultados que no son ni dinero ni error. */
    val Neutral = Color(0xFF454C60)

    val Stop = Color(0xFFB91C1C)

    val MoneyOnDark = Color(0xFF6CD894)
    val CautionOnDark = Color(0xFFFFC04D)
    val StopOnDark = Color(0xFFFFA69E)

    val Ink = Color(0xFF14192B)
    val Paper = Color(0xFFFBFBFD)
}

/** Para trazos finos sobre el fondo oscuro, donde [SignalColors.MoneyOnDark] brilla demasiado. */
val MoneyLineOnDark = Color(0xFF3FA83A)
