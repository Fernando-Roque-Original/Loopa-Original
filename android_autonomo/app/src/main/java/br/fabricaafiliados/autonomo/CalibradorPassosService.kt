package br.fabricaafiliados.autonomo

import android.app.Service
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.hypot
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Calibração de cliques passo a passo, no próprio celular.
 *
 * É o equivalente Android da calibração que existe na versão de PC: você abre
 * a Shopee, escolhe qual passo quer marcar na barra flutuante e toca no lugar
 * certo da tela. A coordenada do toque é gravada naquele passo, substituindo a
 * que veio da calibração antiga.
 *
 * Serve para consertar um passo que a Shopee mudou de lugar sem precisar
 * recalibrar os 19, e para mapear telas de outros aplicativos do zero.
 */
class CalibradorPassosService : Service() {

    private val escopo = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val principal = Handler(Looper.getMainLooper())
    private val expirar = Runnable { fecharMira() }

    private var barra: LinearLayout? = null
    private var mira: View? = null
    private var dica: TextView? = null

    private var pacote = ""
    private var macroId = 0L
    private var macro: Macro? = null
    private var passos = listOf<PassoMacro>()
    private var indice = 0
    private var gravandoToque = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        if (barra != null) return START_NOT_STICKY
        pacote = i?.getStringExtra("pacote").orEmpty()
        macroId = i?.getLongExtra("macroId", 0L) ?: 0L
        if (pacote.isBlank()) { stopSelf(); return START_NOT_STICKY }
        if (!Settings.canDrawOverlays(this)) {
            FilaLocal.notificar(this, "Autorize a janela flutuante para calibrar os cliques.")
            stopSelf(); return START_NOT_STICKY
        }
        if (ShopeeAutoPosterService.instancia == null) {
            FilaLocal.notificar(this, "Ative a acessibilidade para calibrar os cliques.")
            stopSelf(); return START_NOT_STICKY
        }
        escopo.launch {
            val dao = runCatching { FabricaDb.obter(this@CalibradorPassosService).dao() }.getOrNull()
            macro = dao?.macro(macroId)
            passos = dao?.passos(macroId).orEmpty()
            if (macro == null || passos.isEmpty()) {
                FilaLocal.notificar(this@CalibradorPassosService, "Esta macro não tem passos para calibrar.")
                stopSelf(); return@launch
            }
            montarBarra()
            ShopeeAutoPosterService.instancia?.abrirAplicativo(pacote)
        }
        return START_NOT_STICKY
    }

    private fun montarBarra() {
        val coluna = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#F21F2937"))
            setPadding(18, 14, 18, 14)
        }

        dica = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 12f
            text = "Toque em “Marcar” e depois no lugar exato da tela."
        }.also(coluna::addView)

        // Trilha rolável com um botão por passo: permite pular direto para o
        // passo que a Shopee mudou, sem refazer os anteriores.
        val trilha = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val rolagem = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(trilha)
        }.also(coluna::addView)

        val botoes = mutableListOf<Button>()
        for ((i, p) in passos.withIndex()) {
            val b = Button(this).apply {
                text = "${i + 1}"
                textSize = 12f
                minWidth = 0
                minimumWidth = 0
                setPadding(26, 6, 26, 6)
                setOnClickListener { selecionar(i, botoes) }
            }
            botoes += b
            trilha.addView(b)
        }

        val linha = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }.also(coluna::addView)
        linha.addView(Button(this).apply {
            text = "Marcar"
            setOnClickListener { armarMira() }
        })
        linha.addView(Button(this).apply {
            text = "Trocar tipo"
            setOnClickListener { escolherTipo() }
        })
        linha.addView(Button(this).apply {
            text = "Fechar"
            setOnClickListener { stopSelf() }
        })

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP
            y = 0
        }
        getSystemService(WindowManager::class.java).addView(coluna, params)
        barra = coluna
        selecionar(0, botoes)
    }

    private fun selecionar(i: Int, botoes: List<Button>) {
        indice = i.coerceIn(0, passos.lastIndex)
        for ((j, b) in botoes.withIndex()) {
            val ativo = j == indice
            b.backgroundTintList = ColorStateList.valueOf(
                if (ativo) Color.parseColor("#F97316") else Color.parseColor("#374151")
            )
            b.setTextColor(if (ativo) Color.WHITE else Color.parseColor("#D1D5DB"))
        }
        val p = passos[indice]
        dica?.text = "Passo ${indice + 1}/${passos.size} · ${p.tipo}\n" +
            "${p.seletor.ifBlank { p.texto }.take(40)}\n" +
            "atual: x=${"%.3f".format(p.x)} y=${"%.3f".format(p.y)}"
        // Leva o botão do passo escolhido para a área visível.
        botoes.getOrNull(indice)?.requestRectangleOnScreen(android.graphics.Rect(0, 0, 0, 0))
    }

    private fun escolherTipo() {
        val tipos = TipoPasso.entries.map { it.name }
        android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Tipo do passo ${indice + 1}")
            .setItems(tipos.toTypedArray()) { _, qual ->
                val escolhido = tipos[qual]
                passos = passos.toMutableList().also {
                    it[indice] = it[indice].copy(tipo = escolhido)
                }
                selecionar(indice, botoesAtuais())
                gravarPasso()
            }
            .show()
    }

    private fun botoesAtuais(): List<Button> {
        val trilha = (barra?.getChildAt(1) as? HorizontalScrollView)?.getChildAt(0) as? LinearLayout
            ?: return emptyList()
        return (0 until trilha.childCount).mapNotNull { trilha.getChildAt(it) as? Button }
    }

    private fun armarMira() {
        if (mira != null) return
        val acess = ShopeeAutoPosterService.instancia ?: return
        if (acess.raizAlvo(pacote) == null) {
            FilaLocal.notificar(this, "Deixe o aplicativo alvo em primeiro plano para marcar o clique.")
            return
        }
        val tela = acess.tamanhoTela()
        var x = 0f
        var y = 0f
        val view = View(this).apply {
            setBackgroundColor(0x1A00D0FF)
            contentDescription = "Toque no ponto exato do passo ${indice + 1}"
            setOnTouchListener { v, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { x = e.rawX; y = e.rawY }
                    MotionEvent.ACTION_UP -> {
                        val x2 = e.rawX
                        val y2 = e.rawY
                        val moveu = hypot(x2 - x, y2 - y) > 16f
                        val tempo = e.eventTime - e.downTime
                        fecharMira()
                        gravarCoordenada(x, y, x2, y2, tempo, moveu)
                    }
                    MotionEvent.ACTION_CANCEL -> fecharMira()
                }
                true
            }
        }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        getSystemService(WindowManager::class.java).addView(view, lp)
        mira = view
        gravandoToque = true
        principal.postDelayed(expirar, 15_000)
    }

    private fun fecharMira() {
        principal.removeCallbacks(expirar)
        gravandoToque = false
        mira?.let { getSystemService(WindowManager::class.java).removeView(it) }
        mira = null
    }

    private fun gravarCoordenada(x: Float, y: Float, x2: Float, y2: Float, tempo: Long, moveu: Boolean) {
        val acess = ShopeeAutoPosterService.instancia ?: return
        val tela = acess.tamanhoTela()
        val atual = passos[indice]
        val novo = if (moveu) {
            atual.copy(tipo = TipoPasso.SWIPE.name,
                x = x / tela.x, y = y / tela.y, x2 = x2 / tela.x, y2 = y2 / tela.y,
                duracaoMs = tempo.coerceIn(100, 3000))
        } else {
            atual.copy(tipo = TipoPasso.CLICK_COORD.name,
                x = x / tela.x, y = y / tela.y, x2 = x / tela.x, y2 = y / tela.y,
                duracaoMs = tempo.coerceIn(35, 900))
        }
        passos = passos.toMutableList().also { it[indice] = novo }
        selecionar(indice, botoesAtuais())
        gravarPasso()
    }

    private fun gravarPasso() {
        escopo.launch {
            try {
                val m = macro ?: return@launch
                FabricaDb.obter(this@CalibradorPassosService)
                    .salvarMacro(m.copy(atualizadoEm = System.currentTimeMillis()), passos)
                val p = passos[indice]
                FilaLocal.notificar(this@CalibradorPassosService,
                    "Passo ${indice + 1} salvo: x=${"%.3f".format(p.x)} y=${"%.3f".format(p.y)}")
            } catch (e: Exception) {
                FilaLocal.notificar(this@CalibradorPassosService, e.message ?: "Não foi possível salvar o passo.")
            }
        }
    }

    override fun onDestroy() {
        fecharMira()
        barra?.let { runCatching { getSystemService(WindowManager::class.java).removeView(it) } }
        barra = null
        escopo.cancel()
        super.onDestroy()
    }
}
