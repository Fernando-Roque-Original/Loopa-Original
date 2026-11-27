package br.fabricaafiliados.autonomo

import android.content.Context
import android.content.pm.ServiceInfo
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.work.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Refaz localmente com as fotos reais; nunca pede outro vídeo à IA nem reaproveita legendas queimadas. */
internal object RemontagemVoz {
    val estadosPermitidos = setOf(Estado.PRONTO.name, Estado.APROVADO.name, Estado.AGENDADO.name,
        Estado.AGUARDA_DESBLOQUEIO.name)

    suspend fun iniciar(c: Context, id: Long, roteiro: String, cenas: List<CenaNarracao>) = withContext(Dispatchers.IO) {
        check(ShopeeAutoPosterService.instancia?.estaOcupado() != true) { "Aguarde a automação terminar." }
        val dao = FabricaDb.obter(c).dao()
        val item = requireNotNull(dao.postagem(id))
        check(item.estado in estadosPermitidos && item.roteiro == roteiro) { "A postagem mudou. Abra a conferência novamente." }
        check((FotosBase.Conjunto.de(item.fotosBase).usadas + FotosBase.Conjunto.de(item.fotosBase).aprovadas)
            .any(FotosBase::existe)) { "Fotos reais indisponíveis." }
        PlanoNarracao.validar(roteiro, cenas)
        check(dao.mudarEstado(id, item.estado, Estado.IMPORTANDO_VIDEO.name,
            "Aplicando voz e clima às fotos reais do anúncio, sem internet.", System.currentTimeMillis()) == 1)
        try {
            NarracaoRepositorio.salvar(c, id, roteiro, cenas)
            val req = OneTimeWorkRequestBuilder<RemontagemVozWorker>().setInputData(workDataOf("id" to id)).build()
            WorkManager.getInstance(c).enqueueUniqueWork("remontar-voz-$id", ExistingWorkPolicy.KEEP, req).result.get()
        } catch (e: Exception) {
            dao.mudarEstado(id, Estado.IMPORTANDO_VIDEO.name, item.estado, "Não foi possível iniciar a montagem.", System.currentTimeMillis())
            throw e
        }
        FilaLocal.atualizarAlarme(c)
    }
}

class RemontagemVozWorker(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val c = applicationContext
        val id = inputData.getLong("id", 0)
        val dao = FabricaDb.obter(c).dao()
        val item = dao.postagem(id)?.takeIf { it.estado == Estado.IMPORTANDO_VIDEO.name } ?: return@withContext Result.success()
        val pasta = File(c.cacheDir, "remontar-voz-$id").apply { mkdirs() }
        var uri: Uri? = null
        var salvo = false
        try {
            FilaLocal.canais(c)
            val n = NotificationCompat.Builder(c, FilaLocal.CH_EXEC).setSmallIcon(android.R.drawable.ic_menu_slideshow)
                .setContentTitle("Aplicando voz ao anúncio").setOngoing(true).build()
            setForeground(ForegroundInfo(11300 + (id % 900).toInt(), n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC))
            val base = FotosBase.Conjunto.de(item.fotosBase)
            val fotos = base.usadas.map(::File).filter(File::isFile)
                .ifEmpty { base.aprovadas.map(::File).filter(File::isFile).take(3) }
            val roteiro = item.roteiro.orEmpty()
            val render = VideoRenderEngine(c)
            val video = render.incorporarProduto(render.renderizar(fotos, roteiro, pasta,
                NarracaoRepositorio.carregar(c, id, roteiro)), fotos.first(), pasta)
            val sha = render.hash(video)
            check(dao.postagem(id)?.estado == Estado.IMPORTANDO_VIDEO.name) { "Postagem removida." }
            runCatching {
                CandidatosVideo.registrar(c, id, "local", video, sha, aprovadoIa = null, motivoIa = null, selecionado = true)
            }.onFailure { FabricaLog.w("CandidatosVideo", "Falha ao registrar remontagem local da postagem $id: ${it.message}") }
            uri = render.exportar(video, "FAB-$id-VOZ.mp4")
            check(dao.salvarVideoImportado(id, uri.toString(), sha, System.currentTimeMillis(),
                "Vídeo remontado com fotos reais, voz offline e climas por cena. Confira antes de aprovar.") == 1)
            salvo = true
            ConclusaoVideo.notificar(c, id, "local")
            Result.success()
        } catch (e: CancellationException) { throw e
        } catch (e: Exception) {
            // Volta sem aprovação nem horário: a nova versão precisa de conferência humana.
            dao.falharRemontagemVoz(id,
                "Voz não aplicada; vídeo anterior preservado. ${e.message}", System.currentTimeMillis())
            FilaLocal.notificar(c, "Não foi possível aplicar a voz: ${e.message}")
            Result.failure()
        } finally {
            if (!salvo) uri?.let { c.contentResolver.delete(it, null, null) }
            pasta.deleteRecursively()
            ResumoAgenda.atualizar(c)
        }
    }
}
