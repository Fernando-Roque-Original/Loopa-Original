package br.fabricaafiliados.autonomo

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

internal data class ResumoLimpeza(
    val bytesTotal: Long = 0L,
    val videosGaleria: Int = 0,
    val fotosReferenciaGaleria: Int = 0,
    val arquivosInternos: Int = 0,
    val pastasCache: Int = 0,
    val postagensFinalizadas: Int = 0,
) {
    val vazio: Boolean
        get() = bytesTotal <= 0L && videosGaleria == 0 && fotosReferenciaGaleria == 0 &&
            arquivosInternos == 0 && pastasCache == 0
}

/**
 * Remove com segurança arquivos pesados de postagens já finalizadas
 * (PUBLICADO, DESCARTADO, CANCELADO) e restos temporários/órfãos,
 * sem tocar em vídeos pendentes, agendados, em produção ou aguardando conferência.
 *
 * Mantém os registros no banco Room para preservar a contagem diária e o bloqueio
 * contra produtos duplicados, limpando apenas os arquivos físicos e o videoUri.
 */
internal object LimpezaArmazenamento {
    internal val ESTADOS_FINALIZADOS = setOf(
        Estado.PUBLICADO.name,
        Estado.DESCARTADO.name,
        Estado.CANCELADO.name,
    )
    internal val ESTADOS_EM_PRODUCAO = setOf(
        Estado.PREPARANDO.name,
        Estado.AGUARDANDO_FLOW.name,
        Estado.MONTANDO_FLOW.name,
        Estado.IMPORTANDO_VIDEO.name,
        Estado.EXECUTANDO.name,
    )
    private val PREFIXOS_CACHE = listOf(
        "producao-",
        "montagem-flow-",
        "importar-video-",
        "remontar-voz-",
    )

    internal fun ehFinalizado(estado: String): Boolean = estado in ESTADOS_FINALIZADOS

    private val REGEX_VIDEO_URI = Regex("""^content://media/(?:external|external_primary)/video/media/(\d+)$""")

    internal fun extrairIdVideo(uriStr: String?): Long? {
        if (uriStr.isNullOrBlank()) return null
        val match = REGEX_VIDEO_URI.matchEntire(uriStr.trim()) ?: return null
        return match.groupValues[1].toLongOrNull()?.takeIf { it > 0L }
    }

    internal fun idsVideosAtivos(postagens: List<PostagemAgendada>): Set<Long> =
        postagens.asSequence()
            .filter { !ehFinalizado(it.estado) && !it.videoUri.isNullOrBlank() }
            .mapNotNull { extrairIdVideo(it.videoUri) }
            .toSet()

    internal fun idsPostagensAtivas(postagens: List<PostagemAgendada>): Set<Long> =
        postagens.asSequence().filter { !ehFinalizado(it.estado) }.map { it.id }.toSet()

    internal fun idsEmProducao(postagens: List<PostagemAgendada>): Set<Long> =
        postagens.asSequence().filter { it.estado in ESTADOS_EM_PRODUCAO }.map { it.id }.toSet()

    internal fun extrairIdDePastaCache(nome: String): Long? {
        val prefixo = PREFIXOS_CACHE.firstOrNull { nome.startsWith(it) } ?: return null
        return nome.removePrefix(prefixo).toLongOrNull()
    }

    internal fun extrairIdDeAlbumFlow(relativePath: String?): Long? {
        if (relativePath.isNullOrBlank()) return null
        val limpo = relativePath.trimEnd('/')
        if (!limpo.startsWith("Pictures/FAB-FLOW-")) return null
        return limpo.removePrefix("Pictures/FAB-FLOW-").toLongOrNull()
    }

    internal fun coletarArquivosInternosRemoviveis(
        filesDir: File,
        idsAtivos: Set<Long>,
        idsProducao: Set<Long>,
    ): List<File> {
        val alvos = mutableListOf<File>()
        // Pastas de fotos base (filesDir/videos/<id>)
        File(filesDir, "videos").listFiles()?.forEach { f ->
            val id = f.name.toLongOrNull()
            if (id != null && id !in idsAtivos) alvos += f
        }
        // Pastas do Flow/Gemini (filesDir/flow/<id>) e subpastas tentativas/ de itens que não estão produzindo
        File(filesDir, "flow").listFiles()?.forEach { f ->
            val id = f.name.toLongOrNull() ?: return@forEach
            if (id !in idsAtivos) {
                alvos += f
            } else if (id !in idsProducao) {
                val tentativas = File(f, "tentativas")
                if (tentativas.exists()) alvos += tentativas
            }
        }
        // Roteiros de narração (filesDir/narracao/<id>.json)
        File(filesDir, "narracao").listFiles()?.forEach { f ->
            val id = f.name.removeSuffix(".json").toLongOrNull()
            if (id != null && id !in idsAtivos) alvos += f
        }
        return alvos
    }

    internal fun coletarPastasCacheRemoviveis(cacheDir: File, idsProducao: Set<Long>): List<File> {
        val alvos = mutableListOf<File>()
        cacheDir.listFiles()?.forEach { f ->
            val id = extrairIdDePastaCache(f.name) ?: return@forEach
            if (id !in idsProducao) alvos += f
        }
        return alvos
    }

    internal fun tamanhoRecursivo(arquivo: File): Long {
        if (!arquivo.exists()) return 0L
        if (arquivo.isFile) return arquivo.length()
        return arquivo.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }

    fun formatarBytes(bytes: Long): String {
        val b = bytes.coerceAtLeast(0L)
        return when {
            b >= 1024L * 1024L * 1024L -> String.format(Locale("pt", "BR"), "%.2f GB", b / (1024.0 * 1024.0 * 1024.0))
            b >= 1024L * 1024L -> String.format(Locale("pt", "BR"), "%.1f MB", b / (1024.0 * 1024.0))
            b >= 1024L -> String.format(Locale("pt", "BR"), "%.0f KB", b / 1024.0)
            else -> "$b B"
        }
    }

    suspend fun analisar(c: Context, banco: FabricaDb = FabricaDb.obter(c)): ResumoLimpeza =
        executar(c, banco, apagar = false)

    suspend fun limpar(c: Context, banco: FabricaDb = FabricaDb.obter(c)): ResumoLimpeza =
        executar(c, banco, apagar = true)

    private suspend fun executar(c: Context, banco: FabricaDb, apagar: Boolean): ResumoLimpeza =
        withContext(Dispatchers.IO) {
            val dao = banco.dao()
            val todas = dao.todasPostagens()
            check(!apagar || todas.none { it.estado == Estado.EXECUTANDO.name }) {
                "Há uma publicação em execução. Aguarde terminar antes de limpar."
            }
            val idsAtivos = idsPostagensAtivas(todas)
            val idsProducao = idsEmProducao(todas)
            val videosAtivos = idsVideosAtivos(todas)
            val finalizadas = todas.filter { ehFinalizado(it.estado) }

            var bytes = 0L
            var qtdVideos = 0
            var qtdFotosRef = 0
            var qtdInternos = 0
            var qtdCache = 0

            val cr = c.contentResolver

            // 1. Vídeos do álbum Movies/FabricaAfiliados/ que pertencem ao app e não estão ativos
            val colecaoVideo = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val argsVideo = Bundle().apply {
                putString(
                    ContentResolver.QUERY_ARG_SQL_SELECTION,
                    "${MediaStore.MediaColumns.RELATIVE_PATH}=? AND ${MediaStore.MediaColumns.OWNER_PACKAGE_NAME}=?",
                )
                putStringArray(
                    ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,
                    arrayOf(GaleriaHelper.PASTA_REL, c.packageName),
                )
                putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE)
            }
            val urisVideoApagar = mutableListOf<Pair<Uri, Long>>()
            runCatching {
                cr.query(
                    colecaoVideo,
                    arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.SIZE),
                    argsVideo,
                    null,
                )?.use { cur ->
                    while (cur.moveToNext()) {
                        val mediaId = cur.getLong(0)
                        if (mediaId in videosAtivos) continue
                        val tam = cur.getLong(1).coerceAtLeast(0L)
                        urisVideoApagar += ContentUris.withAppendedId(colecaoVideo, mediaId) to tam
                    }
                }
            }.onFailure { FabricaLog.w("Limpeza", "Consulta de vídeos na galeria falhou: ${it.message}") }

            for ((uri, tam) in urisVideoApagar) {
                if (!apagar) {
                    qtdVideos++
                    bytes += tam
                } else {
                    val apagou = runCatching { cr.delete(uri, null, null) > 0 }.getOrDefault(false)
                    if (apagou) {
                        qtdVideos++
                        bytes += tam
                    }
                }
            }

            // 2. Fotos de referência temporárias criadas em Pictures/FAB-FLOW-<id>/
            val colecaoImg = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val argsImg = Bundle().apply {
                putString(
                    ContentResolver.QUERY_ARG_SQL_SELECTION,
                    "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.MediaColumns.OWNER_PACKAGE_NAME}=?",
                )
                putStringArray(
                    ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS,
                    arrayOf("Pictures/FAB-FLOW-%", c.packageName),
                )
                putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE)
            }
            val urisImgApagar = mutableListOf<Pair<Uri, Long>>()
            runCatching {
                cr.query(
                    colecaoImg,
                    arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.RELATIVE_PATH, MediaStore.MediaColumns.SIZE),
                    argsImg,
                    null,
                )?.use { cur ->
                    while (cur.moveToNext()) {
                        val idPost = extrairIdDeAlbumFlow(cur.getString(1))
                        if (idPost != null && idPost in idsProducao) continue
                        val tam = cur.getLong(2).coerceAtLeast(0L)
                        urisImgApagar += ContentUris.withAppendedId(colecaoImg, cur.getLong(0)) to tam
                    }
                }
            }.onFailure { FabricaLog.w("Limpeza", "Consulta de imagens de referência falhou: ${it.message}") }

            for ((uri, tam) in urisImgApagar) {
                if (!apagar) {
                    qtdFotosRef++
                    bytes += tam
                } else {
                    val apagou = runCatching { cr.delete(uri, null, null) > 0 }.getOrDefault(false)
                    if (apagou) {
                        qtdFotosRef++
                        bytes += tam
                    }
                }
            }

            // 3. Pastas internas (fotos base, clipes Flow/Gemini e narrações) de finalizadas/órfãs
            val alvosInternos = coletarArquivosInternosRemoviveis(c.filesDir, idsAtivos, idsProducao)
            for (alvo in alvosInternos) {
                val tam = tamanhoRecursivo(alvo)
                if (!apagar) {
                    qtdInternos++
                    bytes += tam
                } else if (runCatching { alvo.deleteRecursively() }.getOrDefault(false)) {
                    qtdInternos++
                    bytes += tam
                }
            }

            // 4. Pastas temporárias em cacheDir de produções já encerradas
            val alvosCache = coletarPastasCacheRemoviveis(c.cacheDir, idsProducao)
            for (alvo in alvosCache) {
                val tam = tamanhoRecursivo(alvo)
                if (!apagar) {
                    qtdCache++
                    bytes += tam
                } else if (runCatching { alvo.deleteRecursively() }.getOrDefault(false)) {
                    qtdCache++
                    bytes += tam
                }
            }

            // 5. Atualiza videoUri/fotosBase nas linhas finalizadas para não apontarem para arquivos removidos
            if (apagar) {
                val agora = System.currentTimeMillis()
                for (item in finalizadas) {
                    if (!item.videoUri.isNullOrBlank() || !item.fotosBase.isNullOrBlank()) {
                        dao.limparMidiaFinalizada(item.id, agora)
                    }
                }
                FabricaLog.i(
                    "Limpeza",
                    "Armazenamento limpo: ${formatarBytes(bytes)} ($qtdVideos vídeos, $qtdFotosRef fotos ref, $qtdInternos internos, $qtdCache cache).",
                )
            }

            ResumoLimpeza(
                bytesTotal = bytes,
                videosGaleria = qtdVideos,
                fotosReferenciaGaleria = qtdFotosRef,
                arquivosInternos = qtdInternos,
                pastasCache = qtdCache,
                postagensFinalizadas = finalizadas.size,
            )
        }
}
