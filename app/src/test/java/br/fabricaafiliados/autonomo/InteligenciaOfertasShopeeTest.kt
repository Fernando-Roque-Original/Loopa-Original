package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class InteligenciaOfertasShopeeTest {
    private fun prod(
        id: String,
        titulo: String,
        preco: Double = 79.9,
        vendas: Int = 120,
        comissao: Double = 0.14,
        nota: Double = 4.8,
    ) = Produto(
        origem = "https://shopee.com.br/product/100/$id",
        urlCanonica = "https://shopee.com.br/product/100/$id",
        lojaId = "100",
        itemId = id,
        titulo = titulo,
        precoMin = preco,
        precoMax = preco,
        vendas = vendas,
        comissaoPct = comissao,
        comissaoValor = preco * comissao,
        nota = nota,
    )

    @Test fun filtraBaixaConversaoEIndisponiveisNoCelular() {
        assertTrue(InteligenciaOfertasShopee.ehBaixaConversaoVideo("Link de pagamento diferença de valor"))
        assertTrue(InteligenciaOfertasShopee.ehBaixaConversaoVideo("Taxa de frete adicional"))
        assertTrue(InteligenciaOfertasShopee.ehBaixaConversaoVideo("Manual PDF digital"))
        assertTrue(InteligenciaOfertasShopee.ehBaixaConversaoVideo("Organizador de cozinha esgotado"))
        assertFalse(InteligenciaOfertasShopee.ehBaixaConversaoVideo("Organizador Giratório Acrílico Cozinha"))
    }

    @Test fun ranqueiaPorApeloVisualImpulsoEDiversidadeDeSubcategoria() {
        val lista = listOf(
            prod("1", "Link de pagamento frete", preco = 10.0, vendas = 999),
            prod("2", "Organizador Giratório Magnético Cozinha Inox", preco = 89.9, vendas = 200),
            prod("3", "Organizador Porta Tempero Giratório Cozinha", preco = 85.0, vendas = 195),
            prod("4", "Luminária LED Portátil com Sensor Recarregável", preco = 79.9, vendas = 180),
        )
        val ranqueado = InteligenciaOfertasShopee.ranquearComDiversidade(lista)
        assertEquals(3, ranqueado.size) // link de pagamento descartado
        assertEquals("2", ranqueado[0].first.itemId)
        // A luminária (outra subcategoria) sobe à frente do segundo organizador pela penalidade de diversidade
        assertEquals("4", ranqueado[1].first.itemId)
        assertEquals("3", ranqueado[2].first.itemId)
    }
}
