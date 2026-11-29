package br.fabricaafiliados.autonomo

import android.graphics.*
import java.io.File

/** Arte determinística da marca, com a fotografia real preservada inteira. */
internal object CapaOfertasAbsurdas {
    const val LARANJA = 0xFFEE4D2D.toInt()
    fun criar(foto: File, destino: File): File {
        val op = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(foto.path, op)
        op.inSampleSize = 1
        while (maxOf(op.outWidth, op.outHeight) / op.inSampleSize > 1600) op.inSampleSize *= 2
        op.inJustDecodeBounds = false
        val src = requireNotNull(BitmapFactory.decodeFile(foto.path, op)) { "Foto indisponível para a capa." }
        val arte = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
        try {
            val c = Canvas(arte)
            c.drawColor(LARANJA)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; typeface = Typeface.create("sans-serif-black", Typeface.BOLD); textAlign = Paint.Align.CENTER }
            p.textSize = 94f; c.drawText("OFERTAS", 540f, 300f, p)
            p.textSize = 112f; c.drawText("ABSURDAS", 540f, 430f, p)
            c.drawRoundRect(RectF(70f, 560f, 1010f, 1470f), 48f, 48f, p)
            val area = RectF(110f, 600f, 970f, 1430f)
            val escala = minOf(area.width() / src.width, area.height() / src.height)
            val w = src.width * escala; val h = src.height * escala
            c.drawBitmap(src, null, RectF(540f-w/2, area.centerY()-h/2, 540f+w/2, area.centerY()+h/2), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
            p.textSize = 32f; c.drawText("SEU PRÓXIMO ACHADO", 540f, 1590f, p)
            destino.outputStream().use { check(arte.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally { src.recycle(); arte.recycle() }
        return destino
    }
}
