package br.fabricaafiliados.autonomo

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

/**
 * Base de Telas do Fábrica Shopee Autônoma.
 *
 * Implementa design moderno alinhado ao Taste-Skill:
 * - Fundo Deep Slate (#0E1117)
 * - Cartões de superfície em camadas (#161B26 / #202636) com cantos arredondados (16dp)
 * - Acento Shopee Coral (#EE4D2D) para ações principais
 * - Tipografia com hierarquia nítida e alto contraste (WCAG AA)
 */
abstract class Tela : Activity() {
    protected val tarefas = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    protected val db get() = FabricaDb.obter(this)

    protected fun exigirModoTrabalho(): Boolean {
        val motivo = ModoTrabalho.motivoBloqueio(this) ?: return true
        android.app.AlertDialog.Builder(this)
            .setTitle("Modo Trabalho necessário")
            .setMessage(motivo)
            .setNegativeButton("Fechar", null)
            .setPositiveButton("Abrir acessibilidade") { _, _ ->
                startActivity(android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS))
            }.show()
        return false
    }

    companion object {
        // Cores semânticas do tema
        val COR_FUNDO = Color.parseColor("#0E1117")
        val COR_CARD = Color.parseColor("#161B26")
        val COR_SUBCARD = Color.parseColor("#202636")
        val COR_BORDA = Color.parseColor("#293245")
        val COR_DIVISOR = Color.parseColor("#242B3B")

        // Acento principal
        val COR_SHOPEE = Color.parseColor("#EE4D2D")
        val COR_SHOPEE_PRESS = Color.parseColor("#D43B1D")

        // Textos
        val COR_TEXTO_TITULO = Color.parseColor("#F8FAFC")
        val COR_TEXTO_PADRAO = Color.parseColor("#E2E8F0")
        val COR_TEXTO_MUTED = Color.parseColor("#94A3B8")

        // Status
        val COR_EMERALD_TEXTO = Color.parseColor("#6EE7B7")
        val COR_EMERALD_FUNDO = Color.parseColor("#064E3B")
        val COR_AMBER_TEXTO = Color.parseColor("#FCD34D")
        val COR_AMBER_FUNDO = Color.parseColor("#78350F")
        val COR_AZUL_TEXTO = Color.parseColor("#93C5FD")
        val COR_AZUL_FUNDO = Color.parseColor("#1E3A8A")
        val COR_ROXO_TEXTO = Color.parseColor("#D8B4FE")
        val COR_ROXO_FUNDO = Color.parseColor("#4C1D95")
    }

    protected fun dp(valor: Int): Int = (resources.displayMetrics.density * valor).toInt()

    protected fun layout(titulo: String, subtitulo: String? = null): LinearLayout {
        val raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(COR_FUNDO)
            val p = dp(16)
            setPadding(p, dp(24), p, dp(32))
        }

        // Cabeçalho da página
        val cabecalho = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val mb = dp(18)
            setPadding(0, 0, 0, mb)
        }

        val tvTitulo = TextView(this).apply {
            text = titulo
            textSize = 22f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(COR_TEXTO_TITULO)
        }
        cabecalho.addView(tvTitulo)

        if (!subtitulo.isNullOrBlank()) {
            val tvSub = TextView(this).apply {
                text = subtitulo
                textSize = 14f
                setTextColor(COR_TEXTO_MUTED)
                setPadding(0, dp(4), 0, 0)
            }
            cabecalho.addView(tvSub)
        }

        raiz.addView(cabecalho)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(COR_FUNDO)
            isFillViewport = true
            addView(raiz)
        }

        setContentView(scroll)
        return raiz
    }

    /** Cria um cartão de superfície arredondado com borda sutil. */
    protected fun LinearLayout.card(paddingDp: Int = 16, marginBottomDp: Int = 14): LinearLayout {
        val c = LinearLayout(this@Tela).apply {
            orientation = LinearLayout.VERTICAL
            val p = dp(paddingDp)
            setPadding(p, p, p, p)
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(marginBottomDp)
            }
            layoutParams = lp

            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(16).toFloat()
                setColor(COR_CARD)
                setStroke(dp(1), COR_BORDA)
            }
        }
        addView(c)
        return c
    }

    /** Cria um sub-cartão interno para listas ou dados agrupados. */
    protected fun LinearLayout.subcard(paddingDp: Int = 12, marginBottomDp: Int = 10): LinearLayout {
        val sc = LinearLayout(this@Tela).apply {
            orientation = LinearLayout.VERTICAL
            val p = dp(paddingDp)
            setPadding(p, p, p, p)
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(marginBottomDp)
            }
            layoutParams = lp

            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(12).toFloat()
                setColor(COR_SUBCARD)
                setStroke(dp(1), COR_BORDA)
            }
        }
        addView(sc)
        return sc
    }

    protected fun LinearLayout.tituloSecao(rotulo: String): TextView = TextView(this@Tela).also {
        it.text = rotulo
        it.textSize = 16f
        it.typeface = Typeface.DEFAULT_BOLD
        it.setTextColor(COR_TEXTO_TITULO)
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = dp(8)
        }
        it.layoutParams = lp
        addView(it)
    }

    protected fun LinearLayout.texto(valor: String, cor: Int = COR_TEXTO_PADRAO, tamanhoSp: Float = 14f): TextView = TextView(this@Tela).also {
        it.text = valor
        it.textSize = tamanhoSp
        it.setTextColor(cor)
        it.setLineSpacing(dp(2).toFloat(), 1.1f)
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = dp(6)
        }
        it.layoutParams = lp
        addView(it)
    }

    protected fun LinearLayout.textoMuted(valor: String): TextView =
        texto(valor, cor = COR_TEXTO_MUTED, tamanhoSp = 13f)

    /** Pill de status estilo moderno */
    protected fun LinearLayout.badge(rotulo: String, corTexto: Int = COR_EMERALD_TEXTO, corFundo: Int = COR_EMERALD_FUNDO): TextView = TextView(this@Tela).also {
        it.text = rotulo
        it.textSize = 12f
        it.typeface = Typeface.DEFAULT_BOLD
        it.setTextColor(corTexto)
        it.setPadding(dp(10), dp(4), dp(10), dp(4))
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = dp(10)
        }
        it.layoutParams = lp

        it.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(20).toFloat()
            setColor(corFundo)
        }
        addView(it)
    }

    /** Botão primário com acento Shopee Coral (#EE4D2D) */
    protected fun LinearLayout.botao(rotulo: String, acao: () -> Unit): Button = Button(this@Tela).also {
        it.text = rotulo
        it.isAllCaps = false
        it.textSize = 14f
        it.typeface = Typeface.DEFAULT_BOLD
        it.setTextColor(Color.WHITE)
        it.gravity = Gravity.CENTER
        it.setPadding(dp(16), dp(12), dp(16), dp(12))

        val base = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(12).toFloat()
            setColor(COR_SHOPEE)
        }
        it.background = RippleDrawable(ColorStateList.valueOf(Color.parseColor("#44FFFFFF")), base, null)

        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = dp(8)
            topMargin = dp(4)
        }
        it.layoutParams = lp
        it.setOnClickListener { acao() }
        addView(it)
    }

    /** Alias para o botão primário Shopee */
    protected fun LinearLayout.botaoPrimario(rotulo: String, acao: () -> Unit): Button = botao(rotulo, acao)

    /** Campo de texto estilizado em superfície escura com borda */
    protected fun LinearLayout.campo(dica: String, valor: String = ""): EditText = EditText(this@Tela).also {
        it.hint = dica
        it.setHintTextColor(COR_TEXTO_MUTED)
        it.setTextColor(COR_TEXTO_TITULO)
        it.textSize = 14f
        it.setSingleLine(true)
        it.setText(valor)
        it.setPadding(dp(12), dp(12), dp(12), dp(12))
        val base = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(10).toFloat()
            setColor(COR_SUBCARD)
            setStroke(dp(1), COR_BORDA)
        }
        it.background = base
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = dp(10)
            topMargin = dp(4)
        }
        it.layoutParams = lp
        addView(it)
    }

    /** Botão secundário estilo superfície com borda sutil */
    protected fun LinearLayout.botaoSecundario(rotulo: String, acao: () -> Unit): Button = Button(this@Tela).also {
        it.text = rotulo
        it.isAllCaps = false
        it.textSize = 13f
        it.typeface = Typeface.DEFAULT_BOLD
        it.setTextColor(COR_TEXTO_PADRAO)
        it.gravity = Gravity.CENTER
        it.setPadding(dp(14), dp(10), dp(14), dp(10))

        val base = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(12).toFloat()
            setColor(COR_SUBCARD)
            setStroke(dp(1), COR_BORDA)
        }
        it.background = RippleDrawable(ColorStateList.valueOf(Color.parseColor("#33FFFFFF")), base, null)

        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = dp(8)
            topMargin = dp(2)
        }
        it.layoutParams = lp
        it.setOnClickListener { acao() }
        addView(it)
    }

    protected fun LinearLayout.divisor() {
        val div = View(this@Tela).apply {
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(1)
            ).apply {
                topMargin = dp(8)
                bottomMargin = dp(8)
            }
            layoutParams = lp
            setBackgroundColor(COR_DIVISOR)
        }
        addView(div)
    }

    /** Seleção legível sobre os cartões escuros; a lista aberta usa o tema do Android. */
    protected fun LinearLayout.seletor(opcoes: List<String>, selecionado: Int = 0): android.widget.Spinner =
        android.widget.Spinner(this@Tela).also { s ->
            s.adapter = object : android.widget.ArrayAdapter<String>(this@Tela, android.R.layout.simple_spinner_item, opcoes) {
                init { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
                    super.getView(position, convertView, parent).also {
                        (it as TextView).apply {
                            setTextColor(COR_TEXTO_TITULO); textSize = 15f
                            setSingleLine(false); maxLines = 2
                            setPadding(dp(8), dp(12), dp(8), dp(12))
                        }
                    }
            }
            s.backgroundTintList = ColorStateList.valueOf(COR_TEXTO_MUTED)
            s.setSelection(selecionado)
            addView(s, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }

    protected fun aviso(texto: String) = Toast.makeText(this, texto, Toast.LENGTH_LONG).show()

    override fun onDestroy() {
        tarefas.cancel()
        super.onDestroy()
    }
}
