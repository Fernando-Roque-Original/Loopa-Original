package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class RoiShopeeTest {
    private fun c(id:String,item:String,valor:Double,status:String="PENDING",quando:Long=100) =
        ConversaoShopee(id,item,"o","Produto",valor,999.0,status,quando,200)
    @Test fun somaComissaoDoItemSemDuplicarTotalDoPedidoEIgnoraCanceladas() {
        val itens = listOf(c("a","1",2.0),c("a","2",3.0,"COMPLETED"),c("b","1",90.0,"CANCELLED"))
        val resumo = RoiShopee.resumir(itens+itens, emptyList())
        assertEquals(2.0,resumo.pendentes,.001); assertEquals(3.0,resumo.validadas,.001)
        assertEquals(5.0,resumo.semPostagem,.001)
        assertEquals(2,resumo.produtos.size)
    }
    @Test fun soAtribuiParaPublicadaAntesDaCompraEUsaUltimaPostagemSemDuplicarCategoria() {
        val posts = listOf(AtribuicaoShopee(1,"1",50_000,"gemini",listOf("10","11")),
            AtribuicaoShopee(2,"1",90_000,"flow",listOf("10","11")),
            AtribuicaoShopee(3,"1",110_000,"local",listOf("10","11")))
        val resumo = RoiShopee.resumir(listOf(c("a","1",5.0)),posts)
        assertEquals(mapOf("flow" to 5.0),resumo.motores); assertEquals(mapOf("10" to 5.0),resumo.categorias)
        assertEquals(0.0,resumo.semPostagem,.001)
    }
    @Test fun statusDesconhecidoNaoViraComissaoValidadaNemBonusDeRanking() {
        val resumo = RoiShopee.resumir(listOf(c("a","1",5.0,"NOVO_STATUS")),emptyList())
        assertEquals(0.0,resumo.validadas,.001); assertEquals(5.0,resumo.semStatusConhecido,.001)
        assertFalse(RoiShopee.aceita("NOVO_STATUS")); assertTrue(resumo.produtos.isEmpty())
    }
}
