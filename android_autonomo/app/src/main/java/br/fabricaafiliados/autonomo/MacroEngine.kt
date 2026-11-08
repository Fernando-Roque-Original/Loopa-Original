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
        val temCoord = p.x in 0.001f..0.999f && p.y in 0.001f..0.999f

        when (tipo) {
            TipoPasso.CLICK_COORD -> gesto(pacote, p.x, p.y, p.x, p.y, p.duracaoMs.coerceIn(35, 900))
            TipoPasso.SWIPE -> gesto(pacote, p.x, p.y, p.x2, p.y2, p.duracaoMs.coerceIn(100, 3000))
            TipoPasso.CLICK_NODE_TEXT, TipoPasso.CLICK_NODE_ID -> {
                val n = if (seletor.isNotBlank()) {
                    buscarNo(pacote, timeoutMs = if (temCoord) 3500 else 8000) {
                        if (tipo == TipoPasso.CLICK_NODE_ID) it.viewIdResourceName == seletor
                        else it.text?.toString()?.contains(seletor, ignoreCase = true) == true ||
                             it.contentDescription?.toString()?.contains(seletor, ignoreCase = true) == true
                    }
                } else null

                val tocou = n != null && tocarNo(pacote, n)
                if (!tocou) {
                    if (temCoord) {
                        gesto(pacote, p.x, p.y, p.x, p.y, p.duracaoMs.coerceIn(35, 900))
                    } else {
                        error("Elemento “$seletor” ausente na tela.")
                    }
                }
            }
            TipoPasso.TYPE_TEXT -> {
                var n = if (seletor.isNotBlank()) {
                    buscarNo(pacote, timeoutMs = if (temCoord) 2500 else 6000) {
                        it.isEditable && !it.isPassword && (it.viewIdResourceName == seletor ||
                            it.hintText?.toString()?.contains(seletor, ignoreCase = true) == true ||
                            it.text?.toString()?.contains(seletor, ignoreCase = true) == true)
                    }
                } else null

                if (n == null && temCoord) {
                    gesto(pacote, p.x, p.y, p.x, p.y, 85)
                    delay(400)
                    n = buscarNo(pacote, timeoutMs = 2500) { it.isEditable && !it.isPassword && it.isFocused }
                        ?: buscarNo(pacote, timeoutMs = 2000) { it.isEditable && !it.isPassword }
                }

                if (n != null) {
                    val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, texto) }
                    val ok = n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                    if (!ok && temCoord) {
                        val clip = svc.getSystemService(android.content.ClipboardManager::class.java)
                        clip?.setPrimaryClip(android.content.ClipData.newPlainText("texto", texto))
                        n.performAction(AccessibilityNodeInfo.ACTION_PASTE)
                    }
                } else if (temCoord) {
                    val clip = svc.getSystemService(android.content.ClipboardManager::class.java)
                    clip?.setPrimaryClip(android.content.ClipData.newPlainText("texto", texto))
                    gesto(pacote, p.x, p.y, p.x, p.y, 85)
                }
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

    suspend fun buscarNo(pacote: String, timeoutMs: Long = 6_000, filtro: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? =
        try {
            withTimeout(timeoutMs) {
                while (true) {
                    val encontrados = nos(pacote).filter { it.isVisibleToUser && it.isEnabled && filtro(it) }
                    if (encontrados.isNotEmpty()) return@withTimeout encontrados.first()
                    delay(200)
                }
                @Suppress("UNREACHABLE_CODE")
                null
            }
        } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
            null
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
        Regex("""\{[a-zA-Z_0-9]+}""").replace(s) { m ->
            val chave = m.value.removeSurrounding("{", "}")
            vars[chave] ?: vars[chave.uppercase()] ?: vars[chave.lowercase()] ?: vars[m.value] ?: m.value
        }
}
