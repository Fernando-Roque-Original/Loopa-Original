package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class PromptFlowTest {
    private fun regras(c: String) {
        for (regra in listOf("9:16", "720x1280", "30 fps", "reference-framed shot", "actual visible image", "No faces", "hidden surfaces", "No added text", "time zero", "CONFIRA JÁ", PromptFlow.NEGATIVO)) {
            assertTrue("Regra ausente: $regra", c.contains(regra))
        }
    }

    @Test fun todosOsPedidosIncluindoCorrecaoMantemProdutoReconhecivelSemAcaoInventada() {
        val pedidos = PromptFlow.cenas("Produto", "POV", "roteiro") + PromptFlow.gemini("Produto", "POV", "roteiro")
        (pedidos + pedidos.map { PromptFlow.corrigir(it, listOf("Não foi possível reconhecer o produto.")) }).forEach {
            assertTrue(it.contains("No texture close-ups"))
            assertTrue(it.contains("Never add hands"))
            assertTrue(it.contains("A still photo proves appearance, not an action"))
            assertTrue(it.contains("Preserve the entire product silhouette"))
            assertTrue(it.contains("PRESERVE MARKINGS PRINTED ON THE PHYSICAL PRODUCT"))
            assertTrue(it.contains("NEVER show clothes or objects floating"))
            assertTrue(it.contains("faceless mannequin"))
            assertTrue(it.contains("clean bed"))
            assertTrue(it.contains("NO FLOATING OR LEVITATING CLOTHES OR OBJECTS"))
            assertFalse(it.contains("quick drop"))
            assertFalse(it.contains("Hands demonstrate"))
            assertFalse(it.contains("use a close crop"))
        }
        assertTrue(RegrasUgc.instrucao.contains("Proibido roupas ou objetos flutuando"))
        assertTrue(RegrasUgc.instrucao.contains("manequim liso sem rosto"))
    }
    @Test fun duasCenasMantemSeisSegundosComReferenciaSemDescricoesInventadas() {
        val cenas = PromptFlow.cenas("Organizador Azul", "Invented green hidden buttons", "Roteiro em português")
        assertEquals(2, cenas.size)
        assertNotEquals(cenas[0], cenas[1])
        for (c in cenas) {
            regras(c)
            assertTrue(c.contains("6-second"))
            assertFalse(c.contains("8-second"))
            assertFalse(c.contains("Organizador Azul"))
            assertFalse(c.contains("Invented green hidden buttons"))
            assertFalse("Prompt não deve ter indentação acidental", c.lines().any { it.startsWith("    ") })
        }
        assertTrue(cenas[0].contains("1.5-6.0s"))
        assertTrue(cenas[1].contains("3.5-6.0s"))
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
    @Test fun imagensSaoReferenciaObrigatoriaEGeminiAceitaTresVistasSemMisturarVariantes() {
        val gemini = PromptFlow.gemini("Vestido", "POV", "roteiro")
        assertTrue(gemini.contains("Use ALL attached reference photos (up to three)"))
        assertTrue(gemini.contains("Never combine different variants"))
        assertTrue(gemini.contains("numbered contact sheet"))
        assertFalse(PromptFlow.cenas("Vestido", "POV", "roteiro").any { it.contains("up to three") })
        assertTrue(RegrasUgc.instrucao.contains("referência visual obrigatória"))
        assertTrue(RegrasUgc.instrucao.contains("TODAS as cenas"))
    }

}
