package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class MetodoGeracaoTest {
    @Test fun padraoSegueOrdemMasEscolhaEspecificaFicaIsolada() {
        val ordem = listOf("flow", "gemini", "local")
        assertEquals(ordem, MetodoGeracao.ordem("padrao", ordem))
        assertEquals(ordem, MetodoGeracao.ordem(null, ordem))
        for (motor in OrdemGeracao.motores) assertEquals(listOf(motor), MetodoGeracao.ordem(motor, ordem))
    }
    @Test(expected = IllegalArgumentException::class) fun rejeitaMetodoDesconhecido() {
        MetodoGeracao.especifico("outro")
    }
    @Test fun metodoEspecificoNaoViraMontagemAposSegundaReprovacao() {
        val parecer = ParecerVideoProduto(false, "Produto divergente.")
        assertEquals(AcaoRevisaoVisual.REPETIR, RevisaoVisual.decidir(parecer, emptyList(), true))
        assertEquals(AcaoRevisaoVisual.PARAR, RevisaoVisual.decidir(parecer, listOf("Primeira falha"), true))
        assertEquals(AcaoRevisaoVisual.LOCAL, RevisaoVisual.decidir(parecer, listOf("Primeira falha"), false))
    }
    @Test fun metodosDesativadosSaemDasOpcoesEDaOrdemPadrao() {
        val desat = setOf("flow")
        assertEquals(listOf("padrao", "gemini", "local"), MetodoGeracao.opcoesAtivas(desat))
        assertEquals(listOf("gemini", "local"), MetodoGeracao.ordem("padrao", listOf("gemini", "local"), desat))
        assertEquals(listOf("local", "gemini"), MetodoGeracao.ordem(null, listOf("local", "flow", "gemini"), desat))
    }
}
