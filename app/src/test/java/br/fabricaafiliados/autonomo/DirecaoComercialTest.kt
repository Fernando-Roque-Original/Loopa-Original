package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class DirecaoComercialTest {
    @Test fun roupaPriorizaStoryboardSemSubstituirMetodoEscolhido() {
        for (titulo in listOf("Vestido feminino", "Camiseta masculina", "Calça de moletom", "Macacão longo")) {
            assertEquals(listOf("storyboard"), DirecaoComercial.ordem(titulo, null, true, listOf("gemini", "flow", "local")))
            assertEquals(listOf("storyboard"), DirecaoComercial.ordem(titulo, "padrao", true, listOf("gemini")))
            assertEquals(listOf("local"), DirecaoComercial.ordem(titulo, "local", true, listOf("local")))
            assertEquals(listOf("gemini"), DirecaoComercial.ordem(titulo, null, false, listOf("gemini")))
        }
        for (titulo in listOf("Cabide para vestidos", "Organizador de camisetas", "Garrafa de inox")) {
            assertFalse(DirecaoComercial.roupa(titulo))
        }
    }
    @Test fun roupaNoPadraoGeralNaoSolicitaModeloMesmoComStoryboardGlobal() {
        assertTrue(DirecaoComercial.personalizarRoupa("Vestido feminino", "storyboard", true))
        assertFalse(DirecaoComercial.personalizarRoupa("Vestido feminino", "storyboard", false))
        assertFalse(DirecaoComercial.personalizarRoupa("Vestido feminino", "gemini", true))
        assertFalse(DirecaoComercial.personalizarRoupa("Cabide para vestido", "storyboard", true))
        assertEquals(listOf("gemini", "flow", "local"), DirecaoComercial.ordem("Vestido feminino", null, false,
            listOf("gemini", "flow", "local")))
    }
    @Test fun opcoesDeIdentificacaoSaoIndependentesEDesligadaNaoTemJanela() {
        assertEquals("0", DirecaoComercial.janelaFoto(FotoIdentificacao.DESLIGADA))
        assertEquals(FotoIdentificacao.FIXA, FotoIdentificacao.de(null))
        assertEquals(FotoIdentificacao.FINAL, FotoIdentificacao.de("FINAL"))
        assertTrue(DirecaoComercial.janelaFoto(FotoIdentificacao.TRANSICOES_FINAL).contains(DirecaoComercial.janelaFoto(FotoIdentificacao.FINAL)))
        assertFalse(DirecaoComercial.janelaFoto(FotoIdentificacao.TRANSICOES).contains("between(t,7,"))
    }
    @Test fun vozRepetidaOuConviteForaDoFinalSaoRecusados() {
        val fala = "Organizador pra separar os talheres? São dois compartimentos para manter cada tipo no seu lugar. Clica no carrinho."
        fun auditar(texto: String) = AuditoriaVozGemini.auditar(TranscricaoWhisper(texto, "pt", 8.0, emptyList()), fala)
        assertTrue(auditar(fala).aprovado)
        assertFalse(auditar("$fala Clica no carrinho.").aprovado)
        assertFalse(auditar("$fala Clica, no carrinho!").aprovado)
        assertFalse(auditar("$fala Aproveita agora.").aprovado)
        assertFalse(auditar("No seu lugar cada tipo para manter dois compartimentos são talheres os separar pra organizador. Clica no carrinho.").aprovado)
        assertFalse(auditar("Organizador pra separar os talheres? Organizador pra separar os talheres? São dois compartimentos para manter cada tipo no seu lugar. Clica no carrinho.").aprovado)
    }
    @Test fun roteiroNaoAceitaConviteDuplicadoMesmoComTresCenasValidas() {
        val cenas = listOf(CenaNarracao("Organizador pra separar os talheres?"),
            CenaNarracao("São dois compartimentos para cada tipo. Clica no carrinho."), CenaNarracao("Clica no carrinho."))
        assertThrows(IllegalArgumentException::class.java) { RoteiroUgc.validar(ConteudoUgc(cenas.joinToString(" ") { it.texto }, "Organizador #casa #cozinha", "POV", cenas = cenas)) }
    }
    @Test fun excecaoDeModeloSobreviveAoPacoteERetomada() {
        val p = PacoteFlow(1, 123, listOf("pedido salvo"), motor = "storyboard",
            storyboard = PlanoStoryboard(GeradorStoryboard.FLOW, GeradorStoryboard.GEMINI), roupaComModelo = true)
        assertEquals(p, FlowRepositorio.decodificar(1, FlowRepositorio.codificar(p)))
    }
    @Test fun legendaInternaOpcionalAcompanhaOAjusteDaCadencia() {
        val cues = listOf(CueLegenda(110, 220, "Um detalhe"), CueLegenda(770, 990, "Clica no carrinho"))
        val ajustados = LegendasAss.ajustarTempo(cues, 1.1)
        assertEquals(listOf(100, 700), ajustados.map { it.inicioCent })
        assertEquals(listOf(200, 900), ajustados.map { it.fimCent })
        assertEquals(cues.map { it.texto }, ajustados.map { it.texto })
    }

}
