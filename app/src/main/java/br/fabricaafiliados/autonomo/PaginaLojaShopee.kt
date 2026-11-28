package br.fabricaafiliados.autonomo

/** Reconhece a vitrine da loja, inclusive quando o menu de três pontos está aberto. */
internal object PaginaLojaShopee {
    data class Pagina(val titulo: String, val compartilhar: CandidatoNo?, val menu: CandidatoNo?)

    fun ehCompartilhar(no: CandidatoNo): Boolean = listOf(no.texto, no.contentDesc).any {
        it.trim().lowercase(java.util.Locale.ROOT) in setOf("compartilhar", "compartilhar loja", "share", "share shop")
    }

    fun identificar(nos: List<CandidatoNo>, largura: Int): Pagina? {
        if (largura <= 0 || PaginaProdutoShopee.identificar(nos, largura) != null) return null
        val visiveis = nos.filter { it.visible && it.enabled && it.caixa.valida }
        val nome = visiveis.firstOrNull {
            it.resourceId.substringAfterLast('/') == "labelShopPageShopName" && it.texto.isNotBlank()
        }
        val contextoLoja = visiveis.any {
            it.resourceId.substringAfterLast('/') == "sectionShopHeaderView" ||
                it.contentDesc in setOf("shop_page_header_search_bar", "shop_page_shop_tab", "shop_page_product_tab", "shop_page_category_tab")
        }
        val barraLoja = visiveis.any { it.contentDesc == "shop_page_header_search_bar" }
        val abasLoja = visiveis.map { it.contentDesc }
            .filter { it in setOf("shop_page_shop_tab", "shop_page_product_tab", "shop_page_category_tab") }.distinct().size
        // Ao rolar a vitrine, nome e busca podem sumir; as abas específicas da loja continuam fixas.
        if (!contextoLoja || (nome == null && !(barraLoja && abasLoja > 0 || abasLoja >= 2))) return null
        val compartilhar = visiveis.firstOrNull(::ehCompartilhar)
        val areaMenu = visiveis.firstOrNull { it.resourceId.substringAfterLast('/') == "buttonActionBarRight" }
        val menu = visiveis.firstOrNull {
            it.clickable && it.resourceId.substringAfterLast('/') == "buttonActionBarIcon" &&
                it.caixa.left > largura / 2 && areaMenu?.caixa?.contem(it.caixa.centerX.toFloat(), it.caixa.centerY.toFloat()) == true
        }
        return Pagina(nome?.texto?.replace('\u00a0', ' ')?.trim() ?: "Loja na Shopee", compartilhar, menu)
    }
}

/** Contexto da página decide o destino mesmo quando a Shopee copia um encurtador opaco. */
internal object PaginaBolhaShopee {
    enum class Tipo { PRODUTO, LOJA }
    data class Pagina(val tipo: Tipo, val titulo: String, val compartilhar: CandidatoNo?, val menu: CandidatoNo? = null)
    const val EXTRA_BUSCAR_LOJA_DIRETO = "buscar_loja_direto"

    fun identificar(nos: List<CandidatoNo>, largura: Int): Pagina? {
        PaginaProdutoShopee.identificar(nos, largura)?.let {
            return Pagina(Tipo.PRODUTO, it.titulo, it.compartilhar)
        }
        return PaginaLojaShopee.identificar(nos, largura)?.let { Pagina(Tipo.LOJA, it.titulo, it.compartilhar, it.menu) }
    }

    fun validarLink(tipo: Tipo, link: okhttp3.HttpUrl) {
        require(LinkShopee.anuncio(link)) { "A Shopee não copiou um link válido." }
        when (tipo) {
            Tipo.LOJA -> require(LinkShopee.ids(link) == null) { "A Shopee copiou um link de produto. Abra a loja e toque novamente." }
            Tipo.PRODUTO -> require(!LinkShopee.ehLinkLoja(link)) { "A Shopee copiou um link de loja. Abra o produto e toque novamente." }
        }
    }
}
