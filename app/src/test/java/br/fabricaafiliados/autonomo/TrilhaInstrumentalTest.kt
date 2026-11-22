package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class TrilhaInstrumentalTest {
    @Test fun sorteioUsaCatalogoTodoSemRepeticaoConsecutiva() {
        val random = Random(2026)
        var ultima: String? = null
        val vistas = mutableSetOf<String>()
        repeat(100) {
            val faixa = TrilhaInstrumental.escolher(ultima, random)
            assertNotEquals(ultima, faixa)
            assertTrue(faixa in TrilhaInstrumental.faixas)
            vistas += faixa
            ultima = faixa
        }
        assertEquals(TrilhaInstrumental.faixas.toSet(), vistas)
    }
}
