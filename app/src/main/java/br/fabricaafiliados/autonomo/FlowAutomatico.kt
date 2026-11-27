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
 * Assimila o padrão robusto do app TikTok:
 * - Suporte a versões do Flow com grade unificada (sem aba "Vídeos" separada), salvando a
 *   identidade da imagem de referência para diferenciá-la do vídeo gerado;
 * - Rotação automática de contas Google no Flow ao atingir limite de créditos (até 4 contas);
 * - Deduplicação de `mediaIdsJaImportados` e SHA-256 entre Cena 1 e Cena 2;
 * - Pausas humanizadas (`PausaAcao`) e limpeza automática de temporários.
 */
internal object FlowAutomatico {
    private const val MAX_TROCAS_CONTA = 4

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
            if (FlowAutoStore.obter(svc, id) == null) check((0..1).none { FlowRepositorio.clipe(svc, id, it).isFile }) {
                "Há clipes do modo anterior sem recibos de geração. Monte os clipes já importados ou prepare outro pacote."
            }
            FlowAutoStore.iniciar(svc, pacote)
        }
        val pastaFlow = File(svc.filesDir, "flow/$id").apply { mkdirs() }
        try {
            conferir()
            dao.mudarEstado(id, Estado.AGUARDANDO_FLOW.name, Estado.AGUARDANDO_FLOW.name,
                "Geração automática das cenas no Google Flow em andamento.", System.currentTimeMillis())
            sessao = FlowAutoStore.alterar(svc, id, pacote.versao) { atual ->
                val s = atual.copy(ultimoErro = null)
                s.proximaCena?.let { s.atualizar(it.copy(ultimoErro = null)) } ?: s
            }
            val item = dao.postagem(id) ?: error("Postagem indisponível.")
            val foto = withContext(Dispatchers.IO) {
                ReferenciasGemini.paraFlow(svc, id, FotosBase.Conjunto.de(item.fotosBase), pacote.referenciasMultiplas)
            }
            val (uri, hash) = withContext(Dispatchers.IO) {
                FlowRepositorio.exportarFoto(svc, id, foto) to VideoRenderEngine(svc).hash(foto)
            }
            check(sessao.referenciaSha256 == null || sessao.referenciaSha256 == hash) { "A foto da sessão mudou." }
            sessao = FlowAutoStore.alterar(svc, id, pacote.versao) { it.copy(referenciaUri = uri.toString(), referenciaSha256 = hash) }
            val nome = "FAB-FLOW-$id-${hash.take(12)}.${foto.extension}"
            val ui = FlowInterface(svc)
            var trocasConta = 0
            svc.atualizarPopupTrabalho("Iniciando Google Flow…", "NÃO MEXA · Operando Flow")
            while (!sessao.concluida) {
                conferir()
                val cena = sessao.proximaCena ?: error("Sessão cancelada.")
                val rotuloCena = "Cena ${cena.indice + 1}/${sessao.cenas.size}"
                val arquivoRefCena = File(pastaFlow, "referencia-flow-${cena.indice}.txt")
                FabricaLog.i("FlowAuto", "Anúncio $id, cena ${cena.indice + 1}: ${cena.fase}")
                try {
                    when (cena.proximaAcao) {
                        AcaoCenaFlow.PREPARAR_INTERFACE -> {
                            svc.atualizarPopupTrabalho("$rotuloCena · Abrindo projeto…")
                            ui.projeto(cena.projeto)
                            ui.imagens()
                            val recursos = ui.nos().filter { it.clickable && it.contentDesc.endsWith(", 1 item") }
                            if (recursos.isEmpty()) {
                                svc.atualizarPopupTrabalho("$rotuloCena · Anexando foto…")
                                ui.anexar(nome)
                            } else {
                                check(recursos.size == 1) { "O projeto contém recursos inesperados; não será gerado novamente." }
                            }
                            val refAtual = ui.nos().filter { it.clickable && it.contentDesc.endsWith(", 1 item") }.singleOrNull()
                            if (refAtual != null) {
                                withContext(Dispatchers.IO) { arquivoRefCena.writeText(refAtual.contentDesc) }
                            }
                            svc.atualizarPopupTrabalho("$rotuloCena · Preenchendo prompt…")
                            ui.prepararGeracao(pacote.prompts[cena.indice])
                            conferir()
                            // Intenção durável ANTES do toque que pode consumir créditos.
                            sessao = FlowAutoStore.alterar(svc, id, pacote.versao) {
                                it.atualizar(it.cenas[cena.indice].armarEnvio(System.currentTimeMillis()))
                            }
                            svc.atualizarPopupTrabalho("$rotuloCena · Iniciando geração…")
                            ui.gerar(pacote.prompts[cena.indice])
                        }
                        AcaoCenaFlow.OBSERVAR_GERACAO -> {
                            // O recibo é observado na interface. Nunca repete Gerar após uma interrupção.
                            svc.atualizarPopupTrabalho("$rotuloCena · Gerando vídeo no Flow…")
                            val refDesc = withContext(Dispatchers.IO) { arquivoRefCena.takeIf(File::isFile)?.readText() }
                            aguardarResultado(svc, ui, id, pacote, cena, refDesc, ::conferir)
                            sessao = FlowAutoStore.obter(svc, id)!!
                        }
                        AcaoCenaFlow.REPETIR_FALHA_CONFIRMADA -> {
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
                            sessao = FlowAutoStore.alterar(svc, id, pacote.versao) {
                                it.atualizar(it.cenas[cena.indice].copy(fase = FaseCenaFlow.OPCOES_DOWNLOAD))
                            }
                            ui.baixar()
                        }
                        AcaoCenaFlow.CONFIRMAR_DOWNLOAD -> {
                            svc.atualizarPopupTrabalho("$rotuloCena · Confirmando 720p…")
                            ui.opcoesDownload(cena)
                            conferir()
                            val baseline = withContext(Dispatchers.IO) { FlowDownloads.listar(svc).map { it.id }.toSet() }
                            sessao = FlowAutoStore.alterar(svc, id, pacote.versao) {
                                it.atualizar(it.cenas[cena.indice].armarDownload(System.currentTimeMillis(), baseline))
                            }
                            ui.baixar()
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
                                VideoRenderEngine.validarClipeFlow(clipe, duracaoMinUs = 5_500_000L, duracaoMaxUs = 8_500_000L)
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
                } catch (e: FlowSemCreditosException) {
                    val podeRotacionar = cena.fase in setOf(FaseCenaFlow.PREPARAR, FaseCenaFlow.FALHOU_CONFIRMADO) &&
                        trocasConta < MAX_TROCAS_CONTA
                    if (podeRotacionar) {
                        FabricaLog.w("FlowAuto", "Créditos esgotados no Flow na cena ${cena.indice + 1}; tentando alternar conta (${trocasConta + 1}/$MAX_TROCAS_CONTA).")
                        svc.atualizarPopupTrabalho("$rotuloCena · Sem créditos; trocando conta Flow…")
                        val trocou = runCatching { ui.trocarContaFlow(svc, marcarSemCreditos = true) }.getOrDefault(false)
                        if (trocou) {
                            trocasConta++
                            withContext(Dispatchers.IO) { arquivoRefCena.delete() }
                            if (cena.fase == FaseCenaFlow.FALHOU_CONFIRMADO) {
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
            dao.mudarEstado(id, Estado.AGUARDANDO_FLOW.name, Estado.AGUARDANDO_FLOW.name,
                (e.message ?: "Falha no Flow.").take(800), System.currentTimeMillis())
            throw e
        }
    }

    private suspend fun aguardarResultado(
        svc: ShopeeAutoPosterService,
        ui: FlowInterface,
        id: Long,
        pacote: PacoteFlow,
        cena: CenaFlowAuto,
        referenciaDesc: String?,
        conferir: suspend () -> Unit,
    ) {
        if (cena.fase == FaseCenaFlow.GERANDO && cena.resultado != null) {
            FlowAutoStore.alterar(svc, id, pacote.versao) { s -> s.atualizar(s.cenas[cena.indice].copy(resultado = null)) }
        }
        ui.projeto(cena.projeto, criarSeAusente = false)
        val somenteVideos = ui.videos()
        check(somenteVideos || !referenciaDesc.isNullOrBlank()) {
            "O Flow exibiu grade unificada sem referência registrada; confira os recursos no projeto."
        }
        var ticksOcioso = 0
        repeat(80) {
            conferir()
            if (it % 5 == 0) {
                svc.atualizarPopupTrabalho("Cena ${cena.indice + 1}/${pacote.prompts.size} · Aguardando Flow (${it * 3}s/240s)…")
            }
            val nos = ui.todosNos()
            val textoTela = nos.filterNot { n -> n.editable }.flatMap { n -> listOf(n.texto, n.contentDesc) }.joinToString("\n")
            if (RecusaGeracao.ehLimiteCota(textoTela)) {
                throw FlowSemCreditosException("Google Flow informou limite de créditos durante a geração.")
            }
            val falhaReembolsada = nos.filter { it.clickable && it.contentDesc.contains("Falhou. Você vai receber um reembolso por esta geração.") }
            if (falhaReembolsada.size == 1) {
                val detalhe = nos.firstOrNull { it.contentDesc.startsWith("Falha na geração.") }?.contentDesc
                val credito = nos.firstOrNull { it.contentDesc.contains("créditos do Google Flow estão acabando", true) }?.contentDesc
                val motivo = listOfNotNull(falhaReembolsada.single().contentDesc, detalhe, credito).joinToString("\n")
                FlowAutoStore.alterar(svc, id, pacote.versao) { s -> s.atualizar(s.cenas[cena.indice].confirmarFalha(motivo, System.currentTimeMillis())) }
                return
            }
            val erro = nos.firstOrNull { it.contentDesc.contains("Falha na geração", true) || it.contentDesc.contains("Não foi possível gerar", true) }
            check(erro == null) { "O Google Flow informou: ${erro?.contentDesc}" }
            val gerando = nos.filter { n ->
                n.clickable && (n.contentDesc.contains("Gerando…") || n.contentDesc.contains("Generating", true))
            }
            val resultados = nos.filter { n ->
                n.clickable && n.contentDesc.endsWith(", 1 item") && (somenteVideos || n.contentDesc != referenciaDesc)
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
                val titulo = resultados.single().contentDesc.removeSuffix(", 1 item")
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
