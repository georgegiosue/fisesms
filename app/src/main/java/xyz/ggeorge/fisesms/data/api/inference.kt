package xyz.ggeorge.fisesms.data.api

import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import java.io.File
import java.io.IOException

data class CouponReading(val dni: String, val code: String)

/** Envía la foto del vale al servidor y devuelve los textos que reconoció. */
@Deprecated("El modelo que lee los vales ya no se mantiene. Se conserva en Configuración avanzada.")
suspend fun readCouponFromImage(image: File): CouponReading {
    val body = image.asRequestBody("image/jpeg".toMediaTypeOrNull())
    val part = MultipartBody.Part.createFormData("file", image.name, body)

    val response = RetrofitClient.instance.uploadImage(part)
    val content = response.body()
    if (!response.isSuccessful || content == null) {
        throw IOException("Respuesta ${response.code()} del servidor de lectura")
    }
    return CouponReading(dni = content.dni.number, code = content.coupon.code)
}
