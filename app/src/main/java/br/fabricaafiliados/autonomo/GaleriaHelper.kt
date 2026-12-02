package br.fabricaafiliados.autonomo

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Isola somente vídeos do próprio app no álbum de postagem. Uma falha impede a macro. */
internal object GaleriaHelper {
    internal val PASTA_REL = "${Environment.DIRECTORY_MOVIES}/FabricaAfiliados/"
    private const val PASTA_ORFAOS_ESTACIONADOS = "galeria_ocultos_orfaos"
    private val REGEX_FAB_MP4 = Regex(
        """^FAB-(\d+)(?:-(?:IMPORTADO|VOZ|LOCAL-GEMINI|NARRACAO-CORRIGIDA|VERSAO-\d+))?(?: \(\d+\))?\.mp4$""",
        RegexOption.IGNORE_CASE,
    )
    private val lock = Any()
    @Volatile private var isolamentoAtivoEmPasta: String? = null
    private fun colecao(): Uri = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
    private fun colecaoImagens(): Uri = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    internal fun ehOrfaoFabSemDono(displayName: String?, ownerPackageName: String?): Boolean {
        if (!ownerPackageName.isNullOrBlank()) return false
        val nome = displayName?.trim().orEmpty()
        return REGEX_FAB_MP4.matches(nome)
    }

    internal fun estaIsoladoParaPublicacao(pasta: String = PASTA_REL): Boolean = synchronized(lock) {
        isolamentoAtivoEmPasta == pasta
    }

    /**
     * Finaliza uma exportação de vídeo respeitando o isolamento de publicação ativa.
     *
     * Se uma macro de publicação estiver em andamento no mesmo álbum, o vídeo recém-exportado
     * permanece com IS_PENDING=1 para nunca criar uma 2ª mídia visível no Passo 6 da Shopee;
     * ele se torna visível automaticamente quando [restaurarTodos] encerra a publicação.
     */
    internal fun finalizarExportacao(
        cr: android.content.ContentResolver,
        uri: Uri,
        pasta: String = PASTA_REL,
    ): Boolean = synchronized(lock) {
        if (isolamentoAtivoEmPasta == pasta) {
            FabricaLog.i(
                "GaleriaHelper",
                "Exportação mantida oculta (IS_PENDING=1) durante publicação ativa em $pasta ($uri); será exibida ao fim da macro.",
            )
            return@synchronized false
        }
        check(cr.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null) == 1) {
            "Não foi possível publicar o vídeo exportado na galeria."
        }
        true
    }

    private fun podeGerenciarArquivos(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.R || Environment.isExternalStorageManager()

    private fun pastaOrfaos(c: Context): File = File(c.filesDir, PASTA_ORFAOS_ESTACIONADOS)

    private fun escanearSincrono(c: Context, caminho: String) {
        runCatching {
            val latch = CountDownLatch(1)
            MediaScannerConnection.scanFile(c, arrayOf(caminho), null) { _, _ -> latch.countDown() }
            latch.await(2_500L, TimeUnit.MILLISECONDS)
        }
    }

    private fun apagarMidiaDaPasta(
        c: Context,
        id: Long,
        displayName: String,
        dataPath: String?,
        mediaType: Int,
        pasta: String,
    ): Boolean {
        val cr = c.contentResolver
        val files = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        var apagou = false
        if (mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO) {
            apagou = runCatching { cr.delete(ContentUris.withAppendedId(colecao(), id), null, null) > 0 }.getOrDefault(false)
        } else if (mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE) {
            apagou = runCatching { cr.delete(ContentUris.withAppendedId(colecaoImagens(), id), null, null) > 0 }.getOrDefault(false)
        }
        if (!apagou) {
            apagou = runCatching { cr.delete(ContentUris.withAppendedId(files, id), null, null) > 0 }.getOrDefault(false)
        }
        val arquivo = if (!dataPath.isNullOrBlank()) {
            File(dataPath)
        } else {
            @Suppress("DEPRECATION")
            File(Environment.getExternalStorageDirectory(), "${pasta.trimEnd('/')}/$displayName")
        }
        if (podeGerenciarArquivos() && arquivo.exists()) {
            val apagouDisco = runCatching { arquivo.delete() }.getOrDefault(false)
            if (apagouDisco) {
                apagou = true
                escanearSincrono(c, arquivo.absolutePath)
            }
        }
        return apagou
    }

    /**
     * Antes de começar a macro de publicação, verifica se há outras mídias na pasta
     * FabricaAfiliados e apaga tudo que não seja o vídeo alvo nem outro vídeo ativo
     * ainda pendente na fila (vídeos já postados, descartados, órfãos, fotos ou mídias intrusas).
     */
    fun limparOutrasMidiasParaPublicacao(
        c: Context,
        videoUriStr: String?,
        idsVideosAtivos: Set<Long>,
        pasta: String = PASTA_REL,
    ): Int = synchronized(lock) {
        require(!videoUriStr.isNullOrBlank()) { "Vídeo da postagem ausente." }
        val alvoId = idDoVideo(Uri.parse(videoUriStr))
        val protegidos = idsVideosAtivos + alvoId
        val cr = c.contentResolver
        val files = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val nomesProtegidos = mutableSetOf<String>()
        data class MidiaEncontrada(val id: Long, val nome: String, val dono: String?, val caminho: String?, val tipo: Int)
        val paraApagar = mutableListOf<MidiaEncontrada>()

        cr.query(
            files,
            arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.OWNER_PACKAGE_NAME,
                MediaStore.MediaColumns.DATA,
                MediaStore.Files.FileColumns.MEDIA_TYPE,
            ),
            argumentos(
                "${MediaStore.MediaColumns.RELATIVE_PATH}=? AND ${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (1,3)",
                arrayOf(pasta),
            ),
            null,
        )?.use { cur ->
            while (cur.moveToNext()) {
                val id = cur.getLong(0)
                val disp = cur.getString(1).orEmpty()
                val dono = cur.getString(2)
                val caminho = cur.getString(3)
                val tipo = cur.getInt(4)
                val manter = id == alvoId || (
                    dono == c.packageName &&
                        tipo == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO &&
                        id in protegidos
                    )
                if (manter) {
                    if (disp.isNotBlank()) nomesProtegidos += disp
                } else {
                    paraApagar += MidiaEncontrada(id, disp, dono, caminho, tipo)
                }
            }
        }

        var removidos = 0
        for (m in paraApagar) {
            if (apagarMidiaDaPasta(c, m.id, m.nome, m.caminho, m.tipo, pasta)) {
                removidos++
                FabricaLog.i(
                    "GaleriaHelper",
                    "Pré-publicação: mídia excedente apagada da pasta $pasta -> '${m.nome}' (id=${m.id}, dono=${m.dono}, tipo=${m.tipo})",
                )
            }
        }

        if (podeGerenciarArquivos() && nomesProtegidos.isNotEmpty()) {
            @Suppress("DEPRECATION")
            val dirFisico = File(Environment.getExternalStorageDirectory(), pasta.trimEnd('/'))
            if (dirFisico.isDirectory) {
                for (arq in dirFisico.listFiles().orEmpty()) {
                    if (!arq.isFile) continue
                    val nome = arq.name
                    val ehProtegido = nome in nomesProtegidos ||
                        (nome.startsWith(".pending-") && nomesProtegidos.any { nome.endsWith("-$it") })
                    if (!ehProtegido) {
                        if (runCatching { arq.delete() }.getOrDefault(false)) {
                            removidos++
                            escanearSincrono(c, arq.absolutePath)
                            FabricaLog.i("GaleriaHelper", "Pré-publicação: arquivo solto apagado em $pasta -> '$nome'")
                        }
                    }
                }
            }
        }
        removidos
    }

    /** Limpa mídias excedentes, isola o vídeo alvo e confirma que existe apenas 1 mídia visível. */
    suspend fun garantirAlvoIsoladoParaPublicacao(
        c: Context,
        videoUriStr: String?,
        banco: FabricaDb = FabricaDb.obter(c),
        pasta: String = PASTA_REL,
    ): String {
        val ativos = runCatching {
            LimpezaArmazenamento.idsVideosAtivos(banco.dao().todasPostagens())
        }.getOrDefault(emptySet())
        limparOutrasMidiasParaPublicacao(c, videoUriStr, ativos, pasta)
        isolarParaPostagem(c, videoUriStr, pasta)
        return validarAlvoIsolado(c, videoUriStr, pasta)
    }

    private fun removerIntrusosVisiveis(c: Context, alvoId: Long, pasta: String): Int {
        val cr = c.contentResolver
        val files = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        data class Intruso(val id: Long, val nome: String, val dono: String?, val caminho: String?, val tipo: Int)
        val intrusos = mutableListOf<Intruso>()
        cr.query(
            files,
            arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.OWNER_PACKAGE_NAME,
                MediaStore.MediaColumns.DATA,
                MediaStore.Files.FileColumns.MEDIA_TYPE,
            ),
            argumentos(
                "${MediaStore.MediaColumns.RELATIVE_PATH}=? AND ${MediaStore.MediaColumns.IS_PENDING}=0 AND ${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (1,3)",
                arrayOf(pasta),
            ),
            null,
        )?.use { cur ->
            while (cur.moveToNext()) {
                val id = cur.getLong(0)
                if (id == alvoId) continue
                val disp = cur.getString(1).orEmpty()
                val dono = cur.getString(2)
                val caminho = cur.getString(3)
                val tipo = cur.getInt(4)
                // Vídeos do próprio app já foram ocultados com IS_PENDING=1; qualquer outra
                // mídia visível aqui (foto, arquivo sem dono ou de outro app) precisa sair.
                if (dono != c.packageName || tipo != MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO) {
                    intrusos += Intruso(id, disp, dono, caminho, tipo)
                }
            }
        }
        var removidos = 0
        for (item in intrusos) {
            if (apagarMidiaDaPasta(c, item.id, item.nome, item.caminho, item.tipo, pasta)) {
                removidos++
                FabricaLog.i(
                    "GaleriaHelper",
                    "Mídia intrusa apagada antes da macro em $pasta: '${item.nome}' (id=${item.id}, dono=${item.dono}, tipo=${item.tipo})",
                )
            }
        }
        return removidos
    }

    private fun estacionarOrfaosSemDono(c: Context, alvoId: Long, pasta: String): Int {
        if (!podeGerenciarArquivos()) return 0
        val cr = c.contentResolver
        val files = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val candidatos = mutableListOf<Triple<Long, String, String?>>()
        cr.query(
            files,
            arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.OWNER_PACKAGE_NAME,
                MediaStore.MediaColumns.DATA,
            ),
            argumentos(
                "${MediaStore.MediaColumns.RELATIVE_PATH}=? AND ${MediaStore.MediaColumns.IS_PENDING}=0 AND ${MediaStore.Files.FileColumns.MEDIA_TYPE} IN (1,3)",
                arrayOf(pasta),
            ),
            null,
        )?.use { cur ->
            while (cur.moveToNext()) {
                val id = cur.getLong(0)
                if (id == alvoId) continue
                val disp = cur.getString(1).orEmpty()
                val dono = cur.getString(2)
                val dataPath = cur.getString(3)
                if (ehOrfaoFabSemDono(disp, dono)) {
                    candidatos += Triple(id, disp, dataPath)
                }
            }
        }
        if (candidatos.isEmpty()) return 0

        val dirBackup = pastaOrfaos(c).apply { mkdirs() }
        var estacionados = 0
        for ((id, disp, dataPath) in candidatos) {
            val origem = if (!dataPath.isNullOrBlank()) {
                File(dataPath)
            } else {
                @Suppress("DEPRECATION")
                File(Environment.getExternalStorageDirectory(), "${pasta.trimEnd('/')}/$disp")
            }
            val destino = File(dirBackup, disp)
            var copiou = false
            if (origem.isFile && origem.length() > 0L) {
                copiou = runCatching {
                    origem.copyTo(destino, overwrite = true)
                    destino.isFile && destino.length() == origem.length()
                }.getOrDefault(false)
            }
            if (origem.isFile && !copiou) continue

            val apagouDisco = !origem.exists() || runCatching { origem.delete() }.getOrDefault(false)
            runCatching { cr.delete(ContentUris.withAppendedId(colecao(), id), null, null) }
            runCatching { cr.delete(ContentUris.withAppendedId(files, id), null, null) }
            if (apagouDisco) {
                escanearSincrono(c, origem.absolutePath)
                estacionados++
                FabricaLog.i(
                    "GaleriaHelper",
                    "Auto-cura: vídeo órfão sem dono '$disp' (id=$id) estacionado para readoção com ownership do app.",
                )
            } else if (copiou) {
                runCatching { destino.delete() }
            }
        }
        return estacionados
    }

    private fun readotarOrfaosEstacionados(c: Context, pasta: String) {
        val dir = pastaOrfaos(c)
        val arquivos = dir.listFiles()?.filter { it.isFile && it.length() > 0L && REGEX_FAB_MP4.matches(it.name) }.orEmpty()
        if (arquivos.isEmpty()) return
        val cr = c.contentResolver
        for (arq in arquivos) {
            val valores = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, arq.name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, pasta)
                put(MediaStore.Video.Media.IS_PENDING, 1)
                put(MediaStore.Video.Media.OWNER_PACKAGE_NAME, c.packageName)
            }
            val uri = runCatching { cr.insert(colecao(), valores) }.getOrNull() ?: continue
            val ok = runCatching {
                arq.inputStream().use { entrada ->
                    requireNotNull(cr.openOutputStream(uri)).use { saida -> entrada.copyTo(saida) }
                }
                cr.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null) == 1
            }.getOrDefault(false)
            if (ok) {
                runCatching { arq.delete() }
                FabricaLog.i("GaleriaHelper", "Auto-cura: vídeo '${arq.name}' readotado na galeria com ownership do app ($uri).")
            } else {
                runCatching { cr.delete(uri, null, null) }
            }
        }
    }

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

    fun isolarParaPostagem(c: Context, videoUriStr: String?, pasta: String = PASTA_REL): Set<Uri> = synchronized(lock) {
        require(!videoUriStr.isNullOrBlank()) { "Vídeo da postagem ausente." }
        val alvoId = idDoVideo(Uri.parse(videoUriStr))
        val alvoUri = ContentUris.withAppendedId(colecao(), alvoId)
        val cr = c.contentResolver
        val ocultados = mutableSetOf<Uri>()
        try {
            restaurarTodos(c, pasta)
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
            val orfaosEstacionados = estacionarOrfaosSemDono(c, alvoId, pasta)
            val intrusosApagados = removerIntrusosVisiveis(c, alvoId, pasta)
            val nome = validarAlvoIsolado(c, videoUriStr, pasta)
            isolamentoAtivoEmPasta = pasta
            FabricaLog.i(
                "GaleriaHelper",
                "Vídeo alvo isolado: $alvoUri | ${ocultados.size} outros ocultados | $orfaosEstacionados órfão(s) | $intrusosApagados intruso(s) apagado(s) | nome=$nome",
            )
            return@synchronized ocultados
        } catch (e: Exception) {
            if (isolamentoAtivoEmPasta == pasta) isolamentoAtivoEmPasta = null
            for (u in ocultados) runCatching {
                cr.update(u, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            }
            runCatching { readotarOrfaosEstacionados(c, pasta) }
            FabricaLog.w("GaleriaHelper", "Isolamento recusado: ${e.message}", e)
            throw IllegalStateException("Não foi possível isolar o vídeo correto: ${e.message}", e)
        }
    }

    /** Confere também fotos e arquivos de outros donos: não os oculta nem escolhe uma posição arbitrária. */
    fun validarAlvoIsolado(c: Context, videoUriStr: String?, pasta: String = PASTA_REL): String = synchronized(lock) {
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
        return@synchronized itens.single().second
    }

    /** Inclui explicitamente arquivos pending na consulta; nunca modifica outras pastas de Movies. */
    fun restaurarTodos(c: Context, pasta: String = PASTA_REL) = synchronized(lock) {
        if (isolamentoAtivoEmPasta == pasta) isolamentoAtivoEmPasta = null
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
            readotarOrfaosEstacionados(c, pasta)
        } catch (e: Exception) {
            FabricaLog.w("GaleriaHelper", "Falha ao restaurar vídeos da galeria: ${e.message}", e)
        }
    }
}
