package br.fabricaafiliados.autonomo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.GradientDrawable
import android.widget.ImageView

/** Logos dos provedores de IA, iguais em todas as telas. 0=Gemini, 1=NVIDIA, 2=River, 3=Cerebras, 4=Groq, 5=Cohere, 6=OpenRouter. */
object LogoIa {
    val nomes = listOf("Gemini", "NVIDIA", "River", "Cerebras", "Groq", "Cohere", "OpenRouter")

    private fun monograma(c: Context, sigla: String, tamanhoPx: Int): BitmapDrawable {
        val lado = tamanhoPx.coerceAtLeast(48)
        val bmp = Bitmap.createBitmap(lado, lado, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = lado * 0.42f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val y = lado / 2f - (paint.descent() + paint.ascent()) / 2f
        canvas.drawText(sigla, lado / 2f, y, paint)
        return BitmapDrawable(c.resources, bmp)
    }

    /** Desenha o logo do provedor [i] dentro de [img] (círculo). [d] converte dp em px. */
    fun aplicar(c: Context, img: ImageView, i: Int, d: (Int) -> Int) {
        img.scaleType = ImageView.ScaleType.CENTER_INSIDE
        img.clipToOutline = true
        val p = d(if (i == 2) 12 else 11)
        when (i) {
            0 -> {
                val app = runCatching { c.packageManager.getApplicationIcon("com.google.android.apps.bard") }.getOrNull()
                if (app != null) {
                    img.setImageDrawable(app)
                    img.scaleType = ImageView.ScaleType.FIT_CENTER
                    img.setPadding(0, 0, 0, 0)
                } else {
                    img.setImageResource(R.drawable.ic_ia_gemini_cor)
                    img.setPadding(p, p, p, p)
                }
                img.background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(Color.WHITE)
                    setStroke(d(1), Color.parseColor("#E5E5E5"))
                }
            }
            1 -> {
                img.setImageDrawable(c.getDrawable(R.drawable.ic_ia_nvidia)!!.mutate().apply { setTint(Color.parseColor("#76B900")) })
                img.setPadding(p, p, p, p)
                img.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor("#111111")) }
            }
            2 -> {
                img.setImageResource(R.drawable.ic_ia_river)
                img.setPadding(p, p, p, p)
                img.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor("#254F9F")) }
            }
            3 -> {
                img.setImageDrawable(monograma(c, "CB", d(46)))
                img.setPadding(0, 0, 0, 0)
                img.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor("#F15A29")) }
            }
            4 -> {
                img.setImageDrawable(monograma(c, "GQ", d(46)))
                img.setPadding(0, 0, 0, 0)
                img.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor("#E14B28")) }
            }
            5 -> {
                img.setImageDrawable(monograma(c, "CO", d(46)))
                img.setPadding(0, 0, 0, 0)
                img.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor("#39594D")) }
            }
            else -> {
                img.setImageDrawable(monograma(c, "OR", d(46)))
                img.setPadding(0, 0, 0, 0)
                img.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor("#6467F2")) }
            }
        }
    }

    /** Índice do provedor com chave validada (ou -1). Mesma regra da tela de configuração. */
    fun ativo(cfg: ConfiguracaoApp?): Int =
        if (cfg?.chaveValidadaEm != null && cfg.credencialAlias.isNotEmpty()) {
            SlotIa.deConfig(cfg.provedor, cfg.endpoint).indiceCartao
        } else -1
}
