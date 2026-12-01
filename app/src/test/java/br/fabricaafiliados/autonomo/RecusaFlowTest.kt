package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class RecusaFlowTest {
    @Test fun bloqueioPorAtividadeEPausaNaoSaoFalhaConfirmadaDoPedido() {
        for (texto in listOf("Detectamos atividade incomum. Tente novamente mais tarde.",
            "Unusual activity detected. Try again in 15 minutes.", "Too many requests. Try again later.",
            "Geração temporariamente indisponível.", "Sua conta está temporariamente bloqueada.")) {
            assertTrue(texto, RecusaFlow.pausaTemporaria(texto))
            assertFalse(texto, RecusaFlow.falhaConfirmada(texto))
        }
    }
    @Test fun mensagemRealDeAtividadeIncomumConfirmaFalhaDaImagemEPausaFlow() {
        val texto = """Falha na geração
            🍌 Nano Banana 2.1
            Fechar
            2 de 2
            Falha na geração. Não houve cobrança por esta geração.
            Notamos uma atividade incomum. Acesse a Central de Ajuda para mais informações.
            Reutilizar""".trimIndent()
        assertTrue(RecusaFlow.pausaTemporaria(texto))
        assertTrue(RecusaFlow.falhaConfirmada(texto))
        assertFalse(RecusaGeracao.ehLimiteCota(texto))
    }
    @Test fun saldoBaixoCustoZeroESucessoNaoAtivamPausaOuFalha() {
        for (texto in listOf("A geração vai usar 0 créditos de IA", "100 créditos restantes",
            "Seus créditos do Google Flow estão acabando", "Gerando vídeo 30%", "Vídeo gerado", "Erro de conexão")) {
            assertFalse(texto, RecusaFlow.pausaTemporaria(texto))
            assertFalse(texto, RecusaFlow.falhaConfirmada(texto))
        }
    }
    @Test fun falhaEmTextoOuCartaoEConfirmadaInclusiveJuntoComPausa() {
        for (texto in listOf("Falhou. Você vai receber um reembolso.", "Failed. You won't be charged.",
            "Não foi possível gerar o vídeo.", "Generation failed", "Couldn't generate your image")) {
            assertTrue(texto, RecusaFlow.falhaConfirmada(texto))
        }
        val texto = "Não foi possível gerar. Detectamos atividade incomum. Tente novamente em 30 minutos."
        assertTrue(RecusaFlow.pausaTemporaria(texto))
        assertTrue(RecusaFlow.falhaConfirmada(texto))
    }
    @Test fun prazoExplicitoRespeitaMensagemESemPrazoUsaTrintaMinutos() {
        val agora = Instant.parse("2026-11-30T12:00:00Z").toEpochMilli()
        val fuso = ZoneId.of("America/Bahia")
        assertEquals(agora + 16 * 60_000L, RecusaFlow.liberacao("Try again in 15 minutes", agora, fuso))
        assertEquals(agora + 31 * 60_000L, RecusaFlow.liberacao("Tente novamente em 30 minutos", agora, fuso))
        assertEquals(agora + 30 * 60_000L, RecusaFlow.liberacao("Atividade incomum. Tente novamente mais tarde", agora, fuso))
    }
    @Test fun falhaConfirmadaLiberaTrocaMasEnvioSemConclusaoContinuaProtegido() {
        val envio = CenaFlowAuto(0, "FAB1-abc-C1").armarEnvio(1000)
        assertFalse(OrdemGeracao.podeAlternar(listOf(envio)))
        val falha = envio.confirmarFalha("Não foi possível gerar", 2000)
        assertTrue(OrdemGeracao.podeAlternar(listOf(falha)))
        assertEquals(AcaoCenaFlow.REPETIR_FALHA_CONFIRMADA, falha.proximaAcao)
    }
}
