package xyz.ggeorge.components

import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp

/** Texto de un botón, siempre en una línea: con letra muy grande se ajusta en vez de partirse. */
@Composable
fun ButtonLabel(text: String, maxSize: Int = 20) {
    BasicText(
        text = text,
        maxLines = 1,
        softWrap = false,
        autoSize = TextAutoSize.StepBased(minFontSize = 11.sp, maxFontSize = maxSize.sp),
        style = TextStyle(
            color = LocalContentColor.current,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
    )
}
