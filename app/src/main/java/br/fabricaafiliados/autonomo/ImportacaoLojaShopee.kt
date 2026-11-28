package br.fabricaafiliados.autonomo

import android.content.Context
import androidx.room.withTransaction
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

internal data class IdentidadeLojaShopee(
    val shopId: String,
    val nomeLoja: String? = null,
    val usuario: String? = null,
)

internal data class ResultadoLojaShopee(
    val shopId: String,
    val nomeLoja: String,
    val produtos: List<Produto>,
    val catalogoParcial: Boolean = false,
    val avisoParcial: String? = null,
)

internal data class ColetaApiLoja(
    val produtos: List<Produto>,
    val catalogoParcial: Boolean = false,
    val avisoParcial: String? = null,
)

internal data class ResumoImportacaoLoja(
    val totalEncontrados: Int,
    val adicionados: Int,
    val jaNaFila: Int,
)

/**
 * Resolve o link de uma loja da Shopee (URL direta `/shop/<id>`, slug `/<usuario>`,
 * encurtador `s.shopee.com.br`/`shope.ee`, link de um anúncio da loja ou ID numérico)
 * e busca todos os produtos disponíveis para criar a fila no app.
 */
internal object ImportacaoLojaShopee {
    private const val MAX_PAGINAS_API = 20
    private const val LIMITE_PAGINA_API = 50
    private const val BROWSER_UA =
        "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    private val http = OkHttpClient.Builder()
        .followRedirects(false)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(25, TimeUnit.SECONDS)
        .build()

    private val RE_SHOP_ID_NUM = Regex("""^[1-9][0-9]{2,20}$""")
    private val RE_SHOP_ID_HTML = listOf(
        Regex(""""shopid"\s*:\s*([1-9][0-9]{2,20})"""),
        Regex(""""shop_id"\s*:\s*([1-9][0-9]{2,20})"""),
        Regex("""/shop/([1-9][0-9]{2,20})"""),
        Regex("""-i\.([1-9][0-9]{2,20})\.[1-9][0-9]+"""),
    )

    fun buscarProdutosDaLoja(
        c: Context,
        entradaBruta: String,
        aoProgresso: ((String) -> Unit)? = null,
    ): ResultadoLojaShopee {
        val api = if (ConfigShopeeApi.ativa(c)) ConfigShopeeApi.cliente(c) else null
        return buscarProdutosDaLoja(entradaBruta, api, aoProgresso = aoProgresso)
    }

    internal fun buscarProdutosDaLoja(
        entradaBruta: String,
        api: CatalogoShopee?,
        resolverLink: (String, CatalogoShopee?) -> IdentidadeLojaShopee = ::resolverLoja,
        buscarPublico: (String) -> List<Produto> = ::buscarProdutosPublicos,
        agora: () -> Long = System::currentTimeMillis,
        aoProgresso: ((String) -> Unit)? = null,
    ): ResultadoLojaShopee {
        aoProgresso?.invoke("Identificando a loja na Shopee…")
        val identidade = resolverLink(entradaBruta, api)
        val shopId = identidade.shopId

        val coletaApi = if (api != null) {
            aoProgresso?.invoke("Buscando catálogo da loja #$shopId via API Shopee…")
            coletarViaApiDetalhado(api, shopId, agora(), aoProgresso)
        } else {
            ColetaApiLoja(emptyList())
        }

        val produtos = if (coletaApi.produtos.isNotEmpty()) {
            coletaApi.produtos
        } else {
            aoProgresso?.invoke("Consultando vitrine pública da loja #$shopId…")
            runCatching { buscarPublico(shopId) }.getOrDefault(emptyList())
        }

        if (produtos.isEmpty()) {
            if (api == null) {
                error("Não foi possível listar os produtos publicamente (a Shopee bloqueia consultas sem API). Ative a API de Afiliados Shopee nas configurações para importar lojas inteiras.")
            } else {
                error("Nenhum produto elegível encontrado para a loja #$shopId na Shopee.")
            }
        }

        val nomeFinal = produtos.firstNotNullOfOrNull { it.nomeLoja?.takeIf(String::isNotBlank) }
            ?: identidade.nomeLoja?.takeIf(String::isNotBlank)
            ?: identidade.usuario?.takeIf(String::isNotBlank)
            ?: "Loja #$shopId"

        return ResultadoLojaShopee(
            shopId = shopId,
            nomeLoja = nomeFinal,
            produtos = produtos,
            catalogoParcial = coletaApi.catalogoParcial && coletaApi.produtos.isNotEmpty(),
            avisoParcial = coletaApi.avisoParcial.takeIf { coletaApi.catalogoParcial && coletaApi.produtos.isNotEmpty() },
        )
    }

    internal fun coletarViaApi(
        api: CatalogoShopee,
        shopId: String,
        agora: Long = System.currentTimeMillis(),
        aoProgresso: ((String) -> Unit)? = null,
    ): List<Produto> = coletarViaApiDetalhado(api, shopId, agora, aoProgresso).produtos

    internal fun coletarViaApiDetalhado(
        api: CatalogoShopee,
        shopId: String,
        agora: Long = System.currentTimeMillis(),
        aoProgresso: ((String) -> Unit)? = null,
    ): ColetaApiLoja {
        val vistos = LinkedHashSet<String>()
        val ofertas = mutableListOf<OfertaShopee>()
        var catalogoParcial = false
        var avisoParcial: String? = null
        for (pagina in 1..MAX_PAGINAS_API) {
            aoProgresso?.invoke("Carregando produtos da loja (página $pagina, ${ofertas.size} encontrados)…")
            val lote = try {
                api.ofertas(shopId = shopId, page = pagina, limit = LIMITE_PAGINA_API, fresco = true)
            } catch (e: ErroShopeeApi) {
                if (ofertas.isNotEmpty()) {
                    catalogoParcial = true
                    avisoParcial = "Catálogo parcial: a página $pagina falhou na API Shopee (${e.message ?: "erro temporário"}). Exibindo ${ofertas.size} produto(s) já carregados."
                    FabricaLog.w("ImportacaoLoja", avisoParcial)
                    break
                } else {
                    throw e
                }
            }
            if (lote.isEmpty()) break
            var novosNaPagina = 0
            for (oferta in lote) {
                if (oferta.shopId != shopId) continue
                if (vistos.add(oferta.itemId)) {
                    ofertas += oferta
                    novosNaPagina++
                }
            }
            if (novosNaPagina == 0 || lote.size < LIMITE_PAGINA_API) break
        }
        val convertidos = ofertas.map { oferta ->
            val canonica = "https://shopee.com.br/product/${oferta.shopId}/${oferta.itemId}"
            oferta.aplicar(Produto(origem = canonica, urlCanonica = canonica), agora)
        }
        return ColetaApiLoja(
            produtos = InteligenciaOfertasShopee.ranquearComDiversidade(convertidos).map { it.first },
            catalogoParcial = catalogoParcial,
            avisoParcial = avisoParcial,
        )
    }

    internal fun resolverLoja(entradaBruta: String, api: CatalogoShopee? = null): IdentidadeLojaShopee {
        val texto = entradaBruta.trim()
        require(texto.isNotBlank()) { "Informe o link ou ID de uma loja da Shopee." }
        if (RE_SHOP_ID_NUM.matches(texto)) {
            return IdentidadeLojaShopee(shopId = texto)
        }
        val urlInicial = LinkShopee.doTexto(texto)
            ?: error("Cole um link válido de loja da Shopee (ex: https://shopee.com.br/nomedaloja ou https://s.shopee.com.br/...).")

        LinkShopee.lojaId(urlInicial)?.let {
            return IdentidadeLojaShopee(shopId = it, usuario = LinkShopee.usuarioLoja(urlInicial))
        }

        // Segue redirecionamentos HTTP e páginas intermediárias JS (s.shopee.com.br / shope.ee)
        val (urlFinal, htmlFinal) = seguirRedirecionamentos(urlInicial)
        LinkShopee.lojaId(urlFinal)?.let {
            return IdentidadeLojaShopee(shopId = it, usuario = LinkShopee.usuarioLoja(urlFinal))
        }
        extrairShopIdDoHtml(htmlFinal)?.let {
            return IdentidadeLojaShopee(shopId = it, usuario = LinkShopee.usuarioLoja(urlFinal))
        }

        val usuario = LinkShopee.usuarioLoja(urlFinal) ?: LinkShopee.usuarioLoja(urlInicial)
        if (usuario != null) {
            consultarShopBasePorUsuario(usuario)?.let { return it }
            if (api != null) {
                buscarLojaPorNomeNaApi(api, usuario)?.let { return it }
            }
            error("Não foi possível descobrir o ID da loja '$usuario'. Tente copiar o link de um produto dessa loja ou use o link com /shop/<id>.")
        }
        error("Não foi possível identificar a loja nesse link da Shopee.")
    }

    internal fun extrairShopIdDoHtml(html: String): String? {
        if (html.isBlank()) return null
        for (regex in RE_SHOP_ID_HTML) {
            regex.find(html)?.groupValues?.getOrNull(1)?.let { return it }
        }
        return null
    }

    internal fun buscarLojaPorNomeNaApi(api: CatalogoShopee, usuario: String): IdentidadeLojaShopee? {
        val termo = usuario.replace('_', ' ').replace('.', ' ').replace('-', ' ').trim()
        val lojas = runCatching { api.lojas(keyword = termo, page = 1) }.getOrDefault(emptyList())
        if (lojas.isEmpty()) return null
        val normUsuario = normalizarSlug(usuario)
        val exata = lojas.firstOrNull { normalizarSlug(it.nome) == normUsuario }
            ?: lojas.firstOrNull { normalizarSlug(it.nome).contains(normUsuario) || normUsuario.contains(normalizarSlug(it.nome)) }
            ?: if (lojas.size == 1) lojas.first() else null
        return exata?.let { IdentidadeLojaShopee(shopId = it.shopId, nomeLoja = it.nome, usuario = usuario) }
    }

    private fun normalizarSlug(s: String): String =
        s.lowercase().replace(Regex("[^a-z0-9]"), "")

    private fun seguirRedirecionamentos(entrada: HttpUrl): Pair<HttpUrl, String> {
        var atual = entrada
        var ultimoHtml = ""
        repeat(8) {
            require(LinkShopee.anuncio(atual)) { "Redirecionamento fora do domínio da Shopee." }
            if (LinkShopee.lojaId(atual) != null) return atual to ultimoHtml
            val req = Request.Builder()
                .url(atual)
                .header("User-Agent", BROWSER_UA)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "pt-BR,pt;q=0.9,en-US;q=0.8")
                .build()
            val proximo: HttpUrl? = try {
                http.newCall(req).execute().use { r ->
                    if (r.isRedirect) {
                        r.header("Location")?.let(atual::resolve)
                    } else {
                        ultimoHtml = r.body?.lerAte(2 * 1024 * 1024)?.decodeToString().orEmpty()
                        LinkShopee.destinoIntermediario(ultimoHtml)?.takeIf { it != atual }
                    }
                }
            } catch (_: Exception) {
                null
            }
            if (proximo == null) return atual to ultimoHtml
            atual = proximo
        }
        return atual to ultimoHtml
    }

    private fun consultarShopBasePorUsuario(usuario: String): IdentidadeLojaShopee? {
        val url = "https://shopee.com.br/api/v4/shop/get_shop_base?username=${java.net.URLEncoder.encode(usuario, "UTF-8")}"
            .toHttpUrlOrNull() ?: return null
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", BROWSER_UA)
            .header("Accept", "application/json")
            .header("Referer", "https://shopee.com.br/$usuario")
            .build()
        return runCatching {
            http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return@use null
                val json = JSONObject(requireNotNull(r.body).lerAte(1024 * 1024).decodeToString())
                val data = json.optJSONObject("data") ?: return@use null
                val sid = data.optLong("shopid", 0L).takeIf { it > 0L }?.toString() ?: return@use null
                val nome = data.optString("name", "").takeIf { it.isNotBlank() }
                IdentidadeLojaShopee(shopId = sid, nomeLoja = nome, usuario = usuario)
            }
        }.getOrNull()
    }

    private fun buscarProdutosPublicos(shopId: String): List<Produto> {
        val vistos = LinkedHashSet<String>()
        val lista = mutableListOf<Produto>()
        // 1. Tenta endpoint JSON de vitrine da loja
        for (offset in listOf(0, 30, 60, 90)) {
            val url = "https://shopee.com.br/api/v4/shop/rcmd_items?shop_id=$shopId&limit=30&offset=$offset&sort_type=1"
                .toHttpUrlOrNull() ?: break
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", BROWSER_UA)
                .header("Accept", "application/json")
                .header("Referer", "https://shopee.com.br/shop/$shopId")
                .build()
            val adicionados = runCatching {
                http.newCall(req).execute().use { r ->
                    if (!r.isSuccessful) return@use 0
                    val root = JSONObject(requireNotNull(r.body).lerAte(4 * 1024 * 1024).decodeToString())
                    val itens = root.optJSONObject("data")?.optJSONArray("items") ?: return@use 0
                    var count = 0
                    for (i in 0 until itens.length()) {
                        val obj = itens.optJSONObject(i) ?: continue
                        val itemId = obj.optLong("itemid", 0L).takeIf { it > 0L }?.toString() ?: continue
                        if (!vistos.add(itemId)) continue
                        val titulo = obj.optString("name", "").trim().takeIf { it.isNotBlank() }
                        val imgId = obj.optString("image", "").trim().takeIf { it.isNotBlank() }
                        val imagens = if (imgId != null) JSONArray(listOf("https://down-br.img.susercontent.com/file/$imgId")).toString() else "[]"
                        val canonica = "https://shopee.com.br/product/$shopId/$itemId"
                        val vendas = obj.optInt("historical_sold", obj.optInt("sold", 0)).takeIf { it > 0 }
                        val precoRaw = obj.optLong("price", 0L).takeIf { it > 0L }?.let { it / 100_000.0 }
                        lista += Produto(
                            origem = canonica,
                            urlCanonica = canonica,
                            lojaId = shopId,
                            itemId = itemId,
                            titulo = titulo,
                            imagens = imagens,
                            precoMin = precoRaw,
                            precoMax = precoRaw,
                            vendas = vendas,
                        )
                        count++
                    }
                    count
                }
            }.getOrDefault(0)
            if (adicionados < 30) break
        }
        if (lista.isNotEmpty()) return lista

        // 2. Fallback: HTML público da página da loja
        val urlHtml = "https://shopee.com.br/shop/$shopId".toHttpUrlOrNull() ?: return emptyList()
        val reqHtml = Request.Builder().url(urlHtml).header("User-Agent", BROWSER_UA).build()
        return runCatching {
            http.newCall(reqHtml).execute().use { r ->
                if (!r.isSuccessful) return@use emptyList()
                val html = r.body?.lerAte(2 * 1024 * 1024)?.decodeToString().orEmpty()
                val reItem = Regex("""-i\.$shopId\.([1-9][0-9]+)""")
                reItem.findAll(html).map { it.groupValues[1] }.distinct().take(100).map { itemId ->
                    val canonica = "https://shopee.com.br/product/$shopId/$itemId"
                    Produto(origem = canonica, urlCanonica = canonica, lojaId = shopId, itemId = itemId)
                }.toList()
            }
        }.getOrDefault(emptyList())
    }

    /** Verifica quais produtos da lista já possuem postagem ativa (não cancelada/descartada) no banco. */
    suspend fun filtrarJaNaFila(db: FabricaDb, produtos: List<Produto>): Set<String> {
        val dao = db.dao()
        val ativos = mutableSetOf<String>()
        for (p in produtos) {
            val existente = acharProdutoExistente(dao, p) ?: continue
            val post = dao.postagemDoProduto(existente.id) ?: continue
            if (post.estado !in setOf(Estado.CANCELADO.name, Estado.DESCARTADO.name)) {
                chaveProduto(p)?.let { ativos += it }
            }
        }
        return ativos
    }

    internal fun chaveProduto(p: Produto): String? =
        if (!p.lojaId.isNullOrBlank() && !p.itemId.isNullOrBlank()) "${p.lojaId}:${p.itemId}"
        else (p.urlCanonica ?: p.origem).takeIf { it.isNotBlank() }

    private suspend fun acharProdutoExistente(dao: FabricaDao, p: Produto): Produto? {
        if (!p.lojaId.isNullOrBlank() && !p.itemId.isNullOrBlank()) {
            dao.produtoPeloPar(p.lojaId, p.itemId)?.let { return it }
        }
        p.urlCanonica?.let { dao.produtoPelaCanonica(it)?.let { found -> return found } }
        return dao.produtoPelaOrigem(p.origem)
    }

    /**
     * Insere os produtos escolhidos da loja na fila do app sem duplicar anúncios já ativos.
     * Preserva todos os dados já obtidos da API Shopee (título, capa, preço, comissão, vendas).
     */
    suspend fun enfileirar(
        db: FabricaDb,
        produtos: List<Produto>,
        iniciarProducao: Boolean = false,
        agora: Long = System.currentTimeMillis(),
    ): ResumoImportacaoLoja = db.withTransaction {
        val dao = db.dao()
        val estadoInicial = if (iniciarProducao) Estado.PENDENTE.name else Estado.AGUARDANDO_INICIO.name
        var adicionados = 0
        var jaNaFila = 0
        val vistosLote = HashSet<String>()

        for (p in produtos) {
            val chave = chaveProduto(p) ?: continue
            if (!vistosLote.add(chave)) continue

            val existente = acharProdutoExistente(dao, p)
            if (existente != null) {
                val postExistente = dao.postagemDoProduto(existente.id)
                if (postExistente != null && postExistente.estado !in setOf(Estado.CANCELADO.name, Estado.DESCARTADO.name, Estado.ERRO.name)) {
                    jaNaFila++
                    continue
                }
                // Atualiza metadados enriquecidos preservando o ID do produto existente
                dao.atualizarProduto(
                    p.copy(
                        id = existente.id,
                        origem = existente.origem,
                        imagens = if (p.imagens.isBlank() || p.imagens == "[]") existente.imagens else p.imagens,
                        descricao = p.descricao ?: existente.descricao,
                    )
                )
                if (postExistente == null) {
                    dao.inserirPostagem(PostagemAgendada(produtoId = existente.id, estado = estadoInicial, atualizadoEm = agora))
                } else {
                    dao.receberNovamente(postExistente.id, agora, estadoInicial)
                }
                adicionados++
            } else {
                val novoId = dao.inserirProduto(p.copy(id = 0, recebidoEm = agora))
                val prodId = if (novoId > 0) novoId else (acharProdutoExistente(dao, p)?.id ?: continue)
                val postExistente = dao.postagemDoProduto(prodId)
                if (postExistente == null) {
                    dao.inserirPostagem(PostagemAgendada(produtoId = prodId, estado = estadoInicial, atualizadoEm = agora))
                    adicionados++
                } else if (postExistente.estado in setOf(Estado.CANCELADO.name, Estado.DESCARTADO.name, Estado.ERRO.name)) {
                    dao.receberNovamente(postExistente.id, agora, estadoInicial)
                    adicionados++
                } else {
                    jaNaFila++
                }
            }
        }
        ResumoImportacaoLoja(
            totalEncontrados = produtos.size,
            adicionados = adicionados,
            jaNaFila = jaNaFila,
        )
    }
}
