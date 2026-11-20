package br.fabricaafiliados.autonomo

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.io.File

/** Uma intenção de envio persistida impede gerar novamente após interrupção. */
internal object GeminiAutomatico {
    const val PACOTE = "com.google.android.googlequicksearchbox"
    suspend fun executar(svc: ShopeeAutoPosterService, id: Long) {
        val pacote = requireNotNull(FlowRepositorio.carregar(svc, id))
        require(pacote.motor == "gemini" && pacote.prompts.size == 1)
        val dao = FabricaDb.obter(svc).dao()
        val ui = FlowInterface(svc, PACOTE)
        var sessao = FlowAutoStore.iniciar(svc, pacote)
        fun salvar(c: CenaFlowAuto) { sessao = FlowAutoStore.alterar(svc, id, pacote.versao) { it.atualizar(c).copy(ultimoErro = null) } }
        suspend fun conferir() {
            check(dao.postagem(id)?.estado == Estado.AGUARDANDO_FLOW.name) { "A postagem saiu da geração." }
            check(!FlowAutoStore.obter(svc, id)!!.cancelada) { "Geração cancelada." }
        }
        try {
            conferir()
            val marca = "Referência da solicitação: ${sessao.cenas[0].projeto}."
            val prompt = pacote.prompts.single() + "\n" + marca
            var cena = sessao.cenas.single()
            if (cena.fase == FaseCenaFlow.PREPARAR) {
                val item = requireNotNull(dao.postagem(id))
                val foto = File(requireNotNull(FotosBase.Conjunto.de(item.fotosBase).usadas.firstOrNull()))
                val uri = FlowRepositorio.exportarFoto(svc, id, foto)
                val enviar = Intent(Intent.ACTION_SEND).setType("image/*").setPackage("com.google.android.apps.bard")
                    .putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_TEXT, prompt)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                enviar.clipData = ClipData.newRawUri("Produto", uri)
                svc.startActivity(enviar)
                val campo = ui.esperar("O Gemini não abriu o campo da solicitação.", 30_000) { it.editable }
                ui.preencher(campo, prompt)
                check(ui.nos().any { it.contentDesc.contains("Remover", true) || it.resourceId.contains("attachment", true) || it.contentDesc.contains("imagem", true) }) { "O Gemini não confirmou a foto anexada. Nenhum pedido foi enviado." }
                conferir()
                salvar(cena.armarEnvio(System.currentTimeMillis()))
                ui.tocar(ui.esperar("Botão Enviar indisponível.") { it.contentDesc == "Enviar" })
                cena = sessao.cenas.single()
            }
            if (cena.fase in setOf(FaseCenaFlow.ENVIO_ARMADO, FaseCenaFlow.GERANDO)) {
                ui.esperar("Abra a conversa desta solicitação no Gemini para retomar; nenhum novo envio foi feito.", 30_000) { it.texto.contains(marca) }
                var pronto = false
                for (tentativa in 0 until 200) {
                    conferir()
                    val nos = ui.nos()
                    val resposta = nos.filter { it.resourceId.endsWith("/assistant_robin_text") }.joinToString("\n") { it.texto }
                    if (nos.any { it.resourceId.endsWith("/assistant_robin_toucan_video_gen_player") }) { pronto = true; break }
                    if (RecusaGeracao.confirmada(resposta)) {
                        salvar(cena.confirmarFalha(resposta, System.currentTimeMillis()))
                        error("Gemini indisponível: $resposta")
                    }
                    delay(3_000)
                }
                check(pronto) { "O Gemini não confirmou o vídeo. Retome a mesma conversa, sem reenviar." }
                salvar(cena.observarResultado(marca))
                cena = sessao.cenas.single()
            }
            if (cena.fase == FaseCenaFlow.RESULTADO) {
                ui.esperar("Abra a conversa desta solicitação no Gemini antes de baixar.") { it.texto.contains(marca) }
                ui.tocar(ui.esperar("Player do Gemini indisponível.") { it.contentDesc == "Mostrar controles do player" })
                val baixar = ui.esperar("Controle de download do vídeo indisponível no Gemini.") {
                    it.contentDesc.contains("download", true) || it.contentDesc.contains("Baixar", true)
                }
                val antes = FlowDownloads.listar(svc).map { it.id }.toSet()
                salvar(cena.armarDownload(System.currentTimeMillis(), antes))
                ui.tocar(baixar)
                cena = sessao.cenas.single()
            }
            if (cena.fase == FaseCenaFlow.BAIXANDO) {
                var uri: String? = null
                for (tentativa in 0 until 60) {
                    conferir()
                    val novos = FlowDownloads.listar(svc).filter { it.id !in cena.videosAntesDownload && !it.pendente && it.bytes > 0 && it.dono == PACOTE }
                    check(novos.size <= 1) { "Downloads ambíguos; nenhum vídeo foi importado." }
                    if (novos.size == 1) { salvar(cena.observarDownload(novos.single().uri, novos.single().id)); uri = novos.single().uri; break }
                    delay(2_000)
                }
                check(uri != null) { "Download do Gemini não confirmado. Não será repetido automaticamente." }
                cena = sessao.cenas.single()
            }
            if (cena.fase == FaseCenaFlow.IMPORTANDO) {
                FlowRepositorio.importar(svc, pacote, 0, Uri.parse(cena.videoUri))
                val arquivo = FlowRepositorio.clipe(svc, id, 0)
                VideoRenderEngine.validarClipeFlow(arquivo, duracaoEsperadaUs = 10_000_000L, proporcaoEsperada = 9.0 / 16.0)
                salvar(cena.concluir(VideoRenderEngine(svc).hash(arquivo)))
            }
            check(sessao.concluida)
            FlowRepositorio.montar(svc, id)
        } catch (e: CancellationException) { throw e
        } catch (e: Exception) {
            FlowAutoStore.alterar(svc, id, pacote.versao) { it.copy(ultimoErro = e.message ?: "Falha no Gemini.") }
            dao.mudarEstado(id, Estado.AGUARDANDO_FLOW.name, Estado.AGUARDANDO_FLOW.name, e.message, System.currentTimeMillis())
            throw e
        }
    }
}
