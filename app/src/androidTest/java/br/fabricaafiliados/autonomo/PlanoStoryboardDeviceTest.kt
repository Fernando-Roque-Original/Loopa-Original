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

    @Test fun tresTrechosAprovadosChegamAImagemEVideoEPersistemNaRetomada() {
        val alvo = InstrumentationRegistry.getInstrumentation().targetContext
        val pasta = File(alvo.cacheDir, "teste-storyboard-ugc-${System.nanoTime()}").apply { mkdirs() }
        val prefixo = "teste_storyboard_ugc_${System.nanoTime()}_"
        val c = object : android.content.ContextWrapper(alvo) {
            override fun getFilesDir() = pasta
            override fun getSharedPreferences(nome: String, modo: Int) = alvo.getSharedPreferences(prefixo + nome, modo)
        }
        val cenas = listOf(CenaNarracao("Organizador pra separar os talheres?", "curioso"),
            CenaNarracao("São dois compartimentos pra manter cada tipo no seu lugar na gaveta.", "precisao"),
            CenaNarracao("Clica no carrinho.", "conclusao"))
        val roteiro = cenas.joinToString(" ") { it.texto }
        val conteudo = ConteudoUgc(roteiro, "Organizador de talheres #cozinha #organizacao", "Use the reference", cenas = cenas)
        try {
            for ((i, plano) in PlanoStoryboard.combinacoes.withIndex()) {
                val id = 987654330L + i
                NarracaoRepositorio.salvar(c, id, roteiro, cenas)
                // Simula retomada: ConteudoUgc sem cenas precisa recuperar o arquivo do mesmo roteiro.
                val pacote = FlowRepositorio.preparar(c, id, "Organizador", conteudo.copy(cenas = emptyList()),
                    OrdemGeracao.MOTOR_STORYBOARD, listOf(OrdemGeracao.MOTOR_STORYBOARD), planoStoryboard = plano)
                val salvo = requireNotNull(FlowRepositorio.carregar(c, id))
                assertEquals(pacote, salvo)
                for (pedido in listOf(salvo.promptStoryboard, salvo.prompts.single())) {
                    cenas.forEach { assertTrue(pedido.contains(it.texto)); assertTrue(pedido.contains(it.clima!!)) }
                    assertTrue(pedido.contains("1-2 HOOK"))
                    assertTrue(pedido.contains("3-5 DETAIL"))
                    assertTrue(pedido.contains("6 CLOSING"))
                }
                assertEquals(plano.video == GeradorStoryboard.GEMINI, salvo.vozNoGemini)
            }
            println("STORYBOARD_UGC_OK quatroCombinacoes falaEClimasPersistidos retomadaSemCenas")
        } finally {
            pasta.deleteRecursively()
            alvo.deleteSharedPreferences(prefixo + "storyboard")
            alvo.deleteSharedPreferences(prefixo + "geracao_video")
            alvo.deleteSharedPreferences(prefixo + "configuracoes")
        }
    }
}
