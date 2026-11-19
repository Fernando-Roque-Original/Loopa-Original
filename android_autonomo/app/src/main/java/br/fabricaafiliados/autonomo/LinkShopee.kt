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

    fun anuncio(u: HttpUrl): Boolean = urlHttps(u) &&
        (u.host == "shopee.com.br" || u.host.endsWith(".shopee.com.br") ||
         u.host == "shopee.ee" || u.host.endsWith(".shopee.ee") ||
         u.host == "shp.ee" || u.host.endsWith(".shp.ee"))

    fun imagem(u: HttpUrl): Boolean = urlHttps(u) && (anuncio(u) || u.host.endsWith(".susercontent.com") ||
        u.host.endsWith(".shopeemobile.com"))

    private fun urlHttps(u: HttpUrl) = u.isHttps && u.port == 443 && u.username.isEmpty() && u.password.isEmpty()

    fun ids(u: HttpUrl): Pair<String, String>? =
        reItem.find(u.encodedPath)?.let { it.groupValues[1] to it.groupValues[2] }
}