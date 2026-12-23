package xyz.ggeorge.components

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import xyz.ggeorge.core.domain.Fise

/** Muestra el vale con guiones, como viene impreso (05-04-23-123456-1). El valor sigue siendo solo dígitos. */
object CouponCodeTransformation : VisualTransformation {

    override fun filter(text: AnnotatedString): TransformedText {
        val digits = text.text
        val active = Fise.ToSend.CODE_BREAKS.filter { it < digits.length }

        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int =
                offset + active.count { it < offset }

            override fun transformedToOriginal(offset: Int): Int =
                offset - active.withIndex().count { (index, position) -> position + index < offset }
        }
        return TransformedText(AnnotatedString(Fise.ToSend.formatCode(digits)), mapping)
    }
}
