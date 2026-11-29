package br.fabricaafiliados.autonomo

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.TextPaint
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import kotlin.math.PI
import kotlin.math.sin

/**
 * Pílula flutuante animada exibida no topo central da tela enquanto a automação
 * opera Gemini, Google Flow, Shopee ou monta o vídeo localmente.
 *
 * Usa FLAG_NOT_FOCUSABLE | FLAG_NOT_TOUCHABLE para nunca interceptar gestos,
 * cliques de acessibilidade nem controles nas extremidades superiores.
 */
internal class PopupTrabalhoOverlay(
    private val contexto: Context,
    /** Cancela a automação em andamento; quando nulo, o controle de pausa não aparece. */
    /** Cancela a fila de produção inteira (os itens voltam para "em espera"). */
    private val aoCancelarFila: (() -> Unit)? = null,
    private val aoParar: (() -> Unit)? = null,
) {
    enum class Modo {
        /** Automação controlando a tela (Gemini, Flow, Shopee): destaque forte "NÃO MEXA". */
        AUTOMACAO,
        /** Montagem/renderização de vídeo em andamento. */
        MONTAGEM,
    }

    private val main = Handler(Looper.getMainLooper())
    private var view: PilulaTrabalhoView? = null
    @Volatile private var visivel = false
    @Volatile private var ocultoTemporariamente = false
    private var controles: android.widget.LinearLayout? = null
    private var botaoPausa: android.widget.TextView? = null
    private var confirmarParadaAte = 0L
    private var confirmarCancelarAte = 0L

    fun estaVisivel(): Boolean = visivel

    /**
     * Oculta temporariamente a pílula e os botões laterais sem alterar o estado da pausa
     * nem remover as janelas, garantindo capturas de tela limpas para visão/comparação.
     */
    fun definirOcultoTemporariamente(oculto: Boolean) {
        executarNaMain {
            ocultoTemporariamente = oculto
            val vis = if (oculto) View.INVISIBLE else View.VISIBLE
            val alfa = if (oculto) 0f else 1f
            view?.let { v ->
                if (oculto) v.animate().cancel()
                else {
                    v.scaleX = 1f
                    v.scaleY = 1f
                    v.translationY = 0f
                }
                v.visibility = vis
                v.alpha = alfa
            }
            controles?.let { c ->
                c.visibility = vis
                c.alpha = alfa
            }
        }
    }

    fun mostrar(titulo: String, subtitulo: String, modo: Modo = Modo.AUTOMACAO) {
        executarNaMain {
            val atual = view
            if (atual != null && visivel) {
                atual.atualizar(titulo, subtitulo, modo)
                if (modo != Modo.AUTOMACAO) removerControles()
                return@executarNaMain
            }
            val wm = contexto.getSystemService(WindowManager::class.java) ?: return@executarNaMain
            val tipoJanela = when {
                contexto is AccessibilityService -> WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
                Settings.canDrawOverlays(contexto) -> WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                else -> return@executarNaMain
            }
            val densidade = contexto.resources.displayMetrics.density
            val larguraPx = (278f * densidade).toInt()
            val alturaPx = (52f * densidade).toInt()
            val topoStatus = alturaBarraStatus() + (6f * densidade).toInt()

            val novaView = PilulaTrabalhoView(contexto).apply {
                atualizar(titulo, subtitulo, modo)
                alpha = 0f
                scaleX = 0.88f
                scaleY = 0.88f
                translationY = -24f * densidade
            }

            val params = WindowManager.LayoutParams(
                larguraPx,
                alturaPx,
                tipoJanela,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = topoStatus
            }

            runCatching {
                wm.addView(novaView, params)
                view = novaView
                visivel = true
                if (modo == Modo.AUTOMACAO) {
                    mostrarControles(wm, tipoJanela)
                    if (PausaAutomacao.pausado.value) novaView.atualizar(
                        "PARADO · fila em espera", "Toque em Continuar para seguir com a fila", null,
                    )
                }
                novaView.iniciarAnimacao()
                if (ocultoTemporariamente) {
                    novaView.visibility = View.INVISIBLE
                    novaView.alpha = 0f
                    controles?.visibility = View.INVISIBLE
                    controles?.alpha = 0f
                } else {
                    novaView.animate()
                        .alpha(1f)
                        .scaleX(1f)
                        .scaleY(1f)
                        .translationY(0f)
                        .setDuration(260L)
                        .setInterpolator(OvershootInterpolator(1.1f))
                        .start()
                }
            }.onFailure { e ->
                FabricaLog.w("PopupTrabalho", "Não foi possível exibir o popup flutuante: ${e.message}")
            }
        }
    }

    fun atualizar(titulo: String? = null, subtitulo: String, modo: Modo? = null) {
        executarNaMain {
            val atual = view
            if (atual != null && visivel) {
                atual.atualizar(titulo, subtitulo, modo)
            }
        }
    }

    fun ocultar() {
        executarNaMain {
            ocultoTemporariamente = false
            removerControles()
            PausaAutomacao.continuar()
            val atual = view ?: return@executarNaMain
            visivel = false
            view = null
            atual.pararAnimacao()
            val wm = contexto.getSystemService(WindowManager::class.java)
            runCatching { wm?.removeViewImmediate(atual) }
                .onFailure { runCatching { wm?.removeView(atual) } }
        }
    }

    /**
     * Botões Pausar/Continuar e Parar na borda esquerda da tela.
     *
     * Ao contrário da pílula, esta janela recebe toques, mas só na própria área
     * (FLAG_NOT_TOUCH_MODAL): o resto da tela segue livre para a automação. Fica
     * colada na borda, longe do centro dos controles que as macros tocam.
     */
    private fun mostrarControles(wm: WindowManager, tipoJanela: Int) {
        if (aoParar == null || controles != null) return
        val d = contexto.resources.displayMetrics.density
        fun botao(texto: String, cor: String, acao: (android.widget.TextView) -> Unit) =
            android.widget.TextView(contexto).apply {
                text = texto
                textSize = 11.5f
                maxLines = 2
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                setPadding((10 * d).toInt(), (10 * d).toInt(), (10 * d).toInt(), (10 * d).toInt())
                background = android.graphics.drawable.GradientDrawable().apply {
                    setColor(Color.parseColor(cor))
                    cornerRadius = 12 * d
                }
                setOnClickListener { acao(this) }
            }
        val pausa = botao("⏸\nPausar", "#EE4D2D") { alternarPausa() }
        val parar = botao("⏹\nParar", "#B42318") { b ->
            val agora = android.os.SystemClock.elapsedRealtime()
            if (agora < confirmarParadaAte) {
                aoParar.invoke()
            } else {
                confirmarParadaAte = agora + 3_000L
                b.text = "Tocar\nde novo"
                main.postDelayed({ if (android.os.SystemClock.elapsedRealtime() >= confirmarParadaAte) b.text = "⏹\nParar" }, 3_100L)
            }
        }
        val cancelar = botao("✖\nCancelar", "#6B6B6B") { b ->
            val agora = android.os.SystemClock.elapsedRealtime()
            if (agora < confirmarCancelarAte) {
                aoCancelarFila?.invoke()
            } else {
                confirmarCancelarAte = agora + 3_000L
                b.text = "Cancelar\na fila?"
                main.postDelayed({ if (android.os.SystemClock.elapsedRealtime() >= confirmarCancelarAte) b.text = "✖\nCancelar" }, 3_100L)
            }
        }
        val caixa = android.widget.LinearLayout(contexto).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            setPadding((4 * d).toInt(), (4 * d).toInt(), (4 * d).toInt(), (4 * d).toInt())
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Color.parseColor("#E60E1117"))
                cornerRadii = floatArrayOf(0f, 0f, 16 * d, 16 * d, 16 * d, 16 * d, 0f, 0f)
            }
            addView(pausa, android.widget.LinearLayout.LayoutParams((76 * d).toInt(), android.widget.LinearLayout.LayoutParams.WRAP_CONTENT))
            addView(parar, android.widget.LinearLayout.LayoutParams((76 * d).toInt(), android.widget.LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (4 * d).toInt()
            })
            if (aoCancelarFila != null) addView(cancelar, android.widget.LinearLayout.LayoutParams((76 * d).toInt(), android.widget.LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                topMargin = (4 * d).toInt()
            })
        }
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            tipoJanela,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.START or Gravity.CENTER_VERTICAL
            x = 0
            y = -(contexto.resources.displayMetrics.heightPixels / 8)
        }
        runCatching {
            wm.addView(caixa, params)
            controles = caixa
            botaoPausa = pausa
            atualizarBotaoPausa()
        }.onFailure { e -> FabricaLog.w("PopupTrabalho", "Controles de pausa indisponíveis: ${e.message}") }
    }

    private fun alternarPausa() {
        PausaAutomacao.alternar()
        atualizarBotaoPausa()
        val pausado = PausaAutomacao.pausado.value
        view?.atualizar(
            if (pausado) "PAUSADO · pode mexer" else "NÃO MEXA · Trabalhando",
            if (pausado) "Volte à mesma tela e toque em Continuar" else "Continuando de onde parou…",
            null,
        )
        FabricaLog.i("PopupTrabalho", if (pausado) "Automação pausada pelo operador." else "Automação retomada pelo operador.")
    }

    private fun atualizarBotaoPausa() {
        val b = botaoPausa ?: return
        val pausado = PausaAutomacao.pausado.value
        b.text = if (pausado) "▶\nContinuar" else "⏸\nPausar"
        (b.background as? android.graphics.drawable.GradientDrawable)
            ?.setColor(Color.parseColor(if (pausado) "#00796B" else "#EE4D2D"))
    }

    private fun removerControles() {
        val c = controles ?: return
        controles = null
        botaoPausa = null
        val wm = contexto.getSystemService(WindowManager::class.java)
        runCatching { wm?.removeViewImmediate(c) }
    }

    private fun alturaBarraStatus(): Int {
        val id = contexto.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) contexto.resources.getDimensionPixelSize(id)
        else (28f * contexto.resources.displayMetrics.density).toInt()
    }

    private fun executarNaMain(bloco: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) bloco()
        else main.post(bloco)
    }

    private class PilulaTrabalhoView(context: Context) : View(context) {
        private val d = context.resources.displayMetrics.density
        private var titulo = "NÃO MEXA · Trabalhando"
        private var subtitulo = "Aguarde a automação concluir…"
        private var modo = Modo.AUTOMACAO
        private var fase = 0f

        private val rect = RectF()
        private val clipPath = Path()
        private val matriz = Matrix()
        private val arcoRect = RectF()

        private val paintFundo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.parseColor("#EB0E1117")
        }
        private val paintBorda = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.6f * d
        }
        private val paintGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 6f * d
        }
        private val paintNucleo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val paintOnda = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2f * d
        }
        private val paintArco = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.2f * d
            strokeCap = Paint.Cap.ROUND
        }
        private val paintTrilho = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
        }
        private val paintTitulo = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F8FAFC")
            textSize = 12f * d
            typeface = Typeface.DEFAULT_BOLD
        }
        private val paintSub = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FCD34D")
            textSize = 10.2f * d
            typeface = Typeface.DEFAULT
        }

        private var shaderBorda: SweepGradient? = null
        private var animador: ValueAnimator? = null

        fun atualizar(novoTitulo: String?, novoSubtitulo: String, novoModo: Modo?) {
            if (!novoTitulo.isNullOrBlank()) titulo = novoTitulo
            subtitulo = novoSubtitulo
            if (novoModo != null && novoModo != modo) {
                modo = novoModo
                shaderBorda = null
            }
            paintSub.color = if (modo == Modo.AUTOMACAO) Color.parseColor("#FCD34D") else Color.parseColor("#6EE7B7")
            invalidate()
        }

        fun iniciarAnimacao() {
            pararAnimacao()
            animador = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 2_400L
                repeatCount = ValueAnimator.INFINITE
                interpolator = LinearInterpolator()
                addUpdateListener {
                    fase = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }

        fun pararAnimacao() {
            animador?.cancel()
            animador = null
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            shaderBorda = null
        }

        override fun onDetachedFromWindow() {
            pararAnimacao()
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            val margem = 4f * d
            rect.set(margem, margem, w - margem, h - margem)
            val raio = rect.height() / 2f

            // 1. Halo externo suave pulsante
            val pulso = (0.5f + 0.5f * sin(fase * 2.0 * PI)).toFloat()
            val corPrimaria = if (modo == Modo.AUTOMACAO) Color.parseColor("#EE4D2D") else Color.parseColor("#10B981")
            paintGlow.color = corPrimaria
            paintGlow.alpha = (42 + 48 * pulso).toInt()
            canvas.drawRoundRect(rect, raio, raio, paintGlow)

            // 2. Corpo da pílula em vidro escuro
            canvas.drawRoundRect(rect, raio, raio, paintFundo)

            // 3. Barra de progresso luminosa deslizando na base interna da pílula
            clipPath.reset()
            clipPath.addRoundRect(rect, raio, raio, Path.Direction.CW)
            canvas.save()
            canvas.clipPath(clipPath)
            val barraY = rect.bottom - 3f * d
            val larguraBrilho = w * 0.42f
            val inicioX = -larguraBrilho + (w + larguraBrilho) * ((fase * 1.4f) % 1f)
            val corBrilho = if (modo == Modo.AUTOMACAO) Color.parseColor("#F59E0B") else Color.parseColor("#38BDF8")
            paintTrilho.shader = LinearGradient(
                inicioX, barraY, inicioX + larguraBrilho, barraY,
                intArrayOf(Color.TRANSPARENT, corBrilho, Color.TRANSPARENT),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(rect.left, barraY, rect.right, rect.bottom, paintTrilho)
            canvas.restore()

            // 4. Borda gradiente orbitando continuamente
            if (shaderBorda == null) {
                val cores = if (modo == Modo.AUTOMACAO) {
                    intArrayOf(
                        Color.parseColor("#EE4D2D"),
                        Color.parseColor("#F59E0B"),
                        Color.parseColor("#38BDF8"),
                        Color.parseColor("#EE4D2D"),
                    )
                } else {
                    intArrayOf(
                        Color.parseColor("#10B981"),
                        Color.parseColor("#38BDF8"),
                        Color.parseColor("#A855F7"),
                        Color.parseColor("#10B981"),
                    )
                }
                shaderBorda = SweepGradient(w / 2f, h / 2f, cores, null)
            }
            matriz.setRotate(fase * 360f, w / 2f, h / 2f)
            shaderBorda?.setLocalMatrix(matriz)
            paintBorda.shader = shaderBorda
            canvas.drawRoundRect(rect, raio, raio, paintBorda)

            // 5. Beacon animado + arco orbital à esquerda
            val cx = rect.left + 24f * d
            val cy = rect.centerY()

            val ondaFase = (fase * 2f) % 1f
            val raioOnda = (5f + 11f * ondaFase) * d
            paintOnda.color = corPrimaria
            paintOnda.alpha = ((1f - ondaFase) * 190f).toInt().coerceIn(0, 255)
            canvas.drawCircle(cx, cy, raioOnda, paintOnda)

            val raioArco = 11.5f * d
            arcoRect.set(cx - raioArco, cy - raioArco, cx + raioArco, cy + raioArco)
            paintArco.color = if (modo == Modo.AUTOMACAO) Color.parseColor("#FCD34D") else Color.parseColor("#38BDF8")
            paintArco.alpha = 215
            canvas.drawArc(arcoRect, fase * 720f, 115f, false, paintArco)

            paintNucleo.color = corPrimaria
            canvas.drawCircle(cx, cy, (4.3f + 1.1f * pulso) * d, paintNucleo)

            // 6. Texto em duas linhas (título de alerta + etapa atual)
            val textoX = rect.left + 44f * d
            val larguraDisp = (rect.right - 14f * d - textoX).coerceAtLeast(40f * d)
            val tClip = TextUtils.ellipsize(titulo, paintTitulo, larguraDisp, TextUtils.TruncateAt.END).toString()
            val sClip = TextUtils.ellipsize(subtitulo, paintSub, larguraDisp, TextUtils.TruncateAt.END).toString()

            canvas.drawText(tClip, textoX, cy - 2.2f * d, paintTitulo)
            canvas.drawText(sClip, textoX, cy + 11.2f * d, paintSub)
        }
    }
}
