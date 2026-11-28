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

internal data class AvisoComissaoProducao(
    val bloquear: Boolean,
    val motivo: String,
)

/**
 * Validação antecipada de comissão mínima e expiração da oferta Shopee
 * ANTES de iniciar chamadas pesadas de IA ou consumir créditos do Flow/Gemini.
 */
internal object ValidadorComissaoEntrada {
    fun avaliarAntesDeProduzir(
        produto: Produto,
        pisoMinimo: Double,
        agoraMs: Long = System.currentTimeMillis(),
    ): AvisoComissaoProducao? {
        val expira = produto.ofertaExpiraEm
        if (expira != null && expira > 0L && expira <= agoraMs) {
            return AvisoComissaoProducao(
                bloquear = true,
                motivo = "Oferta Shopee vencida; produção interrompida antes de gastar créditos.",
            )
        }
        if (produto.dadosApiAtualizadosEm == null) return null
        val pct = produto.comissaoPct
        if (pct == null || !pct.isFinite() || pct <= 0.0) {
            return AvisoComissaoProducao(
                bloquear = true,
                motivo = "Comissão Shopee zerada ou não confirmada; produção bloqueada para economizar créditos.",
            )
        }
        if (pisoMinimo.isFinite() && pisoMinimo > 0.0 && pct < pisoMinimo) {
            val atualFmt = ResumoFinanceiroShopee.percentual(pct)
            val pisoFmt = ResumoFinanceiroShopee.percentual(pisoMinimo)
            return AvisoComissaoProducao(
                bloquear = true,
                motivo = "Comissão Shopee ($atualFmt) abaixo do piso mínimo configurado ($pisoFmt); produção bloqueada.",
            )
        }
        return null
    }
}
