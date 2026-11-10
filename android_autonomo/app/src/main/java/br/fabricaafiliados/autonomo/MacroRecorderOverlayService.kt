package br.fabricaafiliados.autonomo

import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import kotlin.math.hypot
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class MacroRecorderOverlayService : Service() {
    private val escopo = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var barra: LinearLayout? = null
    private var captura: View? = null
    private val principal = Handler(Looper.getMainLooper())
    private val expirarCaptura = Runnable { fecharCaptura() }
    private var grava = false

    /**
     * Quando o usuario tocou pela ultima vez.
     *
     * Serve para medir a pausa real entre um toque e o seguinte e gravar essa
     * pausa como espera do passo. Sem isso todos os passos saiam com espera 0 e
     * a reproducao atropelava as telas: a Shopee ainda estava animando quando o
     * toque seguinte chegava, e o clique caia no vazio.
     */
    private var ultimoToque = 0L

    /**
     * Pausa minima entre passos, em milissegundos.
     *
     * Mesmo que o usuario clique rapido (dois toques em 300 ms), a tela precisa
     * de um tempo minimo para reagir. 1,2 s e o menor valor que se mostrou
     * seguro nas telas da Shopee.
     */
    private val pausaMinimaMs = 1_200L

    /** Teto da espera: mais que isso vira demora inutil na publicacao. */
    private val pausaMaximaMs = 20_000L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        if (grava) return START_NOT_STICKY
        val pacote = i?.getStringExtra("pacote").orEmpty()
        val nome = i?.getStringExtra("nome").orEmpty()
        val acess = ShopeeAutoPosterService.instancia
        if (!Settings.canDrawOverlays(this) || pacote.isBlank() || nome.isBlank() ||
            acess == null || !acess.iniciarGravacao(pacote)) {
            FilaLocal.notificar(this, "Ative a janela flutuante e o serviço de acessibilidade para gravar.")
            stopSelf()
            return START_NOT_STICKY
        }
        grava = true
        // Zera o relogio da pausa: o primeiro toque sempre leva a pausa minima,
        // nunca a distancia desde a ultima gravacao.
        ultimoToque = 0L
        try {
            val controle = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(Button(context).apply {
                    text = "Salvar macro"
                    setOnClickListener {
                        val passos = acess.terminarGravacao()
                        grava = false
                        removerBarra()
                        escopo.launch {
                            try {
                                check(passos.isNotEmpty()) { "Nenhum toque foi registrado no app escolhido." }
                                FabricaDb.obter(this@MacroRecorderOverlayService).salvarMacro(Macro(nome = nome, pacote = pacote), passos)
                                FilaLocal.notificar(this@MacroRecorderOverlayService, "Macro salva com ${passos.size} passos.")
                            } catch (e: Exception) {
                                FilaLocal.notificar(this@MacroRecorderOverlayService, e.message ?: "Falha ao salvar a macro.")
                            } finally { stopSelf() }
                        }
                    }
                })
                addView(Button(context).apply {
                    text = "Próximo gesto"
                    setOnClickListener { capturarGesto(acess, pacote) }
                })
                addView(Button(context).apply {
                    text = "Cancelar"
                    setOnClickListener { stopSelf() }
                })
            }
            val params = WindowManager.LayoutParams(WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply {
                gravity = Gravity.TOP or Gravity.END
                y = 90
            }
            getSystemService(WindowManager::class.java).addView(controle, params)
            barra = controle
            acess.abrirAplicativo(pacote)
        } catch (e: Exception) {
            FilaLocal.notificar(this, e.message ?: "Falha ao abrir o app da macro.")
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun capturarGesto(acess: ShopeeAutoPosterService, pacote: String) {
        if (captura != null || acess.raizAlvo(pacote) == null) return
        val tela = acess.tamanhoTela()
        var x = 0f
        var y = 0f
        val view = View(this).apply {
            setBackgroundColor(0x220083D0)
            contentDescription = "Capture um toque ou arraste no aplicativo escolhido"
            setOnTouchListener { v, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { x = e.rawX; y = e.rawY }
                    MotionEvent.ACTION_UP -> {
                        val x2 = e.rawX
                        val y2 = e.rawY
                        val moveu = hypot(x2 - x, y2 - y) > 16f
                        val tempo = (e.eventTime - e.downTime)
                        // Pausa entre este toque e o anterior: e o tempo que o
                        // usuario deu para a tela responder. Vira a espera do
                        // passo para a reproducao respeitar o mesmo compasso.
                        val agora = SystemClock.elapsedRealtime()
                        val pausa = if (ultimoToque == 0L) pausaMinimaMs
                        else (agora - ultimoToque).coerceIn(pausaMinimaMs, pausaMaximaMs)
                        ultimoToque = agora
                        fecharCaptura()
                        if (moveu) acess.registrarGesto(PassoMacro(tipo = TipoPasso.SWIPE.name,
                            x = x / tela.x, y = y / tela.y, x2 = x2 / tela.x, y2 = y2 / tela.y,
                            duracaoMs = tempo.coerceIn(100, 3000), esperaMs = pausa))
                        else {
                            v.performClick()
                            acess.registrarGesto(PassoMacro(tipo = TipoPasso.CLICK_COORD.name,
                                x = x / tela.x, y = y / tela.y, duracaoMs = tempo.coerceIn(35, 900),
                                esperaMs = pausa))
                        }
                    }
                    MotionEvent.ACTION_CANCEL -> fecharCaptura()
                }
                true
            }
        }
        val lp = WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT)
        getSystemService(WindowManager::class.java).addView(view, lp)
        captura = view
        principal.postDelayed(expirarCaptura, 12_000)
    }

    private fun fecharCaptura() {
        principal.removeCallbacks(expirarCaptura)
        captura?.let { getSystemService(WindowManager::class.java).removeView(it) }
        captura = null
    }

    private fun removerBarra() {
        barra?.let { getSystemService(WindowManager::class.java).removeView(it) }
        barra = null
    }

    override fun onDestroy() {
        if (grava) ShopeeAutoPosterService.instancia?.terminarGravacao()
        fecharCaptura()
        removerBarra()
        escopo.cancel()
        super.onDestroy()
    }
}
