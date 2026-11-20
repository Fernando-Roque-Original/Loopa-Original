package br.fabricaafiliados.autonomo

import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CotaGeminiDeviceTest {
    @Test fun persisteEsperaIndisponibilizaGeminiELiberaAoExpirar() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val nome = "teste-cota-${System.nanoTime()}"
        val c = object : ContextWrapper(base) {
            override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences(nome, mode)
        }
        try {
            val agora = System.currentTimeMillis()
            val motivo = "Você atingiu o limite de geração de vídeos. Tente novamente em 4 horas."
            val ate = CotaGemini.registrarLimite(c, motivo, agora)
            assertEquals(agora + 4 * 3_600_000L + 120_000L, ate)
            assertEquals(motivo, CotaGemini.motivo(c))
            assertEquals(ate, CotaGemini.bloqueadoAte(c, agora))
            assertTrue(OrdemGeracao.motivoIndisponivel(c, "gemini")!!.contains("Gemini no limite"))
            assertNull(CotaGemini.bloqueadoAte(c, ate))
            assertNull(CotaGemini.motivo(c))
            CotaGemini.registrarLimite(c, motivo, agora)
            CotaGemini.limpar(c)
            assertNull(CotaGemini.bloqueadoAte(c, agora))
        } finally { base.deleteSharedPreferences(nome) }
    }
}
