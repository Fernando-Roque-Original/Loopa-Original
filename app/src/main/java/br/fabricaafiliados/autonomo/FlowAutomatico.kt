package br.fabricaafiliados.autonomo

import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Orquestra o Google Flow no mesmo executor que controla a Shopee, sem disputa pela tela.
 *
 * - Usa até 3 fotos reais do anúncio individualmente (1 foto limpa por cena, sem colagem);
 * - Rodízio proativo de contas Google no Flow a cada vídeo (igual ao Gemini) + troca automática
 *   ao atingir limite de créditos (até 4 contas);
 * - Suporte a versões do Flow com grade unificada ou download direto sem diálogo de resolução;
 * - Deduplicação de `mediaIdsJaImportados` e SHA-256 entre todas as cenas;
 * - Pausas humanizadas (`PausaAcao`) e limpeza automática de temporários.
 */
internal object FlowAutomatico {

    suspend fun executar(svc: ShopeeAutoPosterService, id: Long) {
        VolumeAutomacao.zerar(svc)
        val pacote = FlowRepositorio.carregar(svc, id) ?: error("Pacote Flow indisponível.")
        val dao = FabricaDb.obter(svc).dao()
        suspend fun conferir() {
            check(dao.postagem(id)?.estado == Estado.AGUARDANDO_FLOW.name) { "A postagem saiu da geração do Flow." }
            val atual = FlowAutoStore.obter(svc, id) ?: error("Sessão indisponível.")
            atual.conferirVersao(pacote.versao)
            check(!atual.cancelada) { "Postagem removida da fila." }
        }
        var sessao = withContext(Dispatchers.IO) {
            if (FlowAutoStore.obter(svc, id) == null) {
                check((0 until pacote.prompts.size).none { FlowRepositorio.clipe(svc, id, it).isFile }) {
                    "Há clipes do modo anterior sem recibos de geração. Monte os clipes já importados ou prepare outro pacote."
                }
            }
            FlowAutoStore.iniciar(svc, pacote)
        }
        val pastaFlow = File(svc.filesDir, "flow/$id").apply { mkdirs() }
        try {
            conferir()
            dao.mudarEstado(
                id,
                Estado.AGUARDANDO_FLOW.name,
                Estado.AGUARDANDO_FLOW.name,
                "Geração automática (${pacote.prompts.size} cenas) no Google Flow em andamento.",
                System.currentTimeMillis(),
            )
            sessao = FlowAutoStore.alterar(svc, id, pacote.versao) { atual ->
                val s = atual.copy(ultimoErro = null)
                s.proximaCena?.let { s.atualizar(it.copy(ultimoErro = null)) } ?: s
            }
            val item = dao.postagem(id) ?: error("Postagem indisponível.")
            val fotosReais = withContext(Dispatchers.IO) {
                if (pacote.storyboard != null) return@withContext listOf(StoryboardStore.imagemPronta(svc, pacote))
                val conjunto = FotosBase.Conjunto.de(item.fotosBase)
                ReferenciasGemini.selecionar(conjunto).ifEmpty {
                    listOf(ReferenciasGemini.paraFlow(svc, id, conjunto, multiplas = false))
                }
            }
            FabricaLog.i(
                "FlowAuto",
                "Anúncio $id: ${fotosReais.size} foto(s) real(is) selecionada(s) para ${sessao.cenas.size} cena(s) individuais.",
            )

            if (sessao.proximaCena?.proximaAcao in setOf(AcaoCenaFlow.PREPARAR_INTERFACE, AcaoCenaFlow.REPETIR_FALHA_CONFIRMADA)) {
                PausaFlow.exigirDisponivel(svc)
            }
            val ui = FlowInterface(svc)
            var trocasConta = 0
            svc.atualizarPopupTrabalho("Iniciando Google Flow…", "NÃO MEXA · Operando Flow")

            // Rodízio proativo de conta por vídeo (igual ao Gemini) antes de iniciar a primeira cena.
            val iniciandoVideoNovo = sessao.cenas.all { it.fase == FaseCenaFlow.PREPARAR }
            if (iniciandoVideoNovo && ContasFlow.rotacionarCadaVideo(svc) && ContasFlow.efetivas(svc).size > 1) {
                val alvoRodizio = ContasFlow.proximaParaRodizio(svc)
                if (!alvoRodizio.isNullOrBlank()) {
                    FabricaLog.i("ContasFlow", "Rodízio proativo antes do vídeo #$id (alvo=${RotacaoContasFlow.chave(alvoRodizio)}).")
                    svc.atualizarPopupTrabalho("Alternando conta Flow (rodízio)…")
                    runCatching {
                        ui.trocarContaFlow(svc, marcarSemCreditos = false, emailAlvo = alvoRodizio)
                    }.onFailure {
                        FabricaLog.w("ContasFlow", "Rodízio proativo não alternou conta (seguindo na conta ativa): ${it.message}")
                    }
                }
            }

            while (!sessao.concluida) {
                conferir()
                val cena = sessao.proximaCena ?: error("Sessão cancelada.")
                val rotuloCena = "${if (pacote.modoComercialStoryboard) "Flow Comercial · " else ""}Cena ${cena.indice + 1}/${sessao.cenas.size}"
                val (arquivoRefCena, arquivoStoryboardDesc) = withContext(Dispatchers.IO) {
                    CacheRecursosFlow.arquivo(pastaFlow, "referencia-flow", cena.projeto, cena.indice, pacote.versao, cena.falhas.isEmpty()) to
                        CacheRecursosFlow.arquivo(pastaFlow, "storyboard-desc", cena.projeto, cena.indice, pacote.versao, cena.falhas.isEmpty())
                }
                FabricaLog.i("FlowAuto", "Anúncio $id, $rotuloCena: ${cena.fase} (comercialStoryboard=${pacote.modoComercialStoryboard})")
                try {
                    when (cena.proximaAcao) {
                        AcaoCenaFlow.PREPARAR_INTERFACE -> {
                            PausaFlow.exigirDisponivel(svc)
                            val fotoCena = fotosReais[cena.indice % fotosReais.size]
                            val (uriCena, hashCena) = withContext(Dispatchers.IO) {
                                FlowRepositorio.exportarFoto(svc, id, fotoCena, preservarOutras = pacote.storyboard != null, forcarTopo = true) to
                                    VideoRenderEngine(svc).hash(fotoCena)
                            }
                            sessao = FlowAutoStore.alterar(svc, id, pacote.versao) {
                                it.copy(referenciaUri = uriCena.toString(), referenciaSha256 = hashCena)
                            }
                            val nomeFotoCena = "FAB-FLOW-$id-${hashCena.take(12)}.${fotoCena.extension}"

                            svc.atualizarPopupTrabalho("$rotuloCena · Abrindo projeto…")
                            ui.projeto(cena.projeto)
                            ui.imagens()
                            val recursosAntes = ui.nos().filter(ui::ehRecursoValido)
                            if (recursosAntes.isEmpty()) {
                                svc.atualizarPopupTrabalho("$rotuloCena · Anexando foto ${(cena.indice % fotosReais.size) + 1}/${fotosReais.size}…")
                                ui.anexar(nomeFotoCena, refsAntes = emptySet())
                            } else {
                                FabricaLog.i("FlowAuto", "$rotuloCena: reutilizando referência já presente no projeto (${recursosAntes.size} válida(s)).")
                            }
                            val referenciaHistorica = withContext(Dispatchers.IO) {
                                arquivoRefCena.takeIf(File::isFile)?.readText()?.trim()?.takeIf(String::isNotBlank)
                            }
                            val refsProjeto = ui.nos().filter(ui::ehRecursoValido)
                            val refAtual = refsProjeto.minByOrNull { it.caixa.top * 10_000 + it.caixa.left }
                            if (refAtual != null && referenciaHistorica == null) {
                                withContext(Dispatchers.IO) { arquivoRefCena.writeText(refAtual.contentDesc) }
                            }

                            if (pacote.storyboard == null && pacote.modoComercialStoryboard && pacote.promptStoryboard.isNotBlank()) {
                                var registro = withContext(Dispatchers.IO) { RegistroStoryboardStore.obter(svc, cena.projeto) }
                                var storyboardDesc = registro?.resultado ?: withContext(Dispatchers.IO) {
                                    arquivoStoryboardDesc.takeIf(File::isFile)?.readText()?.trim()?.takeIf(String::isNotBlank)
                                }
                                if (storyboardDesc == null) {
                                    val refsConhecidas = registro?.referenciasAntes ?: referenciaHistorica?.let { setOf(it) }
                                        ?: refsProjeto.map { it.contentDesc }.toSet()
                                    check(refsConhecidas.isNotEmpty()) { "Referência do Storyboard indisponível." }
                                    val existentes = refsProjeto.filter { RecursosFlow.novo(it.contentDesc, refsConhecidas) }
                                    check(existentes.size <= 1) { "Há mais de um resultado possível para o Storyboard; confira o projeto." }
                                    if (existentes.size == 1) {
                                        // Recupera também projetos gerados pela versão anterior (cartão passou de 1 para 2 itens).
                                        storyboardDesc = existentes.single().contentDesc
                                    } else {
                                        if (registro == null) {
                                            svc.atualizarPopupTrabalho("Etapa 1/2 · Preparando Storyboard 2×3…")
                                            ui.prepararGeracaoStoryboard(pacote.promptStoryboard, refAtual?.contentDesc)
                                            conferir()
                                            registro = RegistroStoryboardFlow(refsConhecidas).armar(System.currentTimeMillis())
                                            withContext(Dispatchers.IO) { RegistroStoryboardStore.salvar(svc, cena.projeto, registro!!) }
                                            ui.gerar(pacote.promptStoryboard)
                                        }
                                        svc.atualizarPopupTrabalho("Etapa 1/2 · Aguardando resultado do Storyboard…")
                                        storyboardDesc = aguardarImagemStoryboard(svc, ui, cena.projeto, refsConhecidas, ::conferir)
                                    }
                                    registro = (registro ?: RegistroStoryboardFlow(refsConhecidas)).concluir(requireNotNull(storyboardDesc))
                                    withContext(Dispatchers.IO) {
                                        RegistroStoryboardStore.salvar(svc, cena.projeto, registro!!)
                                        arquivoStoryboardDesc.writeText(requireNotNull(storyboardDesc))
                                    }
                                    FabricaLog.i("FlowAuto", "Anúncio $id: Storyboard 2×3 confirmado, inclusive em grupo de imagens.")
                                }
                                svc.atualizarPopupTrabalho("Etapa 2/2 · Preparando vídeo comercial…")
                                ui.prepararVideoDeStoryboard(pacote.prompts[cena.indice], requireNotNull(storyboardDesc))
                            } else {
                                svc.atualizarPopupTrabalho("$rotuloCena · Preenchendo prompt…")
                                ui.prepararGeracao(pacote.prompts[cena.indice], refAtual?.contentDesc)
                            }
                            conferir()
                            // Intenção durável ANTES do toque que pode consumir créditos.
                            sessao = FlowAutoStore.alterar(svc, id, pacote.versao) {
                                it.atualizar(it.cenas[cena.indice].armarEnvio(System.currentTimeMillis()))
                            }
                            svc.atualizarPopupTrabalho("$rotuloCena · Iniciando geração de vídeo…")
                            ui.gerar(pacote.prompts[cena.indice])
                        }
                        AcaoCenaFlow.OBSERVAR_GERACAO -> {
                            // O recibo é observado na interface. Nunca repete Gerar após uma interrupção.
                            svc.atualizarPopupTrabalho("$rotuloCena · Gerando vídeo no Flow…")
                            val refsIgnorar = withContext(Dispatchers.IO) {
                                listOfNotNull(
                                    arquivoRefCena.takeIf(File::isFile)?.readText()?.trim()?.takeIf(String::isNotBlank),
                                    arquivoStoryboardDesc.takeIf(File::isFile)?.readText()?.trim()?.takeIf(String::isNotBlank),
                                ).toSet()
                            }
                            aguardarResultado(svc, ui, id, pacote, cena, refsIgnorar, ::conferir)
                            sessao = FlowAutoStore.obter(svc, id)!!
                        }
                        AcaoCenaFlow.REPETIR_FALHA_CONFIRMADA -> {
                            PausaFlow.exigirDisponivel(svc)
                            svc.atualizarPopupTrabalho("$rotuloCena · Preparando nova tentativa…")
                            delay(5_000)
                            conferir()
                            sessao = FlowAutoStore.alterar(svc, id, pacote.versao) {
                                it.atualizar(it.cenas[cena.indice].repetirFalhaConfirmada())
                            }
                        }
                        AcaoCenaFlow.BAIXAR_RESULTADO -> {
                            svc.atualizarPopupTrabalho("$rotuloCena · Abrindo download…")
                            ui.menuDownload(cena)
                            val baselineDireto = withContext(Dispatchers.IO) { FlowDownloads.listar(svc).map { it.id }.toSet() }
                            val inicioDireto = System.currentTimeMillis()
                            ui.baixar()
                            val abriuDialogo = ui.aguardarDialogoDownload(4_500L)
                            sessao = FlowAutoStore.alterar(svc, id, pacote.versao) {
                                if (abriuDialogo) {
                                    it.atualizar(it.cenas[cena.indice].copy(fase = FaseCenaFlow.OPCOES_DOWNLOAD))
                                } else {
                                    FabricaLog.i("FlowAuto", "$rotuloCena: download direto iniciado pelo Flow sem diálogo 720p.")
                                    it.atualizar(it.cenas[cena.indice].armarDownload(inicioDireto, baselineDireto))
                                }
                            }
                        }
                        AcaoCenaFlow.CONFIRMAR_DOWNLOAD -> {
                            svc.atualizarPopupTrabalho("$rotuloCena · Confirmando 720p…")
                            val baselineAntes = withContext(Dispatchers.IO) { FlowDownloads.listar(svc).map { it.id }.toSet() }
                            val inicioAntes = System.currentTimeMillis()
                            val abriuDialogo = ui.opcoesDownload(cena)
                            conferir()
                            if (abriuDialogo) {
                                val baseline = withContext(Dispatchers.IO) { FlowDownloads.listar(svc).map { it.id }.toSet() }
                                sessao = FlowAutoStore.alterar(svc, id, pacote.versao) {
                                    it.atualizar(it.cenas[cena.indice].armarDownload(System.currentTimeMillis(), baseline))
                                }
                                ui.baixar()
                            } else {
                                sessao = FlowAutoStore.alterar(svc, id, pacote.versao) {
                                    it.atualizar(it.cenas[cena.indice].armarDownload(inicioAntes, baselineAntes))
                                }
                            }
                        }
                        AcaoCenaFlow.OBSERVAR_DOWNLOAD -> {
                            svc.atualizarPopupTrabalho("$rotuloCena · Baixando clipe…")
                            var encontrado: VideoBaixadoFlow? = null
                            val jaImportados = withContext(Dispatchers.IO) {
                                FlowAutoStore.mediaIdsJaImportados(svc, id, cena.indice)
                            }
                            for (tentativa in 0 until 100) {
                                conferir()
                                encontrado = withContext(Dispatchers.IO) { FlowDownloads.candidato(svc, cena, jaImportados) }
                                if (encontrado != null) break
                                PausaAcao.polling()
                            }
                            val video = encontrado ?: error("Download não confirmado. A sessão foi preservada; o botão Baixar não será repetido.")
                            sessao = FlowAutoStore.alterar(svc, id, pacote.versao) {
                                it.atualizar(it.cenas[cena.indice].observarDownload(video.uri, video.id))
                            }
                        }
                        AcaoCenaFlow.IMPORTAR -> {
                            svc.atualizarPopupTrabalho("$rotuloCena · Validando clipe…")
                            conferir()
                            FlowRepositorio.importar(svc, pacote, cena.indice, Uri.parse(cena.videoUri))
                            val hashClipe = withContext(Dispatchers.IO) {
                                val clipe = FlowRepositorio.clipe(svc, id, cena.indice)
                                // Aceita tanto 6s quanto 8s do Veo no Flow; a montagem final entrega transição suave.
                                VideoRenderEngine.validarClipeFlow(clipe, duracaoMinUs = 4_000_000L, duracaoMaxUs = 12_500_000L)
                                VideoRenderEngine(svc).hash(clipe).also { h ->
                                    check(sessao.cenas.filter { it.indice != cena.indice }.none { it.sha256 == h }) {
                                        "Clipe duplicado entre cenas do Flow. Confira os downloads."
                                    }
                                }
                            }
                            withContext(Dispatchers.IO) {
                                LimpezaArmazenamento.removerDownloadTemporarioFlow(svc, cena.videoUri)
                            }
                            sessao = FlowAutoStore.alterar(svc, id, pacote.versao) {
                                it.atualizar(it.cenas[cena.indice].concluir(hashClipe))
                            }
                        }
                        AcaoCenaFlow.NENHUMA -> error("A sessão não possui uma cena pendente válida.")
                    }
                } catch (e: FlowRecusaException) {
                    if (e.confirmada) {
                        FlowAutoStore.alterar(svc, id, pacote.versao) { s ->
                            val atual = s.cenas[cena.indice]
                            if (atual.fase in setOf(FaseCenaFlow.ENVIO_ARMADO, FaseCenaFlow.GERANDO))
                                s.atualizar(atual.confirmarFalha(e.detalhe, System.currentTimeMillis())) else s
                        }
                    }
                    sessao = requireNotNull(FlowAutoStore.obter(svc, id))
                    if (e.confirmada && !e.temporaria && sessao.cenas[cena.indice].fase == FaseCenaFlow.FALHOU_CONFIRMADO) continue
                    throw e
                } catch (e: FlowSemCreditosException) {
                    if (e.confirmada) FlowAutoStore.alterar(svc, id, pacote.versao) { s ->
                        val atual = s.cenas[cena.indice]
                        if (atual.fase in setOf(FaseCenaFlow.ENVIO_ARMADO, FaseCenaFlow.GERANDO))
                            s.atualizar(atual.confirmarFalha(e.message.orEmpty(), System.currentTimeMillis())) else s
                    }
                    // O snapshot local pode ser PREPARAR mesmo depois de persistir ENVIO_ARMADO.
                    val cenaPersistida = FlowAutoStore.obter(svc, id)?.cenas?.getOrNull(cena.indice)
                    val maxTrocas = RotacaoContasFlow.limiteTrocas(ContasFlow.efetivas(svc).size)
                    val podeRotacionar = cenaPersistida?.fase in setOf(FaseCenaFlow.PREPARAR, FaseCenaFlow.FALHOU_CONFIRMADO) &&
                        trocasConta < maxTrocas
                    if (podeRotacionar) {
                        FabricaLog.w("FlowAuto", "Créditos esgotados no Flow na cena ${cena.indice + 1}; tentando alternar conta (${trocasConta + 1}/$maxTrocas).")
                        svc.atualizarPopupTrabalho("$rotuloCena · Sem créditos; trocando conta Flow…")
                        val trocou = runCatching { ui.trocarContaFlow(svc, marcarSemCreditos = true) }.getOrDefault(false)
                        if (trocou) {
                            trocasConta++
                            withContext(Dispatchers.IO) { arquivoRefCena.delete() }
                            if (cenaPersistida?.fase == FaseCenaFlow.FALHOU_CONFIRMADO) {
                                sessao = FlowAutoStore.alterar(svc, id, pacote.versao) {
                                    it.atualizar(it.cenas[cena.indice].repetirFalhaConfirmada())
                                }
                            }
                            continue
                        }
                    }
                    throw e
                }
            }
            conferir()
            withContext(Dispatchers.IO) {
                sessao.cenas.forEach { c ->
                    val clipe = FlowRepositorio.clipe(svc, id, c.indice)
                    check(clipe.isFile && VideoRenderEngine(svc).hash(clipe) == c.sha256) {
                        "Um clipe validado da sessão foi alterado ou removido."
                    }
                }
                FlowRepositorio.limparFotoReferencia(svc, id)
            }
            svc.atualizarPopupTrabalho("Iniciando montagem final (transição + trilha)…")
            FlowRepositorio.montar(svc, id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            runCatching {
                FlowAutoStore.alterar(svc, id, pacote.versao) { s ->
                    val mensagem = e.message?.takeIf { it.isNotBlank() } ?: "Falha no Flow."
                    (s.proximaCena?.let { s.atualizar(it.copy(ultimoErro = mensagem)) } ?: s).copy(ultimoErro = mensagem)
                }
            }
            dao.mudarEstado(
                id,
                Estado.AGUARDANDO_FLOW.name,
                Estado.AGUARDANDO_FLOW.name,
                (e.message ?: "Falha no Flow.").take(800),
                System.currentTimeMillis(),
            )
            throw e
        }
    }

    private fun ehCartaoFalhaFlow(n: CandidatoNo): Boolean {
        val desc = listOf(n.contentDesc, n.texto).filter(String::isNotBlank).joinToString(" ")
        if (!n.visible || desc.isBlank()) return false
        return desc.contains("Falhou. Você vai receber um reembolso", true) ||
            desc.contains("Falhou. Não houve cobrança", true) ||
            desc.contains("Failed. You'll receive a refund", true) ||
            desc.contains("Failed. You won't be charged", true) ||
            (n.clickable && (desc.startsWith("Falhou", true) || desc.startsWith("Failed", true)))
    }

    private suspend fun aguardarImagemStoryboard(
        svc: ShopeeAutoPosterService,
        ui: FlowInterface,
        projeto: String,
        refsAntes: Set<String>,
        conferir: suspend () -> Unit,
    ): String {
        ui.projeto(projeto, criarSeAusente = false)
        ui.imagens()
        repeat(45) {
            conferir()
            if (it % 4 == 0) {
                svc.atualizarPopupTrabalho("Etapa 1/2 · Gerando Storyboard 2×3 (${it * 3}s)…")
            }
            val nos = ui.todosNos()
            val textoTela = ui.textoVisivelNaoEditavel(nos)
            if (RecusaFlow.pausaTemporaria(textoTela)) PausaFlow.conferirResposta(svc, textoTela)
            if (RecusaGeracao.ehLimiteCota(textoTela)) {
                throw FlowSemCreditosException("Google Flow informou limite de créditos durante o Storyboard 2×3.")
            }
            val falhaCartao = nos.firstOrNull(::ehCartaoFalhaFlow)
            if (falhaCartao != null) {
                error("Storyboard 2×3 falhou no Flow: ${falhaCartao.contentDesc.take(160)}")
            }
            val gerando = nos.any { n ->
                n.clickable && (n.contentDesc.contains("Gerando", true) || n.contentDesc.contains("Generating", true))
            }
            val novasImagens = nos.filter { n ->
                ui.ehRecursoValido(n) && RecursosFlow.novo(n.contentDesc, refsAntes)
            }
            check(novasImagens.size <= 1) { "Há resultados ambíguos para o Storyboard no projeto." }
            if (!gerando && novasImagens.size == 1) {
                return novasImagens.single().contentDesc
            }
            PausaAcao.polling()
        }
        error("Storyboard 2×3 não apareceu no projeto do Flow dentro do tempo limite.")
    }

    private suspend fun aguardarResultado(
        svc: ShopeeAutoPosterService,
        ui: FlowInterface,
        id: Long,
        pacote: PacoteFlow,
        cena: CenaFlowAuto,
        refsIgnorar: Set<String>,
        conferir: suspend () -> Unit,
    ) {
        if (cena.fase == FaseCenaFlow.GERANDO && cena.resultado != null) {
            FlowAutoStore.alterar(svc, id, pacote.versao) { s -> s.atualizar(s.cenas[cena.indice].copy(resultado = null)) }
        }
        ui.projeto(cena.projeto, criarSeAusente = false)
        val somenteVideos = ui.videos()
        check(somenteVideos || refsIgnorar.isNotEmpty()) {
            "O Flow exibiu grade unificada sem referência registrada; confira os recursos no projeto."
        }
        var ticksOcioso = 0
        repeat(80) {
            conferir()
            if (it % 5 == 0) {
                svc.atualizarPopupTrabalho("Cena ${cena.indice + 1}/${pacote.prompts.size} · Aguardando Flow (${it * 3}s/240s)…")
            }
            val nos = ui.todosNos()
            val textoTela = ui.textoVisivelNaoEditavel(nos)
            if (RecusaFlow.pausaTemporaria(textoTela)) PausaFlow.conferirResposta(svc, textoTela)
            if (RecusaGeracao.ehLimiteCota(textoTela)) PausaFlow.conferirResposta(svc, textoTela)
            val falhaCartao = nos.filter(::ehCartaoFalhaFlow)
            if (falhaCartao.isNotEmpty()) {
                val detalhe = nos.firstOrNull {
                    it.contentDesc.startsWith("Falha na geração", true) ||
                        it.contentDesc.startsWith("Generation failed", true)
                }?.contentDesc
                val credito = nos.firstOrNull {
                    it.contentDesc.contains("créditos do Google Flow estão acabando", true) ||
                        it.contentDesc.contains("running low on credits", true)
                }?.contentDesc
                val motivo = listOfNotNull(falhaCartao.first().contentDesc, detalhe, credito).joinToString("\n")
                FlowAutoStore.alterar(svc, id, pacote.versao) { s ->
                    s.atualizar(s.cenas[cena.indice].confirmarFalha(motivo, System.currentTimeMillis()))
                }
                return
            }
            val erro = nos.firstOrNull { it.visible && !it.editable && RecusaFlow.falhaConfirmada(it.contentDesc + " " + it.texto) }
            if (erro != null) {
                val motivo = erro.contentDesc.ifBlank { erro.texto }.ifBlank { "Falha na geração no Google Flow." }
                FlowAutoStore.alterar(svc, id, pacote.versao) { s ->
                    s.atualizar(s.cenas[cena.indice].confirmarFalha(motivo, System.currentTimeMillis()))
                }
                return
            }
            val gerando = nos.filter { n ->
                n.clickable && (n.contentDesc.contains("Gerando…") || n.contentDesc.contains("Gerando", true) || n.contentDesc.contains("Generating", true))
            }
            val resultados = nos.filter { n ->
                ui.ehRecursoValido(n) && (somenteVideos || RecursosFlow.novo(n.contentDesc, refsIgnorar))
            }
            check(gerando.size <= 1) { "Há mais de uma geração no projeto desta cena." }
            check(resultados.size <= 1) { "Há resultados ambíguos no projeto desta cena." }
            if (gerando.size == 1) {
                ticksOcioso = 0
                FlowAutoStore.alterar(svc, id, pacote.versao) { s ->
                    val c = s.cenas[cena.indice]
                    // O título provisório pode começar como "1%" e mudar durante a geração.
                    // A identidade final só é gravada após haver um único vídeo concluído no projeto.
                    s.atualizar(c.observarEnvio(System.currentTimeMillis()).copy(resultado = null))
                }
            } else if (resultados.size == 1) {
                val titulo = resultados.single().contentDesc
                FlowAutoStore.alterar(svc, id, pacote.versao) { s -> s.atualizar(s.cenas[cena.indice].observarResultado(titulo)) }
                return
            } else {
                ticksOcioso += 1
                if (ticksOcioso >= 20) {
                    error("Google Flow ficou 60s ocioso sem gerar nem retornar resultado; sessão preservada sem repetir Gerar.")
                }
            }
            if (it % 10 == 0) FabricaLog.i("FlowAuto", "Aguardando resultado da cena ${cena.indice + 1} no projeto ${cena.projeto} (${it * 3}s/240s).")
            PausaAcao.polling()
        }
        error("A geração não foi confirmada após 240s. A sessão foi preservada e Gerar não será repetido.")
    }
}
