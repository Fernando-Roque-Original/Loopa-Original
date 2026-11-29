package br.fabricaafiliados.autonomo

import android.app.UiAutomation
import android.content.ComponentName
import android.os.ParcelFileDescriptor
import android.provider.Settings
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/** Opt-in: usa Storyboard já existente, prepara Animar e fecha; nunca toca em Gerar. */
class FlowStoryboardAgrupadoDeviceTest {
    @Test fun reconheceResultadoNoGrupoEPreparaVideoSemPedirNovaGeracao() = runBlocking {
        val projeto = InstrumentationRegistry.getArguments().getString("projetoStoryboard")
        assumeTrue(!projeto.isNullOrBlank())
        val inst = InstrumentationRegistry.getInstrumentation(); val c = inst.targetContext
        val dao = FabricaDb.obter(c).dao()
        check(dao.producaoAtual() == null && dao.paraPreparar().isEmpty()) { "Aguarde a produção atual antes do teste de interface." }
        val estadosAntes = dao.todasPostagens().associate { it.id to it.estado }
        val automation = inst.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val existentes = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty().split(":").filter { it.isNotBlank() && it != "null" }
        val componente = requireNotNull(existentes.firstOrNull {
            ComponentName.unflattenFromString(it)?.className == ShopeeAutoPosterService::class.java.name
        })
        for (valor in listOf(existentes.filter { it != componente }, existentes)) {
            val lista = valor.joinToString(":")
            check(lista.all { it.isLetterOrDigit() || it in ".:/_" })
            val cmd = if (lista.isEmpty()) "settings delete secure enabled_accessibility_services" else "settings put secure enabled_accessibility_services $lista"
            ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(cmd)).use { it.readBytes() }
        }
        val svc = withTimeout(20_000) {
            while (ShopeeAutoPosterService.instancia?.prontoParaMacros() != true || ShopeeAutoPosterService.instancia?.estaOcupado() == true) delay(200)
            requireNotNull(ShopeeAutoPosterService.instancia)
        }
        withContext(Dispatchers.Main) {
            val ui = FlowInterface(svc)
            try {
                ui.projeto(requireNotNull(projeto), criarSeAusente = false)
                ui.imagens()
                val id = Regex("^FAB([1-9][0-9]*)-").find(projeto)!!.groupValues[1]
                val pacote = requireNotNull(FlowRepositorio.carregar(c, id.toLong()))
                val referencias = (RegistroStoryboardStore.obter(c, projeto)?.referenciasAntes
                    ?: StoryboardStore.obter(c, pacote).referencias).ifEmpty {
                    setOf(File(c.filesDir, "flow/$id/referencia-flow-0.txt").readText().trim())
                }
                val resultado = ui.nos().single { RecursosFlow.valido(it) && RecursosFlow.novo(it.contentDesc, referencias) }
                assertTrue(RecursosFlow.interpretar(resultado.contentDesc)!!.quantidade >= 2)
                if (InstrumentationRegistry.getArguments().getString("testarFormatoStoryboard") == "true") {
                    ui.prepararGeracaoStoryboard("TEST DRAFT, DO NOT SEND. Vertical six-panel product storyboard.", resultado.contentDesc)
                    ui.tocar(ui.esperar("Seletor de imagem indisponível.", teste = ControlesFlow::seletorModelo), forcarGesto = true)
                    for (rotulo in listOf("16:9", "x2")) {
                        val alvo = ui.esperar("Configuração de controle indisponível: $rotulo") { ControlesFlow.opcaoConfiguracao(it, rotulo) }
                        if (!alvo.selected) ui.tocar(alvo, forcarGesto = true)
                    }
                    ui.tocar(ui.esperar("Seletor de imagem indisponível.", teste = ControlesFlow::seletorModelo), forcarGesto = true)
                    ui.configurarModoFlow(modoImagem = true)
                    ui.tocar(ui.esperar("Seletor de imagem indisponível.", teste = ControlesFlow::seletorModelo), forcarGesto = true)
                    for (rotulo in listOf("9:16", "x1")) assertTrue(ui.nos().any { ControlesFlow.opcaoConfiguracao(it, rotulo) && it.selected })
                    ui.tocar(ui.esperar("Seletor de imagem indisponível.", teste = ControlesFlow::seletorModelo), forcarGesto = true)
                    assertNotNull(ControlesFlow.botaoGerar(ui.nos()))
                    println("STORYBOARD_FORMATO_OK partiuDe16x9=true partiuDeX2=true verticalConfirmado=true quantidadeUnica=true pedidosEnviados=0")
                    return@withContext
                }
                if (InstrumentationRegistry.getArguments().getString("somenteMenuStoryboard") == "true") {
                    ui.abrirRecurso(resultado.contentDesc)
                    val total = RecursosFlow.interpretar(resultado.contentDesc)!!.quantidade
                    val abertos = ui.nos()
                    assertTrue(abertos.any { RecursosFlow.itemSelecionado(it, total, total) })
                    println("STORYBOARD_ITEM_CONFIRMADO indice=$total seletorDisponivel=${abertos.any { RecursosFlow.opcaoItem(it, total) }}")
                    ui.menuDownloadImagem(projeto, resultado.contentDesc)
                    assertTrue(ui.nos().any { it.clickable && it.contentDesc in setOf("Baixar", "Download") })
                    println("STORYBOARD_MENU_OK itemCorreto=true downloadDisponivel=true pedidosEnviados=0")
                    return@withContext
                }
                ui.prepararVideoDeStoryboard("Show the exact referenced product in motion, preserving its real features. No text.", resultado.contentDesc)
                assertNotNull(ControlesFlow.botaoGerar(ui.nos()))
                assertTrue(ui.nos().any { it.editable && it.texto.contains("exact referenced product") })
                println("STORYBOARD_AGRUPADO_OK resultadoReconhecido=true itemCorreto=true videoPreparado=true pedidosEnviados=0")
                if (InstrumentationRegistry.getArguments().getString("transferirStoryboard") == "true") {
                    // Usa somente um resultado já gerado; baixar e preparar rascunhos não consome cota.
                    android.util.Log.i("StoryboardDevice", "abrindo_menu_imagem")
                    ui.menuDownloadImagem(projeto, resultado.contentDesc)
                    android.util.Log.i("StoryboardDevice", "menu_imagem_aberto")
                    val antes = withContext(Dispatchers.IO) { DownloadsImagemStoryboard.listar(c).map { it.id }.toSet() }
                    val registro = ImagemStoryboard(1, PlanoStoryboard(GeradorStoryboard.FLOW, GeradorStoryboard.GEMINI))
                        .armar(referencias, System.currentTimeMillis()).receber(resultado.contentDesc)
                        .baixar(antes, System.currentTimeMillis())
                    android.util.Log.i("StoryboardDevice", "clicando_download_imagem")
                    ui.baixar()
                    android.util.Log.i("StoryboardDevice", "download_imagem_clicado")
                    ui.prepararConfirmacaoDownloadImagem()?.let { ui.tocar(it) }
                    val imagem = withTimeout(60_000) {
                        var achada: ImagemBaixadaStoryboard? = null
                        while (achada == null) {
                            achada = withContext(Dispatchers.IO) { DownloadsImagemStoryboard.selecionar(DownloadsImagemStoryboard.listar(c), registro) }
                            if (achada == null) delay(500)
                        }
                        achada
                    }
                    android.util.Log.i("StoryboardDevice", "download_imagem_confirmado")
                    val arquivo = File(c.cacheDir, "storyboard-transferencia-device.jpg")
                    withContext(Dispatchers.IO) {
                        c.contentResolver.openInputStream(android.net.Uri.parse(imagem.uri))!!.use { entrada -> arquivo.outputStream().use { entrada.copyTo(it) } }
                    }
                    val dimensoes = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    android.graphics.BitmapFactory.decodeFile(arquivo.path, dimensoes)
                    assertTrue(dimensoes.outWidth >= 300 && dimensoes.outHeight > dimensoes.outWidth)
                    val originais = ReferenciasGemini.selecionar(FotosBase.Conjunto.de(requireNotNull(dao.postagem(id.toLong())).fotosBase))
                    StoryboardImagemGemini.prepararRascunho(svc, id.toLong(), originais,
                        "Create a single vertical 9:16 image as a 2x3 product storyboard. TEST DRAFT, DO NOT SEND.") {}
                    val gemini = FlowInterface(svc, GeminiAutomatico.PACOTE)
                    assertTrue(ReferenciasGemini.anexosConfirmados(gemini.todosNos(), 1))
                    assertNotNull(EnvioGemini.localizar(gemini.nos()))
                    StoryboardImagemGemini.prepararRascunho(svc, id.toLong(), listOf(arquivo),
                        "Animate the attached 2x3 storyboard into a vertical video. TEST DRAFT, DO NOT SEND.") {}
                    assertTrue(ReferenciasGemini.anexosConfirmados(gemini.todosNos(), 1))
                    assertNotNull(EnvioGemini.localizar(gemini.nos()))
                    println("STORYBOARD_TRANSFERENCIA_OK downloadImagem=true dimensoes=${dimensoes.outWidth}x${dimensoes.outHeight} imagemGeminiPreparada=true videoGeminiPreparado=true pedidosEnviados=0")
                }
            } catch (e: ConfirmacaoEnvioGemini) {
                // O teste só prepara: aceitar Share pode iniciar geração remota.
                val gemini = FlowInterface(svc, GeminiAutomatico.PACOTE)
                assertTrue(MonitorGemini.temConfirmacaoShare(gemini.todosNos()))
                assertNull(EnvioGemini.localizar(gemini.todosNos()))
                println("STORYBOARD_RASCUNHO_AGUARDA_SHARE pedidosEnviados=0")
            } catch (e: Exception) {
                android.util.Log.e("StoryboardDevice", "falha: ${e.message}"); throw e
            } finally {
                // Fecha somente o compositor de teste, preservando os recursos e a fila.
                runCatching { ui.projeto(requireNotNull(projeto), criarSeAusente = false) }.onFailure { android.util.Log.e("StoryboardDevice", "fechamento: ${it.message}") }
            }
        }
        assertEquals(estadosAntes, dao.todasPostagens().associate { it.id to it.estado })
    }
}
