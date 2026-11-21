package br.fabricaafiliados.autonomo

import android.content.Context
import android.graphics.*
import android.media.MediaMetadataRetriever
import java.io.ByteArrayOutputStream
import java.io.File

internal data class ParecerVideoProduto(val aprovado: Boolean, val motivo: String, val disponivel: Boolean = true)

/** Examina a cena original ANTES de acrescentar a foto fixa do anúncio. */
internal object AnaliseVideoProduto {
    suspend fun conferir(c: Context, video: File, foto: File, titulo: String): ParecerVideoProduto =
        conferir(c, video, listOf(foto), titulo)

    suspend fun conferir(c: Context, video: File, fotos: List<File>, titulo: String): ParecerVideoProduto {
        val cfg = FabricaDb.obter(c).dao().config() ?: return ParecerVideoProduto(false, "IA de análise não configurada.", disponivel = false)
        return try {
            val leitor = MediaMetadataRetriever()
            val prancha = Bitmap.createBitmap(1440, 1280, Bitmap.Config.ARGB_8888)
            try {
                leitor.setDataSource(video.path)
                val duracaoMs = requireNotNull(leitor.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)).toLong()
                val canvas = Canvas(prancha).apply { drawColor(Color.WHITE) }
                val tinta = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 25f }
                fun desenhar(b: Bitmap, coluna: Int, linha: Int, rotulo: String) {
                    val x = coluna * 480f; val y = linha * 640f
                    canvas.drawText(rotulo, x + 16, y + 32, tinta)
                    val escala = minOf(440f / b.width, 580f / b.height)
                    val w = b.width * escala; val h = b.height * escala
                    canvas.drawBitmap(b, null, RectF(x + (480-w)/2, y + 48, x + (480+w)/2, y + 48+h), tinta)
                }
                require(fotos.isNotEmpty())
                fotos.take(3).forEachIndexed { i, foto ->
                    val ref = requireNotNull(BitmapFactory.decodeFile(foto.path))
                    try { desenhar(ref, i, 0, "FOTO REAL ${i+1}") } finally { ref.recycle() }
                }
                listOf(.15, .5, .85).forEachIndexed { i, fracao ->
                    val frame = requireNotNull(leitor.getFrameAtTime((duracaoMs * 1000 * fracao).toLong(), MediaMetadataRetriever.OPTION_CLOSEST))
                    try { desenhar(frame, i, 1, "VIDEO: QUADRO ${i+1}") } finally { frame.recycle() }
                }
                val jpeg = ByteArrayOutputStream().use { prancha.compress(Bitmap.CompressFormat.JPEG, 88, it); it.toByteArray() }
                ClienteIa(Provedor.valueOf(cfg.provedor), cfg.modelo, cfg.endpoint, Segredos(c).ler(cfg.credencialAlias))
                    .conferirVideoProduto(jpeg, titulo)
            } finally { leitor.release(); prancha.recycle() }
        } catch (e: kotlinx.coroutines.CancellationException) { throw e
        } catch (e: Exception) {
            FabricaLog.w("AnaliseVideo", "Análise visual indisponível; clipe preservado: ${e.message}")
            ParecerVideoProduto(false, "Análise visual indisponível. Clipe preservado; retome para analisar novamente.", disponivel = false)
        }
    }
}
