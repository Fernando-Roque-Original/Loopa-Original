package br.fabricaafiliados.autonomo

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import java.util.concurrent.TimeUnit

internal object ExtratorShopee {
    private val http = OkHttpClient.Builder().followRedirects(false).callTimeout(15, TimeUnit.SECONDS).build()

    fun extrair(origem: Produto): Produto {
        val entrada = origem.origem.toHttpUrlOrNull() ?: error("URL inválida.")
        return requisitar(entrada, LinkShopee::anuncio) { url, r ->
            val doc = Jsoup.parse(requireNotNull(r.body).lerAte(3 * 1024 * 1024).decodeToString(), url.toString())
            val json = doc.select("script[type=application/ld+json]").firstNotNullOfOrNull {
                runCatching { acharProduto(JSONObject(it.data())) }.getOrNull()
            }
            val canonica = doc.selectFirst("link[rel=canonical]")?.absUrl("href")?.toHttpUrlOrNull()
                ?.takeIf(LinkShopee::anuncio)?.takeIf { LinkShopee.ids(it) != null } ?: url
            val (loja, item) = LinkShopee.ids(canonica) ?: error("A página não informou os IDs do anúncio.")
            val titulo = json?.optString("name").orEmpty().ifBlank { doc.selectFirst("meta[property=og:title]")?.attr("content").orEmpty() }
            require(titulo.isNotBlank() && titulo.length <= 350) { "A Shopee não retornou o título público do anúncio." }
            val fotos = buildList {
                val img = json?.opt("image")
                if (img is String) add(img)
                if (img is JSONArray) for (i in 0 until img.length()) {
                    val valor = img.opt(i)
                    if (valor is String) add(valor)
                    if (valor is JSONObject) add(valor.optString("contentUrl", valor.optString("url")))
                }
                addAll(doc.select("meta[property=og:image]").map { it.attr("content") })
            }.mapNotNull(canonica::resolve).filter(LinkShopee::imagem).map(HttpUrl::toString).distinct().take(8)
            require(fotos.isNotEmpty()) { "A Shopee não retornou fotos públicas do anúncio." }
            origem.copy(urlCanonica = "https://shopee.com.br/product/$loja/$item", lojaId = loja, itemId = item,
                titulo = titulo, imagens = JSONArray(fotos).toString())
        }
    }

    fun baixarImagem(endereco: String): Pair<ByteArray, String> {
        val url = endereco.toHttpUrlOrNull() ?: error("Imagem inválida.")
        return requisitar(url, LinkShopee::imagem) { _, r ->
            val body = requireNotNull(r.body)
            val mime = body.contentType()?.let { "${it.type}/${it.subtype}" }.orEmpty()
            require(mime in setOf("image/jpeg", "image/png", "image/webp")) { "Formato de foto incompatível." }
            body.lerAte(6 * 1024 * 1024) to mime
        }
    }

    private fun acharProduto(o: JSONObject): JSONObject? {
        val tipo = o.opt("@type")
        if (tipo == "Product" || (tipo is JSONArray && (0 until tipo.length()).any { tipo.optString(it) == "Product" })) return o
        val grafo = o.optJSONArray("@graph") ?: return null
        for (i in 0 until grafo.length()) grafo.optJSONObject(i)?.let { acharProduto(it) }?.let { return it }
        return null
    }

    private fun <T> requisitar(entrada: HttpUrl, aceita: (HttpUrl) -> Boolean, ler: (HttpUrl, Response) -> T): T {
        var url = entrada
        repeat(6) {
            require(aceita(url)) { "Redirecionamento para um domínio fora da Shopee." }
            http.newCall(Request.Builder().url(url).header("Accept-Language", "pt-BR,pt;q=0.9").build()).execute().use { r ->
                if (!r.isRedirect) {
                    check(r.isSuccessful) { "A Shopee retornou HTTP ${r.code} para a página pública." }
                    return ler(url, r)
                }
                url = r.header("Location")?.let(url::resolve) ?: error("Redirecionamento sem destino.")
            }
        }
        error("Excesso de redirecionamentos da Shopee.")
    }
}
