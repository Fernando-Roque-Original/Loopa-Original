package br.fabricaafiliados.autonomo

import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

internal object DecisaoMontagemFlow {
    const val MAX_TENTATIVAS = 3

    private val ERROS_PERMANENTES = listOf(
        "já existe na fila",
        "bloqueou a montagem",
        "foi removida",
        "importe os dois clipes",
        "foto real do produto indisponível",
        "fotos de base indisponíveis",
        "pacote de geração indisponível",
        "não cite notas",
        "não leia o título",
        "o roteiro deve identificar",
    )

    fun deveSeguirSemAnaliseIa(runAttemptCount: Int): Boolean =
        runAttemptCount + 1 >= MAX_TENTATIVAS

    fun deveTentarNovamente(runAttemptCount: Int, mensagemErro: String?): Boolean {
        if (runAttemptCount + 1 >= MAX_TENTATIVAS) return false
        val msg = mensagemErro.orEmpty().lowercase()
        return ERROS_PERMANENTES.none { msg.contains(it) }
    }
}

class MontagemFlowWorker(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val c = applicationContext; val id = inputData.getLong("id", 0)
        val db = FabricaDb.obter(c)
        val dao = db.dao()
        val postagem = dao.postagem(id) ?: return@withContext Result.success()
        if (!ModoFarmacao.podeProduzir(c, postagem)) return@withContext Result.success()
        // O trabalho único do WorkManager pode retomar após o Android encerrar o processo.
        val estado = dao.postagem(id)?.estado
        if (estado !in setOf(Estado.AGUARDANDO_FLOW.name, Estado.MONTANDO_FLOW.name)) return@withContext Result.success()
        val pacote = FlowRepositorio.carregar(c, id) ?: run {
            val agora = System.currentTimeMillis()
            val msg = "Pacote de geração indisponível para montagem."
            dao.mudarEstado(id, Estado.MONTANDO_FLOW.name, Estado.ERRO.name, msg, agora)
            dao.mudarEstado(id, Estado.AGUARDANDO_FLOW.name, Estado.ERRO.name, msg, agora)
            FilaLocal.avancar(c)
            return@withContext Result.failure()
        }
        val motor = OrdemGeracao.nome(pacote.motor)
        if (dao.producaoAtual()?.id != id) {
            return@withContext if (runAttemptCount + 1 < DecisaoMontagemFlow.MAX_TENTATIVAS) Result.retry() else Result.failure()
        }
        val retomando = estado == Estado.MONTANDO_FLOW.name
        if (!retomando && dao.mudarEstado(id, Estado.AGUARDANDO_FLOW.name, Estado.MONTANDO_FLOW.name,
                "Montando vídeo do $motor com narração e legendas.", System.currentTimeMillis()) != 1) return@withContext Result.success()
        val pasta = File(c.cacheDir, "montagem-flow-$id").apply { mkdirs() }
        var exportado: Uri? = null; var salvo = false; var vaiRetentar = false
        try {
            FilaLocal.canais(c)
            val n = NotificationCompat.Builder(c, FilaLocal.CH_EXEC).setContentTitle("Montando vídeo do $motor")
                .setSmallIcon(android.R.drawable.ic_menu_slideshow).setOngoing(true).build()
            setForeground(ForegroundInfo(9300 + (id % 900).toInt(), n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC))
            ShopeeAutoPosterService.instancia?.mostrarMontagemSeLivre("$motor · anúncio #$id")
            val item = requireNotNull(dao.postagem(id))
            val cenas = NarracaoRepositorio.carregar(c, id, item.roteiro.orEmpty())
            check(pacote.motor == "local" || FlowRepositorio.completos(c, id)) { "Importe os dois clipes do Flow." }
            val render = VideoRenderEngine(c)
            val base = FotosBase.Conjunto.de(item.fotosBase)
            val foto = (base.usadas + base.aprovadas).map(::File).firstOrNull(File::isFile)
                ?: error("Foto real do produto indisponível.")
            val ehLocalGemini = pacote.motor == OrdemGeracao.MOTOR_LOCAL_GEMINI
            val referencias = if (pacote.storyboard != null || OrdemGeracao.usaGemini(pacote.motor) || pacote.referenciasMultiplas) ReferenciasGemini.selecionar(base) else listOf(foto)
            val produtoObj = dao.produto(item.produtoId)
            val tituloProduto = produtoObj?.titulo.orEmpty()
            LinguagemProduto.exigirNatural(item.roteiro.orEmpty(), tituloProduto)
            LinguagemProduto.exigirIdentificacaoNarrada(item.roteiro.orEmpty(), tituloProduto)
            LinguagemProduto.exigirNatural(item.legenda.orEmpty(), tituloProduto)

            val clipesBrutos = if (pacote.motor == "local") emptyList()
                else (0 until pacote.prompts.size).map { FlowRepositorio.clipe(c, id, it) }

            // Analisa os clipes BRUTOS antes de queimar legendas (evita falso-positivo por texto da legenda sobre o produto).
            // Em local_gemini o vídeo do Gemini é descartado (fica apenas a voz sobre as fotos reais do anúncio),
            // então não há necessidade de reprovar quadros visuais do Gemini.
            val parecer = if (pacote.motor == "local" || ehLocalGemini) null else
                AnaliseVideoProduto.conferirClipes(c, clipesBrutos, referencias, tituloProduto)
            val semFallbackLocal = pacote.motor == OrdemGeracao.MOTOR_STORYBOARD || item.metodoGeracao != null || !FlowRepositorio.ativo(c, "local")
            val acaoRevisao = parecer?.let { RevisaoVisual.decidir(it, pacote.correcoesVisuais, semFallbackLocal) }

            val seguirSemAnaliseIa = acaoRevisao == AcaoRevisaoVisual.AGUARDAR_ANALISE &&
                DecisaoMontagemFlow.deveSeguirSemAnaliseIa(runAttemptCount)
            if (acaoRevisao == AcaoRevisaoVisual.AGUARDAR_ANALISE && !seguirSemAnaliseIa) {
                val tentativaAtual = runAttemptCount + 1
                val aviso = "Análise visual indisponível; tentando novamente ($tentativaAtual/${DecisaoMontagemFlow.MAX_TENTATIVAS})…"
                FabricaLog.w("MontagemFlow", "Postagem $id: $aviso (${parecer.motivo})")
                dao.detalhar(id, Estado.MONTANDO_FLOW.name, aviso, System.currentTimeMillis())
                vaiRetentar = true
                return@withContext Result.retry()
            }
            if (seguirSemAnaliseIa) {
                FabricaLog.w(
                    "MontagemFlow",
                    "Postagem $id: análise visual por IA indisponível após ${DecisaoMontagemFlow.MAX_TENTATIVAS} tentativas; montando vídeo para conferência manual."
                )
            }

            // Sempre monta o vídeo com produto + áudio/legendas (mesmo se a IA reprovou)
            // para que o operador possa assistir e escolher qualquer versão gerada na conferência.
            val usarVozNativaGemini = (pacote.motor == "gemini" || pacote.storyboard?.video == GeradorStoryboard.GEMINI) && pacote.vozNoGemini
            var avisoAuditoriaVoz: String? = null
            var transcricaoWhisper: TranscricaoWhisper? = null
            var wavGeminiAuditoria: File? = null
            var vozGeminiReprovada = false
            var vozGeminiAuditada = false

            if ((ehLocalGemini || usarVozNativaGemini) && clipesBrutos.isNotEmpty()) {
                val clipeVoz = clipesBrutos.first()
                wavGeminiAuditoria = runCatching {
                    render.extrairWavDeVideo(clipeVoz, File(pasta, "voz-gemini.wav"))
                }.onFailure {
                    FabricaLog.w("GroqWhisper", "Postagem $id: falha ao extrair áudio do Gemini (${it.message}); acionando fallback TTS offline.")
                    vozGeminiReprovada = true
                    avisoAuditoriaVoz = "Áudio ausente no vídeo do Gemini; substituído por voz offline."
                }.getOrNull()

                if (wavGeminiAuditoria != null && !vozGeminiReprovada) {
                    transcricaoWhisper = GroqWhisper.transcrever(c, wavGeminiAuditoria)
                    if (transcricaoWhisper != null) {
                        val parecerVoz = AuditoriaVozGemini.auditar(transcricaoWhisper, item.roteiro.orEmpty())
                        val linguagemPermitida = runCatching {
                            LinguagemProduto.exigirNatural(parecerVoz.textoTranscrito, tituloProduto)
                            LinguagemProduto.exigirIdentificacaoNarrada(parecerVoz.textoTranscrito, tituloProduto)
                        }.isSuccess
                        if (parecerVoz.aprovado && linguagemPermitida) {
                            vozGeminiAuditada = true
                            FabricaLog.i("GroqWhisper", "Postagem $id: ${parecerVoz.motivo}")
                        } else {
                            vozGeminiReprovada = true
                            avisoAuditoriaVoz = "Voz do Gemini reprovada (${if (linguagemPermitida) parecerVoz.motivo else "não identificou o produto ou usou linguagem inadequada"}); usada narração offline."
                            FabricaLog.w(
                                "GroqWhisper",
                                "Postagem $id: $avisoAuditoriaVoz Transcrição='${parecerVoz.textoTranscrito.take(120)}'"
                            )
                        }
                    } else {
                        vozGeminiReprovada = true
                        avisoAuditoriaVoz = "Não foi possível conferir a voz do Gemini; usada narração offline para evitar fala repetida ou cortada."
                    }
                }
            }

            // Preserva a versão visual do Gemini para revisão humana, sem substituir o local automático.
            var geminiParaConferir: CandidatoVideo? = null
            if (ehLocalGemini && clipesBrutos.size == 1) {
                try {
                    val parecerGemini = AnaliseVideoProduto.conferirClipes(c, clipesBrutos, referencias, tituloProduto)
                    if (parecerGemini.disponivel && parecerGemini.aprovado) {
                        val versaoGemini = render.montarClipesFlow(clipesBrutos, item.roteiro.orEmpty(), pasta,
                            manterAudio = vozGeminiAuditada, palavrasWhisper = if (vozGeminiAuditada) transcricaoWhisper?.palavras.orEmpty() else emptyList(),
                            fotoProduto = foto, cenas = cenas)
                        geminiParaConferir = CandidatosVideo.registrar(c, id, "gemini", versaoGemini, render.hash(versaoGemini),
                            aprovadoIa = true, motivoIa = parecerGemini.motivo, selecionado = false)
                    }
                } catch (e: CancellationException) { throw e
                } catch (e: Exception) { FabricaLog.w("MontagemFlow", "Versão Gemini separada indisponível; montagem local preservada: ${e.message}") }
            }

            val comLegendasLocalGemini = Configuracoes.legendasWhisperLocalGemini(c)
            val bruto = when {
                pacote.motor == "local" -> {
                    val fotos = base.usadas.map(::File).filter(File::isFile)
                        .ifEmpty { base.aprovadas.map(::File).filter(File::isFile).take(3) }
                    check(fotos.isNotEmpty()) { "Fotos de base indisponíveis para montagem local." }
                    render.renderizar(fotos, item.roteiro.orEmpty(), pasta, cenas)
                }
                ehLocalGemini -> {
                    val fotos = base.usadas.map(::File).filter(File::isFile)
                        .ifEmpty { base.aprovadas.map(::File).filter(File::isFile).take(3) }
                    check(fotos.isNotEmpty()) { "Fotos de base indisponíveis para montagem local com voz do Gemini." }
                    if (vozGeminiReprovada) {
                        // Fallback seguro: voz do Gemini veio muda, em portunhol ou cortada -> usa TTS offline.
                        render.renderizar(fotos, item.roteiro.orEmpty(), pasta, cenas)
                    } else {
                        render.renderizarComVozExterna(
                            imagens = fotos,
                            roteiro = item.roteiro.orEmpty(),
                            fonteAudio = clipesBrutos.single(),
                            pasta = pasta,
                            comLegendas = comLegendasLocalGemini,
                            adicionarTrilhaInstrumental = false,
                            palavrasWhisper = transcricaoWhisper?.palavras.orEmpty(),
                            cortarSilencioMorto = true,
                            wavJaExtraido = wavGeminiAuditoria,
                        )
                    }
                }
                else -> {
                    val manterVozGeminiFinal = usarVozNativaGemini && !vozGeminiReprovada
                    render.montarClipesFlow(
                        clipes = clipesBrutos,
                        roteiro = item.roteiro.orEmpty(),
                        pasta = pasta,
                        manterAudio = manterVozGeminiFinal,
                        // Quando mantém a voz nativa do Gemini, não queima legenda do roteiro escrito para
                        // impedir divergência entre o texto na tela e a fala gerada pelo modelo.
                        manterLegendas = false,
                        palavrasWhisper = transcricaoWhisper?.palavras.orEmpty(),
                        fotoProduto = foto,
                        cenas = cenas,
                    )
                }
            }
            val video = bruto
            val sha = render.hash(video)

            // Camada intermediária determinística (sem IA) + IA quando inconclusivo:
            // garante que o vídeo montado corresponde fisicamente ao produto da postagem.
            val verifVideo = if (produtoObj != null) {
                VerificadorVideoProduto.conferirArquivo(
                    c = c,
                    postagemId = id,
                    produto = produtoObj,
                    arquivoVideo = video,
                    fotosProduto = referencias,
                    shaEsperado = sha,
                    permitirIa = false,
                    usarCache = false,
                )
            } else null
            if (verifVideo != null && !verifVideo.aprovado && verifVideo.metodo == "LOCAL_SEM_IA") {
                error("Conferência Produto×Vídeo bloqueou a montagem: ${verifVideo.motivo}")
            }

            val seraSelecionadoAgora = acaoRevisao == null ||
                acaoRevisao == AcaoRevisaoVisual.APROVAR ||
                acaoRevisao == AcaoRevisaoVisual.PARAR ||
                seguirSemAnaliseIa
            runCatching {
                CandidatosVideo.registrar(
                    c = c,
                    postagemId = id,
                    motor = pacote.motor,
                    arquivoOrigem = video,
                    sha256 = sha,
                    aprovadoIa = if (seguirSemAnaliseIa) null else parecer?.aprovado,
                    motivoIa = if (seguirSemAnaliseIa) "Análise visual por IA indisponível; aguardando conferência manual." else parecer?.motivo,
                    selecionado = seraSelecionadoAgora,
                )
            }.onFailure { FabricaLog.w("CandidatosVideo", "Não foi possível salvar candidato da postagem $id: ${it.message}") }

            if (acaoRevisao == AcaoRevisaoVisual.REPETIR || acaoRevisao == AcaoRevisaoVisual.LOCAL) {
                RevisaoVisual.encaminhar(c, db, pacote, requireNotNull(parecer))
                return@withContext Result.success()
            }

            check(dao.duplicados(sha, id) == 0) { "Este vídeo já existe na fila." }
            exportado = render.exportar(video, "FAB-$id.mp4")
            val totalCandidatos = CandidatosVideo.listar(c, id).size
            val avisoOpcoes = if (totalCandidatos > 1) " ($totalCandidatos opções de vídeo disponíveis na conferência)" else ""
            val sufixoVoz = avisoAuditoriaVoz?.let { " ⚠️ $it" }.orEmpty()
            val detalhe = when {
                ehLocalGemini -> {
                    val modoLeg = if (comLegendasLocalGemini) "com legendas Whisper" else "sem legenda"
                    if (vozGeminiReprovada) "$avisoAuditoriaVoz$avisoOpcoes"
                    else "Montagem local com fotos reais e voz do Gemini ($modoLeg).$avisoOpcoes"
                }
                seguirSemAnaliseIa ->
                    "Análise visual por IA indisponível; vídeo montado para sua conferência manual.$avisoOpcoes$sufixoVoz"
                acaoRevisao == AcaoRevisaoVisual.PARAR && parecer != null ->
                    "IA reprovou $motor (${parecer.motivo}), mas o vídeo foi preservado para você decidir na conferência.$avisoOpcoes$sufixoVoz"
                parecer != null ->
                    "Análise visual: produto confirmado nas cenas. ${parecer.motivo}$avisoOpcoes$sufixoVoz"
                pacote.correcoesVisuais.isNotEmpty() ->
                    "Montagem local concluída após reprovação da IA$avisoOpcoes. Você pode escolher entre os vídeos gerados na conferência.$sufixoVoz"
                verifVideo?.aprovado == true ->
                    "Conferência Produto×Vídeo OK (${verifVideo.metodo})$avisoOpcoes.$sufixoVoz"
                else -> if (totalCandidatos > 1) "$totalCandidatos opções de vídeo disponíveis na conferência.$sufixoVoz" else avisoAuditoriaVoz
            }
            val validacaoLocal = LiberacaoLocal.registrar(
                item.copy(videoUri = exportado.toString(), videoSha256 = sha), pacote.motor,
                fotosDoProduto = base.aprovadas.any(FotosBase::existe) && base.usadas.all { it in base.aprovadas },
                roteiroValidado = runCatching {
                    RegrasUgc.validarGerado(ConteudoUgc(item.roteiro.orEmpty(), item.legenda.orEmpty(),
                        pacote.visual.ifBlank { "Use as fotos reais do produto." }, pacote.direcaoVoz, cenas), tituloProduto)
                }.isSuccess,
                vozOffline = pacote.motor == "local" || (ehLocalGemini && vozGeminiReprovada),
                vozGeminiAuditada = vozGeminiAuditada,
            )
            check(dao.salvarMontagemFlow(id, exportado.toString(), sha, System.currentTimeMillis(), detalhe, validacaoLocal) == 1) {
                "A postagem foi removida durante a montagem."
            }
            salvo = true
            ConclusaoVideo.notificar(c, id, pacote.motor, noturno = item.modoNoturno)
            var idConferencia = id
            geminiParaConferir?.let { candidato ->
                try {
                    val separado = PostsDerivados.criarVersoes(c, id, listOf(candidato.id), aprovar = false).single()
                    idConferencia = separado
                    ConclusaoVideo.notificar(c, separado, "gemini", noturno = item.modoNoturno)
                } catch (e: CancellationException) { throw e
                } catch (e: Exception) { FabricaLog.w("MontagemFlow", "Gemini preservado nas versões da conferência: ${e.message}") }
            }
            withContext(Dispatchers.Main.immediate) { ShopeeAutoPosterService.instancia?.mostrarConferenciaPronta(idConferencia) }
            ResumoAgenda.atualizar(c)
            Result.success()
        } catch (e: CancellationException) { throw e
        } catch (e: Exception) {
            FabricaLog.w("MontagemFlow", "Falha na postagem $id (tentativa ${runAttemptCount + 1}/${DecisaoMontagemFlow.MAX_TENTATIVAS}): ${e.message}", e)
            if (DecisaoMontagemFlow.deveTentarNovamente(runAttemptCount, e.message)) {
                val aviso = "Falha temporária na montagem; tentando novamente (${runAttemptCount + 1}/${DecisaoMontagemFlow.MAX_TENTATIVAS}): ${(e.message ?: "erro").take(130)}"
                dao.detalhar(id, Estado.MONTANDO_FLOW.name, aviso, System.currentTimeMillis())
                vaiRetentar = true
                return@withContext Result.retry()
            }
            if (FlowRepositorio.carregar(c, id)?.versao == pacote.versao) {
                runCatching {
                    FlowAutoStore.iniciar(c, pacote)
                    FlowAutoStore.alterar(c, id, pacote.versao) { it.copy(ultimoErro = e.message ?: "Falha na montagem.") }
                }
            }
            val msgFinal = (e.message ?: "Erro ao montar clipes do Flow.").take(220)
            // Move para ERRO (e não de volta para AGUARDANDO_FLOW) para nunca travar o restante da fila.
            // Os clipes já baixados permanecem preservados em disco para nova tentativa sem regerar no Gemini/Flow.
            dao.mudarEstado(id, Estado.MONTANDO_FLOW.name, Estado.ERRO.name, msgFinal, System.currentTimeMillis())
            FilaLocal.notificar(c, "Montagem #$id falhou: ${msgFinal.take(120)}")
            Result.failure()
        } finally {
            ShopeeAutoPosterService.instancia?.ocultarMontagemSeLivre()
            if (!salvo) exportado?.let { c.contentResolver.delete(it, null, null) }
            pasta.deleteRecursively()
            if (!vaiRetentar) FilaLocal.avancar(c)
        }
    }
}
