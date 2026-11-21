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
            val bruto = if (pacote.motor == "local") {
                val conj = FotosBase.Conjunto.de(item.fotosBase)
                val fotos = conj.usadas.map(::File).filter(File::isFile)
                    .ifEmpty { conj.aprovadas.map(::File).filter(File::isFile).take(3) }
                check(fotos.isNotEmpty()) { "Fotos de base indisponíveis para montagem local." }
                render.renderizar(fotos, item.roteiro.orEmpty(), pasta)
            } else {
                render.montarClipesFlow((0 until (FlowRepositorio.carregar(c, id)?.prompts?.size ?: 2)).map { FlowRepositorio.clipe(c, id, it) }, item.roteiro.orEmpty(), pasta)
            }
            val base = FotosBase.Conjunto.de(item.fotosBase)
            val foto = (base.usadas + base.aprovadas).map(::File).firstOrNull(File::isFile)
                ?: error("Foto real do produto indisponível.")
            val parecer = if (pacote.motor == "local") null else
                AnaliseVideoProduto.conferir(c, bruto, foto, dao.produto(item.produtoId)?.titulo.orEmpty())
            val seguro = if (parecer?.aprovado == false) {
                FabricaLog.w("AnaliseVideo", "Cena substituída por fotos reais: ${parecer.motivo}")
                render.renderizar((base.usadas + base.aprovadas).distinct().map(::File).filter(File::isFile).take(3), item.roteiro.orEmpty(), pasta)
            } else bruto
            val video = render.incorporarProduto(seguro, foto, pasta)
            val sha = render.hash(video)
            check(dao.duplicados(sha, id) == 0) { "Este vídeo já existe na fila." }
            exportado = render.exportar(video, "FAB-$id.mp4")
            check(dao.salvarMontagemFlow(id, exportado.toString(), sha, System.currentTimeMillis(), parecer?.let { if (it.aprovado) "Análise visual: produto confirmado nas cenas. ${it.motivo}" else "Cenas substituídas por fotos reais do anúncio. ${it.motivo}" }) == 1) { "A postagem foi removida durante a montagem." }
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
