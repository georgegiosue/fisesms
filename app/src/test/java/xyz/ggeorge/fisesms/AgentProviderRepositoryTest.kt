package xyz.ggeorge.fisesms

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import xyz.ggeorge.agent.VoiceProvider
import xyz.ggeorge.fisesms.data.settings.AgentKeySource
import xyz.ggeorge.fisesms.data.settings.AgentProviderRepository
import xyz.ggeorge.fisesms.data.settings.SecretCipher

class AgentProviderRepositoryTest {

    @get:Rule
    val folder = TemporaryFolder()

    private var isBroken = false
    private val cipher = object : SecretCipher {
        override fun encrypt(text: String) = if (isBroken) error("sin almacén") else text.reversed()
        override fun decrypt(secret: String) = if (isBroken) error("llave perdida") else secret.reversed()
    }
    private val file by lazy { File(folder.root, "agente.preferences_pb") }
    private val store by lazy { PreferenceDataStoreFactory.create { file } }
    private val uno = VoiceProvider("uno", "Uno", "")
    private val dos = VoiceProvider("dos", "Dos", "")

    private fun repository(builtIn: String = "") =
        AgentProviderRepository(store, cipher, listOf(uno, dos), mapOf("uno" to builtIn))

    private suspend fun AgentProviderRepository.selected() = options.first().single { it.isSelected }

    @Test
    fun `cada proveedor guarda su clave y se puede cambiar de uno a otro`() = runBlocking {
        val providers = repository()
        assertEquals(uno, providers.selected().provider)
        assertEquals(AgentKeySource.NONE, providers.selected().key)

        providers.select("uno", "clave-uno")
        providers.select("dos", "  clave-dos\n")
        assertEquals(dos, providers.selected().provider)
        assertEquals("clave-dos", providers.key("dos"))

        providers.select("uno")
        assertEquals(uno, providers.selected().provider)
        assertEquals("clave-uno", providers.key("uno"))
        assertFalse(file.readText().contains("clave-"))
    }

    @Test
    fun `la clave del usuario manda sobre la de prueba y se puede quitar`() = runBlocking {
        val providers = repository(builtIn = "de-prueba")
        assertEquals(AgentKeySource.BUILT_IN, providers.selected().key)
        providers.select("uno", "mia")
        assertEquals("mia", providers.key("uno"))
        assertEquals(AgentKeySource.SAVED, providers.selected().key)
        providers.select("uno", "")
        assertEquals("de-prueba", providers.key("uno"))
        assertNull(providers.key("dos"))
    }

    @Test
    fun `sin cifrado no se guarda, y una clave ilegible es como no tenerla`() = runBlocking {
        val providers = repository()
        providers.select("uno", "mia")
        isBroken = true
        assertNull(providers.key("uno"))
        assertEquals(AgentKeySource.NONE, providers.selected().key)
        assertFalse(providers.select("dos", "otra"))
        assertTrue(providers.options.first().first().isSelected)
    }
}
