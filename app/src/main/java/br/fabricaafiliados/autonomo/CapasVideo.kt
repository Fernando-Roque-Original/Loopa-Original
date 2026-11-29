package br.fabricaafiliados.autonomo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import android.util.AtomicFile
import java.io.File

internal enum class TipoCapaVideo(val rotulo: String) {
    SEM_CAPA("Sem capa"), OFERTAS_ABSURDAS("Ofertas Absurdas · foto do produto"), PERSONALIZADA("Minha imagem da galeria");
    companion object {
        fun resolver(nome: String?, legado: Boolean?): TipoCapaVideo =
            if (nome != null) entries.firstOrNull { it.name == nome } ?: SEM_CAPA
            else if (legado == true) OFERTAS_ABSURDAS else SEM_CAPA
    }
}

/** A imagem escolhida é copiada para o app; não depende de acesso futuro à galeria. */
internal object CapasVideo {
    private fun pasta(c: Context) = File(c.filesDir, "identidade-video").apply { mkdirs() }
    fun personalizada(c: Context) = File(pasta(c), "capa-personalizada.png")

    fun importar(c: Context, uri: Uri) {
        val entrada = File.createTempFile("capa-importada-", ".tmp", c.cacheDir)
        try {
            c.contentResolver.openInputStream(uri)?.use { origem ->
                entrada.outputStream().use { saida ->
                    val buffer = ByteArray(64 * 1024)
                    var total = 0L
                    while (true) {
                        val n = origem.read(buffer)
                        if (n < 0) break
                        total += n
                        require(total <= 20L * 1024 * 1024) { "Escolha uma imagem de até 20 MB." }
                        saida.write(buffer, 0, n)
                    }
                }
            } ?: error("Não foi possível abrir a imagem escolhida.")
            val imagem = ImageDecoder.decodeBitmap(ImageDecoder.createSource(entrada)) { decoder, info, _ ->
                val tamanho = info.size
                require(tamanho.width > 0 && tamanho.height > 0) { "Imagem inválida." }
                val escala = minOf(1.0, 1080.0 / tamanho.width, 1920.0 / tamanho.height)
                decoder.setTargetSize(maxOf(1, (tamanho.width * escala).toInt()), maxOf(1, (tamanho.height * escala).toInt()))
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            }
            val quadro = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(quadro).apply { drawColor(Color.WHITE) }
                val escala = minOf(1080f / imagem.width, 1920f / imagem.height)
                val w = imagem.width * escala; val h = imagem.height * escala
                canvas.drawBitmap(imagem, null, RectF((1080-w)/2, (1920-h)/2, (1080+w)/2, (1920+h)/2),
                    Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                val arquivo = AtomicFile(personalizada(c))
                val out = arquivo.startWrite()
                try {
                    check(quadro.compress(Bitmap.CompressFormat.PNG, 100, out)) { "Não foi possível salvar a capa." }
                    arquivo.finishWrite(out)
                } catch (e: Exception) { arquivo.failWrite(out); throw e }
            } finally { imagem.recycle(); quadro.recycle() }
            Configuracoes.definirTipoCapaVideo(c, TipoCapaVideo.PERSONALIZADA)
        } finally { entrada.delete() }
    }

    fun criar(c: Context, foto: File, destino: File): File? = when (Configuracoes.tipoCapaVideo(c)) {
        TipoCapaVideo.SEM_CAPA -> null
        TipoCapaVideo.OFERTAS_ABSURDAS -> CapaOfertasAbsurdas.criar(foto, destino)
        TipoCapaVideo.PERSONALIZADA -> {
            val arquivo = personalizada(c)
            check(arquivo.isFile) { "Selecione novamente a imagem da capa em Capa e foto no vídeo." }
            arquivo.copyTo(destino, overwrite = true)
        }
    }
}
