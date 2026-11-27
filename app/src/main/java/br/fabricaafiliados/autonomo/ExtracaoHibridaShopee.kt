package br.fabricaafiliados.autonomo

import android.content.Context
import okhttp3.HttpUrl.Companion.toHttpUrl

internal fun interface EstrategiaExtracaoProduto { fun extrair(p: Produto): Produto }

/** API informa identidade/capa; página só complementa descrição e galeria. */
internal class ExtracaoHibridaShopee(
    private val api: CatalogoShopee,
    private val resolver: (String) -> String,
    private val pagina: (Produto) -> Produto,
    private val agora: () -> Long = System::currentTimeMillis,
) : EstrategiaExtracaoProduto {
    override fun extrair(p: Produto): Produto {
        val canonica = resolver(p.urlCanonica ?: p.origem)
        val ids = requireNotNull(LinkShopee.ids(canonica.toHttpUrl())) { "Link sem identidade Shopee." }
        val base = p.copy(urlCanonica = canonica, lojaId = ids.first, itemId = ids.second)
        val oferta = api.ofertas(itemId = ids.second, shopId = ids.first, limit = 1).firstOrNull {
            it.itemId == ids.second && it.shopId == ids.first
        }
        val enriquecido = oferta?.aplicar(base, agora()) ?: base
        val paginaExtraida = runCatching { pagina(enriquecido) }.getOrDefault(enriquecido)
        val imagens = (ShopeeGraphql.strings(org.json.JSONArray(enriquecido.imagens)) +
            ShopeeGraphql.strings(org.json.JSONArray(paginaExtraida.imagens))).filter(ShopeeGraphql::imagemValida).distinct()
        val complemento = paginaExtraida.copy(imagens = org.json.JSONArray(imagens).toString(),
            descricao = enriquecido.descricao?.takeIf(String::isNotBlank) ?: paginaExtraida.descricao)
        return oferta?.aplicar(complemento, agora()) ?: complemento
    }
}

internal object ExtracaoProdutoShopee {
    fun extrair(c: Context, p: Produto): Produto {
        val precisa = p.titulo.isNullOrBlank() || p.imagens.isBlank() || p.imagens == "[]"
        val legado = EstrategiaExtracaoProduto { origem ->
            if (!precisa && !origem.descricao.isNullOrBlank()) origem
            else try { ExtratorShopee.extrair(origem) } catch (e: Exception) { if (precisa) throw e else origem }
        }
        if (!ConfigShopeeApi.ativa(c)) return legado.extrair(p)
        return try {
            val api = requireNotNull(ConfigShopeeApi.cliente(c))
            ExtracaoHibridaShopee(api, ExtratorShopee::resolverAnuncio, ExtratorShopee::extrair).extrair(p)
        } catch (_: ErroShopeeApi) {
            FabricaLog.w("ExtratorShopee", "API indisponível: usando extração pública e conferência de fotos.")
            legado.extrair(p)
        }
    }
}
