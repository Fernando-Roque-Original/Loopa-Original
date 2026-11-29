package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class StoryboardUgcTest {
    private val cenas = listOf(
        CenaNarracao("Organizador pra separar os talheres?", "curioso"),
        CenaNarracao("São dois compartimentos pra manter cada tipo no seu lugar na gaveta.", "precisao"),
        CenaNarracao("Clica no carrinho.", "conclusao"),
    )
    private val roteiro = cenas.joinToString(" ") { it.texto }

    @Test fun falaExataEClimasOrientamImagemEVideoEmTodosOsGeradores() {
        val pedidos = listOf(PromptFlow.storyboardComercial("Organizador", "Reference", roteiro, cenas)) +
            GeradorStoryboard.entries.map { PromptFlow.videoStoryboard("Organizador", "Reference", roteiro, "Voz PT-BR", it, cenas) }
        pedidos.forEach { p ->
            cenas.forEach { assertTrue(p.contains(it.texto)); assertTrue(p.contains(it.clima!!)) }
            for (papel in listOf("1-2 HOOK", "3-5 DETAIL", "6 CLOSING")) assertTrue(p.contains(papel))
            assertTrue(p.contains("Photos remain the sole visual evidence"))
            assertTrue(p.contains("Never draw this narration"))
        }
        val silencioso = pedidos.last()
        assertTrue(silencioso.contains("Silent commercial video"))
        assertFalse(silencioso.contains("AUDIO REQUIRED"))
    }

    @Test fun recusaCenaQueOmiteOuAcrescentaPalavrasAoRoteiro() {
        assertThrows(IllegalArgumentException::class.java) {
            PromptFlow.storyboardComercial("Organizador", "Reference", roteiro, cenas.dropLast(1))
        }
        assertThrows(IllegalArgumentException::class.java) {
            PromptFlow.videoStoryboard("Organizador", "Reference", roteiro, "Voz PT-BR", GeradorStoryboard.FLOW,
                cenas.dropLast(1) + CenaNarracao("Outro encerramento."))
        }
    }

    @Test fun roteiroAntigoSemMetadadosTambemEntraComoContextoSemInventarFala() {
        val antigo = "Veja o organizador. Confira os detalhes. Clica no carrinho laranja aqui embaixo."
        val contexto = StoryboardUgc.contexto(antigo)
        PlanoNarracao.resolver(antigo).forEach { assertTrue(contexto.contains(it.texto)) }
        assertEquals("", StoryboardUgc.contexto(""))
        assertTrue(StoryboardUgc.contexto("Confira este organizador.").contains("legacy narration"))
    }
}
