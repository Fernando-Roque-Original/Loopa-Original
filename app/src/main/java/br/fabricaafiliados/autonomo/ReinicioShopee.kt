package br.fabricaafiliados.autonomo

/** A decisão usa somente a janela ativa; nós de uma home encoberta não autorizam o passo 1. */
internal object ReinicioShopee {
    const val MAX_VOLTAS = 8
    enum class Acao { AGUARDAR, PRONTO, VOLTAR, RELANCAR, PRESERVAR, AMBIGUO }

    fun ancora(c: CandidatoNo): Boolean = c.visible && c.enabled && c.caixa.valida &&
        (c.texto.trim().equals("Live e Vídeo", true) ||
            c.contentDesc.trim().equals("Live e Vídeo", true) ||
            c.contentDesc == "tab_bar_button_video_and_live")

    fun decidir(pacoteAtivo: String?, nos: List<CandidatoNo>, voltas: Int, relancou: Boolean): Acao {
        if (pacoteAtivo != MacroPadraoShopee.PACOTE_SHOPEE) return Acao.AGUARDAR
        val visiveis = nos.filter { it.visible }
        // Confirmações e editores podem guardar trabalho do usuário. Nem Voltar nem CLEAR_TASK
        // devem tomar por ele a decisão de salvar ou descartar esse conteúdo.
        if (visiveis.any { c ->
            val texto = "${c.texto} ${c.contentDesc}".lowercase()
            c.className.endsWith("Dialog") || c.resourceId.endsWith("/et_caption") ||
                listOf("descartar", "salvar rascunho", "salvar como rascunho", "sair sem salvar",
                    "continuar editando", "discard", "save draft").any(texto::contains) ||
                c.resourceId in setOf("android:id/button1", "android:id/button2")
        }) return Acao.PRESERVAR
        val ancoras = visiveis.filter(::ancora)
        // Ícone e rótulo podem não se sobrepor, mas levam ao mesmo ancestral clicável.
        // Dois alvos acionáveis distintos nunca são desempatados pela posição calibrada.
        if (ancoras.size > 1 && ancoras.any { a -> ancoras.any { b ->
            if (a.indiceAcionavel != null && b.indiceAcionavel != null) a.indiceAcionavel != b.indiceAcionavel
            else maxOf(a.caixa.left, b.caixa.left) >= minOf(a.caixa.right, b.caixa.right) ||
                maxOf(a.caixa.top, b.caixa.top) >= minOf(a.caixa.bottom, b.caixa.bottom)
        } }) return Acao.AMBIGUO
        if (ancoras.isNotEmpty()) return Acao.PRONTO
        if (visiveis.none { it.enabled && it.caixa.valida && it.clickable &&
                (it.texto.isNotBlank() || it.contentDesc.isNotBlank() || it.resourceId.isNotBlank()) &&
                !it.texto.trim().equals("Shopee", true) &&
                !it.className.endsWith("ProgressBar") }) return Acao.AGUARDAR
        return if (voltas < MAX_VOLTAS) Acao.VOLTAR
            else if (!relancou) Acao.RELANCAR else Acao.AGUARDAR
    }
}
