package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class NivelCriatividadeTest {
    private val roteiro = "Organizador pra separar os talheres? São dois compartimentos pra cada tipo no seu lugar. Clica no carrinho."

    private fun todos(nivel: NivelCriatividade): List<String> =
        PromptFlow.cenas("Organizador", "POV", roteiro, nivel = nivel) +
            PromptFlow.cenas("Organizador", "POV", roteiro, quantidadeCenas = 3, nivel = nivel) +
            PromptFlow.gemini("Organizador", "POV", roteiro, "Voz PT-BR", nivel) +
            PromptFlow.storyboardComercial("Organizador", "POV", roteiro, nivel = nivel) +
            PromptFlow.videoComercialStoryboard("Organizador", "POV", roteiro, nivel = nivel) +
            PromptFlow.videoStoryboard("Organizador", "POV", roteiro, "Voz PT-BR", GeradorStoryboard.GEMINI, nivel = nivel)

    @Test fun fielEhOPadraoEIgualAoPedidoSemNivel() {
        assertEquals(NivelCriatividade.FIEL, NivelCriatividade.PADRAO)
        assertEquals(NivelCriatividade.FIEL, NivelCriatividade.deNome(null))
        assertEquals(NivelCriatividade.FIEL, NivelCriatividade.deNome("INEXISTENTE"))
        assertEquals(NivelCriatividade.CRIATIVO, NivelCriatividade.deNome("CRIATIVO"))
        assertEquals(PromptFlow.gemini("Organizador", "POV", roteiro, "Voz"),
            PromptFlow.gemini("Organizador", "POV", roteiro, "Voz", NivelCriatividade.FIEL))
        assertEquals(PromptFlow.cenas("Organizador", "POV", roteiro),
            PromptFlow.cenas("Organizador", "POV", roteiro, nivel = NivelCriatividade.FIEL))
        assertEquals(PromptFlow.corrigir("x", listOf("cor")), PromptFlow.corrigir("x", listOf("cor"), NivelCriatividade.FIEL))
    }

    @Test fun identidadeDoProdutoEhMantidaEmTodosOsNiveis() {
        NivelCriatividade.entries.forEach { nivel ->
            todos(nivel).forEach { p ->
                assertTrue("$nivel sem NEGATIVO", p.contains(PromptFlow.NEGATIVO))
                assertFalse("$nivel permite rosto", p.contains("faces are allowed", ignoreCase = true))
                // O pedido da imagem do storyboard não é vídeo; os demais exigem início imediato.
                if (!p.startsWith("Create a single vertical 9:16 photorealistic UGC commercial storyboard"))
                    assertTrue("$nivel sem início imediato", p.contains("no fade-in", ignoreCase = true))
            }
            (PromptFlow.cenas("Organizador", "POV", roteiro, nivel = nivel) + PromptFlow.gemini("Organizador", "POV", roteiro, "", nivel)).forEach { p ->
                assertTrue(p.contains("sole visual source of truth"))
                assertTrue(p.contains("NEVER show clothes or objects floating"))
                assertTrue(p.contains("A still photo proves appearance, not an action"))
                assertTrue(p.contains("Do not reinterpret, simplify or redesign"))
                assertTrue(p.contains("Do not invent unseen angles"))
                assertTrue(p.contains("Never include prices"))
                assertTrue(p.contains("CONFIRA JÁ"))
            }
        }
    }

    @Test fun equilibradoLiberaCameraCloseDeDetalheFotografadoECenarioSemMaos() {
        val p = PromptFlow.gemini("Organizador", "POV", roteiro, "", NivelCriatividade.EQUILIBRADO)
        assertFalse(p.contains("NO CLOSE-UPS OF ANY KIND"))
        assertTrue(p.contains("slow push-in"))
        assertTrue(p.contains("clearly visible in a reference photo"))
        assertTrue(p.contains("plausible everyday setting"))
        assertTrue(p.contains("Never add hands"))
        assertFalse(p.contains("Hands (no faces or bodies) may appear"))
    }

    @Test fun criativoPermiteMaosSoSegurandoEVozMaisAnimada() {
        val p = PromptFlow.gemini("Organizador", "POV", roteiro, "", NivelCriatividade.CRIATIVO)
        assertTrue(p.contains("Hands (no faces or bodies) may appear only to hold"))
        assertTrue(p.contains("Never demonstrate a function"))
        assertTrue(p.contains("lifestyle setting"))
        assertTrue(p.contains("enthusiastic creator"))
        assertTrue(p.contains("No shouting"))
        assertTrue(p.contains(roteiro))
    }

    @Test fun correcaoNaoVoltaAProibirCloseNosNiveisLivres() {
        val base = PromptFlow.gemini("Organizador", "POV", roteiro, "", NivelCriatividade.EQUILIBRADO)
        val corrigido = PromptFlow.corrigir(base, listOf("Cor diferente."), NivelCriatividade.EQUILIBRADO)
        assertFalse(corrigido.contains("never use ANY close-up"))
        assertTrue(corrigido.contains("camera motion"))
        assertTrue(corrigido.contains("1. Cor diferente."))
    }
}
