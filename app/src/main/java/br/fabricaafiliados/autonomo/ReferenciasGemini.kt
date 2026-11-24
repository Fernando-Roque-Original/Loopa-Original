package br.fabricaafiliados.autonomo

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.net.Uri
import java.io.File
import java.security.MessageDigest

/** Referências distintas: anexos individuais no Gemini e prancha no Flow ou no fallback de anexos. */
internal object ReferenciasGemini {
    fun selecionar(base: FotosBase.Conjunto): List<File> {
        val hashes = mutableSetOf<String>()
        return (base.usadas + base.aprovadas).distinct().map(::File).filter { foto ->
            foto.isFile && hashes.add(hash(foto))
        }.take(3)
    }

    private fun hash(f: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { entrada ->
            val buffer = ByteArray(8192)
            while (true) {
                val n = entrada.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    fun intent(uris: List<Uri>, prompt: String): Intent {
        require(uris.size in 1..3)
        return Intent(if (uris.size == 1) Intent.ACTION_SEND else Intent.ACTION_SEND_MULTIPLE)
            .setType("image/*").setPackage(GeminiAutomatico.PACOTE_ATALHO)
            .putExtra(Intent.EXTRA_TEXT, prompt)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .apply {
                if (uris.size == 1) putExtra(Intent.EXTRA_STREAM, uris.single())
                else putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                clipData = ClipData.newRawUri("Referência do produto 1", uris.first()).apply {
                    uris.drop(1).forEach { addItem(ClipData.Item(it)) }
                }
            }
    }

    fun anexosConfirmados(nos: List<CandidatoNo>, quantidade: Int): Boolean {
        val remover = nos.filter { it.visible && it.caixa.valida &&
            (it.contentDesc.startsWith("Remover", true) || it.contentDesc.startsWith("Remove", true)) }
            .sortedBy { it.caixa.area }
            .fold(mutableListOf<CandidatoNo>()) { unicos, no ->
                if (unicos.none { outro ->
                    maxOf(no.caixa.left, outro.caixa.left) < minOf(no.caixa.right, outro.caixa.right) &&
                        maxOf(no.caixa.top, outro.caixa.top) < minOf(no.caixa.bottom, outro.caixa.bottom)
                }) unicos.add(no)
                unicos
            }
        if (remover.isNotEmpty()) return remover.size == quantidade
        if (quantidade > 1) return false
        return nos.any { it.visible && it.caixa.valida &&
            (it.resourceId.contains("attachment", true) || it.resourceId.contains("thumbnail", true) ||
                it.resourceId.contains("image_preview", true)) }
    }

    /** Pacotes antigos mantêm a referência original para poder retomar uma geração já enviada. */
    fun paraFlow(c: Context, id: Long, base: FotosBase.Conjunto, multiplas: Boolean): File {
        if (!multiplas) return base.usadas.firstOrNull()?.let(::File)?.takeIf(File::isFile)
            ?: error("Foto de referência indisponível.")
        val fotos = selecionar(base)
        check(fotos.isNotEmpty()) { "Fotos de referência indisponíveis." }
        return if (fotos.size == 1) fotos.single() else prancha(c, id, fotos, "referencias-flow.jpg")
    }

    fun prancha(c: Context, id: Long, fotos: List<File>, nomeArquivo: String = "referencias-gemini.jpg"): File {
        require(fotos.size in 2..3)
        val imagem = Bitmap.createBitmap(1440, 1280, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(imagem).apply { drawColor(Color.WHITE) }
            val tinta = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; textSize = 24f }
            val largura = 1440f / fotos.size
            fotos.forEachIndexed { i, foto ->
                val b = requireNotNull(BitmapFactory.decodeFile(foto.path))
                try {
                    val x = i * largura
                    canvas.drawText("REFERENCIA ${i + 1}", x + 16, 40f, tinta)
                    val escala = minOf((largura - 32) / b.width, 1190f / b.height)
                    val w = b.width * escala; val h = b.height * escala
                    canvas.drawBitmap(b, null, RectF(x + (largura-w)/2, 70f, x + (largura+w)/2, 70f+h), tinta)
                } finally { b.recycle() }
            }
            return File(FotosBase.pasta(c, id), nomeArquivo).also {
                it.outputStream().use { saida -> check(imagem.compress(Bitmap.CompressFormat.JPEG, 92, saida)) }
            }
        } finally { imagem.recycle() }
    }
}
