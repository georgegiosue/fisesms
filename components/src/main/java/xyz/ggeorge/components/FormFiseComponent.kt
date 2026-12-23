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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import xyz.ggeorge.core.domain.Fise

@Composable
fun FormFiseComponent(
    dni: String,
    code: String,
    onDniChange: (String) -> Unit,
    onCodeChange: (String) -> Unit,
    submitLabel: String,
    canSubmit: Boolean,
    onSubmit: () -> Unit,
    modifier: Modifier = Modifier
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
            imeAction = ImeAction.Next
        )

        Spacer(modifier = Modifier.height(8.dp))

        DigitsField(
            value = code,
            onValueChange = onCodeChange,
            label = "Vale",
            hint = "Ejemplo: 05-04-23-123456-1",
            length = Fise.ToSend.CODE_LENGTH,
            imeAction = ImeAction.Done,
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
            Text(
                text = submitLabel,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp
            )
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
    visualTransformation: VisualTransformation = VisualTransformation.None
) {
    OutlinedTextField(
        modifier = Modifier.fillMaxWidth(),
        value = value,
        onValueChange = onValueChange,
        singleLine = true,
        textStyle = LocalTextStyle.current.copy(fontSize = 20.sp, fontWeight = FontWeight.Medium),
        shape = RoundedCornerShape(16.dp),
        label = { Text(label) },
        supportingText = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(hint, fontSize = 14.sp)
                Text("${value.length}/$length", fontSize = 14.sp)
            }
        },
        trailingIcon = {
            if (value.isNotEmpty()) {
                IconButton(onClick = { onValueChange("") }) {
                    Icon(
                        imageVector = Icons.Filled.Clear,
                        contentDescription = "Borrar $label"
                    )
                }
            }
        },
        visualTransformation = visualTransformation,
        keyboardOptions = KeyboardOptions(
            imeAction = imeAction,
            keyboardType = KeyboardType.Number
        )
    )
}
