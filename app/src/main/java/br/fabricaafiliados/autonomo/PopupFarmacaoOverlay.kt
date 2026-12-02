package br.fabricaafiliados.autonomo

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * Popup flutuante do Modo Farmação para ativar ou parar de qualquer tela.
 *
 * Ao parar, a lista de produtos já separados pela sessão é enviada automaticamente
 * para a fila em espera (pronta para preparar), sem perder nada.
 */
internal object PopupFarmacaoOverlay {
    private val main = Handler(Looper.getMainLooper())
    private val escopo = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var container: LinearLayout? = null
    private var statusView: TextView? = null
    private var botaoAcao: TextView? = null
    private var fundoContainer: GradientDrawable? = null
    private var wmAtual: WindowManager? = null
    private var paramsAtual: WindowManager.LayoutParams? = null
    private var contextoJanela: Context? = null

    @Volatile private var visivel = false
    @Volatile private var ocupandoAcao = false
    @Volatile private var ocultoTemporariamente = false

    fun estaVisivel(): Boolean = visivel

    fun podeExibir(c: Context): Boolean =
        ShopeeAutoPosterService.instancia != null || Settings.canDrawOverlays(c)

    fun definirOcultoTemporariamente(oculto: Boolean) {
        naMain {
            ocultoTemporariamente = oculto
            container?.let { v ->
                v.visibility = if (oculto) View.INVISIBLE else View.VISIBLE
                v.alpha = if (oculto) 0f else 1f
            }
        }
    }

    fun mostrar(c: Context): Boolean {
        if (!podeExibir(c)) return false
        val appCtx = c.applicationContext
        naMain {
            if (visivel && container != null) {
                atualizar(appCtx)
                return@naMain
            }
            val host = ShopeeAutoPosterService.instancia ?: appCtx
            val tipoJanela = when {
                ShopeeAutoPosterService.instancia != null -> WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
                Settings.canDrawOverlays(appCtx) -> WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                else -> return@naMain
            }
            val wm = host.getSystemService(WindowManager::class.java) ?: return@naMain
            val d = host.resources.displayMetrics.density

            val bg = GradientDrawable().apply {
                setColor(Color.parseColor("#EB0E1117"))
                cornerRadius = 16 * d
                setStroke((1.5f * d).toInt(), Color.parseColor("#10B981"))
            }

            val titulo = TextView(host).apply {
                text = "🌱 Farmação"
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.parseColor("#F8FAFC"))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val fechar = TextView(host).apply {
                text = "✕"
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.parseColor("#94A3B8"))
                gravity = Gravity.CENTER
                setPadding((8 * d).toInt(), (2 * d).toInt(), (4 * d).toInt(), (2 * d).toInt())
                contentDescription = "Fechar popup da Farmação"
                setOnClickListener { ocultar() }
            }
            val cabecalho = LinearLayout(host).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(titulo)
                addView(fechar)
            }

            val sub = TextView(host).apply {
                text = "Verificando…"
                textSize = 10.5f
                maxLines = 2
                setTextColor(Color.parseColor("#CBD5E1"))
                setPadding(0, (3 * d).toInt(), 0, (6 * d).toInt())
            }

            val acao = TextView(host).apply {
                text = "▶ Ativar"
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                setPadding((10 * d).toInt(), (8 * d).toInt(), (10 * d).toInt(), (8 * d).toInt())
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#10B981"))
                    cornerRadius = 10 * d
                }
                setOnClickListener { alternarFarmacao(appCtx) }
            }

            val caixa = LinearLayout(host).apply {
                orientation = LinearLayout.VERTICAL
                setPadding((10 * d).toInt(), (8 * d).toInt(), (10 * d).toInt(), (8 * d).toInt())
                elevation = 8 * d
                background = bg
                addView(cabecalho, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                addView(sub, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
                addView(acao, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
            }

            val params = WindowManager.LayoutParams(
                (148 * d).toInt(),
                WindowManager.LayoutParams.WRAP_CONTENT,
                tipoJanela,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                x = (6 * d).toInt()
                y = (host.resources.displayMetrics.heightPixels * 0.16f).toInt()
            }

            var inicioY = 0f
            var baseY = 0
            var arrastou = false
            cabecalho.setOnTouchListener { _, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        inicioY = e.rawY
                        baseY = params.y
                        arrastou = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dy = e.rawY - inicioY
                        if (abs(dy) > 8 * d) arrastou = true
                        if (arrastou) {
                            params.y = baseY + dy.toInt()
                            runCatching { wm.updateViewLayout(caixa, params) }
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> true
                    else -> false
                }
            }

            runCatching {
                wm.addView(caixa, params)
                container = caixa
                statusView = sub
                botaoAcao = acao
                fundoContainer = bg
                wmAtual = wm
                paramsAtual = params
                contextoJanela = host
                visivel = true
                if (ocultoTemporariamente) {
                    caixa.visibility = View.INVISIBLE
                    caixa.alpha = 0f
                }
                atualizar(appCtx)
            }.onFailure { e ->
                FabricaLog.w("PopupFarmacao", "Não foi possível exibir popup da Farmação: ${e.message}")
            }
        }
        return true
    }

    fun ocultar() {
        naMain {
            ocultoTemporariamente = false
            val atual = container ?: return@naMain
            val wm = wmAtual
            container = null
            statusView = null
            botaoAcao = null
            fundoContainer = null
            wmAtual = null
            paramsAtual = null
            contextoJanela = null
            visivel = false
            runCatching { wm?.removeViewImmediate(atual) }
                .onFailure { runCatching { wm?.removeView(atual) } }
        }
    }

    fun alternarVisibilidade(c: Context): Boolean {
        return if (visivel) {
            ocultar()
            false
        } else {
            mostrar(c)
        }
    }

    fun atualizar(c: Context, textoPersonalizado: String? = null) {
        if (!visivel) return
        val appCtx = c.applicationContext
        escopo.launch {
            val sessao = ModoFarmacao.sessao(appCtx)
            val ativa = sessao?.ativa == true
            val separados = sessao?.let { s ->
                runCatching { FabricaDb.obter(appCtx).dao().itensFarmacao(s.id).size }.getOrDefault(0)
            } ?: 0
            val pendentesPool = if (ativa) FarmacaoService.instancia?.tamanhoPoolAtual() ?: 0 else 0
            val emEspera = runCatching { FabricaDb.obter(appCtx).dao().aguardandoInicio().size }.getOrDefault(0)
            val subtexto = textoPersonalizado ?: if (ativa) {
                if (pendentesPool > 0) "● Ativa · $separados salvos (+$pendentesPool na lista)"
                else "● Ativa · $separados separado(s)"
            } else {
                if (emEspera > 0) "● Parada · $emEspera pronto(s) p/ preparar"
                else "● Parada · toque em Ativar"
            }
            naMain {
                if (!visivel) return@naMain
                statusView?.text = subtexto
                botaoAcao?.apply {
                    isEnabled = !ocupandoAcao
                    alpha = if (ocupandoAcao) 0.6f else 1f
                    text = when {
                        ocupandoAcao -> "Aguarde…"
                        ativa -> "⏹ Parar"
                        else -> "▶ Ativar"
                    }
                    (background as? GradientDrawable)?.setColor(
                        Color.parseColor(if (ativa) "#B42318" else "#10B981"),
                    )
                }
                val d = contextoJanela?.resources?.displayMetrics?.density ?: 2f
                fundoContainer?.setStroke(
                    (1.5f * d).toInt(),
                    Color.parseColor(if (ativa) "#10B981" else "#475569"),
                )
            }
        }
    }

    private fun alternarFarmacao(appCtx: Context) {
        if (ocupandoAcao) return
        ocupandoAcao = true
        atualizar(appCtx, "Processando…")
        escopo.launch {
            val avisoTexto: String = try {
                if (ModoFarmacao.ativa(appCtx)) {
                    val preparados = ModoFarmacao.suspender(
                        appCtx,
                        "PAUSADA",
                        "Parada pelo popup. Produtos separados enviados para a fila de preparo.",
                    )
                    FarmacaoService.instancia?.stopSelf()
                    if (preparados > 0) "Farmação parada! $preparados produto(s) separado(s) enviado(s) para preparar."
                    else "Farmação parada! Os produtos separados estão na fila para você preparar."
                } else {
                    val anterior = ModoFarmacao.sessao(appCtx)
                    val cfg = anterior?.config ?: ModoFarmacao.configuracao(appCtx)
                    val podeRetomar = anterior != null && anterior.estado !in setOf("CONCLUIDA", "ENCERRADA") &&
                        cfg.limiteDeExecucao(ModoFarmacao.bateria(appCtx), anterior.acumuladoMs) == null
                    ModoFarmacao.iniciar(appCtx, cfg, retomar = podeRetomar)
                    if (podeRetomar) "Farmação ativada (retomando sessão)."
                    else "Farmação ativada!"
                }
            } catch (e: Exception) {
                e.message ?: "Não foi possível alterar a Farmação."
            } finally {
                ocupandoAcao = false
            }
            atualizar(appCtx)
            withContext(Dispatchers.Main) {
                Toast.makeText(appCtx, avisoTexto, Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun naMain(bloco: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) bloco() else main.post(bloco)
    }
}
