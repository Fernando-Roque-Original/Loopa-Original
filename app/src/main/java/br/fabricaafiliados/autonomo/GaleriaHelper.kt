package br.fabricaafiliados.autonomo

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log

/**
 * Utilitário de Galeria (paridade 100% com o desktop / Galeria.java):
 *
 * 1. Durante a postagem na Shopee, oculta temporariamente outros vídeos da pasta
 *    Movies/FabricaAfiliados (marcando IS_PENDING = 1) para que o seletor da
 *    Shopee veja APENAS o vídeo da postagem atual.
 * 2. Atualiza a data do vídeo alvo para AGORA, garantindo que ele seja a primeira
 *    miniatura do álbum na galeria da Shopee.
 * 3. Restaura a visibilidade de todos os vídeos assim que a macro termina.
 */
internal object GaleriaHelper {
    private const val TAG = "GaleriaHelper"
    private const val SUBPASTA = "FabricaAfiliados"
    private val PASTA_REL = "${Environment.DIRECTORY_MOVIES}/$SUBPASTA"

    private fun colecao(): Uri = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    /**
     * Isola o vídeo da postagem atual:
     * - Oculta os outros vídeos criados pelo app na pasta FabricaAfiliados.
     * - Toca o vídeo alvo para ser o mais recente.
     */
    fun isolarParaPostagem(c: Context, videoUriStr: String?): Set<Uri> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q || videoUriStr.isNullOrBlank()) return emptySet()
        val alvoUri = runCatching { Uri.parse(videoUriStr) }.getOrNull() ?: return emptySet()
        val cr = c.contentResolver
        val ocultados = mutableSetOf<Uri>()

        try {
            // Garante que o vídeo alvo esteja visível e seja o mais recente
            val cvAlvo = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
                put(MediaStore.Video.Media.DATE_TAKEN, System.currentTimeMillis())
            }
            cr.update(alvoUri, cvAlvo, null, null)

            // Oculta os outros vídeos pertencentes ao app na pasta FabricaAfiliados
            // Busca ampla: por pasta relativa E por package name (mais robusto)
            val proj = arrayOf(MediaStore.MediaColumns._ID)
            val sel = "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.MediaColumns.OWNER_PACKAGE_NAME}=?"
            val args = arrayOf("$PASTA_REL/%", c.packageName)

            cr.query(colecao(), proj, sel, args, null)?.use { cur ->
                val idCol = cur.getColumnIndex(MediaStore.MediaColumns._ID)
                while (cur.moveToNext()) {
                    val id = cur.getLong(idCol)
                    val u = ContentUris.withAppendedId(colecao(), id)
                    if (u != alvoUri) {
                        val cv = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 1) }
                        if (cr.update(u, cv, null, null) > 0) {
                            ocultados.add(u)
                        }
                    }
                }
            }

            // Busca de fallback: por package name em qualquer pasta de Movies
            val selFallback = "${MediaStore.MediaColumns.OWNER_PACKAGE_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
            val argsFallback = arrayOf(c.packageName, "${Environment.DIRECTORY_MOVIES}/%")
            cr.query(colecao(), proj, selFallback, argsFallback, null)?.use { cur ->
                val idCol = cur.getColumnIndex(MediaStore.MediaColumns._ID)
                while (cur.moveToNext()) {
                    val id = cur.getLong(idCol)
                    val u = ContentUris.withAppendedId(colecao(), id)
                    if (u != alvoUri) {
                        val cv = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 1) }
                        if (cr.update(u, cv, null, null) > 0) {
                            ocultados.add(u)
                        }
                    }
                }
            }

            FabricaLog.i("GaleriaHelper", "Vídeo alvo isolado: $alvoUri | ${ocultados.size} outros ocultados")
        } catch (e: Exception) {
            FabricaLog.w("GaleriaHelper", "Falha ao isolar vídeos para a Shopee: ${e.message}", e)
        }
        return ocultados
    }

    /**
     * Restaura todos os vídeos ocultados de volta para visíveis (IS_PENDING = 0).
     */
    fun restaurarTodos(c: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val cr = c.contentResolver
        try {
            val proj = arrayOf(MediaStore.MediaColumns._ID)
            // Restaura na pasta principal
            val sel = "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.MediaColumns.OWNER_PACKAGE_NAME}=? AND ${MediaStore.MediaColumns.IS_PENDING}=1"
            val args = arrayOf("$PASTA_REL/%", c.packageName)

            cr.query(colecao(), proj, sel, args, null)?.use { cur ->
                val idCol = cur.getColumnIndex(MediaStore.MediaColumns._ID)
                while (cur.moveToNext()) {
                    val id = cur.getLong(idCol)
                    val u = ContentUris.withAppendedId(colecao(), id)
                    val cv = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                    cr.update(u, cv, null, null)
                }
            }

            // Fallback: restaura em qualquer pasta de Movies do app
            val selFallback = "${MediaStore.MediaColumns.OWNER_PACKAGE_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.MediaColumns.IS_PENDING}=1"
            val argsFallback = arrayOf(c.packageName, "${Environment.DIRECTORY_MOVIES}/%")
            cr.query(colecao(), proj, selFallback, argsFallback, null)?.use { cur ->
                val idCol = cur.getColumnIndex(MediaStore.MediaColumns._ID)
                while (cur.moveToNext()) {
                    val id = cur.getLong(idCol)
                    val u = ContentUris.withAppendedId(colecao(), id)
                    val cv = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
                    cr.update(u, cv, null, null)
                }
            }

            FabricaLog.i("GaleriaHelper", "Todos os vídeos do app restaurados para visíveis")
        } catch (e: Exception) {
            FabricaLog.w("GaleriaHelper", "Falha ao restaurar vídeos da galeria: ${e.message}", e)
        }
    }
}