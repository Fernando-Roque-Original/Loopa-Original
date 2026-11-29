package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class OrdemGeracaoTest {
    @Test fun migracaoPreservaPreferenciaECompletaSemDuplicar() {
        assertEquals(listOf("flow", "gemini", "local_gemini", "local"), OrdemGeracao.normalizar(emptyList(), "flow"))
        assertEquals(listOf("local", "gemini", "flow", "local_gemini"), OrdemGeracao.normalizar(listOf("local", "local", "invalido")))
        assertTrue(OrdemGeracao.usaGemini("gemini"))
        assertTrue(OrdemGeracao.usaGemini("local_gemini"))
        assertFalse(OrdemGeracao.usaGemini("local"))
    }
    @Test fun desativarMetodoRemoveDaOrdemEMantemAoMenosUmAtivo() {
        assertEquals(listOf("gemini", "local", "local_gemini"), OrdemGeracao.normalizar(listOf("flow", "gemini", "local"), desativados = setOf("flow")))
        assertEquals(listOf("local"), OrdemGeracao.normalizar(listOf("gemini", "flow"), desativados = setOf("gemini", "flow", "local_gemini")))
        assertEquals(listOf("local"), OrdemGeracao.normalizar(emptyList(), desativados = setOf("gemini", "flow", "local_gemini", "local")))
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
        assertTrue(RecusaGeracao.confirmada("You\u2019ve reached your video generation limit until Nov 21, 8:21 AM."))
        assertTrue(RecusaGeracao.confirmada("Créditos insuficientes para gerar."))
        assertTrue(RecusaGeracao.confirmada("Você está sem créditos no Google Flow."))
        assertTrue(RecusaGeracao.confirmada("Não consigo criar esse vídeo no momento."))
        assertTrue(RecusaGeracao.confirmada("Como modelo de linguagem, nao posso gerar esse video."))
        assertTrue(RecusaGeracao.confirmada("Faça upgrade para o Google AI Pro para continuar."))
        assertTrue(RecusaGeracao.ehLimiteCota("Você atingiu o limite de geração de vídeos até 16:30."))
        assertTrue(RecusaGeracao.ehLimiteCota("I can create more videos as soon as your limit resets. Check your usage in Settings."))
        assertTrue(RecusaGeracao.confirmada("I can create more videos as soon as your limit resets. Check your usage in Settings."))
        assertTrue(RecusaGeracao.ehLimiteCota("Posso criar mais vídeos assim que seu limite for redefinido. Verifique seu uso nas configurações."))
        assertFalse(RecusaGeracao.ehLimiteCota("Algo deu errado ao processar sua solicitação."))
        assertTrue(RecusaGeracao.confirmada("Algo deu errado ao processar sua solicitação."))
        assertFalse(RecusaGeracao.confirmada("Seu vídeo está sendo gerado dentro do limite permitido."))
        assertFalse(RecusaGeracao.confirmada("Erro de conexão. Confira o resultado."))
    }
    @Test fun detectorDeCotaNaoDaFalsoPositivoEmBadgesDoFlowOuSaldosPositivos() {
        // Falsos positivos reais que bloqueavam contas com créditos disponíveis no Flow:
        assertFalse(RecusaGeracao.ehLimiteCota("Veo 3.1 - Fast\n20 créditos\n100 créditos restantes"))
        assertFalse(RecusaGeracao.ehLimiteCota("10 créditos · 50 créditos · 200 créditos · 1000 créditos"))
        assertFalse(RecusaGeracao.ehLimiteCota("1000 credits remaining"))
        assertFalse(RecusaGeracao.ehLimiteCota("Google AI Pro"))
        assertFalse(RecusaGeracao.ehLimiteCota("Google AI Ultra"))
        assertFalse(RecusaGeracao.ehLimiteCota("Fazer upgrade"))
        assertFalse(RecusaGeracao.ehLimiteCota("Seus créditos do Google Flow estão acabando\nFazer upgrade\nDispensar"))
        assertFalse(RecusaGeracao.confirmada("Google AI Pro\nVeo 3.1 - Fast\n20 créditos"))

        // Esgotamento real continua sendo detectado:
        assertTrue(RecusaGeracao.ehLimiteCota("0 créditos restantes"))
        assertTrue(RecusaGeracao.ehLimiteCota("0 credits left"))
        assertTrue(RecusaGeracao.ehLimiteCota("Seus créditos do Google Flow acabaram."))
        assertTrue(RecusaGeracao.ehLimiteCota("Faça upgrade para o Google AI Pro para continuar."))
        assertTrue(RecusaGeracao.ehLimiteCota("Upgrade to Google AI Pro to continue generating"))
    }
    @Test fun custoZeroDaGeracaoNaoSignificaCreditosEsgotados() {
        for (t in listOf("A geração vai usar\n0 créditos de IA", "This generation will use 0 AI credits",
            "Imagem\nx1\nA geração vai usar 0 créditos de IA\n9:16\nNano Banana 2.1")) {
            assertFalse(RecusaGeracao.ehLimiteCota(t))
            assertFalse(RecusaGeracao.confirmada(t))
        }
        assertTrue(RecusaGeracao.ehLimiteCota("A geração vai usar 0 créditos de IA\nSaldo: 0"))
        assertTrue(RecusaGeracao.ehLimiteCota("0 créditos de IA restantes"))
        assertTrue(RecusaGeracao.ehLimiteCota("0 AI credits remaining"))
    }
}
