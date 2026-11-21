package br.fabricaafiliados.autonomo

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class ContasGeminiDeviceTest {
    @Test fun cotaDeUmaContaNaoBloqueiaOutra() {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = c.getSharedPreferences("contas_gemini", Context.MODE_PRIVATE)
        val backup = prefs.all
        try {
            ContasGemini.salvar(c, "primeira.teste@example.com\nsegunda.teste@example.com")
            prefs.edit().putString("ativa", "primeira.teste@example.com").commit()
            CotaGemini.registrarLimite(c, "Tente novamente em 2 horas")
            assertNotNull(CotaGemini.bloqueadoAte(c))
            assertEquals("segunda.teste@example.com", ContasGemini.disponivel(c))
            prefs.edit().putString("ativa", "segunda.teste@example.com").commit()
            assertNull(CotaGemini.bloqueadoAte(c))
            CotaGemini.registrarLimite(c, "Tente novamente em 2 horas")
            assertNull(ContasGemini.disponivel(c))
            CotaGemini.limpar(c)
            prefs.edit().putString("ativa", "primeira.teste@example.com").commit()
            assertNotNull(CotaGemini.bloqueadoAte(c))
        } finally {
            for (email in listOf("primeira.teste@example.com", "segunda.teste@example.com")) {
                c.getSharedPreferences("geracao_video_conta_$email", Context.MODE_PRIVATE).edit().clear().commit()
            }
            prefs.edit().clear().apply { backup.forEach { (k,v) -> if (v is String) putString(k,v) } }.commit()
        }
    }
}
