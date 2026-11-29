package br.fabricaafiliados.autonomo

import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class GeminiPacoteDeviceTest {
    @Test fun geminiUsaUmClipeDeDezSegundosEFlowMantemDuasCenas() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(base.cacheDir, "teste-gemini-${System.nanoTime()}").apply { mkdirs() }
        val prefs = "teste-gemini-${System.nanoTime()}"
        val c = object : ContextWrapper(base) {
            override fun getFilesDir() = dir
            override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences(prefs, mode)
        }
        try {
            val conteudo = ConteudoUgc("roteiro", "legenda", "Hands using the product")
            FlowRepositorio.escolherMotor(c, "gemini")
            val gemini = FlowRepositorio.preparar(c, 1, "Capa", conteudo)
            assertTrue(gemini.vozNoGemini)
            assertTrue(gemini.prompts.single().contains("AUDIO REQUIRED"))
            assertEquals(1, gemini.prompts.size)
            assertTrue(gemini.prompts.single().contains("10-second"))
            assertTrue(gemini.prompts.single().contains("9:16"))
            assertFalse(gemini.prompts.single().contains("8-second"))
            assertEquals(gemini, FlowRepositorio.carregar(c, 1))
            assertEquals(1, FlowAutoStore.iniciar(c, gemini).cenas.size)
            // Pacotes antigos pediam vídeo mudo: ausência do campo mantém a voz local.
            val arquivo = File(dir, "flow/1/pacote.json")
            val antigo = org.json.JSONObject(arquivo.readText()).apply { remove("voz_no_gemini") }
            arquivo.writeText(antigo.toString())
            assertFalse(FlowRepositorio.carregar(c, 1)!!.vozNoGemini)
            FlowRepositorio.escolherMotor(c, "flow")
            val flow = FlowRepositorio.preparar(c, 2, "Capa", conteudo, forcarModoComercial = false)
            assertFalse(flow.vozNoGemini)
            assertTrue(flow.referenciasMultiplas)
            assertEquals(flow, FlowRepositorio.carregar(c, 2))
            val arquivoFlow = File(dir, "flow/2/pacote.json")
            arquivoFlow.writeText(org.json.JSONObject(arquivoFlow.readText()).apply { remove("referencias_multiplas") }.toString())
            assertFalse(FlowRepositorio.carregar(c, 2)!!.referenciasMultiplas)
            assertTrue(flow.prompts.all { it.contains("Silent video") })
            assertEquals(2, flow.prompts.size)
            assertEquals("flow", FlowRepositorio.carregar(c, 2)!!.motor)
            FlowRepositorio.escolherMotor(c, "local")
            assertFalse(FlowRepositorio.usarFlow(c))
        } finally { dir.deleteRecursively(); base.deleteSharedPreferences(prefs) }
    }
}
