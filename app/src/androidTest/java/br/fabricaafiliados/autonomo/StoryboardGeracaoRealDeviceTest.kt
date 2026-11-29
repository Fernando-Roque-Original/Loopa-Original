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

/** Opt-in explícito, consome geração remota. Resultado deve terminar PRONTO, sem aprovação/agendamento. */
class StoryboardGeracaoRealDeviceTest {
    @Test fun geraUmItemEEntregaSomenteNaConferencia() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("geracaoRealStoryboard") == "autorizada")
        val inst = InstrumentationRegistry.getInstrumentation(); val c = inst.targetContext
        val dao = FabricaDb.obter(c).dao()
        check(dao.producaoAtual() == null && dao.paraPreparar().isEmpty()) { "Outra produção está em andamento." }
        val automation = inst.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val existentes = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty().split(":").filter { it.isNotBlank() && it != "null" }
        val componente = requireNotNull(existentes.firstOrNull { ComponentName.unflattenFromString(it)?.className == ShopeeAutoPosterService::class.java.name })
        for (valor in listOf(existentes.filter { it != componente }, existentes)) {
            val lista = valor.joinToString(":"); check(lista.all { it.isLetterOrDigit() || it in ".:/_" })
            val cmd = if (lista.isEmpty()) "settings delete secure enabled_accessibility_services" else "settings put secure enabled_accessibility_services $lista"
            ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(cmd)).use { it.readBytes() }
        }
        val svc = withTimeout(20_000) {
            while (ShopeeAutoPosterService.instancia?.prontoParaMacros() != true || ShopeeAutoPosterService.instancia?.estaOcupado() == true) delay(200)
            requireNotNull(ShopeeAutoPosterService.instancia)
        }
        val retomada = args.getString("postagemStoryboard")?.toLong()
        val plano = PlanoStoryboard(GeradorStoryboard.de(args.getString("imagemStoryboard") ?: "gemini"), GeradorStoryboard.de(args.getString("videoStoryboard") ?: "flow"))
        val id: Long
        if (args.getString("roteiroControleStoryboard") == "true") {
            id = requireNotNull(args.getString("prepararPostagemStoryboard")).toLong()
            val item = requireNotNull(dao.postagem(id)); val produto = requireNotNull(dao.produto(item.produtoId))
            check(item.estado == Estado.ERRO.name && item.aprovadaEm == null && item.horario == null && FlowRepositorio.carregar(c, id) == null)
            check(FiltroRelevanciaProduto.avaliar(produto).quantidade == 4)
            val fotos = java.io.File(c.filesDir, "videos/$id").listFiles()!!.filter { it.name.matches(Regex("base-[0-2]\\.jpg")) }.sortedBy { it.name }
            check(fotos.size == 3 && fotos.all { it.length() > 0 })
            val conteudo = ConteudoUgc(
                "4 unidades para variar na praia e na piscina! Este kit de sungas estampadas traz opções para o verão. Clica no carrinho laranja aqui embaixo.",
                "Kit 4 Sungas Estampadas Variadas, 4 unidades para praia e piscina #modapraia #sungas",
                "Use only the supplied matching full-product photos of the advertised four-piece swimwear kit. Preserve the exact prints and visible colors. Keep the complete kit grounded on a clean studio surface.",
                "Voz brasileira clara, comercial e ágil.",
            )
            ConteudoUgc.validar(conteudo, produto.titulo)
            check(dao.mudarEstado(id, Estado.ERRO.name, Estado.PREPARANDO.name, "Roteiro de controle validado para homologar Storyboard.", System.currentTimeMillis()) == 1)
            FlowRepositorio.preparar(c, id, produto.titulo.orEmpty(), conteudo, OrdemGeracao.MOTOR_STORYBOARD, listOf(OrdemGeracao.MOTOR_STORYBOARD), planoStoryboard = plano)
            check(dao.aguardarFlow(id, conteudo.roteiro, conteudo.legenda, FotosBase.Conjunto(fotos.map { it.path }, fotos.map { it.path }).toJson(), System.currentTimeMillis()) == 1)
            println("STORYBOARD_REAL_CONTROLE_VALIDADO id=$id quantidade=4 fotos=3")
            withContext(Dispatchers.Main) { check(svc.iniciarFlow(id)) }
        } else if (retomada != null) {
            val item = requireNotNull(dao.postagem(retomada))
            if (args.getString("refazerImagemStoryboard") == "true") {
                OrdemGeracao.prepararNovaImagemStoryboard(c, retomada)
                println("STORYBOARD_REAL_NOVA_IMAGEM_AUTORIZADA id=$retomada roteiroPreservado=true")
            }
            val anterior = requireNotNull(FlowRepositorio.carregar(c, retomada))
            val p = if (args.getString("trocarVideoStoryboard") == "true") {
                val hashAntes = VideoRenderEngine(c).hash(StoryboardStore.imagemPronta(c, anterior))
                OrdemGeracao.trocarVideoStoryboard(c, retomada, plano.video).also { novo ->
                    assertEquals(hashAntes, VideoRenderEngine(c).hash(StoryboardStore.imagemPronta(c, novo)))
                    println("STORYBOARD_REAL_IMAGEM_REAPROVEITADA id=$retomada hashIgual=true")
                }
            } else anterior
            check(p.storyboard == plano && item.estado == Estado.ERRO.name && item.aprovadaEm == null && item.horario == null)
            if (args.getString("trocarVideoStoryboard") != "true") check(dao.mudarEstado(retomada, Estado.ERRO.name, Estado.AGUARDANDO_FLOW.name, "Retomando teste Storyboard autorizado.", System.currentTimeMillis()) == 1)
            FlowAutoStore.alterar(c, retomada, p.versao) { atual ->
                val semErro = atual.proximaCena?.let { atual.atualizar(it.copy(ultimoErro = null)) } ?: atual
                semErro.copy(ultimoErro = null)
            }
            id = retomada
            withContext(Dispatchers.Main) { check(svc.iniciarFlow(id)) }
        } else {
            val refazerPreparo = args.getString("prepararPostagemStoryboard")?.toLong()
            val item = if (refazerPreparo != null) requireNotNull(dao.postagem(refazerPreparo)).also {
                check(it.estado == Estado.ERRO.name && it.aprovadaEm == null && it.horario == null && FlowRepositorio.carregar(c, it.id) == null)
                check(dao.mudarEstado(it.id, Estado.ERRO.name, Estado.PENDENTE.name, "Repetindo preparo do teste Storyboard autorizado.", System.currentTimeMillis()) == 1)
            } else dao.todasPostagens().first { it.estado == Estado.AGUARDANDO_INICIO.name && !it.modoNoturno && it.aprovadaEm == null && it.publicadaEm == null && it.metodoGeracao == null }
            id = item.id
            val antigoPlano = PlanoStoryboard.configurado(c); val antigoPadrao = PlanoStoryboard.padrao(c)
            try {
                PlanoStoryboard.salvar(c, plano); PlanoStoryboard.definirPadrao(c, true)
                println("STORYBOARD_REAL_INICIO id=$id imagem=${plano.imagem.chave} video=${plano.video.chave}")
                withContext(Dispatchers.Main) { FilaLocal.preparar(c, id) }
                withTimeout(8 * 60_000L) {
                    while (FlowRepositorio.carregar(c, id) == null) {
                        val atual = requireNotNull(dao.postagem(id))
                        check(atual.estado != Estado.ERRO.name) { "Preparação #$id: ${atual.detalhe}" }
                        delay(1500)
                    }
                }
                assertEquals(plano, FlowRepositorio.carregar(c, id)?.storyboard)
            } finally {
                PlanoStoryboard.salvar(c, antigoPlano); PlanoStoryboard.definirPadrao(c, antigoPadrao)
            }
        }
        println("STORYBOARD_REAL_PACOTE id=$id")
        withTimeout(30 * 60_000L) {
            var ultimo = ""
            var ultimaInspecao = 0L
            while (true) {
                val atual = requireNotNull(dao.postagem(id))
                val estadoImagem = FlowRepositorio.carregar(c, id)?.let { runCatching { StoryboardStore.obter(c, it).fase.name }.getOrNull() }
                val status = "${atual.estado}|$estadoImagem|${atual.detalhe}"
                if (status != ultimo) { println("STORYBOARD_REAL_STATUS id=$id $status"); ultimo = status }
                if (estadoImagem == FaseImagemStoryboard.PRONTA.name && ultimaInspecao == 0L) {
                    val p = requireNotNull(FlowRepositorio.carregar(c, id))
                    val imagem = StoryboardStore.imagemPronta(c, p)
                    val dimensoes = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    android.graphics.BitmapFactory.decodeFile(imagem.path, dimensoes)
                    println("STORYBOARD_REAL_IMAGEM_OK id=$id dimensoes=${dimensoes.outWidth}x${dimensoes.outHeight} hashConferido=true")
                    ultimaInspecao = System.currentTimeMillis()
                }
                if (estadoImagem == FaseImagemStoryboard.ENVIO_ARMADO.name && plano.imagem == GeradorStoryboard.GEMINI && System.currentTimeMillis() - ultimaInspecao > 30_000) {
                    ultimaInspecao = System.currentTimeMillis()
                    withContext(Dispatchers.Main) {
                        val imagens = FlowInterface(svc, GeminiAutomatico.PACOTE).todosNos().filter { it.className.endsWith("ImageView") || it.contentDesc.contains("image", true) || it.contentDesc.contains("imagem", true) }
                        android.util.Log.i("StoryboardReal", "controlesImagem=" + imagens.take(15).joinToString(";") { "${it.resourceId}|${it.contentDesc.take(100)}|${it.clickable}" })
                    }
                }
                check(atual.aprovadaEm == null && atual.horario == null && atual.publicadaEm == null) { "A produção deve ficar apenas em conferência." }
                check(atual.estado != Estado.ERRO.name) { "Storyboard #$id: ${atual.detalhe}" }
                if (atual.estado == Estado.PRONTO.name) {
                    assertNotNull(atual.videoUri)
                    withContext(Dispatchers.Main) { c.startActivity(ConclusaoVideo.intent(c, id)) }
                    println("STORYBOARD_REAL_CONFERENCIA_OK id=$id")
                    break
                }
                delay(2000)
            }
        }
    }
}
