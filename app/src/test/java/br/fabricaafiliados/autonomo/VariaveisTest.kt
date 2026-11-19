package br.fabricaafiliados.autonomo

import org.junit.Assert.assertEquals
import org.junit.Test

class VariaveisTest {

    /**
     * O padrao antigo (`\{[a-zA-Z_0-9]+}`) compilava no desktop e falhava no
     * Android. Este teste roda o mesmo padrao pela Regex da JVM; no aparelho o
     * ICU rejeita o `}` solto com "Syntax error in regexp pattern near index
     * 16". O valor esta em falhar aqui tambem caso o padrao volte a mudar.
     */
    @Test
    fun padraoCompilaEnaoDeixaChaveSolta() {
        val r = Variaveis.aplicar("texto {LEGENDA} fim", mapOf("LEGENDA" to "abc"))
        assertEquals("texto abc fim", r)
    }

    @Test
    fun substituiPlaceholdersConhecidos() {
        val texto = "Pesquisar {BUSCA} e usar {LEGENDA}"
        val r = Variaveis.aplicar(texto, mapOf("BUSCA" to "panela", "LEGENDA" to "top #a #b"))
        assertEquals("Pesquisar panela e usar top #a #b", r)
    }

    @Test
    fun aceitaChavesEmMaiusculaEMinuscula() {
        assertEquals("panela", Variaveis.aplicar("{busca}", mapOf("BUSCA" to "panela")))
        assertEquals("panela", Variaveis.aplicar("{BUSCA}", mapOf("busca" to "panela")))
    }

    /** Uma variavel sem valor deve ficar visivel, e nao sumir do texto. */
    @Test
    fun placeholderSemValorPermanece() {
        assertEquals("ir para {DESTINO} agora", Variaveis.aplicar("ir para {DESTINO} agora", emptyMap()))
    }

    /** Texto comum da Shopee tem acento, parenteses e simbolos: nao pode mudar. */
    @Test
    fun textoComumPassaIntacto() {
        for (t in listOf("Aba Live e Vídeo", "Criar vídeo (+)", "", "OK", "com.shopee.br:id/et_caption")) {
            assertEquals(t, Variaveis.aplicar(t, mapOf("X" to "y")))
        }
    }

    /**
     * Chave vazia nao e substituida, porque o padrao exige ao menos um
     * caractere. Ja uma chave dentro de outra e trocada pela interna, que e o
     * que a expressao faz: `{a{b}}` vira `{ax}`. Nenhum passo usa aninhamento,
     * entao o teste registra o comportamento em vez de exigir outro.
     */
    @Test
    fun chavesVaziasOuAninhadas() {
        assertEquals("{}", Variaveis.aplicar("{}", mapOf("" to "x")))
        assertEquals("{ax}", Variaveis.aplicar("{a{b}}", mapOf("b" to "x")))
    }
}
