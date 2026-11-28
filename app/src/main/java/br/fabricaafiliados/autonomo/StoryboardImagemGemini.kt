package br.fabricaafiliados.autonomo

import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

internal object ControlesImagemGemini {
    fun pedidoVisivel(nos: List<CandidatoNo>, marca: String): Boolean = nos.any { it.visible && !it.editable && (it.texto.contains(marca) || it.contentDesc.contains(marca)) }
    /** Somente saídas explicitamente identificadas como geradas; anexos do usuário nunca são resultados. */
    fun resultado(n: CandidatoNo): Boolean {
        if (!n.visible || !n.enabled || !n.caixa.valida || n.editable) return false
        val d = n.contentDesc.trim()
        val id = n.resourceId.substringAfterLast('/').lowercase()
        if (id.contains("attachment") || id.contains("input") || id.contains("thumbnail") || d.startsWith("Uploaded", true) || d.startsWith("Imagem enviada", true)) return false
        return (d.equals("Generated image", true) || d.startsWith("Generated image ", true) ||
            d.equals("Imagem gerada", true) || d.startsWith("Imagem gerada ", true) ||
            id in setOf("generated_image", "generated_image_view", "image_generation_result")) &&
            (n.clickable || n.className.endsWith("ImageView"))
    }
    fun identidade(n: CandidatoNo) = "${n.resourceId}|${n.contentDesc}"
    fun download(n: CandidatoNo): Boolean = n.visible && n.enabled && n.clickable && (
        n.contentDesc.equals("Download full size image", true) || n.contentDesc.equals("Download image", true) ||
            n.contentDesc.equals("Baixar imagem em tamanho original", true) || n.contentDesc.equals("Baixar imagem", true) ||
            n.contentDesc.equals("Download", true) || n.contentDesc.equals("Baixar", true))
}

internal object StoryboardImagemGemini {
    /** Compartilhamento e preenchimento são reversíveis. O chamador persiste a intenção antes de tocar Enviar. */
    internal suspend fun prepararRascunho(svc: ShopeeAutoPosterService, id: Long, fotos: List<File>, prompt: String, conferir: suspend () -> Unit): CandidatoNo {
        val ui = FlowInterface(svc, GeminiAutomatico.PACOTE)
        check(fotos.isNotEmpty()) { "Fotos para o Storyboard indisponíveis." }
        ui.garantirAppAberto(GeminiAutomatico.PACOTE, GeminiAutomatico.PACOTE_ATALHO, 40_000) {
            it.any { n -> n.editable || n.resourceId.contains("assistant_robin") || n.contentDesc.equals("Open sidebar", true) }
        }
        // Uma única prancha evita que o trampoline do Android perca anexos múltiplos.
        val foto = if (fotos.size == 1) fotos.single() else withContext(Dispatchers.IO) { ReferenciasGemini.prancha(svc, id, fotos, "referencias-storyboard.jpg") }
        val uri = withContext(Dispatchers.IO) { FlowRepositorio.exportarFoto(svc, id, foto, preservarOutras = true) }
        svc.startActivity(ReferenciasGemini.intent(listOf(uri), prompt))
        val fim = SystemClock.elapsedRealtime() + 40_000
        var confirmou = false
        while (SystemClock.elapsedRealtime() < fim) {
            conferir()
            val nos = ui.todosNos()
            ui.verificarConfirmacaoEnvioGemini()
            if (nos.any { it.editable && it.enabled } && ReferenciasGemini.anexosConfirmados(nos, 1)) { confirmou = true; break }
            delay(400)
        }
        check(confirmou) { "Gemini não confirmou o anexo do Storyboard. Nenhum pedido foi enviado." }
        FabricaLog.i("Storyboard", "Anexo confirmado no Gemini: " + ui.todosNos().filter { it.contentDesc.startsWith("Remove", true) || it.contentDesc.startsWith("Remover", true) || it.resourceId.contains("attachment", true) || it.resourceId.contains("image_preview", true) }.joinToString(";") { "${it.resourceId}|${it.contentDesc.take(80)}" })
        val campo = ui.esperar("Campo do Gemini indisponível.") { it.editable }
        ui.preencher(campo, prompt)
        check(ReferenciasGemini.anexosConfirmados(ui.todosNos(), 1)) { "O anexo sumiu antes do envio." }
        return ui.prepararEnvioGemini(prompt, 1, conferir = conferir)
    }

    suspend fun executar(svc: ShopeeAutoPosterService, p: PacoteFlow, conferir: suspend () -> Unit) {
        val ui = FlowInterface(svc, GeminiAutomatico.PACOTE)
        var r = withContext(Dispatchers.IO) { StoryboardStore.obter(svc, p) }
        fun salvar(novo: ImagemStoryboard) { StoryboardStore.salvar(svc, p, novo); r = novo }
        if (r.fase == FaseImagemStoryboard.BAIXANDO) { StoryboardAutomatico.aguardarDownload(svc, p, conferir); return }
        val marca = "FAB${p.id}-${p.versao.toString(36)}-IMG"
        var conversaConfirmada = false
        if (r.fase == FaseImagemStoryboard.PREPARAR) {
            ContasGemini.preparar(svc, p, nova = true, paraImagem = true)
            val item = requireNotNull(FabricaDb.obter(svc).dao().postagem(p.id))
            val fotos = withContext(Dispatchers.IO) { ReferenciasGemini.selecionar(FotosBase.Conjunto.de(item.fotosBase)) }
            val botao = try {
                prepararRascunho(svc, p.id, fotos, "Reference request: $marca. Generate the image, not a video.\n" + p.promptStoryboard, conferir)
            } catch (confirmacao: ConfirmacaoEnvioGemini) { confirmacao.botao }
            val refs = ui.todosNos().filter(ControlesImagemGemini::resultado).map(ControlesImagemGemini::identidade).toSet() + "request:$marca"
            conferir()
            salvar(r.armar(refs, System.currentTimeMillis()))
            try { ui.tocar(botao) }
            catch (confirmacao: ConfirmacaoEnvioGemini) {
                conferir()
                check(r.fase == FaseImagemStoryboard.ENVIO_ARMADO)
                ui.tocar(confirmacao.botao)
            }
        }
        if (r.fase == FaseImagemStoryboard.ENVIO_ARMADO) {
            ui.garantirAppAberto(GeminiAutomatico.PACOTE, GeminiAutomatico.PACOTE_ATALHO, 30_000, pronto = GeminiAutomatico::geminiCarregado)
            var pedidoConfirmado = false
            for (tentativa in 0 until 120) {
                conferir()
                val nos = ui.todosNos()
                if (ControlesImagemGemini.pedidoVisivel(nos, marca)) pedidoConfirmado = true
                val mensagem = MonitorGemini.coletarMensagensSistema(nos)
                check(!RecusaGeracao.confirmada(mensagem)) { "Gemini recusou a imagem: ${mensagem.take(160)}. Pedido preservado." }
                val resultados = nos.filter(ControlesImagemGemini::resultado).distinctBy(ControlesImagemGemini::identidade)
                    .filter { ControlesImagemGemini.identidade(it) !in r.referencias }
                check(resultados.size <= 1) { "Há mais de uma imagem gerada no Gemini. Confira o pedido $marca." }
                if (pedidoConfirmado && resultados.size == 1) {
                    salvar(r.receber(ControlesImagemGemini.identidade(resultados.single())))
                    conversaConfirmada = true
                    break
                }
                delay(2000)
            }
            check(r.fase == FaseImagemStoryboard.RESULTADO) { "Imagem não confirmada no pedido $marca. Retome a conversa correspondente; nenhum pedido será repetido." }
        }
        if (r.fase == FaseImagemStoryboard.RESULTADO) {
            check(conversaConfirmada || ControlesImagemGemini.pedidoVisivel(ui.todosNos(), marca)) { "Abra a conversa do pedido $marca para confirmar a imagem antes do download." }
            val resultado = ui.todosNos().singleOrNull { ControlesImagemGemini.resultado(it) && ControlesImagemGemini.identidade(it) == r.resultado }
                ?: error("Abra a conversa da imagem $marca no Gemini para retomar o download.")
            ui.tocar(resultado)
            val baixar = ui.esperar("Download da imagem gerada indisponível.", 20_000, teste = ControlesImagemGemini::download)
            val antes = withContext(Dispatchers.IO) { DownloadsImagemStoryboard.listar(svc).map { it.id }.toSet() }
            conferir()
            salvar(r.baixar(antes, System.currentTimeMillis()))
            ui.tocar(baixar)
        }
        StoryboardAutomatico.aguardarDownload(svc, p, conferir)
    }
}
