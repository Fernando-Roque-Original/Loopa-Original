package br.fabricaafiliados.autonomo

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore

/** Isola somente vídeos do próprio app no álbum de postagem. Uma falha impede a macro. */
internal object GaleriaHelper {
    internal val PASTA_REL = "${Environment.DIRECTORY_MOVIES}/FabricaAfiliados/"
    private fun colecao(): Uri = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    private fun argumentos(selecao: String, args: Array<String>) = Bundle().apply {
        putString(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION, selecao)
        putStringArray(android.content.ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, args)
        // Sem MATCH_INCLUDE, o MediaProvider exclui pending=1 ANTES da cláusula SQL,
        // inclusive na restauração. O teste no Redmi reproduziu a falsa restauração.
        putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE)
    }

    internal fun idDoVideo(uri: Uri): Long {
        require(uri.scheme == "content" && uri.authority == "media" &&
            uri.pathSegments.size == 4 && uri.pathSegments[0] in setOf("external", "external_primary") &&
            uri.pathSegments[1] == "video" && uri.pathSegments[2] == "media") {
            "URI do vídeo inválida ou fora do armazenamento principal."
        }
        return ContentUris.parseId(uri).also { require(it > 0) }
    }

    fun isolarParaPostagem(c: Context, videoUriStr: String?, pasta: String = PASTA_REL): Set<Uri> {
        require(!videoUriStr.isNullOrBlank()) { "Vídeo da postagem ausente." }
        val alvoId = idDoVideo(Uri.parse(videoUriStr))
        val alvoUri = ContentUris.withAppendedId(colecao(), alvoId)
        val cr = c.contentResolver
        val ocultados = mutableSetOf<Uri>()
        try {
            cr.query(alvoUri, arrayOf(MediaStore.MediaColumns.RELATIVE_PATH,
                MediaStore.MediaColumns.OWNER_PACKAGE_NAME, MediaStore.MediaColumns.IS_PENDING),
                argumentos("${MediaStore.MediaColumns._ID}=?", arrayOf(alvoId.toString())), null)?.use { cur ->
                check(cur.moveToFirst() && cur.getString(0) == pasta && cur.getString(1) == c.packageName && cur.getInt(2) == 0) {
                    "O vídeo alvo precisa estar exportado no álbum FabricaAfiliados e pertencer ao app."
                }
            } ?: error("Vídeo alvo não encontrado no MediaStore.")

            cr.query(colecao(), arrayOf(MediaStore.MediaColumns._ID),
                argumentos("${MediaStore.MediaColumns.RELATIVE_PATH}=? AND ${MediaStore.MediaColumns.OWNER_PACKAGE_NAME}=? AND ${MediaStore.MediaColumns.IS_PENDING}=0",
                    arrayOf(pasta, c.packageName)), null)?.use { cur ->
                while (cur.moveToNext()) {
                    val id = cur.getLong(0)
                    // Compare IDs: external e external_primary podem apontar para a mesma mídia.
                    if (id == alvoId) continue
                    val u = ContentUris.withAppendedId(colecao(), id)
                    check(cr.update(u, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 1) }, null, null) == 1) {
                        "Não foi possível ocultar o vídeo $id."
                    }
                    ocultados.add(u)
                }
            } ?: error("Não foi possível consultar o álbum.")
            val nome = validarAlvoIsolado(c, videoUriStr, pasta)
            FabricaLog.i("GaleriaHelper", "Vídeo alvo isolado: $alvoUri | ${ocultados.size} outros ocultados | nome=$nome")
            return ocultados
        } catch (e: Exception) {
            for (u in ocultados) runCatching {
                cr.update(u, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            }
            FabricaLog.w("GaleriaHelper", "Isolamento recusado: ${e.message}", e)
            throw IllegalStateException("Não foi possível isolar o vídeo correto: ${e.message}", e)
        }
    }

    /** Confere também fotos e arquivos de outros donos: não os oculta nem escolhe uma posição arbitrária. */
    fun validarAlvoIsolado(c: Context, videoUriStr: String?, pasta: String = PASTA_REL): String {
        require(!videoUriStr.isNullOrBlank()) { "Vídeo da postagem ausente." }
        val alvoId = idDoVideo(Uri.parse(videoUriStr))
        val files = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val itens = mutableListOf<Pair<Long, String>>()
        c.contentResolver.query(files, arrayOf(MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME),
            argumentos("${MediaStore.MediaColumns.RELATIVE_PATH}=? AND ${MediaStore.MediaColumns.IS_PENDING}=0 AND ${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (1,3)",
                arrayOf(pasta)), null)?.use { cur ->
            while (cur.moveToNext()) itens.add(cur.getLong(0) to cur.getString(1))
        } ?: error("Não foi possível conferir o álbum isolado.")
        check(itens.size == 1 && itens.single().first == alvoId) {
            "Álbum ambíguo: ${itens.size} mídias visíveis; esperado somente o vídeo $alvoId."
        }
        return itens.single().second
    }

    /** Inclui explicitamente arquivos pending na consulta; nunca modifica outras pastas de Movies. */
    fun restaurarTodos(c: Context, pasta: String = PASTA_REL) {
        val cr = c.contentResolver
        try {
            var total = 0
            cr.query(colecao(), arrayOf(MediaStore.MediaColumns._ID),
                argumentos("${MediaStore.MediaColumns.RELATIVE_PATH}=? AND ${MediaStore.MediaColumns.OWNER_PACKAGE_NAME}=? AND ${MediaStore.MediaColumns.IS_PENDING}=1",
                    arrayOf(pasta, c.packageName)), null)?.use { cur ->
                while (cur.moveToNext()) {
                    val u = ContentUris.withAppendedId(colecao(), cur.getLong(0))
                    check(cr.update(u, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null) == 1)
                    total++
                }
            } ?: error("Consulta de restauração indisponível.")
            FabricaLog.i("GaleriaHelper", "$total vídeos do álbum restaurados para visíveis")
        } catch (e: Exception) {
            FabricaLog.w("GaleriaHelper", "Falha ao restaurar vídeos da galeria: ${e.message}", e)
        }
    }
}
