package br.fabricaafiliados.autonomo

/** IDs observados na página real do produto, antes e depois da curtida. */
internal object CurtidaProduto {
    fun ehControle(n: CandidatoNo): Boolean = n.visible && n.enabled && (
        n.resourceId.substringAfterLast('/') in setOf("buttonItemLike", "buttonItemLiked") ||
            n.contentDesc.lowercase() in setOf("curtir produto", "descurtir produto", "adicionar aos favoritos", "remover dos favoritos"))
    fun jaCurtido(n: CandidatoNo): Boolean = n.checked || n.selected ||
        n.resourceId.substringAfterLast('/') == "buttonItemLiked" ||
        n.contentDesc.lowercase() in setOf("descurtir produto", "remover dos favoritos")

    fun paginaConfirmada(nos: List<CandidatoNo>, titulo: String): Boolean = nos.any {
        it.visible && it.resourceId.substringAfterLast('/') == "labelProductPageProductName" &&
            RegrasUgc.validarProdutoNoTexto(it.texto, titulo).valido
    }

    /** O layout internacional muda de altura enquanto preço/impostos carregam. */
    fun controleEstavel(anterior: CandidatoNo, atual: CandidatoNo): Boolean =
        ehControle(anterior) && ehControle(atual) && anterior.resourceId == atual.resourceId &&
            anterior.caixa == atual.caixa && jaCurtido(anterior) == jaCurtido(atual)
}
