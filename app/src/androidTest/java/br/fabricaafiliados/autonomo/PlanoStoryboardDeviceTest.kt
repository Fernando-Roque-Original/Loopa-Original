package br.fabricaafiliados.autonomo

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class PlanoStoryboardDeviceTest {
    @Test fun pacoteCongelaCombinacaoEAudioMesmoAposAlteracaoDoPainel() {
        // Namespace e pasta exclusivos: não altera configurações nem produções reais.
        val alvo = InstrumentationRegistry.getInstrumentation().targetContext
        val pasta = File(alvo.cacheDir, "teste-storyboard-pacotes").apply { mkdirs() }
        val c = object : android.content.ContextWrapper(alvo) {
            override fun getFilesDir() = pasta
            override fun getSharedPreferences(nome: String, modo: Int) = alvo.getSharedPreferences("teste_storyboard_$nome", modo)
        }
        val id = 987654321L
        try {
            for (plano in PlanoStoryboard.combinacoes) {
                PlanoStoryboard.salvar(c, plano)
                val p = FlowRepositorio.preparar(c, id, "Produto", ConteudoUgc("Conheça este produto. Confira já!", "Confira já!", "Clean studio", "Voz clara"),
                    OrdemGeracao.MOTOR_STORYBOARD, listOf(OrdemGeracao.MOTOR_STORYBOARD))
                PlanoStoryboard.salvar(c, PlanoStoryboard.combinacoes.first { it != plano })
                val recarregado = requireNotNull(FlowRepositorio.carregar(c, id))
                assertEquals(p, recarregado)
                assertEquals(plano, recarregado.storyboard)
                assertEquals(plano.video == GeradorStoryboard.GEMINI, recarregado.vozNoGemini)
                assertEquals(1, recarregado.prompts.size)
                assertTrue(recarregado.promptStoryboard.contains("2"))
            }
        } finally {
            pasta.deleteRecursively()
            c.getSharedPreferences("storyboard", 0).edit().clear().commit()
        }
    }
}
