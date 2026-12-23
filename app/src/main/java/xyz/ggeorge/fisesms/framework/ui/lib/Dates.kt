package xyz.ggeorge.fisesms.framework.ui.lib

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

const val SHORT_DATE = "d MMM"
const val LONG_DATE = "d 'de' MMMM 'de' yyyy"
/** Como la escriben los agentes en el vale: "26/02/22". */
const val HANDWRITTEN_DATE = "dd/MM/yy"
const val TIME = "h:mm\u00A0a"
private const val DATE = "d MMM yyyy"
private const val DAY = "EEEE d 'de' MMMM"

fun formatDate(date: Date, pattern: String): String =
    SimpleDateFormat(pattern, Locale("es", "PE")).format(date)

/** "Hoy", "Ayer" o "Jueves 17 de diciembre". */
fun friendlyDay(date: Date, now: Long = System.currentTimeMillis()): String =
    recentDay(date, now) ?: formatDate(date, DAY).replaceFirstChar(Char::uppercase)

/** "Hoy, 1:29 a. m.", "Ayer, 6:10 p. m." o "17 dic. 2026, 4:19 p. m." */
fun friendlyDate(millis: Long, now: Long = System.currentTimeMillis()): String {
    val date = Date(millis)
    return "${recentDay(date, now) ?: formatDate(date, DATE)}, ${formatDate(date, TIME)}"
}

fun isSameDay(first: Long, second: Long): Boolean =
    formatDate(Date(first), DATE) == formatDate(Date(second), DATE)

private fun recentDay(date: Date, now: Long): String? = when (formatDate(date, DATE)) {
    formatDate(Date(now), DATE) -> "Hoy"
    formatDate(Date(now - TimeUnit.DAYS.toMillis(1)), DATE) -> "Ayer"
    else -> null
}
