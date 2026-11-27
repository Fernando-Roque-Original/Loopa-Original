package br.fabricaafiliados.autonomo

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.widget.ImageView

/** Logos dos provedores de IA, iguais em todas as telas. 0 = Gemini, 1 = NVIDIA, 2 = River. */
object LogoIa {
    val nomes = listOf("Gemini", "NVIDIA", "River")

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
            else -> {
                img.setImageResource(R.drawable.ic_ia_river)
                img.setPadding(p, p, p, p)
                img.background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor("#254F9F")) }
            }
        }
    }

    /** Índice do provedor com chave validada (ou -1). Mesma regra da tela de configuração. */
    fun ativo(cfg: ConfiguracaoApp?): Int =
        if (cfg?.chaveValidadaEm != null && cfg.credencialAlias.isNotEmpty()) when {
            cfg.provedor == Provedor.GEMINI.name -> 0
            cfg.endpoint.contains("nvidia", ignoreCase = true) -> 1
            else -> 2
        } else -1
}
