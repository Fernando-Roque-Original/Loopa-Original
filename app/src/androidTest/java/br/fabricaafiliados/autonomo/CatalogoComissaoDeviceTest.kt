package br.fabricaafiliados.autonomo

import android.os.Bundle
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Opt-in e somente leitura: nunca enfileira produtos, gera mídia ou publica. */
class CatalogoComissaoDeviceTest {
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
