package br.fabricaafiliados.autonomo

import org.json.JSONObject
import kotlin.math.ln
import kotlin.math.abs
import java.io.IOException

internal data class ProdutoGarimpado(val produto: Produto, val evidencia: String)
internal data class CursorFeed(val datafeedId: String = "", val data: String = "", val offset: Int = 0) {
    fun alinhar(feed: FeedShopee): CursorFeed = if (datafeedId == feed.id && data == feed.data) this
        else CursorFeed(feed.id, feed.data)
    fun avancar(p: PaginaFeed): CursorFeed {
        require(p.offset == offset && p.linhasLidas >= 0 && p.limite > 0) { "Página do feed fora do cursor solicitado." }
        require(!p.temMais || p.linhasLidas > 0) { "Feed sem progresso." }
        return copy(offset = if (p.temMais) offset + p.linhasLidas else 0)
    }
}
internal object RankingCatalogo {
    fun pontuar(o: OfertaShopee, agora: Long, piso: Double, categoriasConvertidas: Set<String>): Double? {
        if (GuardaOfertaShopee.avaliar(o, agora, piso) != null || (o.nota ?: 0.0) < 4.7 || (o.vendas ?: 0) < 20) return null
        if (InteligenciaOfertasShopee.ehBaixaConversaoVideo(o.titulo)) return null
        val relevancia = FiltroRelevanciaProduto.avaliar(o.titulo, categorias = o.categorias.joinToString(" "))
        if (!relevancia.podeGarimpar) return null
        val min = o.precoMin ?: o.preco; val max = o.precoMax ?: o.preco
        val estavel = min != null && max != null && abs(max - min) <= .01
        val variacao = if (min != null && max != null && min > 0) ((max - min) / min).coerceAtLeast(0.0) else 1.0
        return (if (relevancia.quantidade == null) 0.0 else -15.0) - relevancia.alertas.size * 25.0 + (if (estavel) 120.0 else -90.0 - 80 * variacao.coerceAtMost(3.0)) +
            (if ((o.comissaoLoja ?: 0.0) > 0) 35 else 0) +
            ln(1.0 + (o.vendas ?: 0).coerceAtLeast(0)) * 4 +
            (o.valorComissao ?: 0.0).coerceAtMost(50.0) * 2 +
            (o.comissao ?: 0.0) * 30 +
            InteligenciaOfertasShopee.bonusVisual(o.titulo) +
            InteligenciaOfertasShopee.bonusFaixaImpulso(min) +
            (if (o.categorias.any { it in categoriasConvertidas }) 20 else 0)
    }
}

/** Nulo permite publicar. Rede não é oferta inativa: seu tratamento pertence ao adaptador. */
internal object GuardaOfertaShopee {
    fun avaliar(oferta: OfertaShopee?, agora: Long, piso: Double): String? = when {
        oferta == null -> "Oferta Shopee não está mais ativa."
        oferta.fim != null && oferta.fim > 0 && oferta.fim <= agora / 1000L -> "Oferta Shopee vencida."
        oferta.inicio != null && oferta.inicio > agora / 1000L -> "Oferta Shopee ainda não começou."
        oferta.comissao == null || !oferta.comissao.isFinite() || oferta.comissao <= 0.0 -> "Comissão Shopee zerada ou não confirmada."
        oferta.comissao < piso -> "Comissão Shopee abaixo do piso configurado."
        else -> null
    }
    /** Timeouts nunca liberam toques usando dados antigos sem nova conferência. */
    fun falhaRede(): String = "API Shopee temporariamente indisponível; confira a oferta antes de aprovar novamente."
}

internal object GarimpoCatalogo {
    fun ordenarFeeds(feeds: List<FeedShopee>): List<FeedShopee> = feeds.filter { it.modo == "FULL" }
        .sortedWith(compareByDescending<FeedShopee> { it.nome.contains("Oficial BR", true) }.thenByDescending { it.data })

    fun buscar(api: CatalogoShopee, feeds: List<FeedShopee>, cursorInicial: CursorFeed, conhecidos: Set<String>,
        agora: Long, piso: Double, categoriasConvertidas: Set<String> = emptySet(), verificar: () -> Unit = {},
        persistir: (CursorFeed) -> Unit = {}, complementar: (Produto) -> Produto = { it },
        avisar: (String) -> Unit = {}): ProdutoGarimpado? {
        // 1. Garimpo rápido otimizado em 2 consultas diretas de alta comissão (isAMSSeller + sortType + categoria campeã de ROI)
        verificar()
        val categoriaCampea = categoriasConvertidas.firstNotNullOfOrNull { it.trim().toLongOrNull()?.takeIf { id -> id > 0L } }
        val poolRapido = linkedMapOf<String, OfertaShopee>()
        val consultas = listOf<() -> List<OfertaShopee>>(
            {
                api.ofertas(
                    limit = 30,
                    sortType = ShopeeGraphql.SORT_MAIOR_COMISSAO,
                    listType = ShopeeGraphql.LIST_MAIOR_COMISSAO,
                    isAMSSeller = true,
                )
            },
            {
                if (categoriaCampea != null) {
                    api.ofertas(
                        limit = 30,
                        sortType = ShopeeGraphql.SORT_MAIS_VENDIDOS,
                        isAMSSeller = true,
                        productCatId = categoriaCampea,
                    )
                } else {
                    api.ofertas(
                        limit = 30,
                        sortType = ShopeeGraphql.SORT_MAIS_VENDIDOS,
                        listType = ShopeeGraphql.LIST_TOP_PERFORMANCE,
                        isAMSSeller = true,
                    )
                }
            },
        )
        for (consulta in consultas) {
            verificar()
            try {
                for (o in consulta()) {
                    if (o.itemId !in conhecidos) poolRapido.putIfAbsent(o.itemId, o)
                }
            } catch (e: ErroShopeeApi) {
                if (!e.transitorio) throw e
                avisar("Consulta rápida indisponível; tentando outra fonte oficial.")
            }
        }
        val candidatosRapidos = poolRapido.values
            .mapNotNull { o -> RankingCatalogo.pontuar(o, agora, piso, categoriasConvertidas)?.let { o to it } }
            .sortedByDescending { it.second }
            .take(5)
        for ((o, score) in candidatosRapidos) {
            verificar()
            val link = "https://shopee.com.br/product/${o.shopId}/${o.itemId}"
            val p = try {
                complementar(o.aplicar(Produto(origem = link), agora))
            } catch (e: ErroShopeeApi) {
                if (!e.transitorio) throw e
                continue
            } catch (_: IOException) {
                continue
            }
            if (!p.descricao.isNullOrBlank() && FiltroRelevanciaProduto.avaliar(p).podeGarimpar) {
                return ProdutoGarimpado(
                    p,
                    JSONObject()
                        .put("fonte", "api_top_ams")
                        .put("score", score)
                        .put("categoria_roi", categoriaCampea)
                        .put("coletado_em", agora)
                        .toString(),
                )
            }
        }

        // 2. Fallback para feeds oficiais + ofertas gerais (preserva cursor e compatibilidade)
        var verificadas = 0
        val ofertasVistas = mutableSetOf<String>()
        for (feed in ordenarFeeds(feeds).take(2)) {
            verificar()
            var cursor = cursorInicial.alinhar(feed)
            persistir(cursor)
            try {
                for (lote in 0 until 3) {
                    verificar()
                    val pagina = api.dadosFeed(feed.id, cursor.offset, 60)
                    val candidatos = pagina.itens.filter { item ->
                        !item.removido && item.itemId !in conhecidos && (item.nota ?: 0.0) >= 4.7 &&
                            item.descricao.trim().length >= 20 && item.imagens.isNotEmpty() &&
                            FiltroRelevanciaProduto.avaliar(item.titulo, item.descricao, item.categorias.joinToString(" ")).podeGarimpar
                    }
                    val aprovados = mutableListOf<Pair<Produto, Double>>()
                    for (item in candidatos.take((6 - verificadas).coerceAtLeast(0))) {
                        verificar()
                        val base = item.produto() ?: continue
                        if (!ofertasVistas.add(item.itemId)) continue
                        verificadas++
                        val oferta = api.ofertas(itemId = item.itemId, shopId = base.lojaId, limit = 1).firstOrNull {
                            it.itemId == item.itemId && it.shopId == base.lojaId
                        } ?: continue
                        val nota = RankingCatalogo.pontuar(oferta, agora, piso, categoriasConvertidas) ?: continue
                        val p = oferta.aplicar(base, agora)
                        if (FiltroRelevanciaProduto.avaliar(p).podeGarimpar) aprovados += p to nota
                    }
                    // Só avança depois das consultas: interrupção/erro preserva o lote para retomar.
                    verificar()
                    cursor = cursor.avancar(pagina)
                    persistir(cursor)
                    aprovados.maxByOrNull { it.second }?.let { (produto, score) ->
                        return ProdutoGarimpado(produto, JSONObject().put("fonte", "api_feed")
                            .put("feed", feed.nome).put("data", feed.data).put("score", score).put("coletado_em", agora).toString())
                    }
                    if (!pagina.temMais || verificadas >= 6) break
                }
            } catch (e: ErroShopeeApi) {
                if (!e.transitorio) throw e
                avisar("Feed indisponível; tentando outra fonte oficial.")
            }
        }
        verificar()
        // Fallback continua no HTTP. Nunca abre a Shopee/clipboard ao falhar a API.
        val ofertas = try { api.ofertas(limit = 30) } catch (e: ErroShopeeApi) {
            if (!e.transitorio) throw e
            val loja = api.lojas(null).firstOrNull() ?: return null
            api.ofertas(shopId = loja.shopId, limit = 30)
        }
        val elegiveis = ofertas.filter { it.itemId !in conhecidos }
            .mapNotNull { o -> RankingCatalogo.pontuar(o, agora, piso, categoriasConvertidas)?.let { o to it } }
            .sortedByDescending { it.second }.take(3)
        for ((o, _) in elegiveis) {
            verificar()
            val link = "https://shopee.com.br/product/${o.shopId}/${o.itemId}"
            val p = try {
                complementar(o.aplicar(Produto(origem = link), agora))
            } catch (e: ErroShopeeApi) {
                if (!e.transitorio) throw e
                continue
            } catch (_: IOException) {
                continue
            }
            if (!p.descricao.isNullOrBlank() && FiltroRelevanciaProduto.avaliar(p).podeGarimpar)
                return ProdutoGarimpado(p, JSONObject().put("fonte", "api_ofertas_fallback").put("coletado_em", agora).toString())
        }
        return null
    }
}
