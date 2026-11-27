package br.fabricaafiliados.autonomo

import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.net.URI

internal class ErroShopeeApi(val transitorio: Boolean, mensagem: String) : Exception(mensagem)
internal data class OfertaShopee(
    val itemId: String, val shopId: String, val titulo: String,
    val imagem: String?, val productLink: String?, val offerLink: String?,
    val preco: Double?, val precoMin: Double?, val precoMax: Double?, val desconto: Int?,
    val comissao: Double?, val comissaoLoja: Double?, val comissaoShopee: Double?, val valorComissao: Double?,
    val appExistRate: Double?, val appNewRate: Double?, val webExistRate: Double?, val webNewRate: Double?,
    val vendas: Int?, val nota: Double?, val nomeLoja: String?, val tipoLoja: String?,
    val categorias: List<String>, val inicio: Long?, val fim: Long?,
) {
    fun aplicar(p: Produto, agora: Long): Produto {
        require(p.itemId == null || p.itemId == itemId) { "Oferta de outro item." }
        require(p.lojaId == null || p.lojaId == shopId) { "Oferta de outro vendedor." }
        val anteriores = runCatching { ShopeeGraphql.strings(JSONArray(p.imagens)) }.getOrDefault(emptyList())
        val fotos = (listOfNotNull(imagem) + anteriores).filter(ShopeeGraphql::imagemValida).distinct()
        return p.copy(lojaId = shopId, itemId = itemId, titulo = titulo,
            urlCanonica = "https://shopee.com.br/product/$shopId/$itemId",
            imagens = JSONArray(fotos).toString(), precoMin = precoMin ?: preco, precoMax = precoMax ?: preco,
            descontoPct = desconto, comissaoPct = comissao, comissaoLojaPct = comissaoLoja,
            comissaoShopeePct = comissaoShopee, comissaoValor = valorComissao, vendas = vendas, nota = nota,
            nomeLoja = nomeLoja, tipoLoja = tipoLoja, categoriasJson = JSONArray(categorias).toString(),
            ofertaExpiraEm = fim?.let { it * 1000L }, linkAfiliado = offerLink, dadosApiAtualizadosEm = agora)
    }
}
internal data class FeedShopee(val id: String, val referencia: String?, val nome: String, val descricao: String?, val total: Int, val data: String, val modo: String)
internal data class ItemFeedShopee(val itemId: String, val titulo: String, val descricao: String,
    val nota: Double?, val imagens: List<String>, val productLink: String?, val categorias: List<String>, val removido: Boolean) {
    fun produto(): Produto? {
        val u = productLink?.let { runCatching { URI(it) }.getOrNull() } ?: return null
        if (u.scheme != "https" || u.host != "shopee.com.br" || u.userInfo != null || u.port !in listOf(-1, 443)) return null
        val ids = Regex("^/product/([1-9][0-9]*)/([1-9][0-9]*)/?$").find(u.path) ?: return null
        if (ids.groupValues[2] != itemId) return null
        val link = "https://shopee.com.br/product/${ids.groupValues[1]}/$itemId"
        return Produto(origem = link, urlCanonica = link, lojaId = ids.groupValues[1], itemId = itemId,
            titulo = titulo, descricao = descricao, imagens = JSONArray(imagens).toString(), nota = nota, categoriasJson = JSONArray(categorias).toString())
    }
}
internal data class PaginaFeed(val itens: List<ItemFeedShopee>, val offset: Int, val limite: Int, val total: Int, val temMais: Boolean, val linhasLidas: Int)
internal data class LojaOfertaShopee(val shopId: String, val nome: String, val comissao: Double?, val offerLink: String?)
internal data class PaginaConversoes(val itens: List<ConversaoShopee>, val temMais: Boolean, val scrollId: String?)

/** Porta substituível por dublês JVM, sem Android. */
internal interface CatalogoShopee {
    fun ofertas(itemId: String? = null, shopId: String? = null, keyword: String? = null, page: Int = 1, limit: Int = 20, fresco: Boolean = false): List<OfertaShopee>
    fun feeds(modo: String = "FULL"): List<FeedShopee>
    fun dadosFeed(id: String, offset: Int, limit: Int): PaginaFeed
    fun lojas(keyword: String?, page: Int = 1): List<LojaOfertaShopee>
    fun conversoes(inicio: Long, fim: Long, scrollId: String? = null): PaginaConversoes
    fun linkCurto(origem: String, subIds: List<String>): String
}

internal object ShopeeGraphql {
    const val ENDPOINT = "https://open-api.affiliate.shopee.com.br/graphql"
    private const val CAMPOS = "itemId shopId productName shopName shopType productCatIds commissionRate sellerCommissionRate shopeeCommissionRate appExistRate appNewRate webExistRate webNewRate commission price priceMin priceMax priceDiscountRate sales ratingStar periodStartTime periodEndTime imageUrl productLink offerLink"
    fun assinatura(appId: String, timestamp: Long, payload: String, secret: String): String =
        MessageDigest.getInstance("SHA-256").digest("$appId$timestamp$payload$secret".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it.toInt() and 255) }
    fun autorizacao(appId: String, timestamp: Long, payload: String, secret: String): String {
        require(appId.matches(Regex("[0-9]{1,30}")) && secret.isNotBlank() && timestamp > 0)
        return "SHA256 Credential=$appId, Timestamp=$timestamp, Signature=${assinatura(appId, timestamp, payload, secret)}"
    }
    fun payload(query: String): String = JSONObject().put("query", query).toString()
    private fun numero(id: String): String = id.also { require(it.matches(Regex("[1-9][0-9]{0,29}"))) }
    private fun literal(s: String): String = JSONObject.quote(s)
    fun queryOfertas(itemId: String? = null, shopId: String? = null, keyword: String? = null, page: Int = 1, limit: Int = 20): String {
        require(page > 0 && limit in 1..50)
        val args = buildList {
            add("page:$page"); add("limit:$limit")
            itemId?.let { add("itemId:${numero(it)}") }; shopId?.let { add("shopId:${numero(it)}") }
            keyword?.takeIf(String::isNotBlank)?.let { add("keyword:${literal(it.take(150))}") }
        }
        return "{productOfferV2(${args.joinToString(",")}){nodes{$CAMPOS}}}"
    }
    fun queryFeeds(modo: String): String {
        require(modo in setOf("FULL", "DELTA"))
        return "{listItemFeeds(feedMode:$modo){feeds{datafeedId referenceId datafeedName description totalCount date feedMode}}}"
    }
    fun queryDadosFeed(id: String, offset: Int, limit: Int): String {
        require(id.isNotBlank() && offset >= 0 && limit in 1..100)
        return "{getItemFeedData(datafeedId:${literal(id)},offset:$offset,limit:$limit){rows{columns updateType} pageInfo{offset limit totalCount hasMore}}}"
    }
    fun queryLojas(keyword: String?, page: Int): String {
        require(page > 0)
        val kw = keyword?.let { ",keyword:${literal(it.take(150))}" }.orEmpty()
        return "{shopOfferV2(page:$page,limit:20$kw){nodes{shopId shopName commissionRate offerLink}}}"
    }
    fun queryConversoes(inicio: Long, fim: Long, scrollId: String?): String {
        require(inicio >= 0 && fim > inicio)
        val scroll = scrollId?.let { ",scrollId:${literal(it)}" }.orEmpty()
        return "{conversionReport(purchaseTimeStart:$inicio,purchaseTimeEnd:$fim,limit:100$scroll){nodes{conversionId conversionStatus totalCommission purchaseTime orders{orderId items{itemId itemName itemCommission}}} pageInfo{hasNextPage scrollId}}}"
    }
    fun mutationLink(origem: String, subIds: List<String>): String {
        val u = runCatching { URI(origem) }.getOrNull()
        require(u?.scheme == "https" && u.userInfo == null && u.port in listOf(-1, 443) &&
            (u.host == "shopee.com.br" || u.host in setOf("shope.ee", "shp.ee", "shopee.ee")))
        require(subIds.size <= 5 && subIds.all { it.matches(Regex("[a-zA-Z0-9_-]{1,50}")) })
        return "mutation{generateShortLink(input:{originUrl:${literal(origem)},subIds:${subIds.joinToString(",", "[", "]", transform = ::literal)}}){shortLink}}"
    }
    fun dados(json: String): JSONObject {
        val raiz = try { JSONObject(json) } catch (_: Exception) { throw ErroShopeeApi(true, "Resposta Shopee inválida.") }
        val erros = raiz.optJSONArray("errors")
        if (erros != null && erros.length() > 0) {
            val codigos = (0 until erros.length()).map { i ->
                val e = erros.optJSONObject(i)
                e?.optJSONObject("extensions")?.optString("code") ?: e?.optString("code").orEmpty()
            }
            val auth = codigos.any { it in setOf("10020", "10030", "10031", "10032", "UNAUTHENTICATED", "FORBIDDEN") }
            throw ErroShopeeApi(!auth, if (auth) "Credenciais Shopee recusadas. Teste a conexão nas configurações." else "A Shopee recusou a consulta GraphQL.")
        }
        return raiz.optJSONObject("data") ?: throw ErroShopeeApi(true, "Resposta Shopee sem dados.")
    }
    fun ofertas(dados: JSONObject): List<OfertaShopee> = objetos(dados.getJSONObject("productOfferV2").optJSONArray("nodes")).mapNotNull { n ->
        val item = id(n, "itemId"); val loja = id(n, "shopId"); val nome = n.optString("productName").trim()
        if (item == null || loja == null || nome.isEmpty()) null else OfertaShopee(
            item, loja, nome, n.texto("imageUrl")?.takeIf(::imagemValida), n.texto("productLink"), n.texto("offerLink"),
            n.decimal("price"), n.decimal("priceMin"), n.decimal("priceMax"), n.decimal("priceDiscountRate")?.toInt(),
            n.decimal("commissionRate"), n.decimal("sellerCommissionRate"), n.decimal("shopeeCommissionRate"), n.decimal("commission"),
            n.decimal("appExistRate"), n.decimal("appNewRate"), n.decimal("webExistRate"), n.decimal("webNewRate"),
            n.decimal("sales")?.toInt(), n.decimal("ratingStar"), n.texto("shopName"), n.texto("shopType"),
            strings(n.optJSONArray("productCatIds")), n.inteiro("periodStartTime"), n.inteiro("periodEndTime"))
    }
    fun feeds(dados: JSONObject): List<FeedShopee> = objetos(dados.getJSONObject("listItemFeeds").optJSONArray("feeds")).mapNotNull {
        val id = it.texto("datafeedId") ?: return@mapNotNull null
        FeedShopee(id, it.texto("referenceId"), it.optString("datafeedName"), it.texto("description"),
            it.optInt("totalCount"), it.texto("date").orEmpty(), it.optString("feedMode", "FULL"))
    }
    fun paginaFeed(dados: JSONObject): PaginaFeed {
        val o = dados.getJSONObject("getItemFeedData"); val rows = o.getJSONArray("rows"); val page = o.getJSONObject("pageInfo")
        val itens = objetos(rows).mapNotNull { row ->
            val cols = row.opt("columns")
            val n = try { if (cols is String) JSONObject(cols) else return@mapNotNull null } catch (_: Exception) { return@mapNotNull null }
            val itemId = id(n, "itemid") ?: return@mapNotNull null
            val imagens = n.keys().asSequence().filter { it.startsWith("image_link") }.sortedWith(compareBy<String> {
                if (it == "image_link") 0 else it.substringAfterLast('_').toIntOrNull() ?: Int.MAX_VALUE
            }.thenBy { it }).mapNotNull { n.texto(it)?.takeIf(::imagemValida) }.distinct().toList()
            ItemFeedShopee(itemId, n.optString("title"), n.optString("description"), n.decimal("item_rating"), imagens,
                n.texto("product_link"), listOfNotNull(n.texto("global_catid1"), n.texto("global_catid2"), n.texto("global_category1"), n.texto("global_category2")),
                row.optString("updateType").uppercase() in setOf("DELETE", "DELETED", "REMOVE"))
        }
        return PaginaFeed(itens, page.getInt("offset"), page.getInt("limit"), page.getInt("totalCount"), page.getBoolean("hasMore"), rows.length())
    }
    fun lojas(dados: JSONObject): List<LojaOfertaShopee> = objetos(dados.getJSONObject("shopOfferV2").optJSONArray("nodes")).mapNotNull {
        LojaOfertaShopee(id(it, "shopId") ?: return@mapNotNull null, it.optString("shopName"), it.decimal("commissionRate"), it.texto("offerLink"))
    }
    fun conversoes(dados: JSONObject, agora: Long): PaginaConversoes {
        val report = dados.getJSONObject("conversionReport")
        val itens = objetos(report.optJSONArray("nodes")).flatMap { n ->
            val conversionId = n.texto("conversionId") ?: return@flatMap emptyList()
            objetos(n.optJSONArray("orders")).flatMap { order ->
                objetos(order.optJSONArray("items")).mapNotNull { item ->
                    ConversaoShopee(conversionId, id(item, "itemId") ?: return@mapNotNull null,
                        order.optString("orderId"), item.optString("itemName"), item.decimal("itemCommission") ?: 0.0,
                        n.decimal("totalCommission") ?: 0.0, n.optString("conversionStatus"),
                        n.inteiro("purchaseTime") ?: 0L, agora)
                }
            }
        }.groupBy { it.conversionId to it.itemId }.values.map { grupo ->
            grupo.first().copy(itemCommission = grupo.sumOf { it.itemCommission }, orderId = grupo.map { it.orderId }.distinct().joinToString(","))
        }
        val page = report.optJSONObject("pageInfo")
        return PaginaConversoes(itens, page?.optBoolean("hasNextPage", false) == true, page?.texto("scrollId"))
    }
    fun link(dados: JSONObject): String {
        val link = dados.getJSONObject("generateShortLink").getString("shortLink"); val u = URI(link)
        require(u.scheme == "https" && u.host in setOf("shope.ee", "shp.ee", "shopee.ee", "s.shopee.com.br", "shopee.com.br") && u.userInfo == null)
        return link
    }
    fun imagemValida(url: String): Boolean = runCatching {
        val u = URI(url)
        u.scheme == "https" && u.userInfo == null && u.port in setOf(-1, 443) &&
            (u.host?.endsWith(".susercontent.com") == true || u.host?.endsWith(".shopeemobile.com") == true || u.host == "shopee.com.br")
    }.getOrDefault(false)
    private fun JSONObject.texto(k: String): String? = opt(k)?.takeUnless { it == JSONObject.NULL }?.toString()?.takeIf(String::isNotBlank)
    private fun JSONObject.decimal(k: String): Double? = texto(k)?.toDoubleOrNull()?.takeIf { it.isFinite() && it >= 0 }
    private fun JSONObject.inteiro(k: String): Long? = texto(k)?.toLongOrNull()?.takeIf { it >= 0 }
    private fun id(n: JSONObject, k: String): String? = n.texto(k)?.takeIf { it.matches(Regex("[1-9][0-9]{0,29}")) }
    internal fun objetos(arr: JSONArray?): List<JSONObject> = if (arr == null) emptyList() else (0 until arr.length()).mapNotNull(arr::optJSONObject)
    internal fun strings(arr: JSONArray?): List<String> = if (arr == null) emptyList() else (0 until arr.length()).mapNotNull { arr.opt(it)?.takeUnless { v -> v == JSONObject.NULL }?.toString() }
}
