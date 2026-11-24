package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class RitmoCenasTest {
    @Test fun tresFotosComCorteRapidoSemPerderTempoOuReferencia() {
        val plano = RitmoCenas.planejar(3, 10.1)
        assertEquals(.8, plano.first().duracaoSeg, .0001)
        assertEquals(setOf(0, 1, 2), plano.map { it.foto }.toSet())
        assertEquals(10.1, plano.sumOf { it.duracaoSeg }, .0001)
        assertTrue(plano.drop(1).all { it.duracaoSeg in 1.5..2.5 })
        assertTrue(plano.zipWithNext().all { (a, b) -> a.foto != b.foto })
    }

    @Test fun poucasFotosEAudioLongoNaoInventamTerceiraFotoNemCortamDuracao() {
        for (fotos in 1..3) for (duracao in listOf(.2, .8, 1.0, 6.5, 10.1, 14.5, 65.0, 180.0)) {
            val plano = RitmoCenas.planejar(fotos, duracao)
            assertEquals(duracao, plano.sumOf { it.duracaoSeg }, .0001)
            assertTrue(plano.all { it.foto in 0 until fotos && it.duracaoSeg > 0 })
            if (fotos == 1) assertEquals(1, plano.size)
        }
        for (invalido in listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertThrows(IllegalArgumentException::class.java) { RitmoCenas.planejar(3, invalido) }
        }
    }
}
