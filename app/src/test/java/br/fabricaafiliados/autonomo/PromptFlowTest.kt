package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class PromptFlowTest {
    private val fala = "Organizador pra separar os talheres? São dois compartimentos para manter cada tipo no seu lugar na gaveta. Clica no carrinho."
    private fun pedidos() = PromptFlow.cenas("Organizador", "POV", fala) + PromptFlow.gemini("Organizador", "POV", fala)

    @Test fun identidadeEMovimentoSeguroValemInclusiveNaCorrecao() {
        for (base in pedidos()) for (p in listOf(base, PromptFlow.corrigir(base, listOf("Cor alterada")))) {
            assertTrue(p.contains("sole visual source of truth"))
            assertTrue(p.contains("Do not invent unseen angles"))
            assertTrue(p.contains("NO TEXTURE ZOOM"))
            assertTrue(p.contains("NO MACRO"))
            assertTrue(p.contains("Only hands and the product"))
            assertTrue(p.contains("NO FLOATING OR LEVITATING"))
            assertFalse(p.contains("Never add hands"))
            assertFalse(p.contains("gentle detail close-up"))
            assertTrue(p.contains(PromptFlow.NEGATIVO))
        }
    }
    @Test fun geminiRecebeUmaFaixaDeFalaEFlowRecebeSomenteVisual() {
        val gemini = PromptFlow.gemini("Organizador", "POV", fala, "Voz clara")
        assertTrue(gemini.contains(fala))
        assertTrue(gemini.contains("AUDIO REQUIRED"))
        assertTrue(gemini.contains("ONCE, only at the end"))
        assertTrue(gemini.contains("Do not restart"))
        val storyboard = PromptFlow.videoStoryboard("Organizador", "POV", fala, "", GeradorStoryboard.GEMINI)
        assertEquals(1, Regex(Regex.escape("Clica no carrinho.")).findAll(storyboard).count())
        PromptFlow.cenas("Organizador", "POV", fala).forEach {
            assertTrue(it.contains("Silent video")); assertFalse(it.contains("AUDIO REQUIRED"))
        }
    }
    @Test fun timelineTemTresFasesComProdutoDesdeZero() {
        val p = PromptFlow.gemini("Organizador", "POV", fala)
        for (s in listOf("9:16", "30 fps", "10-second", "0.0-1.5s", "1.5-7.0s", "7.0-10.0s", "NO FADE-IN", "fade to black ending at 10.0s")) assertTrue(s, p.contains(s))
        assertTrue(p.contains("SEO post caption is separate"))
    }
    @Test fun tresReferenciasRecebemPapeisSemObrigarVariantesIncompativeis() {
        pedidos().forEach {
            assertTrue(it.contains("Do not automatically choose the first photo"))
            assertTrue(it.contains("Assign each compatible reference to a different shot"))
            assertTrue(it.contains("Never combine different variants"))
            assertTrue(it.contains("If there is only one usable photo"))
        }
    }
    @Test fun tituloETextoVisualLivreNaoContaminamProdutoOuMarcas() {
        val p = PromptFlow.gemini("Disney Marvel Avengers Motorola PRETO", "Invented green hidden buttons", fala)
        for (s in listOf("Disney", "Marvel", "Avengers", "Motorola", "PRETO", "Invented green")) assertFalse(s, p.contains(s))
    }
    @Test fun flowMantemDoisOuTresPedidosDiferentesDeSeisSegundos() {
        for (n in 2..3) {
            val p = PromptFlow.cenas("Organizador", "POV", fala, quantidadeCenas = n)
            assertEquals(n, p.size); assertEquals(n, p.toSet().size)
            p.forEachIndexed { i, s -> assertTrue(s.contains("6-second")); assertTrue(s.contains("scene ${i+1} of $n")) }
        }
    }
    @Test fun roupaNoStoryboardPermiteModeloSemRostoNemLadosOcultos() {
        for (g in GeradorStoryboard.entries) {
            val p = PromptFlow.videoStoryboard("Vestido", "POV", fala, "", g, roupaComModelo = true)
            assertTrue(p.contains("one adult male or female model"))
            assertTrue(p.contains("Crop the face out"))
            assertTrue(p.contains("never turn to an unphotographed side"))
            assertFalse(p.contains("DO NOT GENERATE THE HUMAN MODEL"))
            assertFalse(p.contains("Only hands and the product may appear"))
        }
        val imagem = PromptFlow.storyboardComercial("Vestido", "POV", roupaComModelo = true)
        assertTrue(imagem.contains("EXACT referenced garment"))
        assertTrue(imagem.contains("NO TEXTURE ZOOM"))
    }
}
