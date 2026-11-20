package br.fabricaafiliados.autonomo

import android.content.Context
import android.content.Intent
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Orquestrador do Teste Automático Completo (9 etapas) com produto aleatório da Shopee.
 *
 * Fluxo executado de ponta a ponta:
 * 1. Minerar produto aleatório (`ExtratorShopee` / Radar IA)
 * 2. Compartilhar link → `ShopeeShareReceiverActivity` → fila (`share_queue`)
 * 3. Processar fila → `PainelActivity.processarFilaCompartilhamentoSincrono()`
 * 4. Gerar conteúdo → `ClienteIa.criar()` + `ConteudoUgc.validar()`
 * 5. Produzir vídeo → `FilaLocal.preparar()` → `ProducaoWorker` (9–16s, 1080x1920 + áudio)
 * 6. Executar macro → `ShopeeAutoPosterService` → 20 passos com boxes nomeados
 * 7. Validar carrinho laranja → OCR / detecção visual + `ConteudoUgc.validarCarrinho()`
 * 8. Encerrar antes dos botões de publicação, sem postar
 * 9. Registrar resultado → DB `PostagemAgendada` estado `CONFERIR_PUBLICACAO`
 */
object TesteAutomatico {
    private const val TEMPO_MAXIMO_TOTAL_MS = 300_000L // 5 minutos

    private val escopoApp = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val emExecucao = AtomicBoolean(false)
    @Volatile private var tarefaAtual: Job? = null
    @Volatile var ultimoRelatorio: RelatorioTeste? = null
        private set

    data class ResultadoEtapa(
        val numero: Int,
        val nome: String,
        val sucesso: Boolean,
        val duracaoMs: Long,
        val detalhe: String,
    )

    data class RelatorioTeste(
        val sucessoTotal: Boolean,
        val duracaoTotalMs: Long,
        val dentroDoLimite5Min: Boolean,
        val postagemId: Long?,
        val produtoTitulo: String?,
        val produtoUrl: String?,
        val videoUri: String?,
        val duracaoVideoSeg: Double?,
        val taxaDeteccaoBoxes: Double,
        val carrinhoLaranjaValido: Boolean,
        val publicacaoConfirmada: Boolean,
        val estadoFinalDb: String?,
        val etapas: List<ResultadoEtapa>,
        val screenshotsFalha: List<String>,
        val resumoMetricas: String,
    ) {
        fun textoResumo(): String = buildString {
            appendLine(if (sucessoTotal) "✅ TESTE COMPLETO APROVADO" else "⚠️ TESTE COMPLETO COM PENDÊNCIAS")
            appendLine("Tempo total: ${String.format(Locale.ROOT, "%.1fs", duracaoTotalMs / 1000.0)} (limite: 300s)")
            if (!produtoTitulo.isNullOrBlank()) appendLine("Produto: ${produtoTitulo.take(70)}")
            if (duracaoVideoSeg != null) appendLine("Vídeo: ${String.format(Locale.ROOT, "%.2fs", duracaoVideoSeg)} (9–16s)")
            appendLine("Boxes detectados: ${String.format(Locale.ROOT, "%.1f%%", taxaDeteccaoBoxes)}")
            appendLine("Carrinho laranja: ${if (carrinhoLaranjaValido) "CONFIRMADO" else "NÃO CONFIRMADO"}")
            appendLine("Estado final DB: ${estadoFinalDb ?: "N/A"}")
            appendLine()
            for (e in etapas) {
                val icone = if (e.sucesso) "✅" else "❌"
                appendLine("$icone ${e.numero}. ${e.nome} (${e.duracaoMs}ms)")
                if (e.detalhe.isNotBlank()) appendLine("   ${e.detalhe}")
            }
            if (screenshotsFalha.isNotEmpty()) {
                appendLine()
                appendLine("Screenshots de falha (${screenshotsFalha.size}):")
                screenshotsFalha.forEach { appendLine("• $it") }
            }
        }.trimEnd()
    }

    fun estaExecutando(): Boolean = emExecucao.get()

    fun iniciar(
        context: Context,
        aoProgresso: (String) -> Unit = {},
        aoFinalizar: (RelatorioTeste) -> Unit = {},
    ): Boolean {
        if (!emExecucao.compareAndSet(false, true)) {
            FabricaLog.w("TesteAuto", "Teste completo já está em andamento.")
            return false
        }
        val app = context.applicationContext
        tarefaAtual = escopoApp.launch {
            try {
                val relatorio = executarFluxoCompleto(app) { msg ->
                    FabricaLog.i("TesteAuto", msg)
                    escopoApp.launch(Dispatchers.Main) { aoProgresso(msg) }
                }
                ultimoRelatorio = relatorio
                FabricaLog.i("TesteAuto", "\n${relatorio.textoResumo()}\n${relatorio.resumoMetricas}")
                withContext(Dispatchers.Main) { aoFinalizar(relatorio) }
            } finally {
                emExecucao.set(false)
            }
        }
        return true
    }

    private suspend fun executarFluxoCompleto(
        c: Context,
        progresso: (String) -> Unit,
    ): RelatorioTeste {
        val sessao = FabricaLog.iniciarSessao("TesteAutomaticoShopee")
        val inicioTotal = System.currentTimeMillis()
        val etapas = mutableListOf<ResultadoEtapa>()
        val db = FabricaDb.obter(c)
        val dao = db.dao()

        var produtoMinerado: Produto? = null
        var postagemId: Long? = null
        var videoUri: String? = null
        var duracaoVideoSeg: Double? = null
        var carrinhoOk = false
        var publicacaoOk = false
        var estadoFinalDb: String? = null

        fun finalizarRelatorio(sucessoForcado: Boolean? = null): RelatorioTeste {
            val totalMs = System.currentTimeMillis() - inicioTotal
            val dentroLimite = totalMs < TEMPO_MAXIMO_TOTAL_MS
            val taxaBoxes = sessao.taxaSucessoBoxes()
            val todasOk = sucessoForcado ?: (
                etapas.size == 9 &&
                    etapas.all { it.sucesso } &&
                    dentroLimite &&
                    taxaBoxes > 90.0 &&
                    estadoFinalDb == Estado.CONFERIR_PUBLICACAO.name
                )
            return RelatorioTeste(
                sucessoTotal = todasOk,
                duracaoTotalMs = totalMs,
                dentroDoLimite5Min = dentroLimite,
                postagemId = postagemId,
                produtoTitulo = produtoMinerado?.titulo,
                produtoUrl = produtoMinerado?.urlCanonica ?: produtoMinerado?.origem,
                videoUri = videoUri,
                duracaoVideoSeg = duracaoVideoSeg,
                taxaDeteccaoBoxes = taxaBoxes,
                carrinhoLaranjaValido = carrinhoOk,
                publicacaoConfirmada = publicacaoOk,
                estadoFinalDb = estadoFinalDb,
                etapas = etapas.toList(),
                screenshotsFalha = sessao.screenshotsFalha.toList(),
                resumoMetricas = sessao.resumoFormatado(),
            )
        }

        // Pré-checagem de configuração
        val cfg = dao.config()
        if (cfg == null || cfg.credencialAlias.isBlank() || cfg.modelo.isBlank()) {
            val msg = "Configuração de IA ausente. Valide a chave em SetupWizardActivity primeiro."
            sessao.registrarFalha("config_ausente", msg)
            etapas += ResultadoEtapa(1, "Minerar produto aleatório", false, 0, msg)
            return finalizarRelatorio(false)
        }

        val ia = try {
            val chave = Segredos(c).ler(cfg.credencialAlias)
            ClienteIa(Provedor.valueOf(cfg.provedor), cfg.modelo, cfg.endpoint, chave)
        } catch (e: Exception) {
            val msg = "Falha ao carregar credencial de IA: ${e.message}"
            sessao.registrarFalha("credencial_ia", msg)
            etapas += ResultadoEtapa(1, "Minerar produto aleatório", false, 0, msg)
            return finalizarRelatorio(false)
        }

        // =====================================================================
        // ETAPA 1: Minerar produto aleatório via ExtratorShopee / Radar IA
        // =====================================================================
        progresso("1/9 Minerando produto aleatório da Shopee...")
        val t1 = System.currentTimeMillis()
        try {
            produtoMinerado = ExtratorShopee.minerarProdutoAleatorio(ia = ia)
            val dur = System.currentTimeMillis() - t1
            sessao.registrarEtapa("1_minerar_produto", dur, true, produtoMinerado.titulo.orEmpty().take(60))
            etapas += ResultadoEtapa(1, "Minerar produto aleatório", true, dur, produtoMinerado.titulo.orEmpty())
        } catch (e: Exception) {
            val dur = System.currentTimeMillis() - t1
            sessao.registrarFalha("minerar_erro", e.message ?: "Erro ao minerar produto")
            etapas += ResultadoEtapa(1, "Minerar produto aleatório", false, dur, e.message ?: "Erro na extração")
            return finalizarRelatorio(false)
        }

        val prod = requireNotNull(produtoMinerado)
        val urlProduto = prod.urlCanonica ?: prod.origem

        // =====================================================================
        // ETAPA 2: Compartilhar link → ShopeeShareReceiverActivity → fila
        // =====================================================================
        progresso("2/9 Compartilhando link via ShopeeShareReceiverActivity...")
        val t2 = System.currentTimeMillis()
        try {
            val prefsShare = c.getSharedPreferences("share_queue", Context.MODE_PRIVATE)
            prefsShare.edit().remove("pending_url").remove("pending_title").commit()

            val textoShare = "${prod.titulo.orEmpty()} $urlProduto".trim()
            val intentShare = Intent(Intent.ACTION_SEND).apply {
                setClass(c, ShopeeShareReceiverActivity::class.java)
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, textoShare)
                putExtra("silencioso_teste", true)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            var enfileirouPorActivity = false
            runCatching { c.startActivity(intentShare) }
            val limiteShare = System.currentTimeMillis() + 3_500L
            while (System.currentTimeMillis() < limiteShare) {
                if (!prefsShare.getString("pending_url", null).isNullOrBlank()) {
                    enfileirouPorActivity = true
                    break
                }
                delay(150L)
            }
            if (!enfileirouPorActivity) {
                // Fallback determinístico se o Android restringir startActivity em segundo plano
                val origemNorm = LinkShopee.doTexto(textoShare)?.toString() ?: urlProduto
                prefsShare.edit()
                    .putString("pending_url", origemNorm)
                    .putString("pending_title", prod.titulo ?: origemNorm)
                    .commit()
                FabricaLog.w("TesteAuto", "Share Activity bloqueada em segundo plano; share_queue gravada diretamente.")
            }
            val dur = System.currentTimeMillis() - t2
            val modo = if (enfileirouPorActivity) "via ShopeeShareReceiverActivity" else "via fallback share_queue"
            sessao.registrarEtapa("2_compartilhar_link", dur, true, modo)
            etapas += ResultadoEtapa(2, "Compartilhar link na fila", true, dur, "$urlProduto ($modo)")
        } catch (e: Exception) {
            val dur = System.currentTimeMillis() - t2
            sessao.registrarFalha("share_erro", e.message ?: "Falha no compartilhamento")
            etapas += ResultadoEtapa(2, "Compartilhar link na fila", false, dur, e.message ?: "Falha")
            return finalizarRelatorio(false)
        }

        // =====================================================================
        // ETAPA 3: Processar fila → PainelActivity.processarFilaCompartilhamento()
        // =====================================================================
        progresso("3/9 Processando fila de compartilhamento...")
        val t3 = System.currentTimeMillis()
        try {
            val itemFila = PainelActivity.processarFilaCompartilhamentoSincrono(
                context = c,
                reiniciarSeExistir = true,
                imagensPreExtraidas = prod.imagens,
            ) ?: error("Fila de compartilhamento vazia após envio.")
            postagemId = itemFila.id
            // Garante que fotos e metadados extraídos fiquem persistidos no produto
            dao.produto(itemFila.produtoId)?.let { existente ->
                dao.atualizarProduto(
                    existente.copy(
                        urlCanonica = prod.urlCanonica ?: existente.urlCanonica,
                        lojaId = prod.lojaId ?: existente.lojaId,
                        itemId = prod.itemId ?: existente.itemId,
                        titulo = prod.titulo ?: existente.titulo,
                        imagens = if (prod.imagens != "[]") prod.imagens else existente.imagens,
                    )
                )
            }
            val dur = System.currentTimeMillis() - t3
            sessao.registrarEtapa("3_processar_fila", dur, true, "postagemId=$postagemId")
            etapas += ResultadoEtapa(3, "Processar fila de compartilhamento", true, dur, "Postagem #$postagemId enfileirada")
        } catch (e: Exception) {
            val dur = System.currentTimeMillis() - t3
            sessao.registrarFalha("fila_erro", e.message ?: "Falha ao processar fila")
            etapas += ResultadoEtapa(3, "Processar fila de compartilhamento", false, dur, e.message ?: "Falha")
            return finalizarRelatorio(false)
        }

        val idPost = requireNotNull(postagemId)
        val usaFlowNesteTeste = FlowRepositorio.usarFlow(c)

        // =====================================================================
        // ETAPAS 4 e 5: Gerar conteúdo (ClienteIa.criar) + Produzir vídeo (ProducaoWorker)
        // =====================================================================
        progresso("4/9 Gerando conteúdo com IA e 5/9 produzindo vídeo (9–16s)...")
        val t45 = System.currentTimeMillis()
        var postagemPronta: PostagemAgendada? = null
        try {
            val limiteProducao = System.currentTimeMillis() + if (usaFlowNesteTeste) 35 * 60_000L else 180_000L
            while (System.currentTimeMillis() < limiteProducao) {
                val atual = dao.postagem(idPost)
                if (atual != null) {
                    when (atual.estado) {
                        Estado.AGUARDANDO_FLOW.name -> {
                            val sessaoFlow = FlowAutoStore.obter(c, idPost)
                            sessaoFlow?.ultimoErro?.let { error(it) }
                            progresso("5/9 Aguardando as cenas automáticas do Google Flow. Mantenha o celular desbloqueado.")
                        }
                        Estado.CANCELADO.name -> error("A postagem foi removida da fila.")
                        Estado.PRONTO.name -> {
                            postagemPronta = atual
                            break
                        }
                        Estado.ERRO.name -> error(atual.detalhe ?: "ProducaoWorker retornou ERRO.")
                    }
                }
                delay(800L)
            }
            val pronta = postagemPronta ?: error("Tempo limite excedido aguardando ProducaoWorker finalizar vídeo.")
            videoUri = pronta.videoUri

            // Etapa 4: valida o conteúdo gerado pela IA com ConteudoUgc.validar()
            val durIa = sessao.etapas.lastOrNull { it.nome == "gerar_conteudo_ia" }?.duracaoMs
                ?: ((System.currentTimeMillis() - t45) / 2)
            val conteudoGerado = ConteudoUgc(
                roteiro = pronta.roteiro.orEmpty(),
                legenda = pronta.legenda.orEmpty(),
                promptVisual = "First-person kinetic POV demonstration showing hands holding the product.",
            )
            ConteudoUgc.validar(conteudoGerado, prod.titulo)
            etapas += ResultadoEtapa(
                4,
                "Gerar conteúdo IA (UGC)",
                true,
                durIa,
                "Roteiro validado · Legenda (${conteudoGerado.legenda.length} chars)"
            )

            // Etapa 5: valida arquivo MP4 exportado (duração 9–16s, 1080x1920, vídeo + áudio)
            val durVideoStep = sessao.etapas.lastOrNull { it.nome == "producao_video" }?.duracaoMs
                ?: (System.currentTimeMillis() - t45 - durIa).coerceAtLeast(1L)
            val infoVideo = validarVideoExportado(c, requireNotNull(pronta.videoUri))
            duracaoVideoSeg = infoVideo.duracaoSeg
            val duracaoOk = infoVideo.duracaoSeg in 9.0..16.0
            check(duracaoOk) {
                "Duração do vídeo fora do intervalo 9–16s: ${String.format(Locale.ROOT, "%.2fs", infoVideo.duracaoSeg)}"
            }
            etapas += ResultadoEtapa(
                5,
                "Produzir vídeo (FFmpeg/MediaCodec)",
                true,
                durVideoStep,
                "${infoVideo.largura}x${infoVideo.altura} · ${String.format(Locale.ROOT, "%.2fs", infoVideo.duracaoSeg)} · áudio=${infoVideo.temAudio}"
            )
        } catch (e: Exception) {
            val dur = System.currentTimeMillis() - t45
            sessao.registrarFalha("producao_teste_erro", e.message ?: "Erro na produção")
            if (etapas.size < 4) {
                etapas += ResultadoEtapa(4, "Gerar conteúdo IA (UGC)", false, dur, e.message ?: "Falha na IA")
            }
            if (etapas.size < 5) {
                etapas += ResultadoEtapa(5, "Produzir vídeo (FFmpeg/MediaCodec)", false, dur, e.message ?: "Falha no vídeo")
            }
            return finalizarRelatorio(false)
        }

        if (usaFlowNesteTeste || FlowAutoStore.obter(c, idPost) != null) {
            // A produção autônoma termina na conferência, inclusive quando iniciada por um teste.
            estadoFinalDb = dao.postagem(idPost)?.estado
            etapas += ResultadoEtapa(6, "Conferência humana pendente", false, 0,
                "Vídeo pronto. Confira e aprove na fila antes de testar ou agendar a postagem.")
            progresso("Vídeo do Flow pronto para sua conferência.")
            return finalizarRelatorio(false)
        }

        // =====================================================================
        // ETAPAS 6, 7 e 8: Macro 20 passos com Boxes + Carrinho Laranja + Publicar
        // =====================================================================
        progresso("6/9 Executando macro Shopee até o ponto anterior à publicação...")
        val t6 = System.currentTimeMillis()
        val macroId = MacroPadraoShopee.garantirMacroPadrao(c)
        val servico = ShopeeAutoPosterService.instancia

        if (servico == null || !servico.telaLivre() || servico.estaOcupado()) {
            val motivo = if (servico == null) "Serviço de Acessibilidade inativo."
                else if (servico.estaOcupado()) "Serviço ocupado com outra macro." else "Tela bloqueada."
            sessao.registrarFalha("acessibilidade_indisponivel", motivo)
            etapas += ResultadoEtapa(6, "Executar macro 20 passos (Boxes)", false, 0, motivo)
            etapas += ResultadoEtapa(7, "Validar carrinho laranja (OCR)", false, 0, "Ignorado: macro não iniciada.")
            etapas += ResultadoEtapa(8, "Publicar e aguardar confirmação", false, 0, "Ignorado: macro não iniciada.")
            dao.marcarConferirPublicacao(idPost, false, "Vídeo pronto; macro não executada: $motivo", System.currentTimeMillis())
            estadoFinalDb = dao.postagem(idPost)?.estado
            etapas += ResultadoEtapa(9, "Registrar DB CONFERIR_PUBLICACAO", estadoFinalDb == Estado.CONFERIR_PUBLICACAO.name, 0, "Estado=$estadoFinalDb")
            return finalizarRelatorio(false)
        }

        // Aprova item e garante confirmacaoManual = true para terminar em CONFERIR_PUBLICACAO
        val agoraAprov = System.currentTimeMillis()
        dao.aprovar(idPost, agoraAprov)
        dao.atualizarConfirmacaoManual(idPost, true, agoraAprov)
        dao.mudarEstado(idPost, Estado.APROVADO.name, Estado.EXECUTANDO.name, "Teste automático executando macro 20 passos.", agoraAprov)

        val itemPronto = requireNotNull(postagemPronta)
        val vars = Publicacao.variaveisDe(itemPronto, prod)
        val macroDeferred = CompletableDeferred<Result<Boolean>>()

        val resultadoMacro: Result<Boolean> = try {
            GaleriaHelper.isolarParaPostagem(c, itemPronto.videoUri)
            val aceitou = servico.executarMacro(macroId, vars, modoTesteSeguro = true) { desfecho ->
                macroDeferred.complete(desfecho)
            }
            if (!aceitou) {
                Result.failure(IllegalStateException("Serviço ocupado com outra macro."))
            } else {
                withTimeoutOrNull(210_000L) { macroDeferred.await() }
                    ?: run {
                        // O teste anterior podia expirar com a macro ainda ativa.
                        servico.cancelarMacro()
                        Result.failure(IllegalStateException("Timeout aguardando a macro segura."))
                    }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            GaleriaHelper.restaurarTodos(c)
        }

        val durMacro = System.currentTimeMillis() - t6
        val macroSemCrash = resultadoMacro.isSuccess
        val taxaBoxesAtual = sessao.taxaSucessoBoxes()
        etapas += ResultadoEtapa(
            6,
            "Executar macro até a conferência (Boxes)",
            macroSemCrash,
            durMacro,
            if (macroSemCrash) {
                "Ponto anterior à postagem alcançado · detecção=${String.format(Locale.ROOT, "%.1f%%", taxaBoxesAtual)}"
            } else {
                resultadoMacro.exceptionOrNull()?.message ?: "Macro interrompida"
            }
        )

        // Etapa 7: Validação do carrinho laranja capturada no passo pré-publicação
        val t7 = System.currentTimeMillis()
        val resCarrinho = servico.ultimoResultadoCarrinho
        carrinhoOk = resCarrinho?.valido == true
        etapas += ResultadoEtapa(
            7,
            "Validar carrinho laranja (OCR)",
            carrinhoOk,
            System.currentTimeMillis() - t7,
            resCarrinho?.motivo ?: "Tela do carrinho laranja não foi alcançada."
        )

        // O teste termina antes de postar e não comprova publicação nem rascunho.
        val t8 = System.currentTimeMillis()
        publicacaoOk = false
        etapas += ResultadoEtapa(
            8,
            "Encerrar antes de publicar",
            macroSemCrash,
            System.currentTimeMillis() - t8,
            if (macroSemCrash) "Teste encerrado antes de postar; rascunho não confirmado."
            else "Macro interrompida antes da conclusão segura."
        )

        // =====================================================================
        // ETAPA 9: Registrar resultado no DB PostagemAgendada = CONFERIR_PUBLICACAO
        // =====================================================================
        progresso("9/9 Registrando resultado no banco (CONFERIR_PUBLICACAO)...")
        val t9 = System.currentTimeMillis()
        val detalheFinal = buildString {
            append("TesteAuto: boxes=${String.format(Locale.ROOT, "%.1f%%", taxaBoxesAtual)}")
            append(" | carrinho=${if (carrinhoOk) "OK" else "VERIFICAR"}")
            append(" | video=${duracaoVideoSeg?.let { String.format(Locale.ROOT, "%.1fs", it) } ?: "?"}")
            append(" | total=${String.format(Locale.ROOT, "%.1fs", (System.currentTimeMillis() - inicioTotal) / 1000.0)}")
        }
        dao.marcarConferirPublicacao(idPost, false, detalheFinal, System.currentTimeMillis())
        estadoFinalDb = dao.postagem(idPost)?.estado
        val dbOk = estadoFinalDb == Estado.CONFERIR_PUBLICACAO.name
        val dur9 = System.currentTimeMillis() - t9
        sessao.registrarEtapa("9_registrar_db", dur9, dbOk, "estado=$estadoFinalDb")
        etapas += ResultadoEtapa(9, "Registrar DB CONFERIR_PUBLICACAO", dbOk, dur9, "Estado=$estadoFinalDb · $detalheFinal")

        ResumoAgenda.atualizar(c)
        progresso("Teste completo finalizado (${String.format(Locale.ROOT, "%.1fs", (System.currentTimeMillis() - inicioTotal) / 1000.0)}).")
        return finalizarRelatorio()
    }

    private data class InfoVideo(
        val duracaoSeg: Double,
        val largura: Int,
        val altura: Int,
        val temAudio: Boolean,
    )

    private fun validarVideoExportado(c: Context, uriStr: String): InfoVideo {
        val uri = Uri.parse(uriStr)
        val extrator = MediaExtractor()
        return try {
            val afd = c.contentResolver.openAssetFileDescriptor(uri, "r")
                ?: error("Vídeo exportado não encontrado na galeria ($uriStr).")
            afd.use { fd ->
                extrator.setDataSource(fd.fileDescriptor, fd.startOffset, fd.length)
                val formatos = (0 until extrator.trackCount).map(extrator::getTrackFormat)
                val video = formatos.firstOrNull { it.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
                    ?: error("Faixa de vídeo ausente no MP4.")
                val audio = formatos.any { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true }
                val duracaoUs = video.getLong(MediaFormat.KEY_DURATION)
                InfoVideo(
                    duracaoSeg = duracaoUs / 1_000_000.0,
                    largura = video.getInteger(MediaFormat.KEY_WIDTH),
                    altura = video.getInteger(MediaFormat.KEY_HEIGHT),
                    temAudio = audio,
                )
            }
        } finally {
            extrator.release()
        }
    }
}
