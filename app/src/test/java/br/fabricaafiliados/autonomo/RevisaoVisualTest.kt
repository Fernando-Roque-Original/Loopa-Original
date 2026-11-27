package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class RevisaoVisualTest {
    @Test fun primeiraInconsistenciaCorrigeESegundaVaiParaLocal() {
        val parecer = ParecerVideoProduto(false, "Faltou a amarração nas costas.")
        assertEquals(AcaoRevisaoVisual.REPETIR, RevisaoVisual.decidir(parecer, emptyList()))
        assertEquals(AcaoRevisaoVisual.LOCAL, RevisaoVisual.decidir(parecer, listOf(parecer.motivo)))
        assertEquals(AcaoRevisaoVisual.APROVAR, RevisaoVisual.decidir(parecer.copy(aprovado = true), listOf(parecer.motivo)))
    }

    @Test fun indisponibilidadeDeAnaliseNaoConsomeGeracaoNemViraMontagemLocal() {
        val indisponivel = ParecerVideoProduto(false, "Sem rede para analisar.", disponivel = false)
        assertEquals(AcaoRevisaoVisual.AGUARDAR_ANALISE, RevisaoVisual.decidir(indisponivel, emptyList()))
        assertEquals(AcaoRevisaoVisual.AGUARDAR_ANALISE, RevisaoVisual.decidir(indisponivel, listOf("falha anterior")))
    }

    @Test fun promptsDosDoisMotoresRecebemDefeitoSemInventarDetalhesOcultos() {
        val motivo = "O vídeo omitiu a amarração nas costas e alterou as alças."
        val prompts = PromptFlow.cenas("Vestido", "POV", "roteiro") + PromptFlow.gemini("Vestido", "POV", "roteiro")
        prompts.forEach { prompt ->
            val corrigido = PromptFlow.corrigir(prompt, listOf(motivo))
            assertTrue(corrigido.contains(motivo))
            assertTrue(corrigido.contains("never invent hidden details"))
            assertTrue(corrigido.contains("Build every scene directly from these uploaded images"))
        }
    }

    @Test fun fallbackVisualSegueOrdemConfiguradaSemLoop() {
        // Ordem Gemini -> Flow -> Local: Gemini reprovado vai para Flow; Flow reprovado vai para Local
        assertEquals(
            "flow",
            RevisaoVisual.proximoMotorFallback(listOf("gemini", "flow", "local"), "gemini", emptyList()) { true },
        )
        assertEquals(
            "local",
            RevisaoVisual.proximoMotorFallback(listOf("gemini", "flow", "local"), "flow", listOf("gemini")) { true },
        )
        // Se Flow estiver indisponível, pula direto para Local
        assertEquals(
            "local",
            RevisaoVisual.proximoMotorFallback(listOf("gemini", "flow", "local"), "gemini", emptyList()) { it != "flow" },
        )
        // Ordem Gemini -> Local -> Flow: segue para Local
        assertEquals(
            "local",
            RevisaoVisual.proximoMotorFallback(listOf("gemini", "local", "flow"), "gemini", emptyList()) { true },
        )
    }
}
