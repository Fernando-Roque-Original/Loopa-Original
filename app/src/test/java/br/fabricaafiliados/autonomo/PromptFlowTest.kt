package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class PromptFlowTest {
    @Test fun duasCenasPreservamReferenciaVerticalEDistincaoDasAcoes() {
        val cenas = PromptFlow.cenas("Organizador Azul", "Close-up of the product in use", "Roteiro em português")
        assertEquals(2, cenas.size)
        assertNotEquals(cenas[0], cenas[1])
        for (c in cenas) {
            assertTrue(c.contains("9:16")); assertTrue(c.contains("8-second"))
            assertTrue(c.contains("Organizador Azul")); assertTrue(c.contains("attached product image"))
            assertTrue(c.contains("Preserve its exact shape")); assertTrue(c.contains("No added text"))
        }
    }
}
