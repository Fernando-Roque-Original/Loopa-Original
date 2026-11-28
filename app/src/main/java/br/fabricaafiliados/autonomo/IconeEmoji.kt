package br.fabricaafiliados.autonomo

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.widget.Button

/**
 * Visual apenas: separa o emoji do início de um rótulo e o desenha dentro de um
 * quadradinho arredondado colorido, no estilo dos ícones do app da Shopee.
 * O texto exibido continua o mesmo, só sem o emoji repetido.
 */
object IconeEmoji {
    private val paletasClaras = listOf(
        Color.parseColor("#FFEDE6"), // laranja claro
        Color.parseColor("#E3F5F2"), // verde-água claro
        Color.parseColor("#E8F0FE"), // azul claro
        Color.parseColor("#F3ECFB"), // lilás claro
        Color.parseColor("#FFF4DD"), // âmbar claro
    )

    private val paletasEscuras = listOf(
        Color.parseColor("#35221D"), // laranja escuro
        Color.parseColor("#18302B"), // verde-água escuro
        Color.parseColor("#1C2940"), // azul escuro
        Color.parseColor("#2B1F3D"), // lilás escuro
        Color.parseColor("#352A18"), // âmbar escuro
    )

    /** Devolve (emoji, resto) quando o texto começa com um símbolo; senão (null, texto). */
    fun separar(texto: CharSequence?): Pair<String?, CharSequence?> {
        if (texto.isNullOrEmpty()) return null to texto
        val primeiro = Character.codePointAt(texto, 0)
        val simbolo = !Character.isLetterOrDigit(primeiro) && !Character.isWhitespace(primeiro) &&
            primeiro !in listOf('"'.code, '\''.code, '('.code, '['.code, '#'.code, '+'.code, '-'.code, '.'.code, '•'.code)
        if (!simbolo) return null to texto
        val espaco = texto.indexOf(' ')
        if (espaco <= 0 || espaco > 12) return null to texto
        val emoji = texto.subSequence(0, espaco).toString()
        if (emoji.any { Character.isLetterOrDigit(it) }) return null to texto
        return emoji to texto.subSequence(espaco + 1, texto.length)
    }

    fun drawable(c: Context, emoji: String, tamanhoDp: Int = 34): Drawable {
        val d = c.resources.displayMetrics.density
        val lista = if (TemaApp.escuroAtivo) paletasEscuras else paletasClaras
        val fundo = lista[Math.floorMod(emoji.hashCode(), lista.size)]
        return object : Drawable() {
            private val pFundo = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = fundo }
            private val pTexto = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                textAlign = Paint.Align.CENTER
                textSize = tamanhoDp * d * 0.50f
            }
            override fun draw(canvas: Canvas) {
                val b = bounds
                val r = RectF(b)
                canvas.drawRoundRect(r, b.width() * 0.30f, b.height() * 0.30f, pFundo)
                val y = r.centerY() - (pTexto.descent() + pTexto.ascent()) / 2
                canvas.drawText(emoji, r.centerX(), y, pTexto)
            }
            override fun getIntrinsicWidth() = (tamanhoDp * d).toInt()
            override fun getIntrinsicHeight() = (tamanhoDp * d).toInt()
            override fun setAlpha(alpha: Int) { pFundo.alpha = alpha; pTexto.alpha = alpha }
            override fun setColorFilter(colorFilter: ColorFilter?) {}
            @Deprecated("Deprecated in Java")
            override fun getOpacity() = PixelFormat.TRANSLUCENT
        }
    }
}

/**
 * Botão de linha de lista: o emoji inicial do rótulo vira ícone à esquerda e a seta fica à direita.
 * Funciona também quando o rótulo é trocado depois (ex.: "Ordem: …" atualizado pelo painel).
 */
class BotaoLinha(c: Context) : Button(c) {
    private var seta: Drawable? = null
    private var icone: Drawable? = null
    private val tamanhoIcone = (34 * c.resources.displayMetrics.density).toInt()
    private val espaco = (12 * c.resources.displayMetrics.density).toInt()
    private var paddingBase = -1

    fun definirSeta(d: Drawable) {
        seta = d
        setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, seta, null)
    }

    override fun setText(text: CharSequence?, type: BufferType?) {
        val (emoji, resto) = IconeEmoji.separar(text)
        val atual: CharSequence? = getText()
        super.setText(resto, type)
        // O Android reaplica o texto já sem emoji (ex.: ao mudar maiúsculas); nesse caso o ícone é mantido.
        if (emoji != null) icone = IconeEmoji.drawable(context, emoji)
        else if (resto?.toString() != atual?.toString()) icone = null
        ajustarRecuo()
        invalidate()
    }

    override fun setPadding(left: Int, top: Int, right: Int, bottom: Int) {
        paddingBase = left
        super.setPadding(left + recuo(), top, right, bottom)
    }

    private fun recuo() = if (icone != null) tamanhoIcone + espaco else 0

    private fun ajustarRecuo() {
        if (paddingBase < 0) return
        super.setPadding(paddingBase + recuo(), paddingTop, paddingRight, paddingBottom)
    }

    override fun onDraw(canvas: android.graphics.Canvas) {
        super.onDraw(canvas)
        // O ícone é desenhado aqui, à esquerda do texto, centralizado na altura da linha
        val ic = icone ?: return
        val x = paddingBase.coerceAtLeast(0) + scrollX
        val y = (height - tamanhoIcone) / 2 + scrollY
        ic.setBounds(x, y, x + tamanhoIcone, y + tamanhoIcone)
        ic.draw(canvas)
    }
}
