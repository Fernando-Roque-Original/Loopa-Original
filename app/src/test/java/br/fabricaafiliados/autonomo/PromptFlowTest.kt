package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class PromptFlowTest {
    private fun regras(c: String) {
        for (regra in listOf("9:16", "720x1280", "30 fps", "first-person POV", "actual visible image", "No faces", "hidden surfaces", "No added text", "time zero", "CONFIRA JÁ", PromptFlow.NEGATIVO)) {
            assertTrue("Regra ausente: $regra", c.contains(regra))
        }
    }
    @Test fun duasCenasMantemOitoSegundosComReferenciaSemDescricoesInventadas() {
        val cenas = PromptFlow.cenas("Organizador Azul", "Invented green hidden buttons", "Roteiro em português")
        assertEquals(2, cenas.size)
        assertNotEquals(cenas[0], cenas[1])
        for (c in cenas) {
            regras(c)
            assertTrue(c.contains("8-second"))
            assertFalse(c.contains("Organizador Azul"))
            assertFalse(c.contains("Invented green hidden buttons"))
        }
    }
    @Test fun geminiUnicoDezSegundosComAsTresFasesETituloSemContaminarImagem() {
        val prompt = PromptFlow.gemini("Disney Marvel Avengers Motorola PRETO", "Rotate to show an invented back button", "Narração")
        regras(prompt)
        for (nome in listOf("Disney", "Marvel", "Avengers", "Motorola", "PRETO", "invented back button")) assertFalse(prompt.contains(nome))
        assertTrue(prompt.contains("10-second"))
        assertTrue(prompt.contains("0.0-1.5s"))
        assertTrue(prompt.contains("1.5-7.0s"))
        assertTrue(prompt.contains("7.0-10.0s"))
        assertTrue(prompt.contains("fade to black ending at 10.0s"))
    }
}
