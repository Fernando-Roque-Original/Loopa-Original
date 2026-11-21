package br.fabricaafiliados.autonomo

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

/** Opt-in: prepara a interface real até habilitar Gerar; nunca solicita um vídeo. */
class FlowControlesDeviceTest {
    @Test fun selecionaContaGoogleAtualSemGerar() = runBlocking {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("testarContas") == "true")
        var svc = ShopeeAutoPosterService.instancia
        repeat(30) { if (svc == null) { delay(300); svc = ShopeeAutoPosterService.instancia } }
        val servico = requireNotNull(svc)
        withContext(Dispatchers.Main) {
            val ui = FlowInterface(servico, GeminiAutomatico.PACOTE)
            servico.abrirAplicativo(GeminiAutomatico.PACOTE)
            val perfil = ui.esperar("Perfil Google indisponível.", 25_000, teste = ContasGemini::ehPerfil)
            val email = requireNotNull(Regex("[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}").find(perfil.contentDesc)?.value)
            ContasGemini.selecionar(servico, email)
            assertTrue(ui.nos().any { it.resourceId.contains("assistant_robin_") })
            println("CONTAS_SELETOR_OK contaAtualConfirmada nenhumEnvio")
        }
    }

    @Test fun trocaContaERestauraOriginalSemGerar() = runBlocking {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("testarContas") == "true")
        var svc = ShopeeAutoPosterService.instancia
        repeat(30) { if (svc == null) { delay(300); svc = ShopeeAutoPosterService.instancia } }
        val servico = requireNotNull(svc)
        withContext(Dispatchers.Main) {
            val ui = FlowInterface(servico, GeminiAutomatico.PACOTE)
            servico.abrirAplicativo(GeminiAutomatico.PACOTE)
            if (ui.todosNos().any { it.resourceId.endsWith("/og_compact_header") }) ui.voltar()
            val perfil = ui.esperar("Perfil Google indisponível.", 25_000, teste = ContasGemini::ehPerfil)
            val email = requireNotNull(Regex("[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}").find(perfil.contentDesc)?.value)
            ui.tocar(perfil)
            ui.tocar(ui.esperar("Cabeçalho Google indisponível.") { it.resourceId.endsWith("/og_compact_header") })
            val outra = ui.todosNos().firstOrNull { it.resourceId.endsWith("/og_secondary_account_information") && it.texto.contains("@") && !it.texto.equals(email, true) }?.texto
            ui.voltar()
            org.junit.Assume.assumeTrue(!outra.isNullOrBlank())
            try {
                ContasGemini.selecionar(servico, requireNotNull(outra))
                println("CONTAS_TROCA_OK outraContaSelecionada nenhumEnvio")
            } finally { ContasGemini.selecionar(servico, email) }
        }
    }

    @Test fun preparaPromptEConfiguracaoNaInterfaceAtualSemGerar() = runBlocking {
        val nomeProjeto = InstrumentationRegistry.getArguments().getString("projetoFlow")
        org.junit.Assume.assumeTrue(!nomeProjeto.isNullOrBlank())
        var svc = ShopeeAutoPosterService.instancia
        repeat(30) { if (svc == null) { delay(300); svc = ShopeeAutoPosterService.instancia } }
        val servico = requireNotNull(svc)
        withContext(Dispatchers.Main) {
            val ui = FlowInterface(servico)
            try {
                ui.projeto(requireNotNull(nomeProjeto), criarSeAusente = false)
                ui.prepararGeracao("Show the exact referenced product, keeping its original shape, color and design. No new objects. Vertical product demonstration.")
                assertNotNull(ControlesFlow.botaoGerar(ui.nos()))
                println("FLOW_CONTROLES_OK promptConfigurado gerarHabilitado nenhumEnvio")
            } finally { ui.voltar(); ui.voltar() }
        }
    }
}
