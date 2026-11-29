package br.fabricaafiliados.autonomo

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Uma intenção de envio persistida impede gerar novamente após interrupção. */
internal object GeminiAutomatico {
    const val PACOTE = "com.google.android.googlequicksearchbox"
    const val PACOTE_ATALHO = "com.google.android.apps.bard"

    internal fun geminiCarregado(nos: List<CandidatoNo>): Boolean =
        nos.any {
            it.editable ||
                it.resourceId.contains("assistant_robin_") ||
                it.resourceId.contains("gemini_chat_") ||
                it.contentDesc.equals("Enviar", true) ||
                it.contentDesc.equals("Mostrar controles do player", true) ||
                it.contentDesc.equals("Show player controls", true)
        }

    suspend fun executar(svc: ShopeeAutoPosterService, id: Long) {
        VolumeAutomacao.zerar(svc)
        while (true) {
            try { executarConta(svc, id); return }
            catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                val pacote = requireNotNull(FlowRepositorio.carregar(svc, id))
                val dao = FabricaDb.obter(svc).dao()
                if (alternarConta(svc, dao, pacote) == null) throw e
                svc.atualizarPopupTrabalho("Conta indisponível. Tentando outra conta Gemini…")
            }
        }
    }

    internal suspend fun alternarConta(c: Context, dao: FabricaDao, pacote: PacoteFlow): PacoteFlow? {
        val sessao = FlowAutoStore.obter(c, pacote.id) ?: return null
        if (!OrdemGeracao.usaGemini(pacote.motor) || sessao.versaoPacote != pacote.versao || sessao.cancelada ||
            !OrdemGeracao.podeAlternar(sessao.cenas)) return null
        val conta = ContasGemini.vinculada(c, pacote) ?: return null
        val tentadas = (pacote.contasGeminiTentadas + conta).distinct()
        if (ContasGemini.disponivel(c, tentadas = tentadas.toSet()) == null) return null
        val item = dao.postagem(pacote.id) ?: return null
        if (item.estado != Estado.AGUARDANDO_FLOW.name) return null
        FlowRepositorio.arquivarTentativa(c, pacote)
        val novo = FlowRepositorio.preparar(c, pacote.id, dao.produto(item.produtoId)?.titulo.orEmpty(),
            ConteudoUgc(item.roteiro.orEmpty(), item.legenda.orEmpty(), pacote.visual, pacote.direcaoVoz),
            pacote.motor, pacote.ordem, pacote.indisponiveis, tentadas, pacote.correcoesVisuais,
            nivelCriatividade = pacote.nivelCriatividade, roupaComModelo = pacote.roupaComModelo)
        FlowAutoStore.iniciar(c, novo)
        return novo
    }

    private suspend fun executarConta(svc: ShopeeAutoPosterService, id: Long) {
        val pacote = requireNotNull(FlowRepositorio.carregar(svc, id))
        require((OrdemGeracao.usaGemini(pacote.motor) || pacote.storyboard?.video == GeradorStoryboard.GEMINI) && pacote.prompts.size == 1)
        val dao = FabricaDb.obter(svc).dao()
        val ui = FlowInterface(svc, PACOTE)
        var sessao = FlowAutoStore.iniciar(svc, pacote)
        var cena = sessao.cenas.single()
        fun salvar(c: CenaFlowAuto) {
            sessao = FlowAutoStore.alterar(svc, id, pacote.versao) { it.atualizar(c).copy(ultimoErro = null) }
            cena = sessao.cenas.single()
        }
        suspend fun conferir() {
            check(dao.postagem(id)?.estado == Estado.AGUARDANDO_FLOW.name) { "A postagem saiu da geração." }
            check(!FlowAutoStore.obter(svc, id)!!.cancelada) { "Geração cancelada." }
        }
        fun falharConfirmadoEParar(motivo: String, registrarCota: Boolean, falhaObservada: Boolean = true): Nothing {
            val textoLimpo = motivo.trim().ifBlank { "Gemini não conseguiu criar o vídeo." }
            if (cena.envioPorCompartilhamento && !falhaObservada) {
                error("$textoLimpo Pedido de Share/Compartilhar preservado; confira a conversa antes de repetir.")
            }
            val prefixo = if (registrarCota) {
                CotaGemini.registrarLimite(svc, textoLimpo)
                CotaGemini.resumoEspera(svc) ?: "Gemini indisponível"
            } else {
                "Gemini indisponível"
            }
            if (cena.fase in setOf(FaseCenaFlow.ENVIO_ARMADO, FaseCenaFlow.GERANDO)) {
                salvar(cena.confirmarFalha(textoLimpo, System.currentTimeMillis()))
            }
            error("$prefixo · ${textoLimpo.take(220)}")
        }

        try {
            conferir()
            if (sessao.concluida && FlowRepositorio.completos(svc, id)) {
                svc.atualizarPopupTrabalho("Clipe já baixado; iniciando montagem final…")
                FlowRepositorio.montar(svc, id)
                return
            }
            val conversaJaAberta = cena.fase != FaseCenaFlow.PREPARAR &&
                ControlesImagemGemini.pedidoVisivel(ui.todosNos(), cena.projeto)
            if (!conversaJaAberta) ContasGemini.preparar(svc, pacote, cena.fase == FaseCenaFlow.PREPARAR)
            val projeto = cena.projeto
            val marca = "Referência da solicitação: $projeto."
            val prompt = if (pacote.storyboard != null) marca + "\n" + pacote.prompts.single() else pacote.prompts.single() + "\n" + marca
            var conversaStoryboardConfirmada = pacote.storyboard == null
            svc.atualizarPopupTrabalho("Iniciando Gemini…", "NÃO MEXA · Operando Gemini")

            if (cena.fase == FaseCenaFlow.PREPARAR) {
                try {
                    val item = requireNotNull(dao.postagem(id))
                    val fotos = if (pacote.storyboard != null) listOf(StoryboardStore.imagemPronta(svc, pacote))
                        else ReferenciasGemini.selecionar(FotosBase.Conjunto.de(item.fotosBase))
                    check(fotos.isNotEmpty()) { "Fotos de referência indisponíveis." }
                    val uris = fotos.map { FlowRepositorio.exportarFoto(svc, id, it, preservarOutras = true) }
                    var anexos = uris
                    var usandoPrancha = false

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
                    val avisoInicial = MonitorGemini.coletarMensagensSistema(ui.todosNos())
                    if (RecusaGeracao.confirmada(avisoInicial)) {
                        falharConfirmadoEParar(avisoInicial, RecusaGeracao.ehLimiteCota(avisoInicial))
                    }

                    fun enviarIntentFoto() {
                        val enviar = ReferenciasGemini.intent(anexos, prompt)
                        svc.startActivity(enviar)
                    }

                    svc.atualizarPopupTrabalho("Enviando ${fotos.size} foto(s) de referência ao Gemini…")
                    var anexoConfirmado = false
                    for (tentativaShare in 1..2) {
                        if (tentativaShare == 2 && fotos.size > 1) {
                            val prancha = ReferenciasGemini.prancha(svc, id, fotos)
                            anexos = listOf(FlowRepositorio.exportarFoto(svc, id, prancha, preservarOutras = true))
                            usandoPrancha = true
                            FabricaLog.i("GeminiAuto", "Usando prancha com ${fotos.size} fotos após anexos múltiplos não confirmados.")
                        }
                        try { enviarIntentFoto() } catch (e: android.content.ActivityNotFoundException) {
                            if (tentativaShare == 1 && fotos.size > 1) continue else throw e
                        }
                        // Aguarda o campo editável OU o diálogo "This content was automatically added from another app / Share"
                        val prazoCampo = SystemClock.elapsedRealtime() + 35_000L
                        var abriuCampo = false
                        while (SystemClock.elapsedRealtime() < prazoCampo) {
                            conferir()
                            val atuais = ui.todosNos()
                            ui.verificarConfirmacaoEnvioGemini()
                            if (atuais.any { it.editable && it.enabled }) {
                                abriuCampo = true
                                break
                            }
                            delay(350)
                        }
                        if (!abriuCampo && tentativaShare == 1 && fotos.size > 1) continue
                        check(abriuCampo) { "O Gemini não abriu o campo da solicitação." }

                        // Aguarda a miniatura/anexo aparecer (em abertura a frio leva alguns segundos após o campo)
                        val prazoAnexo = SystemClock.elapsedRealtime() + 14_000L
                        while (SystemClock.elapsedRealtime() < prazoAnexo) {
                            conferir()
                            val atuais = ui.todosNos()
                            ui.verificarConfirmacaoEnvioGemini()
                            if (ReferenciasGemini.anexosConfirmados(atuais, anexos.size)) {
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

                    FabricaLog.i("GeminiAuto", "Referências confirmadas: ${fotos.size} foto(s), ${anexos.size} anexo(s), prancha=$usandoPrancha.")
                    svc.atualizarPopupTrabalho("Preenchendo prompt no Gemini…")
                    val campo = ui.esperar("Campo do prompt no Gemini indisponível.", 15_000) { it.editable }
                    ui.preencher(campo, prompt)
                    check(ReferenciasGemini.anexosConfirmados(ui.todosNos(), anexos.size)) { "A foto anexada sumiu antes do envio. Nenhum pedido foi enviado." }

                    val avisoAntesEnvio = MonitorGemini.coletarMensagensSistema(ui.todosNos())
                    if (RecusaGeracao.confirmada(avisoAntesEnvio)) {
                        falharConfirmadoEParar(avisoAntesEnvio, RecusaGeracao.ehLimiteCota(avisoAntesEnvio))
                    }

                    val botaoEnviar = ui.prepararEnvioGemini(prompt, anexos.size, conferir = ::conferir)
                    conferir()
                    // Intenção durável imediatamente ANTES do clique que pode consumir cota.
                    salvar(cena.armarEnvio(System.currentTimeMillis()))
                    svc.atualizarPopupTrabalho("Enviando pedido ao Gemini…")
                    ui.tocar(botaoEnviar)
                } catch (confirmacao: ConfirmacaoEnvioGemini) {
                    conferir()
                    salvar(cena.armarCompartilhamento(System.currentTimeMillis()))
                    svc.atualizarPopupTrabalho("Confirmando envio em Share/Compartilhar…")
                    ui.tocar(confirmacao.botao)
                    // Segue direto para observar o pedido. Nunca toca Enviar depois de Share.
                }
            }

            if (cena.fase in setOf(FaseCenaFlow.ENVIO_ARMADO, FaseCenaFlow.GERANDO)) {
                if (svc.raizAlvo(PACOTE) == null) {
                    svc.atualizarPopupTrabalho("Reabrindo Gemini para acompanhar…")
                    ui.garantirAppAberto(PACOTE, PACOTE_ATALHO, 30_000L, "Não foi possível reabrir o Gemini.") { geminiCarregado(it) }
                }
                svc.atualizarPopupTrabalho("Confirmando envio no Gemini…")

                // Confirma envio sem confundir com o próprio campo editável e já detectando recusa/cota imediata.
                val inicioConfirmacao = SystemClock.elapsedRealtime()
                val prazoConfirmacao = inicioConfirmacao + 25_000L
                var envioConfirmado = false
                var reenviouPorCampoPreso = false
                while (SystemClock.elapsedRealtime() < prazoConfirmacao) {
                    conferir()
                    val nos = ui.todosNos()
                    if (ControlesImagemGemini.pedidoVisivel(nos, projeto)) conversaStoryboardConfirmada = true
                    when (val estado = MonitorGemini.avaliar(nos)) {
                        is EstadoMonitorGemini.Recusa -> falharConfirmadoEParar(estado.motivo, estado.ehLimiteCota)
                        is EstadoMonitorGemini.VideoPronto,
                        is EstadoMonitorGemini.Gerando,
                        is EstadoMonitorGemini.RespostaSemVideo -> {
                            if (conversaStoryboardConfirmada) {
                                envioConfirmado = true
                                break
                            }
                        }
                        EstadoMonitorGemini.Aguardando -> {
                            if ((pacote.storyboard == null && MonitorGemini.mensagemUsuarioVisivel(nos, marca, projeto)) ||
                                ControlesImagemGemini.pedidoVisivel(nos, projeto)) {
                                conversaStoryboardConfirmada = true
                                envioConfirmado = true
                                break
                            }
                            if (pacote.storyboard == null && !cena.envioPorCompartilhamento && !reenviouPorCampoPreso &&
                                SystemClock.elapsedRealtime() - inicioConfirmacao >= 8_000L &&
                                MonitorGemini.promptAindaNoCampo(nos, projeto)
                            ) {
                                EnvioGemini.localizar(ui.nos())?.let { btn ->
                                    FabricaLog.w("GeminiAuto", "Prompt permaneceu no campo após o primeiro toque em Enviar; tentando tocar Enviar novamente.")
                                    reenviouPorCampoPreso = true
                                    ui.tocar(btn)
                                }
                            }
                        }
                    }
                    delay(500)
                }
                if (!envioConfirmado) {
                    val nosFinais = ui.todosNos()
                    if (!cena.envioPorCompartilhamento && MonitorGemini.promptAindaNoCampo(nosFinais, projeto)) {
                        falharConfirmadoEParar("O Gemini não aceitou o envio do pedido (prompt permaneceu no campo).", registrarCota = false)
                    }
                    error("Abra a conversa desta solicitação no Gemini para retomar; nenhum novo envio foi feito.")
                }

                var pronto = false
                var viuGerando = cena.fase == FaseCenaFlow.GERANDO
                var ultimaRespostaSemVideo: String? = null
                var ciclosRespostaEstavel = 0
                var ciclosAguardando = 0
                var ciclosAposGerandoSumir = 0

                for (tentativa in 0 until 140) {
                    conferir()
                    if (tentativa % 5 == 0) {
                        svc.atualizarPopupTrabalho("Gerando vídeo no Gemini (${tentativa * 3}s)…")
                    }
                    val nos = ui.todosNos()
                    if (ControlesImagemGemini.pedidoVisivel(nos, projeto)) conversaStoryboardConfirmada = true
                    when (val estado = MonitorGemini.avaliar(nos)) {
                        is EstadoMonitorGemini.VideoPronto -> {
                            pronto = true
                            break
                        }
                        is EstadoMonitorGemini.Recusa -> {
                            falharConfirmadoEParar(estado.motivo, estado.ehLimiteCota)
                        }
                        is EstadoMonitorGemini.Gerando -> {
                            viuGerando = true
                            ciclosAguardando = 0
                            ciclosAposGerandoSumir = 0
                            ultimaRespostaSemVideo = null
                            ciclosRespostaEstavel = 0
                            if (cena.fase != FaseCenaFlow.GERANDO) {
                                salvar(cena.observarEnvio(System.currentTimeMillis()))
                            }
                        }
                        is EstadoMonitorGemini.RespostaSemVideo -> {
                            ciclosAguardando = 0
                            if (estado.texto == ultimaRespostaSemVideo) {
                                ciclosRespostaEstavel++
                            } else {
                                ultimaRespostaSemVideo = estado.texto
                                ciclosRespostaEstavel = 1
                            }
                            // 5 ciclos (~15s) com a mesma resposta de texto, sem indicador de geração e sem player:
                            // O Gemini respondeu sem criar vídeo; tenta a próxima conta antes de trocar de motor.
                            if (ciclosRespostaEstavel >= 5) {
                                FabricaLog.w("GeminiAuto", "Gemini finalizou com resposta textual sem vídeo: ${estado.texto.take(220)}")
                                falharConfirmadoEParar(
                                    "Gemini respondeu sem gerar vídeo: ${estado.texto.take(220)}",
                                    registrarCota = RecusaGeracao.ehLimiteCota(estado.texto),
                                    falhaObservada = false,
                                )
                            }
                        }
                        is EstadoMonitorGemini.Aguardando -> {
                            ciclosAguardando++
                            if (viuGerando) {
                                ciclosAposGerandoSumir++
                                // Estava gerando, o indicador sumiu e o player não apareceu por ~30s -> falhou sem vídeo.
                                if (ciclosAposGerandoSumir >= 10) {
                                    falharConfirmadoEParar(
                                        "A geração no Gemini encerrou sem produzir vídeo.",
                                        registrarCota = false,
                                        falhaObservada = false,
                                    )
                                }
                            } else if (ciclosAguardando >= 25) {
                                // ~75s sem iniciar geração nem exibir resposta -> Gemini travado/sem suporte de vídeo.
                                falharConfirmadoEParar(
                                    "O Gemini não iniciou a geração de vídeo após 75s.",
                                    registrarCota = false,
                                    falhaObservada = false,
                                )
                            }
                        }
                    }
                    delay(3_000)
                }
                if (!pronto) {
                    falharConfirmadoEParar(
                        "O Gemini excedeu o tempo máximo sem entregar o vídeo.",
                        registrarCota = false,
                        falhaObservada = false,
                    )
                }
                salvar(cena.observarResultado(marca))
            }

            if (cena.fase == FaseCenaFlow.RESULTADO) {
                if (svc.raizAlvo(PACOTE) == null) {
                    ui.garantirAppAberto(PACOTE, PACOTE_ATALHO, 30_000L, "Não foi possível reabrir o Gemini.") { geminiCarregado(it) }
                }
                check(conversaStoryboardConfirmada || ControlesImagemGemini.pedidoVisivel(ui.todosNos(), projeto)) { "Abra a conversa deste Storyboard no Gemini antes de baixar o vídeo." }
                svc.atualizarPopupTrabalho("Baixando vídeo do Gemini…")
                ui.esperar("Abra a conversa desta solicitação no Gemini antes de baixar.", 25_000) {
                    it.texto.contains(marca) || it.texto.contains(projeto) ||
                        it.resourceId.endsWith("/assistant_robin_toucan_video_gen_player") ||
                        it.contentDesc in setOf("Mostrar controles do player", "Show player controls")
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
            }

            if (cena.fase == FaseCenaFlow.IMPORTANDO) {
                svc.atualizarPopupTrabalho("Validando clipe do Gemini…")
                FlowRepositorio.importar(svc, pacote, 0, Uri.parse(cena.videoUri))
                val arquivo = FlowRepositorio.clipe(svc, id, 0)
                VideoRenderEngine.validarClipeFlow(arquivo, proporcaoEsperada = 9.0 / 16.0)
                withContext(Dispatchers.IO) {
                    LimpezaArmazenamento.removerDownloadTemporarioFlow(svc, cena.videoUri)
                    FlowRepositorio.limparFotoReferencia(svc, id)
                }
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
