package br.fabricaafiliados.autonomo

import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.work.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/** Corrige somente a locução: usa os clipes brutos existentes e conserva a versão anterior. */
internal object CorrecaoNarracao {
    suspend fun iniciar(c: Context, id: Long, novo: ConteudoUgc) = withContext(Dispatchers.IO) {
        check(ShopeeAutoPosterService.instancia?.estaOcupado() != true) { "Aguarde a automação terminar." }
        val dao = FabricaDb.obter(c).dao()
        val item = requireNotNull(dao.postagem(id))
        check(item.estado == Estado.PRONTO.name && item.aprovadaEm == null && item.horario == null && item.publicadaEm == null)
        val pacote = requireNotNull(FlowRepositorio.carregar(c, id))
        check(pacote.motor != "local" && FlowRepositorio.completos(c, id)) { "Clipes originais indisponíveis para preservar o movimento." }
        RegrasUgc.validarGerado(novo, dao.produto(item.produtoId)?.titulo)
        PlanoNarracao.validar(novo.roteiro, novo.cenas)
        val dados = JSONObject().put("roteiro", novo.roteiro).put("legenda", novo.legenda)
            .put("visual", novo.promptVisual).put("voz", novo.direcaoVoz)
            .put("cenas", PlanoNarracao.json(novo.cenas)).toString()
        check(dao.mudarEstado(id, item.estado, Estado.IMPORTANDO_VIDEO.name,
            "Corrigindo a locução, preservando as cenas do vídeo.", System.currentTimeMillis()) == 1)
        try {
            val req = OneTimeWorkRequestBuilder<CorrecaoNarracaoWorker>().setInputData(workDataOf(
                "id" to id, "versao" to pacote.versao, "conteudo" to dados,
                "uri_anterior" to item.videoUri, "roteiro_anterior" to item.roteiro)).build()
            WorkManager.getInstance(c).enqueueUniqueWork("corrigir-narracao-$id", ExistingWorkPolicy.KEEP, req).result.get()
        } catch (e: Exception) {
            dao.falharRemontagemVoz(id, "Correção não iniciada; vídeo anterior preservado.", System.currentTimeMillis())
            throw e
        }
    }
}

class CorrecaoNarracaoWorker(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val c = applicationContext
        val id = inputData.getLong("id", 0)
        val dao = FabricaDb.obter(c).dao()
        val item = dao.postagem(id)?.takeIf { it.estado == Estado.IMPORTANDO_VIDEO.name } ?: return@withContext Result.success()
        val pasta = File(c.cacheDir, "corrigir-narracao-$id").apply { mkdirs() }
        var exportado: Uri? = null
        var salvo = false
        try {
            FilaLocal.canais(c)
            val notificacao = NotificationCompat.Builder(c, FilaLocal.CH_EXEC)
                .setSmallIcon(android.R.drawable.ic_btn_speak_now).setContentTitle("Corrigindo locução do vídeo")
                .setContentText("Preservando as cenas e conferindo a fala sobre o produto.").setOngoing(true).build()
            setForeground(ForegroundInfo(9700 + (id % 100).toInt(), notificacao, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC))
            val p = requireNotNull(FlowRepositorio.carregar(c, id))
            check(p.versao == inputData.getLong("versao", 0)) { "O pedido foi substituído." }
            val j = JSONObject(requireNotNull(inputData.getString("conteudo")))
            val novo = ConteudoUgc(j.getString("roteiro"), j.getString("legenda"), j.getString("visual"),
                j.getString("voz"), PlanoNarracao.deJson(j.getJSONArray("cenas")))
            val titulo = dao.produto(item.produtoId)?.titulo
            RegrasUgc.validarGerado(novo, titulo)
            val clipes = (0 until p.prompts.size).map { FlowRepositorio.clipe(c, id, it) }
            val fotos = FotosBase.Conjunto.de(item.fotosBase)
            val foto = (fotos.usadas + fotos.aprovadas).map(::File).first(File::isFile)
            val render = VideoRenderEngine(c)
            val video = render.montarClipesFlow(clipes, novo.roteiro, pasta, manterAudio = false,
                cenas = novo.cenas, fotoProduto = foto)
            val wav = render.extrairWavDeVideo(video, File(pasta, "auditoria.wav"))
            val transcricao = requireNotNull(GroqWhisper.transcrever(c, wav)) { "Não foi possível conferir a locução corrigida." }
            val parecer = AuditoriaVozGemini.auditar(transcricao, novo.roteiro)
            check(parecer.aprovado) { parecer.motivo }
            LinguagemProduto.exigirIdentificacaoNarrada(parecer.textoTranscrito, titulo)
            FabricaLog.i("CorrecaoNarracao", "Postagem $id: voz corrigida, produto identificado e CTA único. Transcrição: ${parecer.textoTranscrito}")
            val sha = render.hash(video)
            exportado = render.exportar(video, "FAB-$id-NARRACAO-CORRIGIDA.mp4")
            check(dao.salvarNarracaoCorrigida(id, requireNotNull(inputData.getString("uri_anterior")),
                requireNotNull(inputData.getString("roteiro_anterior")), exportado.toString(), sha,
                novo.roteiro, novo.legenda, "Locução corrigida para o produto anunciado; voz offline PT-BR e cenas originais preservadas. Confira antes de aprovar.", System.currentTimeMillis()) == 1)
            salvo = true
            runCatching { NarracaoRepositorio.salvar(c, id, novo.roteiro, novo.cenas) }
            runCatching { CandidatosVideo.registrar(c, id, p.motor, video, sha, aprovadoIa = null,
                motivoIa = "Locução corrigida; cenas originais preservadas.", selecionado = true) }
            ConclusaoVideo.notificar(c, id, p.motor)
            Result.success()
        } catch (e: CancellationException) { throw e
        } catch (e: Exception) {
            dao.falharRemontagemVoz(id, "Correção não aplicada; vídeo anterior preservado. ${e.message}", System.currentTimeMillis())
            FabricaLog.w("CorrecaoNarracao", "Falha ao corrigir $id: ${e.message}", e)
            Result.failure()
        } finally {
            if (!salvo) exportado?.let { c.contentResolver.delete(it, null, null) }
            pasta.deleteRecursively()
            ResumoAgenda.atualizar(c)
        }
    }
}
