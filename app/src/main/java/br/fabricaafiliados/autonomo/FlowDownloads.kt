package br.fabricaafiliados.autonomo

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore

internal data class VideoBaixadoFlow(val id: Long, val uri: String, val nome: String, val dono: String?, val criado: Long, val pendente: Boolean, val bytes: Long)

internal object FlowDownloads {
    const val FLOW_WEB_ZOMBIE_DOWNLOAD_MS = 120_000L
    const val FLOW_WEB_BASE_WAIT_STEPS = 30
    const val FLOW_WEB_EXTENDED_WAIT_STEPS = 50
    private const val ANDROID_DOWNLOAD_OWNER = "com.android.providers.downloads"
    private const val PACOTE_CHROME = "com.android.chrome"

    /**
     * Videos visiveis para o MediaStore externo.
     *
     * O `is_pending` precisa ser incluido explicitamente na consulta.
     * `MediaStore.MATCH_INCLUDE` faz o MediaProvider devolver tambem as linhas
     * pendentes, e o codigo le `is_pending` logo abaixo — o mesmo cuidado que
     * [GaleriaHelper.argumentos] ja documenta. Sem o argumento, o provedor
     * filtra `is_pending = 1` **antes** da clausula SQL: a linha ainda em
     * gravacao nao entra na baseline `videosAntesDownload`, e quando o download
     * termina ela surge como "unico arquivo novo do Flow". O download de outra
     * cena poderia ser associado a cena errada.
     */
    fun listar(c: Context): List<VideoBaixadoFlow> {
        val colecao = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projecao = arrayOf("_id", "_display_name", "owner_package_name", "date_added", "is_pending", "_size")
        val cursor = if (android.os.Build.VERSION.SDK_INT >= 30) {
            val argumentos = android.os.Bundle().apply {
                putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE)
            }
            c.contentResolver.query(colecao, projecao, argumentos, null)
        } else {
            @Suppress("DEPRECATION")
            c.contentResolver.query(MediaStore.setIncludePending(colecao), projecao, null, null, null)
        }
        return buildList {
            cursor?.use { cur ->
                while (cur.moveToNext()) {
                    val id = cur.getLong(0)
                    add(VideoBaixadoFlow(id, ContentUris.withAppendedId(colecao, id).toString(), cur.getString(1).orEmpty(), cur.getString(2), cur.getLong(3), cur.getInt(4) != 0, cur.getLong(5)))
                }
            }
        }
    }
    fun candidato(c: Context, cena: CenaFlowAuto, jaImportados: Set<Long> = emptySet()) =
        selecionar(listar(c), cena, jaImportados = jaImportados)

    fun candidatoWebChrome(c: Context, cena: CenaFlowAuto) = selecionarWebChrome(listar(c), cena)

    internal fun selecionarWebChrome(videos: List<VideoBaixadoFlow>, cena: CenaFlowAuto): VideoBaixadoFlow? {
        check(cena.fase == FaseCenaFlow.BAIXANDO)
        val startSec = (cena.downloadIniciadoEm ?: return null) / 1000L - 5L
        val donosAceitos = setOf(PACOTE_CHROME, FlowRepositorio.PACOTE_GOOGLE, ANDROID_DOWNLOAD_OWNER, null)
        val candidatos = videos.filter {
            it.id !in cena.videosAntesDownload &&
                it.criado >= startSec &&
                it.dono in donosAceitos
        }
        if (candidatos.any { it.pendente }) return null
        val completos = candidatos.filter { !it.pendente && it.bytes > 0 }
        check(completos.size <= 1) { "Há mais de um download novo do Google Flow Web; nenhum foi associado automaticamente." }
        return completos.singleOrNull()
    }

    internal fun temDownloadWebPendente(videos: List<VideoBaixadoFlow>, cena: CenaFlowAuto): Boolean {
        if (cena.fase != FaseCenaFlow.BAIXANDO) return false
        val startSec = (cena.downloadIniciadoEm ?: return false) / 1000L - 5L
        val donosAceitos = setOf(PACOTE_CHROME, FlowRepositorio.PACOTE_GOOGLE, ANDROID_DOWNLOAD_OWNER, null)
        return videos.any {
            it.id !in cena.videosAntesDownload &&
                it.criado >= startSec &&
                it.dono in donosAceitos &&
                it.pendente
        }
    }

    internal fun downloadWebExpirado(cena: CenaFlowAuto, nowMs: Long): Boolean {
        if (cena.fase != FaseCenaFlow.BAIXANDO) return false
        val startedAt = cena.downloadIniciadoEm ?: return false
        return (nowMs - startedAt) >= FLOW_WEB_ZOMBIE_DOWNLOAD_MS
    }

    internal fun selecionar(
        videos: List<VideoBaixadoFlow>,
        cena: CenaFlowAuto,
        jaImportados: Set<Long> = emptySet(),
    ): VideoBaixadoFlow? {
        check(cena.fase == FaseCenaFlow.BAIXANDO)
        val novos = videos.filter {
            it.id !in cena.videosAntesDownload &&
                it.id !in jaImportados &&
                it.criado >= cena.downloadIniciadoEm!! / 1000 &&
                !it.pendente &&
                it.bytes > 0 &&
                it.dono in setOf(FlowRepositorio.PACOTE_GOOGLE, PACOTE_CHROME)
        }
        check(novos.size <= 1) { "Há mais de um download novo do Google Flow; nenhum foi associado automaticamente." }
        return novos.singleOrNull()
    }
}
