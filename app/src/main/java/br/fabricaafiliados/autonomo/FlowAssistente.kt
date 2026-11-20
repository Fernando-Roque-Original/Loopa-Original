package br.fabricaafiliados.autonomo

import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.delay

/** Preenche o prompt; a referência e a geração são conferidas na interface do Google. */
internal object FlowAssistente {
    suspend fun preencher(svc: ShopeeAutoPosterService, prompt: String) {
        val pacote = FlowRepositorio.PACOTE_GOOGLE
        delay(650)
        val engine = MacroEngine(svc)
        suspend fun encontrar(timeout: Long = 6_000, condicao: (CandidatoNo) -> Boolean): AccessibilityNodeInfo? {
            val prazo = System.currentTimeMillis() + timeout
            do {
                val (nos, mapa) = svc.coletarCandidatosComMapa(pacote)
                nos.firstOrNull { it.visible && condicao(it) }?.let { return mapa[it.indice] }
                delay(200)
            } while (System.currentTimeMillis() < prazo)
            return null
        }
        val editavel = encontrar(800) { it.editable }
        if (editavel == null) {
            encontrar(800) { it.clickable && it.contentDesc == "Novo" }?.let {
                check(engine.tocarNo(pacote, it)); delay(1_000)
            }
            val criar = encontrar { it.clickable && it.contentDesc == "Criar" }
                ?: error("Abra um projeto no Google Flow e cole o prompt copiado.")
            check(engine.tocarNo(pacote, criar)); delay(400)
        }
        val video = encontrar { it.resourceId == "creation_mode_video" && it.clickable }
            ?: error("Selecione Vídeo no Flow e cole o prompt copiado.")
        check(engine.tocarNo(pacote, video)); delay(300)
        val campo = encontrar { it.editable } ?: error("Campo de prompt do Flow indisponível.")
        val dados = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, prompt) }
        check(campo.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, dados)) { "Cole o prompt no campo do Flow." }
        delay(250)
        val (nos, _) = svc.coletarCandidatosComMapa(pacote)
        check(nos.any { it.editable && it.texto.contains(prompt.take(80)) }) { "O Flow não confirmou o preenchimento; cole o prompt copiado." }
        FabricaLog.i("Flow", "Prompt da cena preenchido no modo Vídeo. Aguarda referência e geração pelo operador.")
    }
}
