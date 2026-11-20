package br.fabricaafiliados.autonomo

import android.app.UiAutomation
import android.os.ParcelFileDescriptor
import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Navega só até a biblioteca, sem selecionar mídia, gerar conteúdo ou publicar. */
@RunWith(AndroidJUnit4::class)
class ReinicioShopeeDeviceTest {
    private suspend fun conectar(): ShopeeAutoPosterService {
        val instrumentacao = InstrumentationRegistry.getInstrumentation()
        val ui = instrumentacao.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val componente = "br.fabricaafiliados.autonomo/br.fabricaafiliados.autonomo.ShopeeAutoPosterService"
        val existentes = Settings.Secure.getString(instrumentacao.targetContext.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty().split(":").filter { it.isNotBlank() && it != "null" }
        check(componente in existentes) { "Ative a acessibilidade antes do teste." }
        // O runner reinicia o processo alvo e derruba o vínculo. Reconecta só nosso serviço,
        // preservando os demais, e mantém UiAutomation sem suprimir acessibilidade.
        for (valor in listOf(existentes.filter { it != componente }, existentes)) {
            val lista = valor.joinToString(":")
            check(lista.all { it.isLetterOrDigit() || it in ".:/_" })
            val comando = if (lista.isEmpty()) "settings delete secure enabled_accessibility_services"
                else "settings put secure enabled_accessibility_services $lista"
            ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(comando)).use { it.readBytes() }
        }
        return withContext(Dispatchers.Main) {
            withTimeout(15_000) {
                while (ShopeeAutoPosterService.instancia == null) delay(200)
                requireNotNull(ShopeeAutoPosterService.instancia)
            }
        }
    }

    @Test fun macroRecuperaHomeDeTelaProfundaTresVezes() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("permitirNavegacaoShopee") == "true")
        val svc = conectar()
        withContext(Dispatchers.Main) {
            check(!svc.estaOcupado()) { "Outra automação está em execução." }
            val pacote = MacroPadraoShopee.PACOTE_SHOPEE
            val passos = MacroPadraoShopee.obterPassos().take(3)
            assertEquals(listOf("live_video", "criar", "biblioteca"), passos.map { it.seletor.removePrefix("box:") })
            val engine = MacroEngine(svc)
            val navegacao = MacroEngine(svc, modoTesteSeguro = true)
            try {
                svc.mostrarPopupTrabalho("NÃO MEXA · Validando home", "Navegação sem publicação")
                repeat(3) { tentativa ->
                    svc.reiniciarAplicativo(pacote)
                    for (passo in passos) {
                        navegacao.executar(pacote, passo)
                        delay(passo.esperaMs)
                    }
                    val (profundos, _) = svc.coletarCandidatosComMapa(pacote, apenasJanelaAtiva = true)
                    assertTrue("Biblioteca deve estar aberta antes de testar a recuperação",
                        profundos.any { it.visible && it.resourceId == "com.shopee.br:id/rv_gallery" })
                    assertFalse(profundos.any(ReinicioShopee::ancora))
                    svc.salvarScreenshotEvidencia("reinicio-profundo-${tentativa + 1}")
                    // reproduzir executa a preparação real antes do único passo. A lista local
                    // não contém seleção de mídia, edição, carrinho nem botão de publicação.
                    engine.reproduzir(Macro(nome = "Teste da home", pacote = pacote), passos.take(1))
                    println("REINICIO_SHOPEE_OK repeticao=${tentativa + 1}")
                }
            } finally { svc.ocultarPopupTrabalho() }
        }
    }
    @Test fun flowEGeminiAbremAFrioSemEnviarGeracao() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("permitirAberturaGoogle") == "true")
        val svc = conectar()
        check(!svc.estaOcupado())
        val instrumentacao = InstrumentationRegistry.getInstrumentation()
        val ui = instrumentacao.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        for ((alvo, lancador) in listOf(FlowRepositorio.PACOTE_GOOGLE to FlowRepositorio.PACOTE_GOOGLE,
            GeminiAutomatico.PACOTE to GeminiAutomatico.PACOTE_ATALHO)) {
            ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand("am force-stop $alvo")).use { it.readBytes() }
            withContext(Dispatchers.Main) {
                val interfaceApp = FlowInterface(svc, alvo)
                try {
                    svc.mostrarPopupTrabalho("NÃO MEXA · Abertura a frio", "Abrindo aplicativo sem gerar vídeo")
                    fun carregou(nos: List<CandidatoNo>): Boolean =
                        if (alvo == GeminiAutomatico.PACOTE) nos.any { it.editable || it.resourceId.contains("assistant_robin_") }
                        else nos.any { it.contentDesc in setOf("Novo", "Criar", "Enviar", "Animar", "Vídeos", "Gerar", "Editar", "Mais opções") || it.editable }
                    fun inicio(c: CandidatoNo) = c.texto.trim().equals("Get started", true) ||
                        c.contentDesc.trim().equals("Get started", true)
                    val aceitarInicio = alvo == GeminiAutomatico.PACOTE &&
                        InstrumentationRegistry.getArguments().getString("aceitarInicioGemini") == "true"
                    interfaceApp.garantirAppAberto(alvo, lancador) { nos -> carregou(nos) || (aceitarInicio && nos.any(::inicio)) }
                    val nos = interfaceApp.nos()
                    if (!carregou(nos) && aceitarInicio) {
                        // Opt-in separado: consentimento pessoal só é tocado após autorização
                        // explícita do dono, nunca como parte da abertura normal do aplicativo.
                        interfaceApp.tocar(nos.filter(::inicio).single())
                        interfaceApp.garantirAppAberto(alvo, lancador, pronto = ::carregou)
                    }
                    assertEquals(alvo, svc.rootInActiveWindow?.packageName?.toString())
                    svc.despejarArvoreRemota(alvo)
                    svc.salvarScreenshotEvidencia("abertura-frio-${alvo.substringAfterLast('.')}")
                    println("ABERTURA_FRIO_GOOGLE_OK pacote=$alvo sem_envio=true")
                } finally { svc.ocultarPopupTrabalho() }
            }
        }
    }

}
