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

internal class ProdutoIndisponivelShopeeException(msg: String) : IllegalStateException(msg)

internal object ExtratorShopee {
    private val http = OkHttpClient.Builder().followRedirects(false).callTimeout(15, TimeUnit.SECONDS).build()

    fun extrair(origem: Produto): Produto {
        val entrada = origem.origem.toHttpUrlOrNull() ?: error("URL inválida.")
        return extrairPagina(origem, entrada, 4)
    }

    /** Resolve apenas a identidade pública do link; a tela nativa pode fornecer título e fotos. */
    fun resolverAnuncio(link: String): String {
        val entrada = requireNotNull(LinkShopee.doTexto(link))
        fun resolver(url: HttpUrl, restantes: Int): String {
            check(restantes > 0) { "Excesso de páginas no link do anúncio." }
            LinkShopee.ids(url)?.let { return "https://shopee.com.br/product/${it.first}/${it.second}" }
            return requisitar(url, LinkShopee::anuncio, exigirSucesso = false) { final, resposta ->
                LinkShopee.ids(final)?.let { "https://shopee.com.br/product/${it.first}/${it.second}" }
                    ?: run {
                        val html = resposta.body?.lerAte(3 * 1024 * 1024)?.decodeToString().orEmpty()
                        val destino = LinkShopee.destinoIntermediario(html) ?: error("O link não informou a identidade do anúncio.")
                        resolver(destino, restantes - 1)
                    }
            }
        }
        return resolver(entrada, 4)
    }

    private fun extrairPagina(origem: Produto, entrada: HttpUrl, restantes: Int): Produto {
        check(restantes > 0) { "Excesso de páginas intermediárias no link compartilhado." }
        return requisitar(entrada, LinkShopee::anuncio) { url, r ->
            val html = requireNotNull(r.body).lerAte(3 * 1024 * 1024).decodeToString()
            if (LinkShopee.ids(url) == null) {
                LinkShopee.destinoIntermediario(html)?.takeIf { it != url }?.let { destino ->
                    val ids = LinkShopee.ids(destino)
                    val proxima = if (ids != null) requireNotNull("https://shopee.com.br/product/${ids.first}/${ids.second}".toHttpUrlOrNull()) else destino
                    FabricaLog.i("ExtratorShopee", "Resolvendo página intermediária do compartilhamento.")
                    return@requisitar extrairPagina(origem, proxima, restantes - 1)
                }
            }
            val doc = Jsoup.parse(html, url.toString())
            val json = doc.select("script[type=application/ld+json]").firstNotNullOfOrNull {
                runCatching { acharProduto(JSONObject(it.data())) }.getOrNull()
            }
            verificarDisponibilidadePublica(html, json)?.let { motivo ->
                throw ProdutoIndisponivelShopeeException("Produto indisponível na Shopee ($motivo) — cancelado antes de gerar vídeo.")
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
                titulo = titulo, imagens = JSONArray(fotos).toString(),
                descricao = json?.optString("description")?.takeIf(String::isNotBlank)
                    ?: doc.selectFirst("meta[property=og:description]")?.attr("content")?.takeIf(String::isNotBlank)
                    ?: doc.selectFirst("meta[name=description]")?.attr("content")?.takeIf(String::isNotBlank)
                    ?: origem.descricao)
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

    /**
     * Detecta anúncios esgotados, pausados ou removidos antes de gastar tempo/cota de IA gerando vídeo.
     */
    internal fun verificarDisponibilidadePublica(html: String, jsonLd: JSONObject?): String? {
        val offers = jsonLd?.opt("offers")
        val availabilities = buildList {
            when (offers) {
                is JSONObject -> add(offers.optString("availability"))
                is JSONArray -> for (i in 0 until offers.length()) {
                    offers.optJSONObject(i)?.optString("availability")?.let(::add)
                }
            }
        }
        if (availabilities.any {
                it.contains("OutOfStock", true) ||
                    it.contains("Discontinued", true) ||
                    it.contains("SoldOut", true)
            }
        ) {
            return "jsonld_out_of_stock"
        }
        val compact = html.replace("\\s+".toRegex(), " ")
        val markers = listOf(
            "\"is_sold_out\":true" to "is_sold_out",
            "\"normal_stock\":0" to "normal_stock_zero",
            "\"item_status\":\"DELETED\"" to "item_deleted",
            "\"item_status\":\"BANNED\"" to "item_banned",
            "\"item_status\":\"UNLIST\"" to "item_unlisted",
            "Produto indisponível" to "produto_indisponivel",
            "Anúncio encerrado" to "anuncio_encerrado",
            "Item não encontrado" to "item_nao_encontrado",
        )
        for ((needle, code) in markers) {
            if (compact.contains(needle, ignoreCase = true)) return code
        }
        return null
    }

    private const val BROWSER_UA = "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    private fun <T> requisitar(entrada: HttpUrl, aceita: (HttpUrl) -> Boolean, exigirSucesso: Boolean = true, ler: (HttpUrl, Response) -> T): T {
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
                    check(!exigirSucesso || r.isSuccessful) { "A Shopee retornou HTTP ${r.code} para a página pública." }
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

    /**
     * Pool verificado de anúncios reais da Shopee Brasil (achadinhos de casa/cozinha/organização)
     * usado como semente para mineração aleatória caso a busca pública da Shopee esteja sob captcha.
     */
    private val CATALOGO_SHOPEE_SEMENTE = listOf(
        "https://shopee.com.br/product/1170622375/23897335313",
        "https://shopee.com.br/product/1252008226/22494705991",
    )

    private val NICHOS_ALEATORIOS = listOf(
        "cozinha", "organização", "limpeza", "utilidades domésticas", "casa e decoração"
    )

    /**
     * Minera um produto real aleatório da Shopee:
     * 1. Consulta a IA configurada (`sugerirVirais`) em um nicho aleatório (validação do Radar IA).
     * 2. Tenta descobrir anúncios reais na Shopee ou seleciona aleatoriamente do pool de URLs reais,
     *    extraindo título e fotos públicas em tempo real via [extrair].
     */
    fun minerarProdutoAleatorio(
        ia: ClienteIa? = null,
        urlsAdicionais: List<String> = emptyList(),
    ): Produto {
        val nicho = NICHOS_ALEATORIOS.random()
        var sugestoes: List<SugestaoViral> = emptyList()
        if (ia != null) {
            sugestoes = runCatching { ia.sugerirVirais(nicho, quantidade = 3) }
                .onSuccess { lista ->
                    FabricaLog.i(
                        "ExtratorShopee",
                        "Radar IA minerou ${lista.size} sugestões em '$nicho': ${lista.joinToString { it.nome }}"
                    )
                }
                .onFailure { e ->
                    FabricaLog.w("ExtratorShopee", "Radar IA indisponível na etapa de sugestão: ${e.message}")
                }
                .getOrDefault(emptyList())
        }

        val candidatas = LinkedHashSet<String>()
        // Tenta coletar links de anúncio na página pública de busca da Shopee para a sugestão da IA
        val termoBusca = sugestoes.firstOrNull()?.buscaShopee?.takeIf(String::isNotBlank) ?: nicho
        runCatching { descobrirAnunciosBuscaPublica(termoBusca) }
            .getOrDefault(emptyList())
            .shuffled()
            .forEach(candidatas::add)

        urlsAdicionais.shuffled().forEach(candidatas::add)
        CATALOGO_SHOPEE_SEMENTE.shuffled().forEach(candidatas::add)

        var ultimoErro: Exception? = null
        for (url in candidatas) {
            try {
                val extraido = extrair(Produto(origem = url))
                check(FiltroRelevanciaProduto.avaliar(extraido).podeGarimpar) { "Produto de risco ignorado no garimpo." }
                FabricaLog.i(
                    "ExtratorShopee",
                    "Produto aleatório minerado com sucesso: '${extraido.titulo}' (${extraido.urlCanonica})"
                )
                return extraido
            } catch (e: Exception) {
                ultimoErro = e
                FabricaLog.w("ExtratorShopee", "Anúncio candidato $url ignorado: ${e.message}")
            }
        }
        throw IllegalStateException(
            "Não foi possível minerar um anúncio público da Shopee com fotos válidas.",
            ultimoErro
        )
    }

    private fun descobrirAnunciosBuscaPublica(termo: String): List<String> {
        val url = "https://shopee.com.br/search?keyword=${java.net.URLEncoder.encode(termo, "UTF-8")}".toHttpUrlOrNull()
            ?: return emptyList()
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", BROWSER_UA)
            .header("Accept-Language", "pt-BR,pt;q=0.9")
            .build()
        return http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) return emptyList()
            val html = r.body?.lerAte(2 * 1024 * 1024)?.decodeToString().orEmpty()
            val re = Regex("""https://shopee\.com\.br/[^\s"'<>]+-i\.(\d+)\.(\d+)""")
            re.findAll(html)
                .map { "https://shopee.com.br/product/${it.groupValues[1]}/${it.groupValues[2]}" }
                .distinct()
                .take(8)
                .toList()
        }
    }
}
