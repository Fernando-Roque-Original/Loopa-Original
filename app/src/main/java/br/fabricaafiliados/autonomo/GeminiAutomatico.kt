package br.fabricaafiliados.autonomo

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.io.File

/** Uma intenção de envio persistida impede gerar novamente após interrupção. */
internal object GeminiAutomatico {
    const val PACOTE = "com.google.android.googlequicksearchbox"
    const val PACOTE_ATALHO = "com.google.android.apps.bard"

    private fun geminiCarregado(nos: List<CandidatoNo>): Boolean =
        nos.any {
            it.editable ||
                it.resourceId.contains("assistant_robin_") ||
                it.resourceId.contains("gemini_chat_") ||
                it.contentDesc.equals("Enviar", true) ||
                it.contentDesc.equals("Mostrar controles do player", true)
        }

    private fun temAnexoFoto(nos: List<CandidatoNo>): Boolean =
        nos.any {
            it.contentDesc.contains("Remover", true) ||
                it.contentDesc.contains("Remove", true) ||
                it.resourceId.contains("attachment", true) ||
                it.resourceId.contains("thumbnail", true) ||
                it.resourceId.contains("image_preview", true) ||
                it.contentDesc.contains("imagem", true) ||
                it.contentDesc.contains("image", true)
        }

    private fun coletarMensagensSistema(nos: List<CandidatoNo>): String =
        nos.filter { n ->
            !n.editable &&
                !n.resourceId.endsWith("/assistant_robin_user_message_text") &&
                !n.resourceId.contains("user_message")
        }.flatMap { listOf(it.texto, it.contentDesc) }
            .filter(String::isNotBlank)
            .distinct()
            .joinToString("\n")

    private fun coletarRespostaGemini(nos: List<CandidatoNo>): String {
        val robin = nos.filter { it.resourceId.endsWith("/assistant_robin_text") }
            .map { it.texto }
            .filter(String::isNotBlank)
        if (robin.isNotEmpty()) return robin.joinToString("\n")
        return coletarMensagensSistema(nos)
    }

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
            val projeto = sessao.cenas[0].projeto
            val marca = "Referência da solicitação: $projeto."
            val prompt = pacote.prompts.single() + "\n" + marca
            var cena = sessao.cenas.single()
            svc.atualizarPopupTrabalho("Iniciando Gemini…", "NÃO MEXA · Operando Gemini")

            if (cena.fase == FaseCenaFlow.PREPARAR) {
                val item = requireNotNull(dao.postagem(id))
                val foto = File(requireNotNull(FotosBase.Conjunto.de(item.fotosBase).usadas.firstOrNull()))
                val uri = FlowRepositorio.exportarFoto(svc, id, foto)

                // Abertura a frio: se o Gemini não estiver aberto em primeiro plano com a interface
                // carregada, aquecemos o processo antes de disparar o ACTION_SEND. Quando o app
                // estava totalmente fechado, o trampoline de compartilhamento podia perder o anexo.
                if (svc.raizAlvo(PACOTE) == null || !geminiCarregado(ui.nos())) {
                    svc.atualizarPopupTrabalho("Abrindo Gemini a frio…")
                    ui.garantirAppAberto(
                        pacoteAlvo = PACOTE,
                        pacoteLancador = PACOTE_ATALHO,
                        timeoutMs = 40_000L,
                        mensagem = "O Gemini não abriu a tempo. Verifique se o aplicativo está logado.",
                    ) { geminiCarregado(it) }
                    delay(1_000)
                }

                // Se já houver aviso explícito de limite na tela antes de enviar, salva o tempo e alterna já.
                val avisoInicial = coletarMensagensSistema(ui.todosNos())
                if (RecusaGeracao.confirmada(avisoInicial)) {
                    CotaGemini.registrarLimite(svc, avisoInicial)
                    val resumo = CotaGemini.resumoEspera(svc) ?: "Gemini indisponível"
                    error("$resumo: ${avisoInicial.take(220)}")
                }

                fun enviarIntentFoto() {
                    val enviar = Intent(Intent.ACTION_SEND).setType("image/*").setPackage(PACOTE_ATALHO)
                        .putExtra(Intent.EXTRA_STREAM, uri).putExtra(Intent.EXTRA_TEXT, prompt)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    enviar.clipData = ClipData.newRawUri("Produto", uri)
                    svc.startActivity(enviar)
                }

                svc.atualizarPopupTrabalho("Enviando foto para o Gemini…")
                var anexoConfirmado = false
                for (tentativaShare in 1..2) {
                    enviarIntentFoto()
                    ui.esperar("O Gemini não abriu o campo da solicitação.", 35_000) { it.editable }
                    // Aguarda a miniatura/anexo aparecer (em abertura a frio leva alguns segundos após o campo)
                    val prazoAnexo = SystemClock.elapsedRealtime() + 14_000L
                    while (SystemClock.elapsedRealtime() < prazoAnexo) {
                        if (temAnexoFoto(ui.todosNos())) {
                            anexoConfirmado = true
                            break
                        }
                        delay(400)
                    }
                    if (anexoConfirmado) break
                    FabricaLog.w("GeminiAuto", "Anexo da foto não apareceu na tentativa $tentativaShare de compartilhamento; reenviando intent.")
                    delay(1_000)
                }
                check(anexoConfirmado) { "O Gemini não confirmou a foto anexada. Nenhum pedido foi enviado." }

                svc.atualizarPopupTrabalho("Preenchendo prompt no Gemini…")
                val campo = ui.esperar("Campo do prompt no Gemini indisponível.", 15_000) { it.editable }
                ui.preencher(campo, prompt)
                check(temAnexoFoto(ui.todosNos())) { "A foto anexada sumiu antes do envio. Nenhum pedido foi enviado." }

                val avisoAntesEnvio = coletarMensagensSistema(ui.todosNos())
                if (RecusaGeracao.confirmada(avisoAntesEnvio)) {
                    CotaGemini.registrarLimite(svc, avisoAntesEnvio)
                    val resumo = CotaGemini.resumoEspera(svc) ?: "Gemini indisponível"
                    error("$resumo: ${avisoAntesEnvio.take(220)}")
                }

                val botaoEnviar = run {
                    val fim = SystemClock.elapsedRealtime() + 18_000L
                    do {
                        EnvioGemini.localizar(ui.nos())?.let { return@run it }
                        delay(350)
                    } while (SystemClock.elapsedRealtime() < fim)
                    error("Botão Enviar indisponível no Gemini. Nenhum pedido foi enviado.")
                }
                conferir()
                // Intenção durável imediatamente ANTES do clique que pode consumir cota.
                salvar(cena.armarEnvio(System.currentTimeMillis()))
                svc.atualizarPopupTrabalho("Enviando pedido ao Gemini…")
                ui.tocar(botaoEnviar)
                cena = sessao.cenas.single()
            }

            if (cena.fase in setOf(FaseCenaFlow.ENVIO_ARMADO, FaseCenaFlow.GERANDO)) {
                if (svc.raizAlvo(PACOTE) == null) {
                    svc.atualizarPopupTrabalho("Reabrindo Gemini para acompanhar…")
                    ui.garantirAppAberto(PACOTE, PACOTE_ATALHO, 30_000L, "Não foi possível reabrir o Gemini.") { geminiCarregado(it) }
                }
                svc.atualizarPopupTrabalho("Confirmando envio no Gemini…")
                ui.esperar("Abra a conversa desta solicitação no Gemini para retomar; nenhum novo envio foi feito.", 35_000) {
                    it.texto.contains(marca) || it.texto.contains(projeto)
                }
                var pronto = false
                for (tentativa in 0 until 200) {
                    conferir()
                    if (tentativa % 5 == 0) {
                        svc.atualizarPopupTrabalho("Gerando vídeo no Gemini (${tentativa * 3}s)…")
                    }
                    val nos = ui.todosNos()
                    if (nos.any { it.resourceId.endsWith("/assistant_robin_toucan_video_gen_player") }) {
                        pronto = true
                        break
                    }
                    val resposta = coletarRespostaGemini(nos)
                    val todasMensagens = coletarMensagensSistema(nos)
                    val textoRecusa = when {
                        RecusaGeracao.confirmada(resposta) -> resposta
                        RecusaGeracao.confirmada(todasMensagens) -> todasMensagens
                        else -> null
                    }
                    if (textoRecusa != null) {
                        CotaGemini.registrarLimite(svc, textoRecusa)
                        val resumo = CotaGemini.resumoEspera(svc) ?: "Gemini indisponível"
                        salvar(cena.confirmarFalha(textoRecusa, System.currentTimeMillis()))
                        error("$resumo · ${textoRecusa.take(220)}")
                    }
                    delay(3_000)
                }
                check(pronto) { "O Gemini não confirmou o vídeo. Retome a mesma conversa, sem reenviar." }
                salvar(cena.observarResultado(marca))
                cena = sessao.cenas.single()
            }

            if (cena.fase == FaseCenaFlow.RESULTADO) {
                if (svc.raizAlvo(PACOTE) == null) {
                    ui.garantirAppAberto(PACOTE, PACOTE_ATALHO, 30_000L, "Não foi possível reabrir o Gemini.") { geminiCarregado(it) }
                }
                svc.atualizarPopupTrabalho("Baixando vídeo do Gemini…")
                ui.esperar("Abra a conversa desta solicitação no Gemini antes de baixar.", 25_000) {
                    it.texto.contains(marca) || it.texto.contains(projeto)
                }
                ui.tocar(ui.esperar("Player do Gemini indisponível.", 20_000) {
                    it.contentDesc in setOf("Mostrar controles do player", "Show player controls")
                })
                val baixar = ui.esperar("Controle de download do vídeo indisponível no Gemini.", 20_000) {
                    it.contentDesc.contains("download", true) || it.contentDesc.contains("Baixar", true)
                }
                val antes = FlowDownloads.listar(svc).map { it.id }.toSet()
                salvar(cena.armarDownload(System.currentTimeMillis(), antes))
                ui.tocar(baixar)
                cena = sessao.cenas.single()
            }

            if (cena.fase == FaseCenaFlow.BAIXANDO) {
                svc.atualizarPopupTrabalho("Aguardando download do Gemini…")
                var uri: String? = null
                for (tentativa in 0 until 60) {
                    conferir()
                    val novos = FlowDownloads.listar(svc).filter { it.id !in cena.videosAntesDownload && !it.pendente && it.bytes > 0 && it.dono == PACOTE }
                    check(novos.size <= 1) { "Downloads ambíguos; nenhum vídeo foi importado." }
                    if (novos.size == 1) {
                        salvar(cena.observarDownload(novos.single().uri, novos.single().id))
                        uri = novos.single().uri
                        break
                    }
                    delay(2_000)
                }
                check(uri != null) { "Download do Gemini não confirmado. Não será repetido automaticamente." }
                cena = sessao.cenas.single()
            }

            if (cena.fase == FaseCenaFlow.IMPORTANDO) {
                svc.atualizarPopupTrabalho("Validando clipe do Gemini…")
                FlowRepositorio.importar(svc, pacote, 0, Uri.parse(cena.videoUri))
                val arquivo = FlowRepositorio.clipe(svc, id, 0)
                VideoRenderEngine.validarClipeFlow(arquivo, duracaoEsperadaUs = 10_000_000L, proporcaoEsperada = 9.0 / 16.0)
                salvar(cena.concluir(VideoRenderEngine(svc).hash(arquivo)))
            }
            check(sessao.concluida) { "A sessão do Gemini não foi concluída corretamente." }
            svc.atualizarPopupTrabalho("Iniciando montagem final…")
            FlowRepositorio.montar(svc, id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            FlowAutoStore.alterar(svc, id, pacote.versao) { it.copy(ultimoErro = e.message ?: "Falha no Gemini.") }
            dao.mudarEstado(id, Estado.AGUARDANDO_FLOW.name, Estado.AGUARDANDO_FLOW.name, e.message, System.currentTimeMillis())
            throw e
        }
    }
}
