package br.fabricaafiliados.autonomo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A busca da Shopee tem de casar com o anuncio de verdade.
 *
 * O bug original: [ExtratorShopee.nomeCurto] jogava fora palavras como "com" e
 * cortava em 5, transformando
 * "Organizador Movel Com 4 Prateleiras Para Diversos Itens Com Rodinha" em
 * "organizador movel prateleiras para diversos". Essa string nao existe na
 * Shopee, entao nenhum produto era vinculado e o video saia com a legenda
 * errada.
 */
class NomeCurtoTest {

    @Test
    fun `preserva o comeco do titulo como ele e escrito`() {
        val titulo = "Organizador Movel Com 4 Prateleiras Para Diversos Itens Com Rodinha"
        assertEquals("Organizador Movel Com 4 Prateleiras Para", ExtratorShopee.nomeCurto(titulo))
    }

    @Test
    fun `nao remove a palavra com do meio do titulo`() {
        val busca = ExtratorShopee.nomeCurto("Suporte De Mesa Com Ajuste De Altura Para Fone")
        assertTrue("perdeu o 'Com': $busca", busca.contains("Com"))
    }

    @Test
    fun `busca e um prefixo do titulo original`() {
        val titulo = "Kit 2 Tapete De Banheiro Antiderrapante Absorvente"
        val busca = ExtratorShopee.nomeCurto(titulo)
        assertTrue("'$busca' nao e prefixo de '$titulo'", titulo.startsWith(busca))
    }

    @Test
    fun `titulo curto e devolvido inteiro`() {
        assertEquals("Panela De Pressao", ExtratorShopee.nomeCurto("Panela De Pressao"))
    }

    @Test
    fun `respeita o limite de palavras`() {
        val busca = ExtratorShopee.nomeCurto("um dois tres quatro cinco seis sete oito", maxPalavras = 3)
        assertEquals("um dois tres", busca)
    }

    @Test
    fun `titulo vazio nao quebra`() {
        assertEquals("", ExtratorShopee.nomeCurto(""))
        assertEquals("", ExtratorShopee.nomeCurto("   "))
    }

    @Test
    fun `pontuacao vira espaco sem colar palavras`() {
        val busca = ExtratorShopee.nomeCurto("Fone Bluetooth - TWS/Pro (Preto) Com Case")
        assertEquals("Fone Bluetooth TWS Pro Preto Com", busca)
    }
}
