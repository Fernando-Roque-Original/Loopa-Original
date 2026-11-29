package br.fabricaafiliados.autonomo

import android.os.Bundle
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import kotlinx.coroutines.runBlocking

/** Opt-in e somente leitura: nunca enfileira produtos, gera mídia ou publica. */
class CatalogoComissaoDeviceTest {
    @Test fun diagnosticaFarmacaoSemEnfileirar() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("diagnosticarFarmacao") == "true")
        val inst = InstrumentationRegistry.getInstrumentation()
        val c = inst.targetContext
        val api = requireNotNull(ConfigShopeeApi.cliente(c))
        val cfg = ModoFarmacao.sessao(c)?.config ?: ModoFarmacao.configuracao(c)
        val conhecidos = FabricaDb.obter(c).dao().todosProdutos().mapNotNull {
            LinkShopee.identidade(it)?.let { par -> "${par.first}:${par.second}" }
        }.toSet()
        val motivos = linkedMapOf<String, Int>()
        var lidos = 0
        val observado = object : CatalogoShopee by api {
            override fun ofertas(itemId: String?, shopId: String?, keyword: String?, page: Int,
                limit: Int, fresco: Boolean, sortType: Int?, listType: Int?, isAMSSeller: Boolean?,
                isKeySeller: Boolean?, productCatId: Long?): List<OfertaShopee> {
                return api.ofertas(itemId, shopId, keyword, page, limit, fresco, sortType, listType,
                    isAMSSeller, isKeySeller, productCatId).also { ofertas ->
                    lidos += ofertas.size
                    for (o in ofertas) {
                        val p = o.aplicar(Produto(origem = "https://shopee.com.br/product/${o.shopId}/${o.itemId}"), System.currentTimeMillis())
                        val recusaOferta = GuardaOfertaShopee.avaliar(o, System.currentTimeMillis(), ConfigShopeeApi.piso(c))
                        val motivo = when {
                            "${o.shopId}:${o.itemId}" in conhecidos -> "já conhecido"
                            recusaOferta != null -> recusaOferta
                            o.nota == null || o.nota !in 4.7..5.0 -> "nota abaixo de 4,7 ou ausente"
                            (o.vendas ?: 0) < 20 -> "menos de 20 vendas ou ausentes"
                            o.imagem == null -> "foto ausente ou rejeitada"
                            !FiltroRelevanciaProduto.avaliar(p).podeGarimpar -> "relevância/kit sortido"
                            !cfg.aceita(TipoFarmacao.de(p), emptyMap()) -> "tipo excluído"
                            RankingFarmacao.ordenar(listOf(p), cfg, emptyMap()).isEmpty() -> "outro filtro do ranking"
                            else -> "elegível"
                        }
                        motivos[motivo] = (motivos[motivo] ?: 0) + 1
                    }
                }
            }
        }
        var primeiraOferta: CandidatoFarmacao? = null
        for (pagina in 1..3) {
            val candidatos = CatalogoFarmacao.buscar(observado, cfg, emptyMap(), conhecidos, pagina,
                ConfigShopeeApi.piso(c), System.currentTimeMillis()) {}
            if (primeiraOferta == null) primeiraOferta = candidatos.firstOrNull()
            inst.sendStatus(0, Bundle().apply { putString("stream", "\nFARMACAO pagina=$pagina candidatos=${candidatos.size}\n") })
        }
        val revalidado = primeiraOferta?.let {
            CatalogoFarmacao.revalidar(api, it, cfg, emptyMap(), ConfigShopeeApi.piso(c), System.currentTimeMillis()) {}
        } != null
        inst.sendStatus(0, Bundle().apply { putString("stream", "\nFARMACAO ofertasLidas=$lidos motivos=$motivos primeiroCandidatoRevalidado=$revalidado; somente leitura\n") })
        assertTrue("O catálogo não devolveu ofertas nas três páginas.", lidos > 0)
    }

    @Test fun listaLojasEPreparaImportacaoNaApiReal() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("validarCatalogo") == "true")
        val inst = InstrumentationRegistry.getInstrumentation()
        val c = inst.targetContext
        val api = requireNotNull(ConfigShopeeApi.cliente(c))
        val loja = api.lojas(null, sortType = ShopeeGraphql.SORT_LOJA_MAIOR_COMISSAO).first()
        val resultado = ImportacaoLojaShopee.buscarProdutosDaLoja(c, "https://shopee.com.br/shop/${loja.shopId}")
        assertEquals(loja.shopId, resultado.shopId)
        assertTrue(resultado.produtos.isNotEmpty())
        assertTrue(resultado.produtos.all { it.lojaId == loja.shopId })
        inst.sendStatus(0, Bundle().apply { putString("stream",
            "\nCATALOGO: lojas OK; importacaoPreparada=${resultado.produtos.size}; nenhum item enfileirado\n") })
    }
}
