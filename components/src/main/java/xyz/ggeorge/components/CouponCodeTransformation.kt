package xyz.ggeorge.components

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation

/** Muestra el vale con guiones, como viene impreso (05-04-23-123456-1). El valor sigue siendo solo dígitos. */
object CouponCodeTransformation : VisualTransformation {

    /** Posiciones de los dígitos que llevan un guion delante. */
    private val breaks = listOf(2, 4, 6, 12)

    override fun filter(text: AnnotatedString): TransformedText {
        val digits = text.text
        val active = breaks.filter { it < digits.length }

        val formatted = buildString {
            digits.forEachIndexed { index, char ->
                if (index in active) append('-')
                append(char)
            }
        }

        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int =
                offset + active.count { it < offset }

            override fun transformedToOriginal(offset: Int): Int =
                offset - active.withIndex().count { (index, position) -> position + index < offset }
        }
        return TransformedText(AnnotatedString(formatted), mapping)
    }
}
