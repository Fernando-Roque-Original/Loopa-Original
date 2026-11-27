package br.fabricaafiliados.autonomo

/**
 * Reconhece, pela árvore de acessibilidade, as duas páginas de produto da
 * Shopee de onde a bolha "+ Loopa" pega o link:
 *
 * - página normal do anúncio (título `labelProductPageProductName`);
 * - página de oferta da área de Criadores/Afiliados (botão
 *   "Compartilhe para Ganhar"), cujo link copiado já sai com a comissão.
 */
internal object PaginaProdutoShopee {
    enum class Tipo { NORMAL, AFILIADO }

    data class Pagina(val tipo: Tipo, val titulo: String, val compartilhar: CandidatoNo?)

    private val rotulosAfiliado = listOf(
        "compartilhe", "aprenda com", "afiliados promoveram", "imagens", "variações", "vendido", "comissão",
    )

    fun identificar(nos: List<CandidatoNo>, largura: Int): Pagina? {
        val visiveis = nos.filter { it.visible }
        visiveis.firstOrNull { it.resourceId.substringAfterLast('/') == "labelProductPageProductName" }?.let { nome ->
            return Pagina(Tipo.NORMAL, nome.texto, RankingNoturno.compartilharAnuncio(nos, largura))
        }
        val ehAfiliado = nos.any {
            it.resourceId.endsWith("AN_ProductOfferDetail_NavbarShadowPng_Img") ||
                it.texto.equals("Compartilhe para Ganhar", true)
        }
        if (!ehAfiliado) return null
        val titulo = visiveis.firstOrNull { no ->
            no.texto.length >= 20 && rotulosAfiliado.none { no.texto.contains(it, true) }
        }?.texto ?: return null
        val compartilhar = visiveis.firstOrNull { it.resourceId.endsWith("AN_FullScreenTitleBar_CircleShare_Img") }
            ?: visiveis.firstOrNull { it.texto.equals("Compartilhe para Ganhar", true) }
        return Pagina(Tipo.AFILIADO, titulo, compartilhar)
    }
}
