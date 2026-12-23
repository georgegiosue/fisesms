package xyz.ggeorge.fisesms.agent

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import xyz.ggeorge.core.domain.Fise
import xyz.ggeorge.fisesms.FakeFiseDao
import xyz.ggeorge.fisesms.data.FiseRepository
import xyz.ggeorge.fisesms.data.entities.BalanceEntity
import xyz.ggeorge.fisesms.data.entities.FiseEntity
import xyz.ggeorge.fisesms.data.settings.AppSettings
import xyz.ggeorge.fisesms.agent.AgentTools.Companion.CHANGE_SETTING
import xyz.ggeorge.fisesms.agent.AgentTools.Companion.CHECK_BALANCE
import xyz.ggeorge.fisesms.agent.AgentTools.Companion.END
import xyz.ggeorge.fisesms.agent.AgentTools.Companion.FIND_COUPON
import xyz.ggeorge.fisesms.agent.AgentTools.Companion.NUMBER
import xyz.ggeorge.fisesms.agent.AgentTools.Companion.OPEN_SCREEN
import xyz.ggeorge.fisesms.agent.AgentTools.Companion.READ_BALANCE
import xyz.ggeorge.fisesms.agent.AgentTools.Companion.READ_HISTORY
import xyz.ggeorge.fisesms.agent.AgentTools.Companion.READ_PENDING
import xyz.ggeorge.fisesms.agent.AgentTools.Companion.READ_SETTINGS
import xyz.ggeorge.fisesms.agent.AgentTools.Companion.RESEND_COUPON
import xyz.ggeorge.fisesms.agent.AgentTools.Companion.SEARCH_HISTORY
import xyz.ggeorge.fisesms.agent.AgentTools.Companion.SEND_COUPON
import xyz.ggeorge.fisesms.agent.AgentTools.Companion.SET_CODE
import xyz.ggeorge.fisesms.agent.AgentTools.Companion.SET_DNI
import xyz.ggeorge.agent.VoiceCredential
import xyz.ggeorge.agent.VoiceToolResult

@OptIn(ExperimentalCoroutinesApi::class)
class AgentToolsTest {

    private val dao = FakeFiseDao()
    private val settings = MutableStateFlow(AppSettings())
    private val saved = mutableListOf<Pair<AgentSetting, String>>()
    private val requests = mutableListOf<AgentRequest>()
    private val sent get() = requests.filterIsInstance<AgentRequest.SendCoupon>()
    private var sims: Map<Int, Int>? = mapOf(1 to 7)
    private var sentAt = NOW
    private val repository = FiseRepository(dao) { sentAt }
    private val tools = AgentTools(
        repository, settings, { setting, value -> saved += setting to value },
        { sims }, { requests += it }, now = { NOW }
    )
    private val state get() = tools.state.value

    private suspend fun call(name: String, vararg args: Pair<String, String>) = tools.execute(name, mapOf(*args))
    private suspend fun setDni(number: String) = call(SET_DNI, NUMBER to number)
    private suspend fun setCode(number: String) = call(SET_CODE, NUMBER to number)
    private suspend fun change(setting: String, value: String) =
        call(CHANGE_SETTING, AgentTools.SETTING to setting, AgentTools.VALUE to value)

    @Test
    fun `la herramienta que envia no recibe numeros`() {
        assertEquals(14, tools.tools.map { it.name }.distinct().size)
        listOf(SEND_COUPON, RESEND_COUPON).forEach { name ->
            assertTrue(tools.tools.single { it.name == name }.parameters.isEmpty())
        }
    }

    @Test
    fun `todas las herramientas anunciadas existen`() = runTest {
        tools.tools.forEach {
            assertFalse(it.name, call(it.name).data["error"].orEmpty().startsWith("No existe"))
        }
    }

    @Test
    fun `envia por su cuenta en cuanto los dos numeros estan completos`() = runTest {
        assertEquals("Falta el DNI y el número del vale.", call(SEND_COUPON).data["error"])
        setDni(DNI)
        setCode("517146")
        assertEquals("Falta el número del vale.", call(SEND_COUPON).data["error"])
        assertTrue(sent.isEmpty())

        setCode(CODE)
        assertTrue(call(SEND_COUPON).isSuccess)
        assertEquals(listOf(AgentRequest.SendCoupon(state.coupon)), sent)
    }

    @Test
    fun `no envia un vale que ya se canjeo aqui`() = runTest {
        dao.upsert(FiseEntity(CODE, DNI, 20.0, processedTimestamp = (NOW / 1000).toString()))
        setDni(DNI)
        setCode(CODE)
        listOf(call(SEND_COUPON), call(FIND_COUPON, NUMBER to CODE)).forEach {
            assertEquals("sí", it.data["ya_canjeado"])
            assertEquals("S/ 20.00", it.data["monto"])
            assertTrue(it.data.getValue("fecha").startsWith("Hoy"))
        }
        assertTrue(sent.isEmpty())
    }

    @Test
    fun `no repite un vale sin respuesta salvo que el usuario insista`() = runTest {
        assertEquals("ninguno", call(READ_PENDING).data["sin_respuesta"])
        sentAt = NOW - 5 * 60_000
        repository.startWaitingFor(Fise.ToSend(DNI, CODE))
        setDni(DNI)
        setCode(CODE)
        val result = call(SEND_COUPON)
        assertFalse(result.isSuccess)
        assertTrue(result.data.getValue("error").contains("hace 5 minutos"))
        assertTrue(call(READ_PENDING).data.getValue("sin_respuesta").contains("05-05-25-517146-2"))
        assertTrue(sent.isEmpty())

        assertTrue(call(RESEND_COUPON).isSuccess)
        assertEquals(1, sent.size)
    }

    @Test
    fun `sabe que hay una duda entre dos vales`() = runTest {
        repository.startWaitingFor(Fise.ToSend(DNI, CODE))
        repository.startWaitingFor(Fise.ToSend(DNI, "0505255171463"))
        assertNull(call(READ_PENDING).data["aviso"])
        repository.saveReply("DOC.BENEF. O VALE ERRADO")
        assertTrue(call(READ_PENDING).data.getValue("aviso").contains("sin decir cuál"))
    }

    @Test
    fun `tras un corte sigue el hilo sin fiarse de los numeros transcritos`() {
        assertFalse(agentInstructions(AgentState()).contains("se cortó"))
        val resumed = agentInstructions(AgentState(DNI), recap = "Usuario: Registra un vale")
        assertTrue(resumed.contains("Usuario: Registra un vale"))
        assertTrue(resumed.contains("no tome de aquí ningún número"))
        assertTrue(resumed.contains(DNI))
    }

    @Test
    fun `mientras espera la respuesta no cambia nada ni envia otra vez`() = runTest {
        setDni(DNI)
        setCode(CODE)
        val result = call(SEND_COUPON)
        assertEquals(result, call(SEND_COUPON))
        assertEquals(result, setDni("27152816"))
        assertEquals(DNI, state.dni)
        assertEquals(1, sent.size)
    }

    @Test
    fun `si FISE responde enseguida, el resultado va en la misma respuesta`() = runTest {
        setDni(DNI)
        setCode(CODE)
        val sending = async { call(SEND_COUPON) }
        runCurrent()
        assertFalse(sending.isCompleted)
        // Mientras tanto las demás herramientas funcionan, y repetir el envío no espera ni envía.
        assertTrue(call(READ_PENDING).isSuccess)
        assertNull(call(SEND_COUPON).data["resultado"])
        assertTrue(tools.onCouponResolved(keepNumbers = false, "Ingresaron S/ 20.00"))
        assertEquals("Ingresaron S/ 20.00", sending.await().data["resultado"])
        assertEquals(1, sent.size)
    }

    @Test
    fun `si se cancela la espera, el resultado se cuenta aparte`() = runTest {
        setDni(DNI)
        setCode(CODE)
        val sending = async { call(SEND_COUPON) }
        runCurrent()
        sending.cancel()
        runCurrent()
        assertFalse(tools.onCouponResolved(keepNumbers = false, "listo"))
    }

    @Test
    fun `con el resultado queda listo para otro vale, o para corregir el mismo`() = runTest {
        setDni(DNI)
        setCode(CODE)
        call(SEND_COUPON)
        // La herramienta ya respondió: el resultado hay que contarlo aparte.
        assertFalse(tools.onCouponResolved(keepNumbers = true, "errado"))
        assertEquals(AgentState(DNI, CODE), state)

        setDni("27152816")
        call(SEND_COUPON)
        assertEquals(2, sent.size)
        tools.onCouponResolved(keepNumbers = false, "listo")
        assertEquals(AgentState(), state)
        // También en el formulario: con el código viejo se podrían mezclar dos vales.
        assertEquals(AgentRequest.FillForm("", ""), requests.last())
    }

    @Test
    fun `corrige un DNI y dice como leerlo`() = runTest {
        setDni("27152814")
        val result = setDni("27 15 28 16")

        assertEquals("27152816", state.dni)
        assertEquals(
            VoiceToolResult(
                true,
                mapOf("guardado" to "27152816", "como_leerlo" to "27 15 28 16", "falta" to "el número del vale")
            ),
            result
        )
        assertEquals(AgentRequest.FillForm("27152816", ""), requests.last())
    }

    @Test
    fun `rechaza un DNI de 7 o 9 digitos y conserva el anterior`() = runTest {
        setDni(DNI)
        listOf("2715281" to "7", "271528149" to "9").forEach { (number, digits) ->
            val result = setDni(number)
            assertFalse(result.isSuccess)
            assertEquals(digits, result.data["digitos_recibidos"])
            assertEquals(DNI, result.data["guardado"])
            assertEquals(DNI, state.dni)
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
        assertEquals(AgentState(), state)
    }

    @Test
    fun `acepta un vale con guiones`() = runTest {
        val result = setCode("05-05-25-517146–2")
        assertEquals(CODE, state.code)
        assertEquals("05-05-25-517146-2", result.data["como_leerlo"])
    }

    @Test
    fun `rechaza un vale de 6 digitos`() = runTest {
        val result = setCode("517146")
        assertFalse(result.isSuccess)
        assertEquals("6", result.data["digitos_recibidos"])
        assertEquals("", state.code)
    }

    @Test
    fun `lo que el usuario escribe a mano tambien cuenta, si esta completo`() = runTest {
        setDni(DNI)
        tools.onFormChange("27152816", CODE)
        assertEquals(AgentState("27152816", CODE), state)
        tools.onFormChange("2715281", CODE)
        assertEquals("Falta el DNI.", call(SEND_COUPON).data["error"])
    }

    @Test
    fun `repetir una llamada no cambia nada`() = runTest {
        assertEquals(setDni(DNI), setDni(DNI))
        assertEquals(setCode(CODE), setCode(CODE))
        assertEquals(AgentState(DNI, CODE), state)
    }

    @Test
    fun `lee el ultimo saldo sin gastar un SMS y consulta uno nuevo una sola vez`() = runTest {
        assertFalse(call(READ_BALANCE).isSuccess)
        dao.insertBalance(BalanceEntity(200.51, timestamp = NOW))
        val result = call(READ_BALANCE)
        assertEquals("S/ 200.51", result.data["saldo"])
        assertTrue(result.data.getValue("fecha").startsWith("Hoy"))
        assertEquals(listOf<AgentRequest>(AgentRequest.OpenScreen(AppScreen.PROCESS)), requests)

        call(CHECK_BALANCE)
        call(CHECK_BALANCE)
        assertEquals(1, requests.count { it == AgentRequest.CheckBalance })
    }

    @Test
    fun `resume el historial sin dar los DNI`() = runTest {
        dao.upsert(FiseEntity(CODE, DNI, 20.0, processedTimestamp = (NOW / 1000).toString()))
        dao.upsert(FiseEntity("0505255171463", DNI, 16.0, processedTimestamp = (NOW / 1000 - 5 * 86_400).toString()))
        val data = call(READ_HISTORY).data
        assertEquals("1", data["canjeados_hoy"])
        assertEquals("S/ 20.00", data["total_hoy"])
        assertEquals("0", data["canjeados_ayer"])
        assertEquals("2", data["canjeados_7_dias"])
        assertEquals("S/ 36.00", data["total_7_dias"])
        assertEquals("2", data["canjeados_en_total"])
        assertTrue(data.getValue("ultimos").contains("05-05-25-517146-2"))
        assertFalse(data.values.any { DNI in it })
        assertEquals("no consta en este teléfono", call(FIND_COUPON, NUMBER to "0505255171469").data["ya_canjeado"])
    }

    @Test
    fun `busca en el historial a la vista del usuario, sin dar los DNI`() = runTest {
        dao.upsert(FiseEntity(CODE, DNI, 20.0, processedTimestamp = (NOW / 1000).toString()))
        dao.upsert(FiseEntity("0505255171463", "10000002", 16.0, processedTimestamp = (NOW / 1000 - 86_400).toString()))
        suspend fun search(text: String) = call(SEARCH_HISTORY, AgentTools.SEARCH to text)

        val found = search(" $DNI hoy ")
        assertEquals(listOf<AgentRequest>(AgentRequest.SearchHistory("$DNI hoy")), requests)
        assertEquals("1", found.data["encontrados"])
        assertEquals("S/ 20.00", found.data["suman"])
        assertTrue(found.data.getValue("mas_recientes").contains("05-05-25-517146-2"))
        assertFalse(found.data.values.any { DNI in it })
        assertEquals("ninguno", search("99999999").data["mas_recientes"])

        // Si no se entendió, no puede decir que no hay vales.
        requests.clear()
        listOf("", "semana pasada", "12", "45/12").forEach { assertFalse(it, search(it).isSuccess) }
        assertTrue(requests.isEmpty())
    }

    @Test
    fun `cambia los ajustes con las mismas reglas que su pantalla`() = runTest {
        assertTrue(change("alias", "ah 02").isSuccess)
        assertTrue(change("numero_de_servicio", "55 555").isSuccess)
        assertTrue(change("mi_dni_o_ruc", "10271528149").isSuccess)
        assertTrue(change("saldo_tras_canje", "Sí").isSuccess)
        assertTrue(change("sim", "1").isSuccess)
        assertTrue(change("sim", "predeterminada").isSuccess)
        val expected = listOf(
            AgentSetting.ALIAS to "ah02",
            AgentSetting.SERVICE_NUMBER to "55555",
            AgentSetting.MY_DOCUMENT to "10271528149",
            AgentSetting.BALANCE_AFTER_REDEEM to "true",
            AgentSetting.SIM to "7",
            AgentSetting.SIM to "-1"
        )
        assertEquals(expected, saved)

        listOf(
            "alias" to "", "alias" to "demasiadolargo", "numero_de_servicio" to "5555x", "mi_dni_o_ruc" to "123",
            "saldo_tras_canje" to "quizá", "sim" to "2", "tema" to "oscuro"
        ).forEach { (setting, value) -> assertFalse("$setting=$value", change(setting, value).isSuccess) }
        sims = null
        assertTrue(change("sim", "1").data.getValue("error").contains("permiso"))
        assertEquals(expected, saved)
    }

    @Test
    fun `lee los ajustes`() = runTest {
        settings.value = AppSettings(alias = "ah09", simSubscriptionId = 7)
        val data = call(READ_SETTINGS).data
        assertEquals("ah09", data["alias"])
        assertEquals("1", data["sim"])
        assertEquals("no", data["saldo_tras_canje"])
    }

    @Test
    fun `abre pantallas y sale`() = runTest {
        assertFalse(call(OPEN_SCREEN, AgentTools.SCREEN to "banco").isSuccess)
        call(OPEN_SCREEN, AgentTools.SCREEN to "Historial")
        call(END)
        assertEquals(listOf(AgentRequest.OpenScreen(AppScreen.HISTORY), AgentRequest.End), requests)
    }

    @Test
    fun `una herramienta desconocida no rompe la conversacion`() = runTest {
        assertFalse(call("enviar_sms").isSuccess)
        assertEquals(AgentState(), state)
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
