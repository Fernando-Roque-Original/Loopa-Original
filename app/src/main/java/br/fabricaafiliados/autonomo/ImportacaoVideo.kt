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

internal object ImportacaoVideo {
    val estadosPermitidos = setOf(Estado.AGUARDANDO_FLOW.name, Estado.PRONTO.name, Estado.APROVADO.name,
        Estado.AGENDADO.name, Estado.ERRO.name, Estado.CONFERIR_PUBLICACAO.name, Estado.AGUARDA_DESBLOQUEIO.name)

    suspend fun iniciar(c: Context, id: Long, uri: Uri, manterAudio: Boolean, manterLegendas: Boolean) = withContext(Dispatchers.IO) {
        check(ShopeeAutoPosterService.instancia?.estaOcupado() != true) { "Pare a macro antes de importar o vídeo." }
        require(uri.scheme == "content")
        val dao = FabricaDb.obter(c).dao()
        val item = requireNotNull(dao.postagem(id))
        check(item.estado in estadosPermitidos && !item.roteiro.isNullOrBlank()) { "A postagem ainda não pode receber um vídeo. Aguarde a preparação." }
        val fotos = FotosBase.Conjunto.de(item.fotosBase)
        check((fotos.usadas + fotos.aprovadas).any(FotosBase::existe)) { "Prepare as fotos do anúncio antes de importar." }
        check(dao.mudarEstado(id, item.estado, Estado.IMPORTANDO_VIDEO.name,
            "Importando vídeo do celular para nova conferência.", System.currentTimeMillis()) == 1) { "A postagem mudou de estado." }
        try {
            val req = OneTimeWorkRequestBuilder<ImportacaoVideoWorker>().setInputData(workDataOf(
                "id" to id, "uri" to uri.toString(), "audio" to manterAudio, "legendas" to manterLegendas,
                "anterior" to item.estado)).build()
            WorkManager.getInstance(c).enqueueUniqueWork("importar-video-$id", ExistingWorkPolicy.KEEP, req).result.get()
        } catch (e: Exception) {
            dao.mudarEstado(id, Estado.IMPORTANDO_VIDEO.name, item.estado, "Não foi possível iniciar a importação.", System.currentTimeMillis())
            throw e
        }
        FilaLocal.atualizarAlarme(c)
    }
}

class ImportacaoVideoWorker(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val c = applicationContext
        val id = inputData.getLong("id", 0)
        val dao = FabricaDb.obter(c).dao()
        if (dao.postagem(id)?.estado != Estado.IMPORTANDO_VIDEO.name) return@withContext Result.success()
        val pasta = File(c.cacheDir, "importacao-$id").apply { mkdirs() }
        var uriExportado: Uri? = null
        var salvo = false
        try {
            FilaLocal.canais(c)
            val aviso = NotificationCompat.Builder(c, FilaLocal.CH_EXEC).setSmallIcon(android.R.drawable.ic_menu_slideshow)
                .setContentTitle("Preparando vídeo importado").setOngoing(true).build()
            setForeground(ForegroundInfo(10300 + (id % 900).toInt(), aviso, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC))
            val item = requireNotNull(dao.postagem(id))
            val fonte = File(pasta, "importado.mp4")
            c.contentResolver.openInputStream(Uri.parse(inputData.getString("uri")))?.use { entrada ->
                fonte.outputStream().use { saida ->
                    val buffer = ByteArray(64 * 1024); var total = 0L
                    while (true) {
                        val n = entrada.read(buffer); if (n < 0) break
                        total += n; require(total <= 500L * 1024 * 1024) { "O vídeo excede 500 MB." }
                        saida.write(buffer, 0, n)
                    }
                }
            } ?: error("Não foi possível ler o vídeo escolhido.")
            val render = VideoRenderEngine(c)
            val montado = render.montarClipesFlow(listOf(fonte), item.roteiro.orEmpty(), pasta,
                manterAudio = inputData.getBoolean("audio", false), manterLegendas = inputData.getBoolean("legendas", false),
                cenas = NarracaoRepositorio.carregar(c, id, item.roteiro.orEmpty()))
            val fotos = FotosBase.Conjunto.de(item.fotosBase)
            val fotosLista = (fotos.usadas + fotos.aprovadas).distinct().map(::File).filter(File::isFile)
            val foto = fotosLista.first()
            val produtoObj = dao.produto(item.produtoId)
            // Confere o vídeo importado ANTES de embutir a foto fixa (sem IA + IA se inconclusivo)
            // para impedir que um vídeo de outro produto seja importado por engano.
            val verifImportado = if (produtoObj != null) {
                VerificadorVideoProduto.conferirArquivo(
                    c = c,
                    postagemId = id,
                    produto = produtoObj,
                    arquivoVideo = fonte,
                    fotosProduto = fotosLista,
                    permitirIa = true,
                    usarCache = false,
                )
            } else null
            if (verifImportado != null && !verifImportado.aprovado && verifImportado.usouIa) {
                error("Vídeo importado não corresponde ao produto: ${verifImportado.motivo}")
            }
            val video = render.incorporarProduto(montado, foto, pasta)
            val hash = render.hash(video)
            check(dao.duplicados(hash, id) == 0) { "Este vídeo já existe na fila." }
            check(dao.postagem(id)?.estado == Estado.IMPORTANDO_VIDEO.name) { "Postagem removida durante a importação." }
            if (produtoObj != null) {
                VerificadorVideoProduto.conferirArquivo(
                    c = c,
                    postagemId = id,
                    produto = produtoObj,
                    arquivoVideo = video,
                    fotosProduto = fotosLista,
                    shaEsperado = hash,
                    permitirIa = false,
                    usarCache = false,
                )
            }
            runCatching {
                CandidatosVideo.registrar(c, id, "importado", video, hash, aprovadoIa = verifImportado?.aprovado, motivoIa = verifImportado?.motivo, selecionado = true)
            }.onFailure { FabricaLog.w("CandidatosVideo", "Falha ao registrar vídeo importado da postagem $id: ${it.message}") }
            uriExportado = render.exportar(video, "FAB-$id-IMPORTADO.mp4")
            check(dao.salvarVideoImportado(id, uriExportado.toString(), hash, System.currentTimeMillis()) == 1)
            salvo = true
            ConclusaoVideo.notificar(c, id, "importado")
            ResumoAgenda.atualizar(c)
            Result.success()
        } catch (e: CancellationException) { throw e
        } catch (e: Exception) {
            dao.mudarEstado(id, Estado.IMPORTANDO_VIDEO.name, inputData.getString("anterior") ?: Estado.ERRO.name,
                "Falha ao importar: ${e.message}", System.currentTimeMillis())
            FilaLocal.atualizarAlarme(c)
            FilaLocal.notificar(c, "Não foi possível importar o vídeo: ${e.message}")
            Result.failure()
        } finally {
            if (!salvo) uriExportado?.let { c.contentResolver.delete(it, null, null) }
            pasta.deleteRecursively()
        }
    }
}
