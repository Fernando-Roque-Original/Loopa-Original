package br.fabricaafiliados.autonomo

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

internal object LinkShopee {
    private val urls = Regex("""https://[^\s<>"]+""", RegexOption.IGNORE_CASE)
    private val reItem = Regex("""(?:/product/|/opaanlp/|-i\.)(\d+)[/.](\d+)""")

    fun doTexto(texto: String): HttpUrl? = urls.findAll(texto.take(16_000))
        .mapNotNull { it.value.trimEnd(')', ']', '.', ',', ';', '!').toHttpUrlOrNull() }
        .firstOrNull(::anuncio)?.let { u ->
            val ids = ids(u)
            if (ids == null) u.newBuilder().fragment(null).build()
            else requireNotNull("https://shopee.com.br/product/${ids.first}/${ids.second}".toHttpUrlOrNull())
        }

    /**
     * Dominios curtos oficiais.
     *
     * `shope.ee` e o encurtador que a Shopee Brasil mais usa no
     * compartilhamento. Faltava na lista: `anuncio()` aceitava `shopee.ee` e
     * `shp.ee`, mas nao `shope.ee`, entao o link que o proprio
     * `RadarActivity` anuncia ("toque em Compartilhar") era descartado como
     * "Origem Shopee nula" e nada entrava na fila.
     * Os dois "e" de `shopee.ee` nao cobrem o dominio real.
     */
    private val DOMINIOS_CURTOS = setOf(
        "shope.ee", "shp.ee", "shopee.ee",
    )

    fun anuncio(u: HttpUrl): Boolean = urlHttps(u) &&
        (u.host == "shopee.com.br" || u.host.endsWith(".shopee.com.br") ||
         DOMINIOS_CURTOS.any { u.host == it || u.host.endsWith(".$it") })

    fun imagem(u: HttpUrl): Boolean = urlHttps(u) && (anuncio(u) || u.host.endsWith(".susercontent.com") ||
        u.host.endsWith(".shopeemobile.com"))

    private fun urlHttps(u: HttpUrl) = u.isHttps && u.port == 443 && u.username.isEmpty() && u.password.isEmpty()

    fun ids(u: HttpUrl): Pair<String, String>? =
        ids(u, 0)

    private fun ids(u: HttpUrl, profundidade: Int): Pair<String, String>? {
        if (!anuncio(u) || profundidade > 4) return null
        reItem.find(u.encodedPath)?.let { return it.groupValues[1] to it.groupValues[2] }
        val loja = u.queryParameter("shopid") ?: u.queryParameter("shop_id")
        val item = u.queryParameter("itemid") ?: u.queryParameter("item_id")
        if (loja?.matches(Regex("[1-9][0-9]*")) == true && item?.matches(Regex("[1-9][0-9]*")) == true)
            return loja to item
        for (chave in listOf("url", "redirect", "redirect_url", "deep_link_value", "af_web_dp")) {
            val interna = u.queryParameter(chave)?.toHttpUrlOrNull() ?: continue
            ids(interna, profundidade + 1)?.let { return it }
        }
        return null
    }

    /** A página curta móvel usa CONFIG.httpUrl em JavaScript em vez de HTTP 302. */
    fun destinoIntermediario(html: String): HttpUrl? {
        val literal = Regex("""\bhttpUrl\s*:\s*"((?:\\.|[^"\\])*)"""").find(html)?.groupValues?.get(1)
            ?: return null
        val texto = Regex("""\\u([0-9a-fA-F]{4})|\\([/\\"])""").replace(literal) { m ->
            if (m.groupValues[1].isNotEmpty()) m.groupValues[1].toInt(16).toChar().toString()
            else m.groupValues[2]
        }
        return texto.toHttpUrlOrNull()?.takeIf(::anuncio)
    }
}
