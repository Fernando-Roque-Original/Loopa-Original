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

class MontagemFlowWorker(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val c = applicationContext; val id = inputData.getLong("id", 0)
        val dao = FabricaDb.obter(c).dao()
        val pacote = requireNotNull(FlowRepositorio.carregar(c, id))
        val motor = OrdemGeracao.nome(pacote.motor)
        // O trabalho único do WorkManager pode retomar após o Android encerrar o processo.
        val retomando = dao.postagem(id)?.estado == Estado.MONTANDO_FLOW.name
        if (!retomando && dao.mudarEstado(id, Estado.AGUARDANDO_FLOW.name, Estado.MONTANDO_FLOW.name,
                "Montando vídeo do $motor com narração e legendas.", System.currentTimeMillis()) != 1) return@withContext Result.success()
        val pasta = File(c.cacheDir, "montagem-flow-$id").apply { mkdirs() }
        var exportado: Uri? = null; var salvo = false
        try {
            FilaLocal.canais(c)
            val n = NotificationCompat.Builder(c, FilaLocal.CH_EXEC).setContentTitle("Montando vídeo do $motor")
                .setSmallIcon(android.R.drawable.ic_menu_slideshow).setOngoing(true).build()
            setForeground(ForegroundInfo(9300 + (id % 900).toInt(), n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC))
            ShopeeAutoPosterService.instancia?.mostrarMontagemSeLivre("$motor · anúncio #$id")
            val item = requireNotNull(dao.postagem(id))
            check(pacote.motor == "local" || FlowRepositorio.completos(c, id)) { "Importe os dois clipes do Flow." }
            val render = VideoRenderEngine(c)
            val video = if (pacote.motor == "local") render.renderizar(FotosBase.Conjunto.de(item.fotosBase).usadas.map(::File), item.roteiro.orEmpty(), pasta) else render.montarClipesFlow((0 until (FlowRepositorio.carregar(c, id)?.prompts?.size ?: 2)).map { FlowRepositorio.clipe(c, id, it) }, item.roteiro.orEmpty(), pasta)
            val sha = render.hash(video)
            check(dao.duplicados(sha, id) == 0) { "Este vídeo já existe na fila." }
            exportado = render.exportar(video, "FAB-$id.mp4")
            check(dao.salvarMontagemFlow(id, exportado.toString(), sha, System.currentTimeMillis()) == 1) { "A postagem foi removida durante a montagem." }
            salvo = true
            ConclusaoVideo.notificar(c, id, pacote.motor)
            withContext(Dispatchers.Main.immediate) { ShopeeAutoPosterService.instancia?.mostrarConferenciaPronta(id) }
            ResumoAgenda.atualizar(c)
            Result.success()
        } catch (e: CancellationException) { throw e
        } catch (e: Exception) {
            FabricaLog.w("MontagemFlow", "Falha na postagem $id: ${e.message}", e)
            dao.mudarEstado(id, Estado.MONTANDO_FLOW.name, Estado.AGUARDANDO_FLOW.name,
                (e.message ?: "Erro ao montar clipes do Flow.").take(220), System.currentTimeMillis())
            Result.failure()
        } finally {
            ShopeeAutoPosterService.instancia?.ocultarMontagemSeLivre()
            if (!salvo) exportado?.let { c.contentResolver.delete(it, null, null) }
            pasta.deleteRecursively()
        }
    }
}
