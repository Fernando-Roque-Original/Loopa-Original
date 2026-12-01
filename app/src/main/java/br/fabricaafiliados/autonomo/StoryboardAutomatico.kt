package br.fabricaafiliados.autonomo

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Uma imagem durável é a única referência entregue à etapa de vídeo, inclusive entre provedores. */
internal object StoryboardAutomatico {
    suspend fun executar(svc: ShopeeAutoPosterService, id: Long) {
        val pacote = requireNotNull(FlowRepositorio.carregar(svc, id))
        val plano = requireNotNull(pacote.storyboard)
        FlowAutoStore.iniciar(svc, pacote)
        suspend fun conferir() {
            check(FlowRepositorio.carregar(svc, id)?.versao == pacote.versao) { "Pacote Storyboard substituído." }
            check(FabricaDb.obter(svc).dao().postagem(id)?.estado == Estado.AGUARDANDO_FLOW.name) { "A postagem saiu da geração." }
            check(FlowAutoStore.obter(svc, id)?.cancelada == false) { "Storyboard cancelado." }
        }
        conferir()
        var registro = withContext(Dispatchers.IO) { StoryboardStore.obter(svc, pacote) }
        if (registro.fase != FaseImagemStoryboard.PRONTA) {
            exigirProvedor(svc, plano.imagem)
            svc.atualizarPopupTrabalho("Storyboard · Etapa 1/2 · Imagem no ${plano.imagem.titulo}")
            when (plano.imagem) {
                GeradorStoryboard.FLOW -> StoryboardImagemFlow.executar(svc, pacote, ::conferir)
                GeradorStoryboard.GEMINI -> StoryboardImagemGemini.executar(svc, pacote, ::conferir)
            }
            registro = withContext(Dispatchers.IO) { StoryboardStore.obter(svc, pacote) }
        }
        check(registro.fase == FaseImagemStoryboard.PRONTA)
        withContext(Dispatchers.IO) { StoryboardStore.imagemPronta(svc, pacote) }
        if (pacote.roupaComModelo) {
            svc.atualizarPopupTrabalho("Conferindo a roupa nos seis painéis antes de animar…")
            val parecer = withContext(Dispatchers.IO) {
                val dao = FabricaDb.obter(svc).dao()
                val item = requireNotNull(dao.postagem(id))
                AnaliseVideoProduto.conferirStoryboardRoupa(svc, pacote,
                    ReferenciasGemini.selecionar(FotosBase.Conjunto.de(item.fotosBase)),
                    dao.produto(item.produtoId)?.titulo.orEmpty())
            }
            check(parecer.aprovado) { parecer.motivo }
        }
        conferir()
        exigirProvedor(svc, plano.video)
        svc.atualizarPopupTrabalho("Storyboard · Etapa 2/2 · ${pacote.prompts.size} ${if (pacote.prompts.size == 1) "vídeo" else "trechos"} no ${plano.video.titulo} · Imagem salva")
        when (plano.video) {
            GeradorStoryboard.FLOW -> FlowAutomatico.executar(svc, id)
            GeradorStoryboard.GEMINI -> GeminiAutomatico.executar(svc, id)
        }
    }
    private fun exigirProvedor(svc: ShopeeAutoPosterService, gerador: GeradorStoryboard) {
        check(FlowRepositorio.ativo(svc, gerador.chave)) { "${gerador.titulo} está desativado nas configurações." }
        val pkg = if (gerador == GeradorStoryboard.FLOW) FlowRepositorio.PACOTE_GOOGLE else GeminiAutomatico.PACOTE_ATALHO
        check(svc.packageManager.getLaunchIntentForPackage(pkg) != null) { "Instale e conecte o ${gerador.titulo}." }
        check(Conectividade.online(svc)) { "Sem conexão para o ${gerador.titulo}." }
    }
    internal suspend fun aguardarDownload(svc: ShopeeAutoPosterService, p: PacoteFlow, conferir: suspend () -> Unit) {
        repeat(60) {
            conferir()
            val pronto = withContext(Dispatchers.IO) {
                val r = StoryboardStore.obter(svc, p)
                DownloadsImagemStoryboard.selecionar(DownloadsImagemStoryboard.listar(svc), r)?.also {
                    StoryboardStore.importar(svc, p, Uri.parse(it.uri))
                }
            }
            if (pronto != null) return
            delay(1000)
        }
        error("Download da imagem não confirmado. O pedido foi preservado; retome sem gerar outra imagem.")
    }
}

internal object StoryboardImagemFlow {
    suspend fun executar(svc: ShopeeAutoPosterService, p: PacoteFlow, conferir: suspend () -> Unit) {
        suspend fun registrarFalha(motivo: String) = withContext(Dispatchers.IO) {
            val r = StoryboardStore.obter(svc, p)
            if (r.fase == FaseImagemStoryboard.ENVIO_ARMADO) StoryboardStore.salvar(svc, p, r.confirmarFalha(motivo))
        }
        try {
            executarInterno(svc, p, conferir)
        } catch (e: FlowRecusaException) {
            if (e.confirmada) registrarFalha(e.detalhe)
            throw e
        } catch (e: FlowSemCreditosException) {
            if (e.confirmada) registrarFalha(e.message.orEmpty())
            throw e
        }
    }
    private suspend fun executarInterno(svc: ShopeeAutoPosterService, p: PacoteFlow, conferir: suspend () -> Unit) {
        val ui = FlowInterface(svc)
        val projeto = "FAB${p.id}-${p.versao.toString(36)}-IMG"
        var r = withContext(Dispatchers.IO) { StoryboardStore.obter(svc, p) }
        check(r.fase != FaseImagemStoryboard.FALHOU_CONFIRMADO) {
            "O Flow confirmou que a imagem falhou. Use Preparar nova imagem do Storyboard após verificar o Flow. ${r.falha.orEmpty()}"
        }
        fun salvar(novo: ImagemStoryboard) { StoryboardStore.salvar(svc, p, novo); r = novo }
        if (r.fase == FaseImagemStoryboard.BAIXANDO) {
            StoryboardAutomatico.aguardarDownload(svc, p, conferir); return
        }
        suspend fun confirmarDownload() {
            val botao = ui.prepararConfirmacaoDownloadImagem()
            conferir()
            salvar(r.confirmarDownload())
            if (botao != null) ui.tocar(botao)
        }
        if (r.fase == FaseImagemStoryboard.OPCOES_DOWNLOAD) {
            ui.garantirAppAberto(pronto = { lista -> lista.any { it.contentDesc.contains("Baixar", true) || it.contentDesc.contains("Download", true) } })
            confirmarDownload()
            StoryboardAutomatico.aguardarDownload(svc, p, conferir); return
        }
        var trocasConta = 0
        val maxTrocas = RotacaoContasFlow.limiteTrocas(ContasFlow.efetivas(svc).size)
        while (r.fase == FaseImagemStoryboard.PREPARAR) {
            PausaFlow.exigirDisponivel(svc)
            try {
                ui.projeto(projeto, criarSeAusente = true)
                ui.imagens()
                val item = requireNotNull(FabricaDb.obter(svc).dao().postagem(p.id))
                val foto = withContext(Dispatchers.IO) {
                    ReferenciasGemini.paraFlow(svc, p.id, FotosBase.Conjunto.de(item.fotosBase), multiplas = true)
                }
                val hash = withContext(Dispatchers.IO) {
                    FlowRepositorio.exportarFoto(svc, p.id, foto, preservarOutras = true, forcarTopo = true)
                    VideoRenderEngine(svc).hash(foto)
                }
                var recursos = ui.nos().filter(ui::ehRecursoValido)
                check(recursos.size <= 1) { "O projeto de imagem tem recursos sem recibo; confira o Storyboard." }
                if (recursos.isEmpty()) {
                    ui.anexar("FAB-FLOW-${p.id}-${hash.take(12)}.${foto.extension}")
                    recursos = ui.nos().filter(ui::ehRecursoValido)
                }
                val referencia = recursos.single()
                check(RecursosFlow.interpretar(referencia.contentDesc)?.quantidade == 1) { "O projeto de imagem já tem resultado sem recibo." }
                ui.prepararGeracaoStoryboard(p.promptStoryboard, referencia.contentDesc)
                conferir()
                salvar(r.armar(setOf(referencia.contentDesc), System.currentTimeMillis()))
                ui.gerar(p.promptStoryboard)
            } catch (e: FlowSemCreditosException) {
                val fasePersistida = withContext(Dispatchers.IO) { StoryboardStore.obter(svc, p).fase }
                if (fasePersistida == FaseImagemStoryboard.PREPARAR && trocasConta < maxTrocas) {
                    FabricaLog.w("FlowAuto", "Créditos esgotados no Flow ao preparar imagem Storyboard; tentando alternar conta (${trocasConta + 1}/$maxTrocas).")
                    val trocou = runCatching { ui.trocarContaFlow(svc, marcarSemCreditos = true) }.getOrDefault(false)
                    if (trocou) {
                        trocasConta++
                        continue
                    }
                }
                throw e
            }
        }
        if (r.fase == FaseImagemStoryboard.ENVIO_ARMADO) {
            ui.projeto(projeto, criarSeAusente = false)
            ui.imagens()
            for (tentativa in 0 until 100) {
                conferir()
                val nos = ui.todosNos()
                val texto = ui.textoVisivelNaoEditavel(nos)
                PausaFlow.conferirResposta(svc, texto)
                val resultados = nos.filter { ui.ehRecursoValido(it) && RecursosFlow.novo(it.contentDesc, r.referencias) }
                check(resultados.size <= 1) { "Resultado da imagem ambíguo." }
                val gerando = nos.any { it.clickable && (it.contentDesc.contains("Gerando", true) || it.contentDesc.contains("Generating", true)) }
                if (!gerando && resultados.size == 1) {
                    salvar(r.receber(resultados.single().contentDesc))
                    break
                }
                if (r.fase == FaseImagemStoryboard.ENVIO_ARMADO) delay(3000)
            }
            check(r.fase == FaseImagemStoryboard.RESULTADO) { "Imagem ainda não confirmada. Retome para acompanhar o mesmo pedido." }
        }
        if (r.fase == FaseImagemStoryboard.RESULTADO) {
            ui.menuDownloadImagem(projeto, requireNotNull(r.resultado))
            val antes = withContext(Dispatchers.IO) { DownloadsImagemStoryboard.listar(svc).map { it.id }.toSet() }
            conferir()
            salvar(r.abrirOpcoesDownload(antes, System.currentTimeMillis()))
            ui.baixar()
            confirmarDownload()
        }
        StoryboardAutomatico.aguardarDownload(svc, p, conferir)
    }
}
