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
            val html = requireNotNull(r.body).lerAte(3 * 1024 * 1024).decodeToString()
            val doc = Jsoup.parse(html, url.toString())
            val json = doc.select("script[type=application/ld+json]").firstNotNullOfOrNull {
                runCatching { acharProduto(JSONObject(it.data())) }.getOrNull()
            }
            val canonica = doc.selectFirst("link[rel=canonical]")?.absUrl("href")?.toHttpUrlOrNull()
                ?.takeIf(LinkShopee::anuncio)?.takeIf { LinkShopee.ids(it) != null } ?: url
            val (loja, item) = LinkShopee.ids(canonica) ?: error("A página não informou os IDs do anúncio.")
            val titulo = json?.optString("name").orEmpty().ifBlank {
                doc.selectFirst("meta[property=og:title]")?.attr("content").orEmpty().ifBlank {
                    doc.selectFirst("meta[name=title]")?.attr("content").orEmpty().ifBlank {
                        doc.title().ifBlank { origem.titulo.orEmpty() }
                    }
                }
            }.replace(Regex("""\s*[|·-]\s*Shopee.*""", RegexOption.IGNORE_CASE), "").trim()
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
                // Regex fallback para imagens do produto no CDN susercontent da Shopee
                val regexImg = Regex("""https://down-[a-z0-9.-]+\.susercontent\.com/file/([a-zA-Z0-9_-]{30,60})""")
                for (m in regexImg.findAll(html)) {
                    val id = m.groupValues[1]
                    if (!id.contains("icon", ignoreCase = true) && !id.contains("logo", ignoreCase = true)) {
                        add("https://down-br.img.susercontent.com/file/$id")
                    }
                }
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
            require(mime in setOf("image/jpeg", "image/png", "image/webp")) { "Formato de foto incompatível: $mime" }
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

    private const val BROWSER_UA = "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    private fun <T> requisitar(entrada: HttpUrl, aceita: (HttpUrl) -> Boolean, ler: (HttpUrl, Response) -> T): T {
        var url = entrada
        repeat(6) {
            require(aceita(url)) { "Redirecionamento para um domínio fora da Shopee." }
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", BROWSER_UA)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/webp,*/*;q=0.8")
                .header("Accept-Language", "pt-BR,pt;q=0.9,en-US;q=0.8,en;q=0.7")
                .build()
            http.newCall(req).execute().use { r ->
                if (!r.isRedirect) {
                    check(r.isSuccessful) { "A Shopee retornou HTTP ${r.code} para a página pública." }
                    return ler(url, r)
                }
                url = r.header("Location")?.let(url::resolve) ?: error("Redirecionamento sem destino.")
            }
        }
        error("Excesso de redirecionamentos da Shopee.")
    }

    /**
     * Trecho do titulo usado para achar o produto na busca da Shopee.
     *
     * Antes isto removia palavras como "com", "kit" e "novo" e cortava em 5
     * palavras. O resultado nao existia na Shopee: de
     * "Organizador Movel Com 4 Prateleiras Para Diversos Itens Com Rodinha"
     * saia "organizador movel prateleiras para diversos". Sem casar, a busca
     * nao achava o produto, nenhum era vinculado, e o video ia ao ar com a
     * legenda de outro produto.
     *
     * Agora preserva o comeco do titulo como ele e escrito, que e como o
     * anuncio aparece na busca. Continua curto para o campo aceitar.
     */
    fun nomeCurto(titulo: String, maxPalavras: Int = 6): String {
        val palavras = titulo
            .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
            .split(Regex("""\s+"""))
            .filter { it.isNotBlank() }
        if (palavras.isEmpty()) return ""
        // Mantem a ordem original: a busca da Shopee da mais peso ao comeco.
        return palavras.take(maxPalavras).joinToString(" ")
    }
}
