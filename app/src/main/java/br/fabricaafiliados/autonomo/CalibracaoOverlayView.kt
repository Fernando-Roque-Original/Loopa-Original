package br.fabricaafiliados.autonomo

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Overlay visual interativo para calibração de Bounding Boxes sobre qualquer app alvo.
 *
 * Funcionalidades:
 * - Renderiza os boxes detectados na árvore de acessibilidade (verde) e o box atual salvo (ciano).
 * - **Toque simples**: identifica automaticamente o menor elemento sob o dedo e captura
 *   `(x, y, w, h)` + metadados (`resourceId`, `text`, `contentDesc`, `className`).
 * - **Arraste**: permite desenhar manualmente a caixa exata de elementos gráficos/Canvas
 *   que não expõem bounds precisos na acessibilidade (ex.: botão laranja final da Shopee).
 */
class CalibracaoOverlayView(
    context: Context,
    private val nomeBox: String,
    private val larguraTela: Int,
    private val alturaTela: Int,
    private val boxSalvoAtual: CaixaPx? = null,
    private val nosVisiveis: List<CandidatoNo> = emptyList(),
    private val aoInspecionarPonto: (xPx: Float, yPx: Float) -> CandidatoNo? = { _, _ -> null },
    private val aoBoxCapturado: (CapturaBox) -> Unit,
    private val aoCancelar: () -> Unit = {},
) : View(context) {

    data class CapturaBox(
        val nome: String,
        val caixa: CaixaPx,
        val candidato: CandidatoNo?,
        val desenhadoManual: Boolean,
        val duracaoToqueMs: Long,
    )

    private val densidade = resources.displayMetrics.density
    private fun dp(v: Float): Float = v * densidade

    private val paintFundo = Paint().apply {
        color = Color.parseColor("#3B0E1117")
        style = Paint.Style.FILL
    }
    private val paintNoDetectado = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#6610B981")
        style = Paint.Style.STROKE
        strokeWidth = dp(1f)
    }
    private val paintBoxSalvo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#CC06B6D4")
        style = Paint.Style.STROKE
        strokeWidth = dp(2f)
        pathEffect = DashPathEffect(floatArrayOf(dp(8f), dp(5f)), 0f)
    }
    private val paintBoxAtivo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#EE4D2D")
        style = Paint.Style.STROKE
        strokeWidth = dp(3f)
    }
    private val paintBoxAtivoPreenchimento = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#2EEE4D2D")
        style = Paint.Style.FILL
    }
    private val paintAlca = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val paintAlcaBorda = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#EE4D2D")
        style = Paint.Style.STROKE
        strokeWidth = dp(2f)
    }
    private val paintPillFundo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E60F172A")
        style = Paint.Style.FILL
    }
    private val paintPillTexto = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = dp(12f)
        typeface = Typeface.DEFAULT_BOLD
    }
    private val paintHudSub = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#CBD5E1")
        textSize = dp(11f)
    }

    private var inicioX = 0f
    private var inicioY = 0f
    private var atualX = 0f
    private var atualY = 0f
    private var arrastando = false
    private var previewCaixa: CaixaPx? = null
    private var previewMetadado: String = ""

    init {
        isClickable = true
        contentDescription = "Overlay de calibração visual para o box $nomeBox"
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paintFundo)

        // 1. Exibe caixas dos elementos visíveis detectados na acessibilidade
        for (no in nosVisiveis) {
            if (!no.visible || !no.caixa.valida) continue
            if (no.clickable || no.editable || no.resourceId.isNotBlank() || no.texto.isNotBlank()) {
                canvas.drawRect(
                    no.caixa.left.toFloat(),
                    no.caixa.top.toFloat(),
                    no.caixa.right.toFloat(),
                    no.caixa.bottom.toFloat(),
                    paintNoDetectado
                )
            }
        }

        // 2. Exibe box atualmente salvo (referência tracejada em ciano)
        boxSalvoAtual?.takeIf { it.valida }?.let { b ->
            val rf = RectF(b.left.toFloat(), b.top.toFloat(), b.right.toFloat(), b.bottom.toFloat())
            canvas.drawRoundRect(rf, dp(6f), dp(6f), paintBoxSalvo)
            desenharEtiqueta(canvas, "Atual: $nomeBox (${b.width}x${b.height})", b.left.toFloat(), max(dp(36f), b.top - dp(8f)))
        }

        // 3. Exibe box em desenho ou recém-capturado (destaque Shopee Coral)
        val ativo = when {
            arrastando -> CaixaPx(
                min(inicioX, atualX).roundToInt(),
                min(inicioY, atualY).roundToInt(),
                max(inicioX, atualX).roundToInt(),
                max(inicioY, atualY).roundToInt(),
            )
            previewCaixa != null -> previewCaixa
            else -> null
        }

        if (ativo != null && ativo.valida) {
            val rf = RectF(ativo.left.toFloat(), ativo.top.toFloat(), ativo.right.toFloat(), ativo.bottom.toFloat())
            canvas.drawRoundRect(rf, dp(6f), dp(6f), paintBoxAtivoPreenchimento)
            canvas.drawRoundRect(rf, dp(6f), dp(6f), paintBoxAtivo)

            // Alças nos 4 cantos + mira central
            val r = dp(5f)
            for ((cx, cy) in listOf(
                rf.left to rf.top, rf.right to rf.top,
                rf.left to rf.bottom, rf.right to rf.bottom,
            )) {
                canvas.drawCircle(cx, cy, r, paintAlca)
                canvas.drawCircle(cx, cy, r, paintAlcaBorda)
            }
            val mx = rf.centerX()
            val my = rf.centerY()
            val cruz = dp(8f)
            canvas.drawLine(mx - cruz, my, mx + cruz, my, paintBoxAtivo)
            canvas.drawLine(mx, my - cruz, mx, my + cruz, paintBoxAtivo)

            val rotulo = buildString {
                append("$nomeBox · (${ativo.left},${ativo.top}) ${ativo.width}x${ativo.height}")
                if (previewMetadado.isNotBlank()) append(" · $previewMetadado")
            }
            val labelY = if (rf.top > dp(60f)) rf.top - dp(10f) else min(height - dp(90f), rf.bottom + dp(24f))
            desenharEtiqueta(canvas, rotulo, rf.left, labelY)
        }

        // 4. Rodapé instrutivo (HUD)
        desenharRodapeHud(canvas)
    }

    private fun desenharEtiqueta(canvas: Canvas, texto: String, xRef: Float, yBase: Float) {
        val padH = dp(8f)
        val padV = dp(4f)
        val larguraTexto = paintPillTexto.measureText(texto)
        val left = xRef.coerceIn(dp(8f), (width - larguraTexto - padH * 2 - dp(8f)).coerceAtLeast(dp(8f)))
        val top = (yBase - dp(16f) - padV).coerceIn(dp(8f), height - dp(80f))
        val rect = RectF(left, top, left + larguraTexto + padH * 2, top + dp(18f) + padV * 2)
        canvas.drawRoundRect(rect, dp(8f), dp(8f), paintPillFundo)
        canvas.drawText(texto, rect.left + padH, rect.bottom - padV - dp(3f), paintPillTexto)
    }

    private fun desenharRodapeHud(canvas: Canvas) {
        val margem = dp(12f)
        val alturaHud = dp(56f)
        val rect = RectF(margem, height - alturaHud - dp(18f), width - margem, height - dp(18f))
        canvas.drawRoundRect(rect, dp(12f), dp(12f), paintPillFundo)
        canvas.drawText("Calibrando box: $nomeBox", rect.left + dp(12f), rect.top + dp(22f), paintPillTexto)
        canvas.drawText(
            "Toque no elemento (captura auto) ou arraste para desenhar a caixa.",
            rect.left + dp(12f),
            rect.top + dp(42f),
            paintHudSub
        )
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                inicioX = event.rawX
                inicioY = event.rawY
                atualX = inicioX
                atualY = inicioY
                arrastando = false
                previewCaixa = null
                previewMetadado = ""
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                atualX = event.rawX
                atualY = event.rawY
                if (hypot(atualX - inicioX, atualY - inicioY) >= dp(14f)) {
                    arrastando = true
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                atualX = event.rawX
                atualY = event.rawY
                val duracao = (event.eventTime - event.downTime).coerceIn(35L, 2_000L)
                val distancia = hypot(atualX - inicioX, atualY - inicioY)
                if (arrastando && distancia >= dp(18f) && abs(atualX - inicioX) >= dp(10f) && abs(atualY - inicioY) >= dp(10f)) {
                    val caixa = CaixaPx(
                        left = min(inicioX, atualX).roundToInt(),
                        top = min(inicioY, atualY).roundToInt(),
                        right = max(inicioX, atualX).roundToInt(),
                        bottom = max(inicioY, atualY).roundToInt(),
                    ).recortarNaTela(larguraTela, alturaTela)
                    val candCentro = aoInspecionarPonto(caixa.centerX.toFloat(), caixa.centerY.toFloat())
                    arrastando = false
                    previewCaixa = caixa
                    previewMetadado = candCentro?.resourceId?.substringAfter(":id/")?.ifBlank { candCentro.texto }.orEmpty().take(24)
                    invalidate()
                    aoBoxCapturado(CapturaBox(nomeBox, caixa, candCentro, desenhadoManual = true, duracaoToqueMs = duracao))
                } else {
                    arrastando = false
                    val cand = aoInspecionarPonto(atualX, atualY)
                    val caixa = if (cand != null && cand.caixa.valida) {
                        cand.caixa.recortarNaTela(larguraTela, alturaTela)
                    } else {
                        // Fallback para caixa padrão de 88x64dp centrada no toque
                        val meiaW = (dp(44f)).roundToInt()
                        val meiaH = (dp(32f)).roundToInt()
                        CaixaPx(
                            (atualX.roundToInt() - meiaW).coerceAtLeast(0),
                            (atualY.roundToInt() - meiaH).coerceAtLeast(0),
                            (atualX.roundToInt() + meiaW).coerceAtMost(larguraTela),
                            (atualY.roundToInt() + meiaH).coerceAtMost(alturaTela),
                        )
                    }
                    previewCaixa = caixa
                    previewMetadado = cand?.let {
                        it.resourceId.substringAfter(":id/").ifBlank { it.texto.ifBlank { it.className.substringAfterLast('.') } }
                    }.orEmpty().take(24)
                    invalidate()
                    aoBoxCapturado(CapturaBox(nomeBox, caixa, cand, desenhadoManual = false, duracaoToqueMs = duracao))
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                arrastando = false
                aoCancelar()
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}
