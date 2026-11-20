package br.fabricaafiliados.autonomo

internal object EnvioGemini {
    fun localizar(nos: List<CandidatoNo>): CandidatoNo? {
        val candidatos = nos.filter { c -> c.visible && c.enabled && c.caixa.valida &&
            (c.resourceId == "com.google.android.googlequicksearchbox:id/assistant_robin_input_send_button_compose" ||
                listOf("Enviar", "Enviar mensagem", "Send").any { c.contentDesc.equals(it, true) }) }
        // Compose pode expor o rótulo Send como não clicável dentro do container de envio.
        // Só são equivalentes nós sobrepostos; dois botões separados exigem intervenção.
        check(candidatos.none { a -> candidatos.any { b ->
            maxOf(a.caixa.left, b.caixa.left) >= minOf(a.caixa.right, b.caixa.right) ||
                maxOf(a.caixa.top, b.caixa.top) >= minOf(a.caixa.bottom, b.caixa.bottom)
        } }) { "Botão Enviar ambíguo no Gemini. Nenhum pedido foi enviado." }
        return candidatos.minByOrNull { it.caixa.area }
    }
}
