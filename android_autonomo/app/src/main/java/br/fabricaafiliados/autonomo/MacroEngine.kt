package br.fabricaafiliados.autonomo

import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.math.roundToInt

internal class MacroEngine(private val svc: ShopeeAutoPosterService) {
    suspend fun reproduzir(macro: Macro, passos: List<PassoMacro>, variaveis: Map<String, String> = emptyMap()) {
        require(passos.isNotEmpty() && passos.size <= 100)
        require(macro.pacote != svc.packageName) { "Escolha outro aplicativo para a macro." }
        svc.abrirAplicativo(macro.pacote)
        esperarJanela(macro.pacote)
        for ((i, p) in passos.withIndex()) {
            coroutineContext.ensureActive()
            try {
                executar(macro.pacote, p, variaveis)
            } catch (e: IllegalStateException) {
                throw IllegalStateException("Passo ${i + 1}: ${e.message}", e)
            }
            delay(p.esperaMs.coerceIn(0, 120_000))
        }
    }

    suspend fun executar(pacote: String, p: PassoMacro, vars: Map<String, String> = emptyMap()) {
        val tipo = TipoPasso.valueOf(p.tipo)
        if (tipo == TipoPasso.DELAY) { delay(p.duracaoMs.coerceIn(0, 120_000)); return }
        esperarJanela(pacote)
        val seletor = substituir(p.seletor, vars)
        val texto = substituir(p.texto, vars)
        when (tipo) {
            TipoPasso.CLICK_COORD -> gesto(pacote, p.x, p.y, p.x, p.y, p.duracaoMs.coerceIn(35, 900))
            TipoPasso.SWIPE -> gesto(pacote, p.x, p.y, p.x2, p.y2, p.duracaoMs.coerceIn(100, 3000))
            TipoPasso.CLICK_NODE_TEXT, TipoPasso.CLICK_NODE_ID -> {
                val n = esperarNo(pacote) {
                    if (tipo == TipoPasso.CLICK_NODE_ID) it.viewIdResourceName == seletor
                    else it.text?.toString() == seletor || it.contentDescription?.toString() == seletor
                }
                check(tocarNo(pacote, n)) { "O elemento não aceitou toque." }
            }
            TipoPasso.TYPE_TEXT -> {
                val n = esperarNo(pacote) {
                    it.isEditable && !it.isPassword && (seletor.isBlank() && it.isFocused ||
                        seletor.isNotBlank() && (it.viewIdResourceName == seletor || it.hintText?.toString() == seletor))
                }
                check(n.refresh() && svc.raizAlvo(pacote)?.windowId == n.windowId)
                val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, texto) }
                check(n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) { "O campo não aceitou o texto." }
            }
            TipoPasso.DELAY -> Unit
        }
    }

    suspend fun esperarJanela(pacote: String) = withTimeout(12_000) {
        while (svc.raizAlvo(pacote) == null) {
            check(svc.telaLivre()) { "Desbloqueie o Android para executar a macro." }
            delay(220)
        }
    }

    suspend fun esperarNo(pacote: String, filtro: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo = withTimeout(12_000) {
        while (true) {
            val encontrados = nos(pacote).filter { it.isVisibleToUser && it.isEnabled && filtro(it) }
            check(encontrados.size <= 1) { "Há mais de um elemento correspondente." }
            encontrados.singleOrNull()?.let { return@withTimeout it }
            delay(250)
        }
        error("Elemento ausente.")
    }

    fun nos(pacote: String): List<AccessibilityNodeInfo> {
        val raiz = svc.raizAlvo(pacote) ?: return emptyList()
        val fila = ArrayDeque<AccessibilityNodeInfo>()
        fila.add(raiz)
        return buildList {
            while (fila.isNotEmpty() && size < 3500) {
                val n = fila.removeFirst()
                add(n)
                for (i in 0 until n.childCount) n.getChild(i)?.let(fila::addLast)
            }
        }
    }

    suspend fun tocarNo(pacote: String, n: AccessibilityNodeInfo): Boolean {
        if (!n.refresh() || !n.isVisibleToUser || svc.raizAlvo(pacote)?.windowId != n.windowId) return false
        var atual: AccessibilityNodeInfo? = n
        repeat(5) {
            val alvo = atual ?: return@repeat
            if (alvo.isClickable && alvo.isEnabled && alvo.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            atual = alvo.parent
        }
        val r = Rect().apply(n::getBoundsInScreen)
        val tela = svc.tamanhoTela()
        if (!r.intersect(0, 0, tela.x, tela.y)) return false
        return gesto(pacote, r.exactCenterX() / tela.x, r.exactCenterY() / tela.y,
            r.exactCenterX() / tela.x, r.exactCenterY() / tela.y, 85)
    }

    private suspend fun gesto(pacote: String, x: Float, y: Float, x2: Float, y2: Float, ms: Long): Boolean {
        require(listOf(x, y, x2, y2).all { it in 0f..1f }) { "Coordenadas fora da tela." }
        check(svc.raizAlvo(pacote) != null) { "O aplicativo alvo saiu do primeiro plano." }
        val tela = svc.tamanhoTela()
        fun escalar(v: Float, limite: Int) = (v * (limite - 1)).roundToInt().toFloat()
        val path = Path().apply {
            moveTo(escalar(x, tela.x), escalar(y, tela.y))
            if (x != x2 || y != y2) lineTo(escalar(x2, tela.x), escalar(y2, tela.y))
        }
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, ms)).build()
        val ok = withTimeout(ms + 3000) {
            suspendCancellableCoroutine { c ->
                val callback = object : android.accessibilityservice.AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (c.isActive) c.resume(true)
                    }
                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (c.isActive) c.resume(false)
                    }
                }
                if (!svc.dispatchGesture(g, callback, null) && c.isActive) c.resume(false)
            }
        }
        check(ok) { "O Android cancelou o gesto." }
        return true
    }

    private fun substituir(s: String, vars: Map<String, String>): String =
        Regex("""\{[A-Z_]+}""").replace(s) { vars[it.value] ?: it.value }
}
