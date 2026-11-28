package br.fabricaafiliados.autonomo

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.TextView
import kotlin.math.abs

/**
 * Regras puras da bolha "+ Loopa":
 * - Nunca inicia produção automaticamente (itens entram sempre em AGUARDANDO_INICIO).
 * - Formata a confirmação curta e detecta se a sheet de compartilhar da Shopee ainda está aberta.
 */
internal object PoliticaBolhaShopee {
    const val AUTORIZAR_PRODUCAO_AUTOMATICA = false

    fun mensagemConfirmacao(totalHoje: Int): String =
        "✓ Adicionado à fila em espera ($totalHoje hoje)"

    fun sheetCompartilharAberta(rotulosVisiveis: Iterable<String>): Boolean =
        rotulosVisiveis.any { texto ->
            val limpo = texto.trim()
            limpo.equals("Copiar Link", ignoreCase = true) ||
                limpo.equals("Copiar link", ignoreCase = true) ||
                limpo.equals("Compartilhar em", ignoreCase = true) ||
                limpo.equals("Compartilhar via", ignoreCase = true)
        }
}

/**
 * Bolha "+ Loopa" exibida enquanto a Shopee está aberta.
 *
 * Um toque na página de um produto faz o mesmo que Compartilhar → Loopa:
 * a automação toca em Compartilhar → Copiar Link, lê o link e coloca o
 * anúncio na fila em espera da Loopa, sem sair da Shopee nem iniciar produção.
 * Na vitrine de uma loja, captura o link e abre o catálogo na Loopa para importar.
 * A bolha pode ser arrastada para cima e para baixo na borda direita.
 */
internal class BolhaShopee(
    private val svc: AccessibilityService,
    private val aoTocar: () -> Unit,
) {
    private val main = Handler(Looper.getMainLooper())
    private var view: TextView? = null
    private var params: WindowManager.LayoutParams? = null
    private var textoPadrao = "＋ Loopa"

    val visivel get() = view != null

    fun mostrar() = naMain {
        if (view != null) return@naMain
        val d = svc.resources.displayMetrics.density
        val wm = svc.getSystemService(WindowManager::class.java) ?: return@naMain
        val bolha = TextView(svc).apply {
            text = textoPadrao
            textSize = 13f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding((14 * d).toInt(), (12 * d).toInt(), (12 * d).toInt(), (12 * d).toInt())
            elevation = 6 * d
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#EE4D2D"))
                cornerRadii = floatArrayOf(24 * d, 24 * d, 0f, 0f, 0f, 0f, 24 * d, 24 * d)
            }
        }
        val p = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            x = 0
            y = (svc.resources.displayMetrics.heightPixels * 0.12f).toInt()
        }
        var inicioY = 0f
        var baseY = 0
        var arrastou = false
        bolha.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { inicioY = e.rawY; baseY = p.y; arrastou = false; true }
                MotionEvent.ACTION_MOVE -> {
                    val dy = e.rawY - inicioY
                    if (abs(dy) > 12 * d) arrastou = true
                    if (arrastou) {
                        p.y = baseY + dy.toInt()
                        runCatching { wm.updateViewLayout(v, p) }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> { if (!arrastou) aoTocar(); true }
                else -> false
            }
        }
        runCatching {
            wm.addView(bolha, p)
            view = bolha
            params = p
        }.onFailure { FabricaLog.w("BolhaShopee", "Não foi possível exibir a bolha: ${it.message}") }
    }

    fun ocultar() = naMain {
        val atual = view ?: return@naMain
        view = null
        params = null
        runCatching { svc.getSystemService(WindowManager::class.java)?.removeViewImmediate(atual) }
    }

    /** Quantos produtos/lojas já foram enviados hoje pela bolha. */
    fun contador(enviados: Int) = naMain {
        textoPadrao = if (enviados > 0) "＋ Loopa · $enviados" else "＋ Loopa"
        view?.text = textoPadrao
    }

    /** Texto temporário na bolha (ex.: "Pegando link…"); null volta ao padrão. */
    fun estado(texto: String?) = naMain { view?.text = texto ?: textoPadrao }

    private fun naMain(bloco: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) bloco() else main.post(bloco)
    }
}
