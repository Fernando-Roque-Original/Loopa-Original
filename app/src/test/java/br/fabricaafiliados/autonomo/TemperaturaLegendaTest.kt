package br.fabricaafiliados.autonomo

import org.junit.Assert.assertThrows
import org.junit.Test

class TemperaturaLegendaTest {
    private val roteiro = "Organize seus itens com praticidade e veja cada detalhe deste produto em uso. Clica no carrinho laranja aqui embaixo"
    @Test fun grauCelsiusDoTituloNaoEhEmoji() {
        ConteudoUgc.validar(ConteudoUgc(roteiro, "Air Fryer Gaabor 200°C para preparar suas receitas #cozinha #casa", "Hands using the product"))
    }
    @Test fun continuaRecusandoEmojiPictograficoEMarcadorDeVerificacao() {
        for (emoji in listOf("🔥", "✅", "⭐", "☀️")) {
            assertThrows(IllegalArgumentException::class.java) {
                ConteudoUgc.validar(ConteudoUgc(roteiro, "Air Fryer Gaabor $emoji para receitas #cozinha #casa", "Hands using the product"))
            }
        }
    }
}
