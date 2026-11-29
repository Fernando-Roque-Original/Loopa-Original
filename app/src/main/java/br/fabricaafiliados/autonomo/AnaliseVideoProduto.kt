package br.fabricaafiliados.autonomo

import android.content.Context
import android.graphics.*
import android.media.MediaMetadataRetriever
import java.io.ByteArrayOutputStream
import java.io.File

internal data class ParecerVideoProduto(val aprovado: Boolean, val motivo: String, val disponivel: Boolean = true)

/** Examina os clipes originais ANTES de queimar legendas ou acrescentar a foto fixa do anúncio. */
internal object AnaliseVideoProduto {
    /** Confere os seis painéis de roupa antes de consumir uma geração de vídeo. */
    suspend fun conferirStoryboardRoupa(c: Context, pacote: PacoteFlow, fotos: List<File>, titulo: String): ParecerVideoProduto {
        val cfg = FabricaDb.obter(c).dao().config() ?: return ParecerVideoProduto(false, "IA de análise não configurada.", false)
        val pasta = File(c.cacheDir, "conferencia-storyboard-${pacote.id}-${pacote.versao}").apply { mkdirs() }
        return try {
            val imagem = StoryboardStore.imagemPronta(c, pacote)
            val assinatura = (listOf(imagem) + fotos).joinToString("|") { VideoRenderEngine(c).hash(it) }
            val selo = File(imagem.parentFile, "conferencia-roupa-${pacote.versao}.txt")
            if (selo.isFile && selo.readText() == assinatura) return ParecerVideoProduto(true, "Storyboard já conferido para estas referências.")
            val quadros = StoryboardFatiador.fatiarParaArquivos(imagem, pasta)
            for (grupo in quadros.chunked(3)) {
                val prancha = Bitmap.createBitmap(1440, 1280, Bitmap.Config.ARGB_8888)
                try {
                    val canvas = Canvas(prancha).apply { drawColor(Color.WHITE) }
                    val tinta = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                    fun desenhar(f: File, coluna: Int, linha: Int) {
                        val b = requireNotNull(BitmapFactory.decodeFile(f.path))
                        try {
                            val k = minOf(460f / b.width, 600f / b.height)
                            val w = b.width*k; val h = b.height*k
                            canvas.drawBitmap(b, null, RectF(coluna*480+(480-w)/2, linha*640+(640-h)/2,
                                coluna*480+(480+w)/2, linha*640+(640+h)/2), tinta)
                        } finally { b.recycle() }
                    }
                    fotos.take(3).forEachIndexed { i, f -> desenhar(f, i, 0) }
                    grupo.forEachIndexed { i, f -> desenhar(f, i, 1) }
                    val jpeg = ByteArrayOutputStream().use { prancha.compress(Bitmap.CompressFormat.JPEG, 92, it); it.toByteArray() }
                    val parecer = ClienteIa.deConfiguracao(c, cfg).conferirVideoProduto(jpeg, titulo)
                    if (!parecer.aprovado) return parecer.copy(motivo = "Storyboard de roupa: ${parecer.motivo}")
                } finally { prancha.recycle() }
            }
            selo.writeText(assinatura)
            ParecerVideoProduto(true, "Seis painéis da roupa conferidos com as fotos reais.")
        } catch (e: kotlinx.coroutines.CancellationException) { throw e
        } catch (e: Exception) {
            ParecerVideoProduto(false, "Conferência do storyboard indisponível; imagem preservada para retomar.", false)
        } finally { pasta.deleteRecursively() }
    }

    suspend fun conferir(c: Context, video: File, foto: File, titulo: String): ParecerVideoProduto =
        conferirClipes(c, listOf(video), listOf(foto), titulo)

    suspend fun conferir(c: Context, video: File, fotos: List<File>, titulo: String): ParecerVideoProduto =
        conferirClipes(c, listOf(video), fotos, titulo)

    suspend fun conferirClipes(c: Context, clipes: List<File>, fotos: List<File>, titulo: String): ParecerVideoProduto {
        val cfg = FabricaDb.obter(c).dao().config() ?: return ParecerVideoProduto(false, "IA de análise não configurada.", disponivel = false)
        return try {
            require(clipes.isNotEmpty() && fotos.isNotEmpty())
            val prancha = Bitmap.createBitmap(1440, 1280, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(prancha).apply { drawColor(Color.WHITE) }
                val tinta = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 25f }
                val borda = Paint().apply { color = Color.LTGRAY; style = Paint.Style.STROKE; strokeWidth = 2f }
                fun desenhar(b: Bitmap, coluna: Int, linha: Int, rotulo: String) {
                    val x = coluna * 480f; val y = linha * 640f
                    canvas.drawRect(x + 4, y + 4, x + 476, y + 636, borda)
                    canvas.drawText(rotulo, x + 16, y + 32, tinta)
                    val escala = minOf(440f / b.width, 576f / b.height)
                    val w = b.width * escala; val h = b.height * escala
                    canvas.drawBitmap(b, null, RectF(x + (480 - w) / 2, y + 48, x + (480 + w) / 2, y + 48 + h), tinta)
                }
                fotos.take(3).forEachIndexed { i, foto ->
                    val ref = requireNotNull(BitmapFactory.decodeFile(foto.path))
                    try { desenhar(ref, i, 0, "FOTO REAL ${i + 1}") } finally { ref.recycle() }
                }

                // Amostra os clipes brutos (sem legendas queimadas):
                // 1 clipe (Gemini): 20%, 50%, 80%; 2 clipes: 30% e 75% da cena 1 + 50% da cena 2; 3 clipes: 50% de cada cena.
                val amostras: List<Pair<File, Double>> = when {
                    clipes.size == 1 -> listOf(clipes[0] to 0.20, clipes[0] to 0.50, clipes[0] to 0.80)
                    clipes.size >= 3 -> listOf(clipes[0] to 0.50, clipes[1] to 0.50, clipes[2] to 0.50)
                    else -> listOf(clipes[0] to 0.30, clipes[0] to 0.75, clipes[1] to 0.50)
                }

                val leitores = mutableMapOf<String, Pair<MediaMetadataRetriever, Long>>()
                try {
                    amostras.forEachIndexed { i, (arquivo, fracao) ->
                        val (leitor, duracaoMs) = leitores.getOrPut(arquivo.path) {
                            val r = MediaMetadataRetriever().apply { setDataSource(arquivo.path) }
                            val d = requireNotNull(r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)).toLong()
                            r to d
                        }
                        val tempoUs = (duracaoMs * 1000.0 * fracao).toLong().coerceAtLeast(0L)
                        val frame = leitor.getFrameAtTime(tempoUs, MediaMetadataRetriever.OPTION_CLOSEST)
                            ?: requireNotNull(leitor.getFrameAtTime(tempoUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC))
                        try { desenhar(frame, i, 1, "VIDEO: QUADRO ${i + 1}") } finally { frame.recycle() }
                    }
                } finally {
                    leitores.values.forEach { runCatching { it.first.release() } }
                }

                val jpeg = ByteArrayOutputStream().use { prancha.compress(Bitmap.CompressFormat.JPEG, 92, it); it.toByteArray() }
                ClienteIa.deConfiguracao(c, cfg)
                    .conferirVideoProduto(jpeg, titulo)
            } finally { prancha.recycle() }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e
        } catch (e: Exception) {
            FabricaLog.w("AnaliseVideo", "Análise visual indisponível; clipe preservado: ${e.message}")
            ParecerVideoProduto(false, "Análise visual indisponível. Clipe preservado; retome para analisar novamente.", disponivel = false)
        }
    }
}
