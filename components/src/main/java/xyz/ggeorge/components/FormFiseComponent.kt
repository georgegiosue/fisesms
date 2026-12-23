package xyz.ggeorge.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import xyz.ggeorge.core.domain.Fise

/** @param guide la bolita con la que el agente señala lo que escribe. */
@Composable
fun FormFiseComponent(
    dni: String,
    code: String,
    onDniChange: (String) -> Unit,
    onCodeChange: (String) -> Unit,
    submitLabel: String,
    canSubmit: Boolean,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier,
    guide: FormGuide? = null
) {
    val focusManager = LocalFocusManager.current

    Column(modifier = modifier) {
        Text(
            text = "Datos",
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp
        )

        DigitsField(
            value = dni,
            onValueChange = onDniChange,
            label = "DNI",
            hint = "DNI del beneficiario",
            length = Fise.ToSend.DNI_LENGTH,
            imeAction = ImeAction.Next,
            guide = guide,
            guideField = GuideField.DNI
        )

        Spacer(modifier = Modifier.height(8.dp))

        DigitsField(
            value = code,
            onValueChange = onCodeChange,
            label = "Vale",
            hint = "Ejemplo: 05-04-23-123456-1",
            length = Fise.ToSend.CODE_LENGTH,
            imeAction = ImeAction.Done,
            guide = guide,
            guideField = GuideField.CODE,
            visualTransformation = CouponCodeTransformation
        )

        Spacer(modifier = Modifier.height(16.dp))

        Button(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            contentPadding = PaddingValues(vertical = 16.dp),
            enabled = canSubmit,
            onClick = {
                // Al quitar el foco también se cierra el teclado.
                focusManager.clearFocus()
                onSubmit()
            }
        ) {
            ButtonLabel(submitLabel)
        }
    }
}

@Composable
private fun DigitsField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    hint: String,
    length: Int,
    imeAction: ImeAction,
    guide: FormGuide?,
    guideField: GuideField,
    visualTransformation: VisualTransformation = VisualTransformation.None
) {
    val textStyle = LocalTextStyle.current.copy(fontSize = 20.sp, fontWeight = FontWeight.Medium)
    var field by remember { mutableStateOf(Rect.Zero) }
    var clearButton by remember { mutableStateOf(Rect.Zero) }
    val writing = guide?.writing(guideField)
    if (writing != null) ReportDigits(guide, guideField, value, visualTransformation, textStyle, field, clearButton)

    OutlinedTextField(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { field = Rect(it.positionInWindow(), it.size.toSize()) },
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = textStyle,
        shape = RoundedCornerShape(16.dp),
        label = { Text(label) },
        supportingText = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(hint, fontSize = 14.sp, modifier = Modifier.weight(1f))
                Text("${value.length}/$length", fontSize = 14.sp, maxLines = 1, softWrap = false)
            }
        },
        trailingIcon = {
            if (value.isNotEmpty()) {
                IconButton(
                    onClick = { onValueChange("") },
                    modifier = Modifier.onGloballyPositioned {
                        clearButton = Rect(it.positionInWindow(), it.size.toSize())
                    }
                ) {
                    Icon(
                        imageVector = Icons.Filled.Clear,
                        contentDescription = "Borrar $label"
                    )
                }
            }
        },
        visualTransformation = if (writing == null) visualTransformation
        else RevealTransformation(visualTransformation, writing.shown),
        keyboardOptions = KeyboardOptions(
            imeAction = imeAction,
            keyboardType = KeyboardType.Number
        )
    )
}

/**
 * Le dice a [guide] dónde cae cada dígito. El campo no lo cuenta, así que se mide el mismo texto con
 * la misma letra; el botón de borrar está centrado con él y marca su altura.
 */
@Composable
private fun ReportDigits(
    guide: FormGuide,
    guideField: GuideField,
    value: String,
    visualTransformation: VisualTransformation,
    textStyle: TextStyle,
    field: Rect,
    clearButton: Rect
) {
    val measurer = rememberTextMeasurer()
    val carets = remember(value, textStyle, measurer) {
        val shown = visualTransformation.filter(AnnotatedString(value))
        val layout = measurer.measure(shown.text, textStyle, softWrap = false, maxLines = 1)
        List(value.length + 1) {
            layout.getHorizontalPosition(shown.offsetMapping.originalToTransformed(it), usePrimaryDirection = true)
        }
    }
    // Va un poco por delante: encima de un dígito no dejaría leerlo.
    val padding = with(LocalDensity.current) { (TextFieldPadding + GuideRadius + 2.dp).toPx() }
    if (field != Rect.Zero && clearButton != Rect.Zero) SideEffect {
        guide.place(guideField, DigitPlaces(field.left + padding, clearButton.left, clearButton.center.y, carets))
    }
    DisposableEffect(guide, guideField) { onDispose { guide.forget(guideField) } }
}

/** El margen con el que Material dibuja el texto de un campo. */
private val TextFieldPadding = 16.dp
