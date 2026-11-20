package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class OrdemGeracaoTest {
    @Test fun migracaoPreservaPreferenciaECompletaSemDuplicar() {
        assertEquals(listOf("flow", "gemini", "local"), OrdemGeracao.normalizar(emptyList(), "flow"))
        assertEquals(listOf("local", "gemini", "flow"), OrdemGeracao.normalizar(listOf("local", "local", "invalido")))
    }
    @Test fun envioIncertoGeracaoEDownloadNaoAutorizamAlternancia() {
        val cena = CenaFlowAuto(0, "teste")
        for (fase in listOf(FaseCenaFlow.ENVIO_ARMADO, FaseCenaFlow.GERANDO, FaseCenaFlow.RESULTADO,
            FaseCenaFlow.OPCOES_DOWNLOAD, FaseCenaFlow.BAIXANDO, FaseCenaFlow.IMPORTANDO, FaseCenaFlow.CANCELADA)) {
            assertFalse("Não deve alternar em $fase", OrdemGeracao.podeAlternar(listOf(cena.copy(fase = fase))))
        }
        assertFalse(OrdemGeracao.podeAlternar(listOf(cena.copy(fase = FaseCenaFlow.CONCLUIDA))))
        assertTrue(OrdemGeracao.podeAlternar(listOf(cena, cena.copy(fase = FaseCenaFlow.FALHOU_CONFIRMADO))))
        assertFalse(OrdemGeracao.podeAlternar(listOf(cena.copy(fase = FaseCenaFlow.FALHOU_CONFIRMADO), cena.copy(fase = FaseCenaFlow.GERANDO))))
    }
    @Test fun recusaExigeRespostaExplicitaNaoMencaoGenericaALimite() {
        assertTrue(RecusaGeracao.confirmada("Você atingiu o limite de geração de vídeos. Tente amanhã."))
        assertTrue(RecusaGeracao.confirmada("You've reached your video generation limit until Nov 21, 8:21 AM."))
        assertTrue(RecusaGeracao.confirmada("Créditos insuficientes para gerar."))
        assertTrue(RecusaGeracao.confirmada("Você está sem créditos no Google Flow."))
        assertFalse(RecusaGeracao.confirmada("Seu vídeo está sendo gerado dentro do limite permitido."))
        assertFalse(RecusaGeracao.confirmada("Erro de conexão. Confira o resultado."))
    }
}
