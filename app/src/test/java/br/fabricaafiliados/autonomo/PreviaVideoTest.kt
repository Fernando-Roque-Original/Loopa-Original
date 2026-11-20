package br.fabricaafiliados.autonomo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A prévia da conferência ficava preta porque o contentor do vídeo não seguia a
 * proporção do arquivo: eram 280dp fixos para um 9:16.
 *
 * Medição no Redmi Note 8 (1080x2340, densidade 2,75) antes da correção:
 * VideoView em 433x770 px exibindo conteúdo 433x1540 px, com 99,69% dos pixels
 * pretos. Estas verificações travam o cálculo que substituiu a altura fixa.
 */
class PreviaVideoTest {

    @Test
    fun `vertical 1080x1920 rende nove dezesseis`() {
        assertEquals(1080f / 1920f, PreviaVideo.proporcao(1080, 1920), 1e-6f)
    }

    @Test
    fun `horizontal e quadrado nao sao forcados para nove dezesseis`() {
        assertEquals(1920f / 1080f, PreviaVideo.proporcao(1920, 1080), 1e-6f)
        assertEquals(1f, PreviaVideo.proporcao(1000, 1000), 1e-6f)
    }

    @Test
    fun `metadados sem tamanho caem no padrao nove dezesseis sem dividir por zero`() {
        assertEquals(9f / 16f, PreviaVideo.proporcao(0, 0), 1e-6f)
        assertEquals(9f / 16f, PreviaVideo.proporcao(1080, 0), 1e-6f)
        assertEquals(9f / 16f, PreviaVideo.proporcao(-1, -1), 1e-6f)
    }

    @Test
    fun `moldura do video vertical e grande na tela real do Redmi Note 8`() {
        // 1080 px de largura, densidade 2,75, margens de 16dp do layout + 16dp do
        // card em cada lado e 2 px de borda: 898 px de largura útil.
        val densidade = 2.75f
        val larguraDisponivel = (1080 - (2 * 16 + 2 * 16 + 2) * densidade).toInt()
        val alturaMaxima = (2340 * 0.62f).toInt()
        val proporcao = PreviaVideo.proporcao(1080, 1920)

        val (largura, altura) = PreviaVideo.moldura(larguraDisponivel, alturaMaxima, proporcao)

        assertEquals("a largura é a variável independente", larguraDisponivel, largura)
        assertTrue("a prévia precisa caber na tela: $altura > $alturaMaxima", altura <= alturaMaxima)

        // Antes: janela de 898 x dp(280)=770 px exibindo 898x1597 px de conteúdo,
        // ou seja 52% do vídeo fora do quadro. Depois: 898 x 1451 px.
        val alturaAntiga = 280 * densidade
        assertTrue(
            "a moldura cresceu de ${alturaAntiga.toInt()} px para $altura px?",
            altura > alturaAntiga * 1.8f
        )

        // O 9:16 puro pediria 1.597 px e estouraria o limite de 1.450 px, que é o
        // que mantém os botões de decisão visíveis. A proporção final fica em
        // 0,62 — a moldura antiga tinha 1,17 (mais larga que alta), e é essa
        // inversão que produzia a faixa preta.
        val proporcaoFinal = largura.toFloat() / altura
        assertTrue("moldura ainda larga demais: $proporcaoFinal", proporcaoFinal < 0.7f)
        assertTrue("moldura estreita demais: $proporcaoFinal", proporcaoFinal > 0.55f)
    }

    @Test
    fun `sem limite de altura a moldura sai no nove dezesseis exato`() {
        val (largura, altura) = PreviaVideo.moldura(898, 10_000, PreviaVideo.proporcao(1080, 1920))
        assertEquals(898, largura)
        // O truncamento de (898 / (9/16)) cai em 1596, não em 1597: meio pixel de
        // diferença que não aparece na tela.
        assertEquals(1596, altura)
        assertEquals(9f / 16f, largura.toFloat() / altura, 0.001f)
    }

    @Test
    fun `moldura de video horizontal nao estoura a altura maxima`() {
        val (largura, altura) = PreviaVideo.moldura(900, 1400, PreviaVideo.proporcao(1920, 1080))
        assertEquals(900, largura)
        assertTrue(altura in 1..1400)
        assertTrue("horizontal ocupa menos altura que largura", altura < largura)
    }

    @Test
    fun `moldura resiste a entradas degeneradas`() {
        val (l, a) = PreviaVideo.moldura(0, 0, 0f)
        assertTrue(l >= 1 && a >= 1)
    }
}
