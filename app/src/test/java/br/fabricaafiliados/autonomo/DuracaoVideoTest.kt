package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class DuracaoVideoTest {
    @Test fun variaPorRoteiroMantemDuracaoNaRemontagemEAlinhaAQuadros() {
        val alvos = (0..300).map { DuracaoVideo.alvoSeg("Produto $it. Confira o carrinho.") }
        assertTrue(alvos.distinct().size > 15)
        for (alvo in alvos) {
            assertTrue(alvo in 11.0..12.0)
            assertEquals((alvo * 30).toInt().toDouble(), alvo * 30, .00001)
        }
        assertEquals(DuracaoVideo.alvoSeg("Roteiro"), DuracaoVideo.alvoSeg("Roteiro"), 0.0)
    }

    @Test fun fotoNoFechamentoSegueDuracaoFinal() {
        assertEquals("between(t,8.05000,11.28000)", DirecaoComercial.janelaFoto(FotoIdentificacao.FINAL, 11.5))
        assertEquals("gte(t,0.20)*lt(t,11.68000)", DirecaoComercial.janelaFoto(FotoIdentificacao.FIXA, 11.9))
    }

    @Test fun cenasSemprePreenchemVideoEFechamentoSemCaudaAusente() {
        for (quantidade in 1..3) for (i in 0..100) {
            val alvo = DuracaoVideo.alvoSeg("Roteiro $i")
            val cenas = DuracaoVideo.cenas(quantidade, alvo)
            assertEquals(quantidade, cenas.size)
            assertEquals(alvo, cenas.sum(), .000001)
            assertTrue(cenas.all { it > 1.0 })
            for (audio in listOf(.2, 8.0, 10.0, 12.0)) {
                val plano = PlanejamentoAudioLocal.calcular(audio, alvo)
                assertEquals(alvo, plano.duracaoTotalSeg, 0.0)
                assertTrue(plano.duracaoFalaFinalSeg <= alvo - .2999)
                assertEquals(audio, plano.duracaoFalaFinalSeg * plano.tempoAudio, .000001)
            }
        }
    }
}
