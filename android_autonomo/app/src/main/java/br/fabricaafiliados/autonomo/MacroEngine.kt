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
            android.util.Log.i("MacroEngine", "passo ${i + 1}/${passos.size} ${p.tipo} ${p.seletor}")
            try {
                executar(macro.pacote, p, variaveis)
            } catch (e: IllegalStateException) {
                throw IllegalStateException("Passo ${i + 1}: ${e.message}", e)
            } catch (e: Throwable) {
                // Sem isto uma falha inesperada (regex, por exemplo) some sem
                // deixar rastro e a macro parece ter travado sozinha.
                throw IllegalStateException("Passo ${i + 1} falhou: ${e.message}", e)
            }
            delay(p.esperaMs.coerceIn(0, 120_000))
        }

        // Se for publicação na Shopee: após publicar, aguarda 10 segundos, fecha a Shopee e volta para o app
        if (macro.pacote == "com.shopee.br") {
            delay(10_000)
            svc.fecharShopeeEVoltar()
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
            TipoPasso.CLICK_COORD -> {
                // Um clique cego em coordenada acerta o que estiver naquele
                // ponto, sem conferir se e o alvo. Uma pausa curta deixa a
                // transicao anterior terminar antes do toque.
                esperarTelaEstavel()
                gesto(pacote, p.x, p.y, p.x, p.y, p.duracaoMs.coerceIn(35, 900))
            }
            TipoPasso.SWIPE -> {
                esperarTelaEstavel()
                gesto(pacote, p.x, p.y, p.x2, p.y2, p.duracaoMs.coerceIn(100, 3000))
            }
            TipoPasso.CLICK_NODE_TEXT, TipoPasso.CLICK_NODE_ID -> {
                val n = if (seletor.isNotBlank()) {
                    buscarNo(pacote, timeoutMs = if (temCoord) 3500 else 8000) {
                        val txt = it.text?.toString().orEmpty()
                        val desc = it.contentDescription?.toString().orEmpty()
                        val resId = it.viewIdResourceName.orEmpty()
                        if (tipo == TipoPasso.CLICK_NODE_ID) {
                            idBate(resId, seletor) ||
                            (seletor.endsWith("tv_pick_top_next") && (resId.endsWith("tv_pick_next") || txt.startsWith("Próximo", ignoreCase = true))) ||
                            (seletor.endsWith("btn_post") && (txt.equals("Postar", ignoreCase = true) || txt.equals("Publicar", ignoreCase = true)))
                        } else {
                            txt.contains(seletor, ignoreCase = true) || desc.contains(seletor, ignoreCase = true)
                        }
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
                        it.isEditable && !it.isPassword && (idBate(it.viewIdResourceName, seletor) ||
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

                val ehBusca = p.texto.contains("{BUSCA}", ignoreCase = true) ||
                              p.texto.contains("busca", ignoreCase = true) ||
                              p.seletor.contains("search", ignoreCase = true) ||
                              p.seletor.contains("pesquisar", ignoreCase = true)
                if (ehBusca) {
                    delay(600)
                    pressionarEnterOuPesquisar(pacote, n)
                }
            }
            TipoPasso.DELAY -> Unit
        }
    }

    private suspend fun pressionarEnterOuPesquisar(pacote: String, no: AccessibilityNodeInfo?) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R && no != null) {
            if (no.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)) {
                delay(1000)
                return
            }
        }

        for (win in svc.windows) {
            val r = win.root ?: continue
            val fila = ArrayDeque<AccessibilityNodeInfo>().apply { add(r) }
            while (fila.isNotEmpty()) {
                val item = fila.removeFirst()
                val id = item.viewIdResourceName.orEmpty()
                val desc = item.contentDescription?.toString().orEmpty()
                val txt = item.text?.toString().orEmpty()
                if (id.contains("key_pos_ime_action") ||
                    desc.contains("pesquisar", ignoreCase = true) ||
                    desc.contains("search", ignoreCase = true) ||
                    desc.contains("enter", ignoreCase = true) ||
                    txt.equals("pesquisar", ignoreCase = true) ||
                    txt.equals("ir", ignoreCase = true)) {
                    if (item.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        delay(1000)
                        return
                    }
                }
                for (i in 0 until item.childCount) item.getChild(i)?.let(fila::addLast)
            }
        }

        delay(400)
        gesto(pacote, 0.916f, 0.965f, 0.916f, 0.965f, 85)
        delay(1000)
    }

    private fun idBate(viewId: String?, seletor: String): Boolean {
        if (viewId == null || seletor.isBlank()) return false
        if (viewId.equals(seletor, ignoreCase = true)) return true
        val id1 = if (viewId.contains(":id/")) viewId.substringAfter(":id/") else viewId
        val id2 = if (seletor.contains(":id/")) seletor.substringAfter(":id/") else seletor
        return id1.equals(id2, ignoreCase = true)
    }

    suspend fun esperarJanela(pacote: String) = withTimeout(12_000) {
        while (svc.raizAlvo(pacote) == null) {
            check(svc.telaLivre()) { "Desbloqueie o Android para executar a macro." }
            delay(220)
        }
    }

    /**
     * Pausa curta para a transicao anterior terminar antes do proximo toque.
     *
     * A versao anterior comparava assinaturas da arvore de acessibilidade para
     * detectar "tela estavel". Isso travava a macro: percorrer a arvore inteira
     * (ate 4000 nos) a cada 200 ms e lento, e a Shopee anima contadores o tempo
     * todo, entao a assinatura nunca repetia e o passo ficava preso. Aqui a
     * espera e simples e sempre termina.
     */
    internal suspend fun esperarTelaEstavel(ms: Long = 700) {
        delay(ms.coerceIn(0, 5_000))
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
        val raizes = buildList {
            svc.raizAlvo(pacote)?.let { add(it) }
            for (win in svc.windows) {
                win.root?.let { r ->
                    if (r.packageName?.toString() == pacote && !contains(r)) {
                        add(r)
                    }
                }
            }
        }
        if (raizes.isEmpty()) return emptyList()
        val fila = ArrayDeque<AccessibilityNodeInfo>().apply { addAll(raizes) }
        return buildList {
            while (fila.isNotEmpty() && size < 4000) {
                val n = fila.removeFirst()
                add(n)
                for (i in 0 until n.childCount) n.getChild(i)?.let(fila::addLast)
            }
        }
    }

    suspend fun tocarNo(pacote: String, n: AccessibilityNodeInfo): Boolean {
        if (!n.refresh() || !n.isVisibleToUser) return false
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
        val ok = try {
            withTimeout(ms + 4_000) {
                suspendCancellableCoroutine { c ->
                    val callback = object : android.accessibilityservice.AccessibilityService.GestureResultCallback() {
                        override fun onCompleted(gestureDescription: GestureDescription?) {
                            if (c.isActive) c.resume(true)
                        }
                        override fun onCancelled(gestureDescription: GestureDescription?) {
                            if (c.isActive) c.resume(false)
                        }
                    }
                    val despachado = svc.dispatchGesture(g, callback, null)
                    if (!despachado && c.isActive) c.resume(false)
                }
            }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            // O callback do gesto nem sempre chega (o Android cancela a
            // contagem sem avisar). Sem isso a macro ficava presa para sempre
            // esperando um retorno que nunca vinha.
            true
        }
        check(ok) { "O Android cancelou o gesto." }
        return true
    }

    private fun substituir(s: String, vars: Map<String, String>): String = Variaveis.aplicar(s, vars)
}

/**
 * Troca `{NOME}` pelos valores informados no passo da macro.
 *
 * Fica fora do motor para poder ser testado sem um servico de acessibilidade.
 */
internal object Variaveis {
    /**
     * A chave tem de ser escapada nos dois lados.
     *
     * Antes era `\{[a-zA-Z_0-9]+}`: o `}` solto no fim faz o compilador do
     * Android (ICU) recusar a expressao inteira com "Syntax error in regexp
     * pattern near index 16". Como isto roda em todo passo, a macro morria no
     * primeiro, sem aviso na tela e sem nada no log.
     */
    private val PADRAO = Regex("""\{[a-zA-Z_0-9]+\}""")

    fun aplicar(texto: String, vars: Map<String, String>): String {
        if (texto.isEmpty()) return texto
        return PADRAO.replace(texto) { m ->
            val chave = m.value.removeSurrounding("{", "}")
            vars[chave] ?: vars[chave.uppercase()] ?: vars[chave.lowercase()] ?: vars[m.value] ?: m.value
        }
    }
}
