package br.fabricaafiliados.autonomo

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore

internal data class VideoBaixadoFlow(val id: Long, val uri: String, val nome: String, val dono: String?, val criado: Long, val pendente: Boolean, val bytes: Long)

internal object FlowDownloads {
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
        val argumentos = android.os.Bundle().apply {
            putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE)
        }
        return buildList {
            c.contentResolver.query(colecao,
                arrayOf("_id", "_display_name", "owner_package_name", "date_added", "is_pending", "_size"),
                argumentos, null)?.use { cur ->
                while (cur.moveToNext()) {
                    val id = cur.getLong(0)
                    add(VideoBaixadoFlow(id, ContentUris.withAppendedId(colecao, id).toString(), cur.getString(1).orEmpty(), cur.getString(2), cur.getLong(3), cur.getInt(4) != 0, cur.getLong(5)))
                }
            }
        }
    }
    fun candidato(c: Context, cena: CenaFlowAuto) = selecionar(listar(c), cena)
    internal fun selecionar(videos: List<VideoBaixadoFlow>, cena: CenaFlowAuto): VideoBaixadoFlow? {
        check(cena.fase == FaseCenaFlow.BAIXANDO)
        val novos = videos.filter { it.id !in cena.videosAntesDownload && it.criado >= cena.downloadIniciadoEm!! / 1000 && !it.pendente && it.bytes > 0 && it.dono == FlowRepositorio.PACOTE_GOOGLE }
        check(novos.size <= 1) { "Há mais de um download novo do Google Flow; nenhum foi associado automaticamente." }
        return novos.singleOrNull()
    }
}
