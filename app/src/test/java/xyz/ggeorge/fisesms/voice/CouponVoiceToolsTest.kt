package xyz.ggeorge.fisesms.voice

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.ggeorge.fisesms.FakeFiseDao
import xyz.ggeorge.fisesms.data.FiseRepository
import xyz.ggeorge.fisesms.data.entities.BalanceEntity
import xyz.ggeorge.fisesms.data.entities.FiseEntity
import xyz.ggeorge.fisesms.voice.CouponVoiceTools.Companion.NUMBER
import xyz.ggeorge.fisesms.voice.CouponVoiceTools.Companion.READ_BALANCE
import xyz.ggeorge.fisesms.voice.CouponVoiceTools.Companion.REQUEST_CONFIRMATION
import xyz.ggeorge.fisesms.voice.CouponVoiceTools.Companion.SET_CODE
import xyz.ggeorge.fisesms.voice.CouponVoiceTools.Companion.SET_DNI

class CouponVoiceToolsTest {

    private val dao = FakeFiseDao()
    private val tools = CouponVoiceTools(FiseRepository(dao), now = { NOW })
    private val draft get() = tools.draft.value

    private suspend fun setDni(number: String) = tools.execute(SET_DNI, mapOf(NUMBER to number))
    private suspend fun setCode(number: String) = tools.execute(SET_CODE, mapOf(NUMBER to number))
    private suspend fun requestConfirmation() = tools.execute(REQUEST_CONFIRMATION, emptyMap())

    private suspend fun confirm() {
        setDni(DNI)
        setCode(CODE)
        requestConfirmation()
        assertTrue(draft.isConfirming)
    }

    @Test
    fun `solo ofrece las cuatro herramientas y ninguna envia`() {
        assertEquals(
            listOf("fijar_dni", "fijar_vale", "solicitar_confirmacion", "leer_ultimo_saldo"),
            tools.tools.map { it.name }
        )
    }

    @Test
    fun `corrige un DNI y dice como leerlo`() = runTest {
        setDni("27152814")
        val result = setDni("27 15 28 16")

        assertEquals("27152816", draft.dni)
        assertEquals(
            VoiceToolResult(true, mapOf("guardado" to "27152816", "como_leerlo" to "27 15 28 16")),
            result
        )
    }

    @Test
    fun `rechaza un DNI de 7 o 9 digitos y conserva el anterior`() = runTest {
        setDni(DNI)
        listOf("2715281" to "7", "271528149" to "9").forEach { (number, digits) ->
            val result = setDni(number)
            assertFalse(result.isSuccess)
            assertEquals(digits, result.data["digitos_recibidos"])
            assertEquals(DNI, result.data["guardado"])
            assertEquals(DNI, draft.dni)
        }
    }

    @Test
    fun `rechaza lo que no son digitos o no llega`() = runTest {
        assertFalse(setDni("2715281O").isSuccess)
        // Ocho dígitos, pero con algo que no se entendió en medio.
        assertFalse(setDni("2715x2814").isSuccess)
        val missing = tools.execute(SET_DNI, emptyMap())
        assertEquals("0", missing.data["digitos_recibidos"])
        assertNull(missing.data["guardado"])
        assertEquals(CouponDraft(), draft)
    }

    @Test
    fun `acepta un vale con guiones`() = runTest {
        val result = setCode("05-05-25-517146–2")
        assertEquals(CODE, draft.code)
        assertEquals("05-05-25-517146-2", result.data["como_leerlo"])
    }

    @Test
    fun `rechaza un vale de 6 digitos`() = runTest {
        val result = setCode("517146")
        assertFalse(result.isSuccess)
        assertEquals("6", result.data["digitos_recibidos"])
        assertEquals("", draft.code)
    }

    @Test
    fun `no confirma mientras falte un dato`() = runTest {
        assertEquals("Falta el DNI y el número del vale.", requestConfirmation().data["error"])
        setDni(DNI)
        assertEquals("Falta el número del vale.", requestConfirmation().data["error"])
        assertFalse(draft.isConfirming)
    }

    @Test
    fun `un vale ya canjeado aqui no muestra la confirmacion`() = runTest {
        dao.upsert(FiseEntity(CODE, DNI, 20.0, processedTimestamp = (NOW / 1000).toString()))
        setDni(DNI)
        setCode(CODE)
        val result = requestConfirmation()

        assertFalse(result.isSuccess)
        assertEquals("sí", result.data["ya_canjeado"])
        assertEquals("S/ 20.00", result.data["monto"])
        assertTrue(result.data.getValue("fecha").startsWith("Hoy"))
        assertFalse(draft.isConfirming)
    }

    @Test
    fun `cambiar un dato retira la confirmacion`() = runTest {
        confirm()
        setDni("27152816")
        assertEquals(CouponDraft("27152816", CODE), draft)

        requestConfirmation()
        setCode("0505255171463")
        assertEquals(CouponDraft("27152816", "0505255171463"), draft)
    }

    @Test
    fun `una correccion que no se entendio tambien retira la confirmacion`() = runTest {
        confirm()
        setDni("2715281")
        assertEquals(CouponDraft(DNI, CODE), draft)
    }

    @Test
    fun `corregir desde la pantalla conserva los numeros`() = runTest {
        confirm()
        tools.dismissConfirmation()
        assertEquals(CouponDraft(DNI, CODE), draft)
    }

    @Test
    fun `repetir una llamada no cambia nada`() = runTest {
        assertEquals(setDni(DNI), setDni(DNI))
        assertEquals(setCode(CODE), setCode(CODE))
        assertEquals(requestConfirmation(), requestConfirmation())
        setDni(DNI)
        setCode(CODE)
        assertEquals(CouponDraft(DNI, CODE, isConfirming = true), draft)
    }

    @Test
    fun `lee el ultimo saldo con su fecha`() = runTest {
        assertFalse(tools.execute(READ_BALANCE, emptyMap()).isSuccess)

        dao.insertBalance(BalanceEntity(200.51, timestamp = NOW))
        val result = tools.execute(READ_BALANCE, emptyMap())
        assertEquals("S/ 200.51", result.data["saldo"])
        assertTrue(result.data.getValue("fecha").startsWith("Hoy"))
    }

    @Test
    fun `una herramienta desconocida no rompe la conversacion`() = runTest {
        assertFalse(tools.execute("enviar_sms", emptyMap()).isSuccess)
        assertEquals(CouponDraft(), draft)
    }

    @Test
    fun `la credencial no sale en los logs`() {
        listOf(VoiceCredential.ApiKey("secreta"), VoiceCredential.TemporaryToken("secreta")).forEach {
            assertFalse("$it".contains("secreta"))
        }
    }

    private companion object {
        const val DNI = "27152814"
        const val CODE = "0505255171462"
        const val NOW = 1_766_500_000_000L
    }
}
