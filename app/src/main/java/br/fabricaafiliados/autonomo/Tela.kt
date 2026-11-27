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
 * Base de Telas da Loopa.
 *
 * Tema claro no estilo Shopee:
 * - Página cinza-clara (#F5F5F5) com cabeçalho laranja de ponta a ponta e a marca do app
 * - Cartões brancos com borda fina e sombra leve; sub-cartões em cinza quase branco
 * - Laranja Shopee (#EE4D2D) só nas ações principais; ações secundárias em branco com contorno
 * - Selos de status em tons claros com texto escuro (contraste WCAG AA)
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
        // Superfícies
        val COR_FUNDO = Color.parseColor("#F5F5F5")
        val COR_CARD = Color.parseColor("#FFFFFF")
        val COR_SUBCARD = Color.parseColor("#FAFAFA")
        val COR_BORDA = Color.parseColor("#E5E5E5")
        val COR_DIVISOR = Color.parseColor("#EFEFEF")

        // Acento principal (laranja Shopee)
        val COR_SHOPEE = Color.parseColor("#EE4D2D")
        val COR_SHOPEE_PRESS = Color.parseColor("#D73211")
        val COR_SHOPEE_CLARO = Color.parseColor("#FFF1EC")
        private val COR_CABECALHO_TOPO = Color.parseColor("#F05330")
        private val COR_CABECALHO_BASE = Color.parseColor("#D2371A")

        // Textos
        val COR_TEXTO_TITULO = Color.parseColor("#222222")
        val COR_TEXTO_PADRAO = Color.parseColor("#3A3A3A")
        val COR_TEXTO_MUTED = Color.parseColor("#6B6B6B")

        // Status (texto escuro sobre fundo claro)
        val COR_EMERALD_TEXTO = Color.parseColor("#00796B")
        val COR_EMERALD_FUNDO = Color.parseColor("#E0F4F1")
        val COR_AMBER_TEXTO = Color.parseColor("#8A4B00")
        val COR_AMBER_FUNDO = Color.parseColor("#FFF1DC")
        val COR_AZUL_TEXTO = Color.parseColor("#1D5BBF")
        val COR_AZUL_FUNDO = Color.parseColor("#E7F0FD")
        val COR_ROXO_TEXTO = Color.parseColor("#6A3BA8")
        val COR_ROXO_FUNDO = Color.parseColor("#F1EAFB")
        val COR_ERRO_TEXTO = Color.parseColor("#B42318")
        val COR_ERRO_FUNDO = Color.parseColor("#FDECEA")
    }

    protected fun dp(valor: Int): Int = (resources.displayMetrics.density * valor).toInt()

    // Fonte da marca (Poppins) em quatro pesos
    protected val fonteRegular: Typeface by lazy { resources.getFont(R.font.poppins_regular) }
    protected val fonteMedia: Typeface by lazy { resources.getFont(R.font.poppins_medium) }
    protected val fonteSemi: Typeface by lazy { resources.getFont(R.font.poppins_semibold) }
    protected val fonteNegrito: Typeface by lazy { resources.getFont(R.font.poppins_bold) }

    private fun estados(habilitado: Int, desabilitado: Int) = ColorStateList(
        arrayOf(intArrayOf(-android.R.attr.state_enabled), intArrayOf()),
        intArrayOf(desabilitado, habilitado),
    )

    /** Quanto o primeiro cartão de cada tela sobe por cima do cabeçalho laranja (0 = não sobe). */
    private var sobreposicaoCabecalho = 0

    protected fun layout(titulo: String, subtitulo: String? = null, sobreposicaoDp: Int = 0, marca: Boolean = false): LinearLayout {
        window.statusBarColor = COR_CABECALHO_TOPO
        sobreposicaoCabecalho = dp(sobreposicaoDp)

        val pagina = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(COR_FUNDO)
            clipChildren = false
        }

        // Cabeçalho laranja de ponta a ponta, com a marca do app
        val cabecalho = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(18), dp(16), dp(20) + sobreposicaoCabecalho)
            background = GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(COR_CABECALHO_TOPO, COR_CABECALHO_BASE),
            )
        }
        val simbolo = android.widget.ImageView(this).apply {
            setImageResource(R.drawable.ic_loopa_simbolo)
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val textos = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        if (marca) {
            // Tela principal: o logo da Loopa é o destaque (símbolo + nome em Poppins)
            cabecalho.orientation = LinearLayout.VERTICAL
            cabecalho.gravity = Gravity.START
            val lockup = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            lockup.addView(simbolo, LinearLayout.LayoutParams(dp(62), dp(34)).apply { rightMargin = dp(10) })
            lockup.addView(TextView(this).apply {
                text = titulo
                textSize = 34f
                typeface = fonteNegrito
                setTextColor(Color.WHITE)
                letterSpacing = -0.03f
                includeFontPadding = false
                contentDescription = "Loopa"
            })
            cabecalho.addView(lockup)
            if (!subtitulo.isNullOrBlank()) {
                cabecalho.addView(TextView(this).apply {
                    text = subtitulo
                    textSize = 13.5f
                    typeface = fonteMedia
                    setTextColor(Color.WHITE)
                    alpha = 0.95f
                    setPadding(0, dp(8), 0, 0)
                })
            }
        } else {
            cabecalho.addView(simbolo, LinearLayout.LayoutParams(dp(36), dp(20)).apply { rightMargin = dp(12) })
            textos.addView(TextView(this).apply {
                text = titulo
                textSize = 20f
                typeface = fonteNegrito
                setTextColor(Color.WHITE)
                letterSpacing = -0.01f
            })
            if (!subtitulo.isNullOrBlank()) {
                textos.addView(TextView(this).apply {
                    text = subtitulo
                    textSize = 13f
                    typeface = fonteRegular
                    setTextColor(Color.WHITE)
                    alpha = 0.95f
                    setPadding(0, dp(2), 0, 0)
                })
            }
            cabecalho.addView(textos, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
        pagina.addView(cabecalho, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // Área de conteúdo: é ela que as telas recebem e preenchem
        val raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), if (sobreposicaoCabecalho > 0) 0 else dp(12), dp(12), dp(32))
            clipChildren = false
            clipToPadding = false
        }
        pagina.addView(raiz, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        val scroll = ScrollView(this).apply {
            setBackgroundColor(COR_FUNDO)
            isFillViewport = true
            addView(pagina)
        }

        setContentView(scroll)
        return raiz
    }

    /** Cartão branco com borda fina e sombra leve. */
    protected fun LinearLayout.card(paddingDp: Int = 16, marginBottomDp: Int = 12): LinearLayout {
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
                cornerRadius = dp(10).toFloat()
                setColor(COR_CARD)
                setStroke(dp(1), Color.parseColor("#ECECEC"))
            }
            elevation = dp(1).toFloat()
        }
        addView(c)
        return c
    }

    /** Sub-cartão interno para listas ou dados agrupados. */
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
                cornerRadius = dp(8).toFloat()
                setColor(COR_SUBCARD)
                setStroke(dp(1), COR_BORDA)
            }
        }
        addView(sc)
        return sc
    }

    /** Título de seção: texto forte com uma linha fina embaixo, separando o cabeçalho do conteúdo. */
    protected fun LinearLayout.tituloSecao(rotulo: String): TextView = TextView(this@Tela).also {
        val (emoji, resto) = IconeEmoji.separar(rotulo)
        it.text = resto
        if (emoji != null) {
            it.setCompoundDrawablesRelativeWithIntrinsicBounds(IconeEmoji.drawable(this@Tela, emoji, 30), null, null, null)
            it.compoundDrawablePadding = dp(10)
            it.gravity = Gravity.CENTER_VERTICAL
        }
        it.textSize = 16f
        it.typeface = fonteSemi
        it.setTextColor(COR_TEXTO_TITULO)
        it.setPadding(0, 0, 0, dp(10))
        it.background = android.graphics.drawable.LayerDrawable(arrayOf(
            GradientDrawable().apply { setColor(COR_DIVISOR) }
        )).apply { setLayerInset(0, 0, 0, 0, 0); setLayerGravity(0, Gravity.BOTTOM); setLayerHeight(0, dp(1)) }
        val lp = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply {
            bottomMargin = dp(12)
        }
        it.layoutParams = lp
        addView(it)
    }

    protected fun LinearLayout.texto(valor: String, cor: Int = COR_TEXTO_PADRAO, tamanhoSp: Float = 14f): TextView = TextView(this@Tela).also {
        it.text = valor
        it.textSize = tamanhoSp
        it.typeface = fonteRegular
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

    /** Selo de status (fundo claro, texto escuro). */
    protected fun LinearLayout.badge(rotulo: String, corTexto: Int = COR_EMERALD_TEXTO, corFundo: Int = COR_EMERALD_FUNDO): TextView = TextView(this@Tela).also {
        it.text = rotulo
        it.textSize = 12f
        it.typeface = fonteSemi
        it.setTextColor(corTexto)
        it.letterSpacing = 0.02f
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
            cornerRadius = dp(4).toFloat()
            setColor(corFundo)
            if (corFundo == COR_CARD || corFundo == COR_SUBCARD) setStroke(dp(1), COR_BORDA)
        }
        addView(it)
    }

    /** Botão primário laranja Shopee. */
    protected fun LinearLayout.botao(rotulo: String, acao: () -> Unit): Button = Button(this@Tela).also {
        it.text = rotulo
        it.isAllCaps = false
        it.textSize = 15f
        it.typeface = fonteSemi
        it.setTextColor(estados(Color.WHITE, Color.parseColor("#FFFFFFFF")))
        it.gravity = Gravity.CENTER
        it.minHeight = dp(48)
        it.minimumHeight = dp(48)
        it.setPadding(dp(16), dp(12), dp(16), dp(12))
        it.stateListAnimator = null

        val base = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(6).toFloat()
            color = estados(COR_SHOPEE, Color.parseColor("#F4AE9F"))
        }
        it.background = RippleDrawable(ColorStateList.valueOf(Color.parseColor("#40000000")), base, null)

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

    /** Campo de texto branco com contorno que fica laranja ao focar. */
    protected fun LinearLayout.campo(dica: String, valor: String = ""): EditText = EditText(this@Tela).also {
        it.hint = dica
        it.setHintTextColor(Color.parseColor("#8A8A8A"))
        it.setTextColor(COR_TEXTO_TITULO)
        it.textSize = 15f
        it.setSingleLine(true)
        it.setText(valor)
        it.minHeight = dp(48)
        it.setPadding(dp(12), dp(12), dp(12), dp(12))
        it.highlightColor = Color.parseColor("#33EE4D2D")
        val base = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(6).toFloat()
            setColor(COR_CARD)
            setStroke(dp(1), ColorStateList(
                arrayOf(intArrayOf(android.R.attr.state_focused), intArrayOf()),
                intArrayOf(COR_SHOPEE, Color.parseColor("#D6D6D6")),
            ))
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

    /**
     * Botão secundário.
     * Numa coluna vira uma linha de lista no padrão do app da Shopee (texto à esquerda, seta à direita);
     * numa fileira horizontal vira um chip arredondado.
     */
    protected fun LinearLayout.botaoSecundario(rotulo: String, acao: () -> Unit): Button =
        (if (orientation == LinearLayout.HORIZONTAL) Button(this@Tela) else BotaoLinha(this@Tela)).also {
        it.text = rotulo
        it.isAllCaps = false
        it.stateListAnimator = null
        it.setOnClickListener { acao() }
        val emLinha = orientation == LinearLayout.HORIZONTAL

        if (emLinha) {
            it.textSize = 13.5f
            it.typeface = fonteRegular
            it.setTextColor(estados(COR_TEXTO_TITULO, Color.parseColor("#A8A8A8")))
            it.gravity = Gravity.CENTER
            it.minWidth = 0
            it.minimumWidth = 0
            it.minHeight = dp(40)
            it.minimumHeight = dp(40)
            it.setPadding(dp(14), dp(6), dp(14), dp(6))
            val base = GradientDrawable().apply {
                cornerRadius = dp(20).toFloat()
                setColor(COR_CARD)
                setStroke(dp(1), Color.parseColor("#D6D6D6"))
            }
            it.background = RippleDrawable(ColorStateList.valueOf(Color.parseColor("#26EE4D2D")), base, null)
            it.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { rightMargin = dp(8); topMargin = dp(2); bottomMargin = dp(2) }
        } else {
            it.textSize = 15f
            it.typeface = fonteRegular
            it.setTextColor(estados(COR_TEXTO_TITULO, Color.parseColor("#A8A8A8")))
            it.gravity = Gravity.START or Gravity.CENTER_VERTICAL
            it.textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            it.minHeight = dp(52)
            it.minimumHeight = dp(52)
            it.setPadding(dp(2), dp(12), dp(2), dp(12))
            val seta = getDrawable(R.drawable.ic_seta)!!.mutate().apply { setTint(Color.parseColor("#A6A6A6")) }
            (it as BotaoLinha).definirSeta(seta)
            it.compoundDrawablePadding = dp(12)
            // Fundo transparente com uma linha fina embaixo; o toque acende um rastro laranja suave
            val linha = android.graphics.drawable.LayerDrawable(arrayOf(
                GradientDrawable().apply { setColor(COR_DIVISOR) }
            )).apply { setLayerGravity(0, Gravity.BOTTOM); setLayerHeight(0, dp(1)) }
            it.background = RippleDrawable(ColorStateList.valueOf(Color.parseColor("#1FEE4D2D")), linha,
                GradientDrawable().apply { setColor(Color.WHITE) })
            it.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        addView(it)
    }

    protected fun LinearLayout.divisor() {
        val div = View(this@Tela).apply {
            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(1)
            ).apply {
                topMargin = dp(10)
                bottomMargin = dp(10)
            }
            layoutParams = lp
            setBackgroundColor(COR_DIVISOR)
        }
        addView(div)
    }

    /** Seleção em caixa branca com contorno, como os campos; a lista aberta usa o tema do Android. */
    protected fun LinearLayout.seletor(opcoes: List<String>, selecionado: Int = 0): android.widget.Spinner =
        android.widget.Spinner(this@Tela).also { s ->
            s.adapter = object : android.widget.ArrayAdapter<String>(this@Tela, android.R.layout.simple_spinner_item, opcoes) {
                init { setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item) }
                override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
                    super.getView(position, convertView, parent).also {
                        (it as TextView).apply {
                            setTextColor(COR_TEXTO_TITULO); textSize = 15f
                            setSingleLine(false); maxLines = 2
                            setPadding(dp(4), dp(12), dp(8), dp(12))
                        }
                    }
            }
            s.backgroundTintList = ColorStateList.valueOf(COR_SHOPEE)
            s.setSelection(selecionado)
            addView(s, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                bottomMargin = dp(6)
            })
        }

    /** Uma aba da barra inferior: o que ela mostra e uma frase que explica o passo. */
    protected class Aba(
        val titulo: String, val icone: Int, val passo: String, val dica: String, val conteudo: List<View>,
        /** Cartão que flutua sobre o cabeçalho laranja nesta aba (ex.: resumo do painel). */
        val destaque: View? = null,
    )

    /**
     * Reorganiza os cartões já criados em abas com barra inferior, como no app da Shopee.
     * Só move os cartões de lugar: cada botão e cada função continuam exatamente os mesmos.
     */
    protected fun organizarEmAbas(raiz: LinearLayout, abas: List<Aba>, inicial: Int = 0): (Int) -> Unit {
        val pagina = raiz.parent as ViewGroup
        val scroll = pagina.parent as ScrollView
        (scroll.parent as? ViewGroup)?.removeView(scroll)

        val paineis = abas.map { aba ->
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                clipChildren = false
                clipToPadding = false
                aba.destaque?.let { d ->
                    (d.parent as? ViewGroup)?.removeView(d)
                    addView(d, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        topMargin = -sobreposicaoCabecalho
                        bottomMargin = dp(12)
                    })
                }
                val guiaFlutua = aba.destaque == null && sobreposicaoCabecalho > 0
                // Faixa-guia: diz em que passo o usuário está e o que fazer aqui
                addView(LinearLayout(this@Tela).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(14), dp(12), dp(14), dp(12))
                    background = GradientDrawable().apply {
                        cornerRadius = dp(10).toFloat()
                        if (guiaFlutua) setColor(COR_CARD) else {
                            setColor(COR_SHOPEE_CLARO)
                            setStroke(dp(1), Color.parseColor("#FAD3C7"))
                        }
                    }
                    if (guiaFlutua) elevation = dp(3).toFloat()
                    addView(TextView(this@Tela).apply {
                        text = aba.passo
                        textSize = 12f
                        typeface = fonteSemi
                        setTextColor(COR_SHOPEE_PRESS)
                    })
                    addView(TextView(this@Tela).apply {
                        text = aba.dica
                        textSize = 13.5f
                        setTextColor(COR_TEXTO_PADRAO)
                        setLineSpacing(dp(2).toFloat(), 1f)
                        setPadding(0, dp(3), 0, 0)
                    })
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = dp(12)
                    if (guiaFlutua) topMargin = -sobreposicaoCabecalho
                })
                aba.conteudo.forEach { v ->
                    (v.parent as? ViewGroup)?.removeView(v)
                    addView(v)
                }
            }.also { raiz.addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)) }
        }

        val corInativa = Color.parseColor("#757575")
        val barra = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(COR_CARD)
            elevation = dp(8).toFloat()
            setPadding(0, dp(4), 0, dp(4))
        }
        val itens = abas.map { aba ->
            val icone = android.widget.ImageView(this).apply {
                setImageResource(aba.icone)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            val rotulo = TextView(this).apply {
                text = aba.titulo
                textSize = 11.5f
                gravity = Gravity.CENTER
                setPadding(0, dp(2), 0, 0)
            }
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                minimumHeight = dp(56)
                contentDescription = aba.titulo
                background = RippleDrawable(ColorStateList.valueOf(Color.parseColor("#1FEE4D2D")), null,
                    GradientDrawable().apply { setColor(Color.WHITE) })
                addView(icone, LinearLayout.LayoutParams(dp(24), dp(24)))
                addView(rotulo)
            }.also { barra.addView(it, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)) } to (icone to rotulo)
        }

        var atual = -1
        fun selecionar(indice: Int) {
            val anterior = atual
            atual = indice
            paineis.forEachIndexed { i, painel -> painel.visibility = if (i == indice) View.VISIBLE else View.GONE }
            if (anterior >= 0 && anterior != indice) {
                // Deslize curto na direção da aba escolhida
                val p = paineis[indice]
                p.alpha = 0f
                p.translationX = dp(if (indice > anterior) 28 else -28).toFloat()
                p.animate().alpha(1f).translationX(0f).setDuration(220)
                    .setInterpolator(android.view.animation.DecelerateInterpolator(2f)).start()
            }
            itens.forEachIndexed { i, (item, par) ->
                val cor = if (i == indice) COR_SHOPEE else corInativa
                par.first.imageTintList = ColorStateList.valueOf(cor)
                par.second.setTextColor(cor)
                par.second.typeface = if (i == indice) fonteSemi else fonteRegular
                item.isSelected = i == indice
            }
            scroll.scrollTo(0, 0)
        }
        itens.forEachIndexed { i, (item, par) ->
            item.setOnClickListener {
                // Pequeno "pulo" do ícone ao tocar, como na barra da Shopee
                par.first.animate().scaleX(1.18f).scaleY(1.18f).setDuration(90).withEndAction {
                    par.first.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
                }.start()
                selecionar(i)
            }
        }
        selecionar(inicial)

        val divisoria = View(this).apply { setBackgroundColor(COR_BORDA) }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(COR_FUNDO)
            addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(divisoria, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1)))
            addView(barra, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        })
        return ::selecionar
    }

    /** Chave liga/desliga no laranja da marca. */
    protected fun estilizarChave(sw: android.widget.Switch) {
        val estados = arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf())
        sw.thumbTintList = ColorStateList(estados, intArrayOf(COR_SHOPEE, Color.parseColor("#FAFAFA")))
        sw.trackTintList = ColorStateList(estados, intArrayOf(Color.parseColor("#F7A48F"), Color.parseColor("#C9C9C9")))
        sw.typeface = fonteMedia
        sw.textSize = 14.5f
        sw.setTextColor(COR_TEXTO_TITULO)
        sw.minHeight = dp(48)
        sw.setPadding(0, dp(6), 0, dp(2))
    }

    /** Rótulo pequeno de grupo dentro de um cartão (ex.: "TESTAR", "AJUSTAR A MACRO"). */
    protected fun LinearLayout.rotuloGrupo(texto: String): TextView = TextView(this@Tela).also {
        it.text = texto
        it.textSize = 12f
        it.typeface = fonteSemi
        it.letterSpacing = 0.06f
        it.setTextColor(COR_TEXTO_MUTED)
        it.setPadding(0, dp(16), 0, dp(4))
        addView(it)
    }

    /** Estado vazio amigável: ícone grande, frase e dica. */
    protected fun LinearLayout.estadoVazio(emoji: String, titulo: String, dica: String) {
        addView(LinearLayout(this@Tela).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(16), dp(18), dp(16), dp(18))
            addView(android.widget.ImageView(this@Tela).apply {
                setImageDrawable(IconeEmoji.drawable(this@Tela, emoji, 56))
            }, LinearLayout.LayoutParams(dp(56), dp(56)))
            addView(TextView(this@Tela).apply {
                text = titulo; textSize = 15f; typeface = fonteSemi
                setTextColor(COR_TEXTO_TITULO); gravity = Gravity.CENTER
                setPadding(0, dp(10), 0, dp(2))
            })
            addView(TextView(this@Tela).apply {
                text = dica; textSize = 13f; typeface = fonteRegular
                setTextColor(COR_TEXTO_MUTED); gravity = Gravity.CENTER
            })
        })
    }

    /** Miniatura da primeira foto local do produto (ou um ícone, se ainda não houver foto). */
    protected suspend fun miniatura(caminhos: List<String>, emojiReserva: String, tamanhoDp: Int = 60): android.widget.ImageView {
        val lado = dp(tamanhoDp)
        val bmp = kotlinx.coroutines.withContext(Dispatchers.IO) {
            caminhos.firstOrNull { java.io.File(it).isFile }?.let { caminho ->
                runCatching {
                    val opcoes = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    android.graphics.BitmapFactory.decodeFile(caminho, opcoes)
                    var amostra = 1
                    while (opcoes.outWidth / (amostra * 2) >= lado && opcoes.outHeight / (amostra * 2) >= lado) amostra *= 2
                    android.graphics.BitmapFactory.decodeFile(caminho, android.graphics.BitmapFactory.Options().apply { inSampleSize = amostra })
                }.getOrNull()
            }
        }
        return android.widget.ImageView(this).apply {
            clipToOutline = true
            background = GradientDrawable().apply { cornerRadius = dp(8).toFloat(); setColor(COR_SUBCARD); setStroke(dp(1), COR_BORDA) }
            if (bmp != null) {
                scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
                setImageBitmap(bmp)
            } else {
                scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
                setImageDrawable(IconeEmoji.drawable(this@Tela, emojiReserva, (tamanhoDp * 0.6f).toInt()))
            }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            layoutParams = LinearLayout.LayoutParams(lado, lado)
        }
    }

    protected fun aviso(texto: String) = Toast.makeText(this, texto, Toast.LENGTH_LONG).show()

    override fun onDestroy() {
        tarefas.cancel()
        super.onDestroy()
    }
}
