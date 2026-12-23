package xyz.ggeorge.fisesms.data

import xyz.ggeorge.core.domain.Fise
import java.text.Normalizer
import java.util.Calendar
import java.util.Locale

/**
 * Lo que se busca en el historial: el DNI o el número del vale, enteros o una parte, y la fecha, como
 * "23/12", "diciembre 2026", "martes" o "ayer". Si hay varias cosas, el vale debe cumplirlas todas.
 */
class CouponSearch(query: String, now: Long = System.currentTimeMillis()) {

    /** Palabras que no se entienden. Con alguna no se encuentra nada: mejor eso que otra cosa. */
    val unknown: List<String>

    private val conditions = mutableListOf<(Fise.Processed) -> Boolean>()

    val isEmpty: Boolean get() = conditions.isEmpty() && unknown.isEmpty()

    init {
        val words = query.simplified().split(' ', ',').filter { it.isNotEmpty() && it !in FILLERS }
        // Sin letras ni barras es un solo número, quizá escrito en grupos: "27 15 28 14".
        val hasDate = words.any { word -> word.any { it.isLetter() || it == '/' } }
        unknown = (if (hasDate) words else listOf(words.joinToString("")).filter { it.isNotEmpty() })
            .filterNot { word ->
                val condition = condition(word, hasDate, now)
                condition?.let(conditions::add) != null
            }
    }

    fun find(coupons: List<Fise.Processed>): List<Fise.Processed> =
        if (unknown.isNotEmpty()) emptyList()
        else coupons.filter { coupon -> conditions.all { it(coupon) } }

    /** Null si no se entiende. */
    private fun condition(word: String, hasDate: Boolean, now: Long): ((Fise.Processed) -> Boolean)? {
        DATE.matchEntire(word)?.let { match ->
            val (day, month, year) = match.destructured.toList().map { it.toIntOrNull() }
            if (day !in 1..31 || (month != null && month !in 1..12)) return null
            return onDate { date ->
                date.day == day && (month == null || date.month == month - 1) &&
                        (year == null || date.year == if (year < 100) 2000 + year else year)
            }
        }
        val number = word.replace(DASHES, "")
        if (number.isNotEmpty() && number.all { it in '0'..'9' }) return when {
            // "23 de diciembre de 2026": junto a una fecha, los números cortos son el día y el año.
            hasDate && number.length <= 2 -> onDate { it.day == number.toInt() }
            hasDate && number.length == 4 && number.startsWith("20") -> onDate { it.year == number.toInt() }
            else -> { coupon -> number in coupon.dni || number in coupon.code }
        }
        // Basta el principio, para que vaya encontrando mientras se escribe.
        val matches = buildList<(Calendar) -> Boolean> {
            MONTHS.forEachIndexed { index, name -> if (name.startsWith(word)) add { it.month == index } }
            // Se escribe de las dos formas.
            if ("septiembre".startsWith(word)) add { it.month == Calendar.SEPTEMBER }
            WEEKDAYS.forEachIndexed { index, name ->
                if (name.startsWith(word)) add { it.get(Calendar.DAY_OF_WEEK) == index + 1 }
            }
            if ("hoy".startsWith(word)) add { it.isSameDay(calendar(now)) }
            if ("ayer".startsWith(word)) add { date ->
                date.isSameDay(calendar(now).apply { add(Calendar.DAY_OF_MONTH, -1) })
            }
        }
        return if (matches.isEmpty()) null else onDate { date -> matches.any { it(date) } }
    }

    private fun onDate(matches: (Calendar) -> Boolean): (Fise.Processed) -> Boolean =
        { coupon -> coupon.processedAt?.let { matches(calendar(it.time)) } == true }

    private fun calendar(millis: Long) = Calendar.getInstance().apply { timeInMillis = millis }

    private fun Calendar.isSameDay(other: Calendar) =
        year == other.year && get(Calendar.DAY_OF_YEAR) == other.get(Calendar.DAY_OF_YEAR)

    private val Calendar.day get() = get(Calendar.DAY_OF_MONTH)
    private val Calendar.month get() = get(Calendar.MONTH)
    private val Calendar.year get() = get(Calendar.YEAR)

    /** Sin tildes, mayúsculas ni espacios raros. */
    private fun String.simplified() = Normalizer.normalize(lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(ACCENTS, "").replace(SPACES, " ").trim()

    private companion object {
        /** El mes y el año pueden faltar, o estar a medio escribir. */
        val DATE = Regex("(\\d{1,2})/(\\d{0,2})(?:/(\\d{0,4}))?")
        val ACCENTS = Regex("\\p{Mn}")
        val SPACES = Regex("[\\s\\p{Z}]+")
        val DASHES = Regex("\\p{Pd}")
        val FILLERS = setOf("el", "la", "los", "de", "del", "en", "y", "dni", "vale", "vales")

        /** En el orden de [Calendar], que empieza en domingo. */
        val WEEKDAYS = listOf("domingo", "lunes", "martes", "miercoles", "jueves", "viernes", "sabado")
        val MONTHS = listOf(
            "enero", "febrero", "marzo", "abril", "mayo", "junio", "julio", "agosto", "setiembre",
            "octubre", "noviembre", "diciembre"
        )
    }
}
