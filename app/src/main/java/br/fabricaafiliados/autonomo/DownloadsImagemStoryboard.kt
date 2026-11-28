package br.fabricaafiliados.autonomo

import android.content.ContentUris
import android.content.Context
import android.os.Bundle
import android.provider.MediaStore

internal data class ImagemBaixadaStoryboard(val id: Long, val uri: String, val dono: String?, val criada: Long, val pendente: Boolean, val bytes: Long)
internal object DownloadsImagemStoryboard {
    fun listar(c: Context): List<ImagemBaixadaStoryboard> {
        val colecao = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val args = Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE) }
        return buildList {
            c.contentResolver.query(colecao, arrayOf("_id", "owner_package_name", "date_added", "is_pending", "_size"), args, null)?.use { cur ->
                while (cur.moveToNext()) {
                    val id = cur.getLong(0)
                    add(ImagemBaixadaStoryboard(id, ContentUris.withAppendedId(colecao, id).toString(), cur.getString(1), cur.getLong(2), cur.getInt(3) != 0, cur.getLong(4)))
                }
            }
        }
    }
    fun selecionar(lista: List<ImagemBaixadaStoryboard>, r: ImagemStoryboard): ImagemBaixadaStoryboard? {
        check(r.fase == FaseImagemStoryboard.BAIXANDO)
        val dono = when (r.plano.imagem) {
            GeradorStoryboard.FLOW -> setOf(FlowRepositorio.PACOTE_GOOGLE)
            GeradorStoryboard.GEMINI -> setOf(GeminiAutomatico.PACOTE, GeminiAutomatico.PACOTE_ATALHO)
        }
        val novos = lista.filter { it.id !in r.imagensAntes && it.criada >= r.downloadEm!! / 1000 && it.dono in dono }
        if (novos.any { it.pendente }) return null
        val prontos = novos.filter { it.bytes > 0 }
        check(prontos.size <= 1) { "Mais de uma imagem foi baixada; confira o Storyboard antes de continuar." }
        return prontos.singleOrNull()
    }
}
