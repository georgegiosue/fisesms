package xyz.ggeorge.core.util

import java.util.Locale

/** 1234.5 -> "S/ 1,234.50" */
fun formatSoles(amount: Double): String = "S/ " + String.format(Locale.US, "%,.2f", amount)
