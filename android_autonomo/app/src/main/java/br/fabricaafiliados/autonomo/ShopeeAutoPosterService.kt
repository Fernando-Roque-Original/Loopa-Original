package br.fabricaafiliados.autonomo

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Intent
import android.graphics.Point
import android.graphics.Rect
import android.os.PowerManager
import android.os.SystemClock
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs

class ShopeeAutoPosterService : AccessibilityService() {
    private val escopo = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private var tarefa: Job? = null
    private var gravando: Gravação? = null

    override fun onServiceConnected() { instancia = this }
    /**
     * O Android chama isto em situacoes rotineiras, nao so quando o servico
     * morre. Antes a tarefa era cancelada aqui, o que matava a macro no meio de
     * um delay sem registrar nada: o sintoma era a macro simplesmente parar no
     * primeiro passo. Quem encerra o trabalho e onDestroy, que e definitivo.
     */
    override fun onInterrupt() {
        android.util.Log.w("ShopeeAutoPoster", "onInterrupt recebido (macro segue ativa=${tarefa?.isActive})")
    }

    override fun onDestroy() {
        if (instancia === this) instancia = null
        gravando = null
        escopo.cancel()
        super.onDestroy()
    }

    internal fun telaLivre() = getSystemService(PowerManager::class.java).isInteractive &&
        !getSystemService(KeyguardManager::class.java).isKeyguardLocked

    internal fun raizAlvo(pacote: String): AccessibilityNodeInfo? {
        if (!telaLivre()) return null
        val root = rootInActiveWindow
        if (root != null && root.packageName?.toString() == pacote) return root
        return windows.firstNotNullOfOrNull { win ->
            win.root?.takeIf { it.packageName?.toString() == pacote }
        }
    }

    internal suspend fun fecharShopeeEVoltar() {
        performGlobalAction(GLOBAL_ACTION_HOME)
        kotlinx.coroutines.delay(600)
        val intent = Intent(this, PainelActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(intent)
    }

    internal fun tamanhoTela(): Point = Point().also {
        @Suppress("DEPRECATION")
        getSystemService(WindowManager::class.java).defaultDisplay.getRealSize(it)
    }

    internal fun abrirAplicativo(pacote: String) {
        check(telaLivre()) { "Desbloqueie o aparelho." }
        val i = packageManager.getLaunchIntentForPackage(pacote) ?: error("O aplicativo alvo não tem uma tela inicial disponível.")
        startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    @Volatile private var sucessoObservado: Boolean = false

    internal fun executarMacro(id: Long, vars: Map<String, String> = emptyMap()): Boolean =
        executarMacro(id, vars, null)

    /**
     * Executa a macro de publicacao e reporta o desfecho.
     *
     * [aoTerminar] recebe `Result.success(true)` se a Shopee confirmou o rascunho
     * ou publicacao via notificacao observada na tela (paridade com o desktop).
     */
    internal fun executarMacro(id: Long, vars: Map<String, String>,
                               aoTerminar: ((Result<Boolean>) -> Unit)?): Boolean {
        if (tarefa?.isActive == true || gravando != null) return false
        sucessoObservado = false
        tarefa = escopo.launch {
            val desfecho: Result<Boolean> = try {
                val dao = FabricaDb.obter(this@ShopeeAutoPosterService).dao()
                val macro = dao.macro(id) ?: error("Macro não encontrada.")
                MacroEngine(this@ShopeeAutoPosterService).reproduzir(macro, dao.passos(id), vars)
                FilaLocal.notificar(this@ShopeeAutoPosterService, "Macro concluída: ${macro.nome}.")
                Result.success(sucessoObservado)
            } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                val m = "O elemento ou a tela esperada não apareceu."
                FilaLocal.notificar(this@ShopeeAutoPosterService, m)
                Result.failure(IllegalStateException(m, e))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                FilaLocal.notificar(this@ShopeeAutoPosterService, e.message ?: "A macro foi interrompida.")
                Result.failure(e)
            }
            if (aoTerminar != null) withContext(Dispatchers.Main.immediate) { aoTerminar(desfecho) }
        }
        return true
    }

    internal fun testarPasso(pacote: String, passo: PassoMacro): Boolean {
        if (tarefa?.isActive == true || gravando != null) return false
        tarefa = escopo.launch {
            try {
                abrirAplicativo(pacote)
                MacroEngine(this@ShopeeAutoPosterService).executar(pacote, passo)
                FilaLocal.notificar(this@ShopeeAutoPosterService, "Passo executado.")
            } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                FilaLocal.notificar(this@ShopeeAutoPosterService, "O elemento ou a tela esperada não apareceu.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                FilaLocal.notificar(this@ShopeeAutoPosterService, e.message ?: "O passo foi interrompido.")
            }
        }
        return true
    }

    internal fun iniciarGravacao(pacote: String): Boolean {
        if (gravando != null || tarefa?.isActive == true || pacote == packageName || !telaLivre()) return false
        gravando = Gravação(pacote)
        return true
    }

    internal fun terminarGravacao(): List<PassoMacro> = (gravando?.passos?.toList() ?: emptyList()).also { gravando = null }

    override fun onAccessibilityEvent(evento: AccessibilityEvent) {
        if (evento.packageName?.toString() == "com.shopee.br") {
            if (evento.eventType == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED) {
                for (t in evento.text) {
                    val str = t.toString().lowercase()
                    if (str.contains("rascunho") || str.contains("salvo") ||
                        str.contains("publicado") || str.contains("postado") ||
                        str.contains("sucesso")) {
                        sucessoObservado = true
                    }
                }
            }
        }
        val g = gravando ?: return
        if (evento.packageName?.toString() != g.pacote || g.passos.size >= 100 || raizAlvo(g.pacote) == null) return
        val n = evento.source ?: return
        val agora = SystemClock.elapsedRealtime()
        if (agora < g.ignorarAte) return
        val tela = tamanhoTela()
        val r = Rect().apply(n::getBoundsInScreen)
        if (!r.intersect(0, 0, tela.x, tela.y) || n.isPassword) return
        val passo = when (evento.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                val id = n.viewIdResourceName
                val texto = n.text?.toString()?.take(180)?.takeIf { !n.isEditable && it.isNotBlank() }
                    ?: n.contentDescription?.toString()?.take(180)?.takeIf(String::isNotBlank)
                when {
                    !id.isNullOrBlank() -> PassoMacro(tipo = TipoPasso.CLICK_NODE_ID.name, seletor = id)
                    texto != null -> PassoMacro(tipo = TipoPasso.CLICK_NODE_TEXT.name, seletor = texto)
                    else -> PassoMacro(tipo = TipoPasso.CLICK_COORD.name, x = r.exactCenterX() / tela.x,
                        y = r.exactCenterY() / tela.y, duracaoMs = 85)
                }
            }
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                val dy = evento.scrollDeltaY
                if (abs(dy.toLong()) < 8 || agora - g.ultimaRolagem < 550) return
                g.ultimaRolagem = agora
                val cima = (r.top + r.height() * .25f) / tela.y
                val baixo = (r.top + r.height() * .75f) / tela.y
                val x = r.exactCenterX() / tela.x
                PassoMacro(tipo = TipoPasso.SWIPE.name, x = x, x2 = x, y = if (dy > 0) baixo else cima,
                    y2 = if (dy > 0) cima else baixo)
            }
            else -> return
        }
        registrar(g, passo, agora)
    }

    internal fun registrarGesto(passo: PassoMacro) {
        val g = gravando ?: return
        if (g.passos.size >= 100 || raizAlvo(g.pacote) == null) return
        escopo.launch {
            val agora = SystemClock.elapsedRealtime()
            g.ignorarAte = agora + passo.duracaoMs + 600
            try {
                MacroEngine(this@ShopeeAutoPosterService).executar(g.pacote, passo)
                if (gravando === g) registrar(g, passo, agora)
            } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                FilaLocal.notificar(this@ShopeeAutoPosterService, "O gesto não encontrou o app selecionado.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                FilaLocal.notificar(this@ShopeeAutoPosterService, "O Android não executou o gesto.")
            }
        }
    }

    private fun registrar(g: Gravação, passo: PassoMacro, agora: Long) {
        if (g.passos.isNotEmpty()) {
            val pausa = (agora - g.anterior - g.passos.last().duracaoMs).coerceIn(0, 120_000)
            g.passos[g.passos.lastIndex] = g.passos.last().copy(esperaMs = pausa)
        }
        g.passos.add(passo)
        g.anterior = agora
    }

    private class Gravação(val pacote: String, val passos: MutableList<PassoMacro> = mutableListOf(),
                           var anterior: Long = 0, var ultimaRolagem: Long = 0, var ignorarAte: Long = 0)

    companion object {
        @Volatile internal var instancia: ShopeeAutoPosterService? = null
            private set
    }
}
