package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class StoryboardPartesTest {
    private val roteiro = "Veja este organizador. Separe os talheres. Clica no carrinho."
    private val planoFlow = PlanoStoryboard(GeradorStoryboard.GEMINI, GeradorStoryboard.FLOW)

    @Test fun flowPedeTresClipesComPaineisDistintosDaMesmaImagem() {
        val prompts = PromptFlow.videosStoryboardFlow("Organizador", "Reference", roteiro)
        assertEquals(3, prompts.size)
        for ((i, p) in prompts.withIndex()) {
            assertTrue(p.contains("scene ${i + 1} of 3"))
            assertTrue(p.contains("6-second"))
            assertTrue(p.contains("SAME supplied storyboard"))
            assertTrue(p.contains("Silent commercial video"))
            assertFalse(p.contains("AUDIO REQUIRED"))
            assertFalse(p.contains("one 10-second"))
        }
        assertTrue(prompts[0].contains("ONLY panels 1-2"))
        assertTrue(prompts[1].contains("ONLY panels 3-5"))
        assertTrue(prompts[2].contains("ONLY panel 6"))
        assertTrue(PromptFlow.storyboardComercial("Organizador", "Reference", roteiro).contains("ONE image containing all six panels"))
    }

    @Test fun geminiConservaUmVideoComRoteiroCompletoEVoz() {
        val prompt = PromptFlow.videoStoryboard("Organizador", "Reference", roteiro, "Voz clara", GeradorStoryboard.GEMINI)
        assertTrue(prompt.contains("one 10-second"))
        assertTrue(prompt.contains("all 6 storyboard scenes"))
        assertTrue(prompt.contains("AUDIO REQUIRED"))
        assertEquals(1, Regex(Regex.escape(roteiro)).findAll(prompt).count())
    }

    @Test fun pacotesNovosEAntigosConservamQuantidadeDePedidosAoReabrir() {
        for (plano in PlanoStoryboard.combinacoes) {
            val prompts = if (plano.video == GeradorStoryboard.FLOW)
                PromptFlow.videosStoryboardFlow("Organizador", "Reference", roteiro)
            else listOf(PromptFlow.videoStoryboard("Organizador", "Reference", roteiro, "Voz clara", plano.video))
            val p = PacoteFlow(1, 123, prompts, motor = "storyboard", storyboard = plano)
            assertEquals(p, FlowRepositorio.decodificar(p.id, FlowRepositorio.codificar(p)))
            val antigo = p.copy(prompts = listOf("Pedido antigo já enviado"))
            assertEquals(antigo, FlowRepositorio.decodificar(antigo.id, FlowRepositorio.codificar(antigo)))
        }
        val comercial = PacoteFlow(1, 124, listOf("gancho", "detalhe", "fechamento"),
            motor = "flow", modoComercialStoryboard = true,
            storyboard = PlanoStoryboard(GeradorStoryboard.FLOW, GeradorStoryboard.FLOW))
        assertEquals(comercial, FlowRepositorio.decodificar(1, FlowRepositorio.codificar(comercial)))
        val antigoComercial = comercial.copy(prompts = listOf("Pedido antigo"), storyboard = null)
        assertEquals(antigoComercial, FlowRepositorio.decodificar(1, FlowRepositorio.codificar(antigoComercial)))
    }

    @Test fun geminiNaoAceitaPacoteComVideoDividido() {
        val invalido = PacoteFlow(1, 123, listOf("um", "dois", "tres"), motor = "storyboard",
            storyboard = planoFlow.copy(video = GeradorStoryboard.GEMINI))
        assertThrows(IllegalArgumentException::class.java) {
            FlowRepositorio.decodificar(1, FlowRepositorio.codificar(invalido))
        }
    }
}
