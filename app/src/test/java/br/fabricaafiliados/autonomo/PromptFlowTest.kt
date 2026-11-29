package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class PromptFlowTest {
    private fun regras(c: String) {
        for (regra in listOf("9:16", "720x1280", "30 fps", "reference-framed shots", "actual visible image", "No faces", "hidden surfaces", "No added text", "time zero", "CONFIRA JÁ", PromptFlow.NEGATIVO)) {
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
    @Test fun geminiGeraVozPropriaComRoteiroEFlowContinuaSemFala() {
        val roteiro = "Veja este suporte. Clica no carrinho laranja aqui embaixo."
        val gemini = PromptFlow.gemini("Suporte", "POV", roteiro, "Voz PT-BR animada")
        assertTrue(gemini.contains("AUDIO REQUIRED"))
        assertTrue(gemini.contains("Brazilian Portuguese (pt-BR)"))
        assertTrue(gemini.contains(roteiro))
        assertTrue(gemini.contains("Voz PT-BR animada"))
        assertTrue(gemini.contains("voice will be kept"))
        assertFalse(gemini.contains("Silent video"))
        assertFalse(gemini.contains("Do not generate speech"))
        PromptFlow.cenas("Suporte", "POV", roteiro).forEach {
            assertTrue(it.contains("Silent video"))
            assertTrue(it.contains("Do not generate speech"))
            assertFalse(it.contains("AUDIO REQUIRED"))
        }
    }

    @Test fun direcaoDeVozConversacionalEPreservacaoDoTextoChegamAosDoisCaminhosGemini() {
        val roteiro = "Organizador pra separar os talheres? São dois compartimentos para manter cada tipo no seu lugar na gaveta. Clica no carrinho."
        listOf(PromptFlow.gemini("Organizador", "Reference", roteiro),
            PromptFlow.videoStoryboard("Organizador", "Reference", roteiro, "Voz feminina PT-BR", GeradorStoryboard.GEMINI)).forEach {
            assertTrue(it.contains(roteiro))
            assertTrue(it.contains("without truncation, paraphrasing, adding words"))
            assertTrue(it.contains("No shouting"))
            assertTrue(it.contains("interested in the hook, clear in the explanation, inviting in the CTA"))
        }
        val pedidos = PromptFlow.cenas("Organizador", "Reference", roteiro) + PromptFlow.gemini("Organizador", "Reference", roteiro)
        pedidos.forEach {
            assertTrue(it.contains("Give each cut a narrative purpose"))
            assertTrue(it.contains("first-person observational viewpoint"))
        }
    }

    @Test fun escolheFotoMaisCondizenteSemObrigarAPrimeiraEmTodosOsMotores() {
        val pedidos = PromptFlow.cenas("Produto", "POV", "roteiro") + PromptFlow.gemini("Produto", "POV", "roteiro")
        pedidos.forEach {
            assertTrue(it.contains("Do not automatically choose the first photo"))
            assertTrue(it.contains("best represents the advertised product"))
            assertFalse(it.contains("The first photo defines"))
        }
        assertTrue(RegrasUgc.instrucao.contains("Nunca escolha automaticamente a primeira imagem"))
    }

    @Test fun aberturaImediataCortesEntreFotosESemQualquerCloseInclusiveNaCorrecao() {
        val pedidos = PromptFlow.cenas("Produto", "POV", "roteiro") + PromptFlow.gemini("Produto", "POV", "roteiro")
        (pedidos + pedidos.map { PromptFlow.corrigir(it, listOf("Mantenha o enquadramento.")) }).forEach {
            assertTrue(it.contains("NO CLOSE-UPS OF ANY KIND"))
            assertTrue(it.contains("including moderate close-ups"))
            assertTrue(it.contains("NO FADE-IN"))
            assertTrue(it.contains("first hard cut within 0.8 seconds"))
            assertTrue(it.contains("HARD CUTS"))
            assertTrue(it.contains("If there is only one usable photo"))
            assertFalse(it.contains("one continuous"))
            assertFalse(it.contains("hold the same visible side and composition"))
        }
        assertTrue(RegrasUgc.instrucao.contains("Proibido QUALQUER close"))
        assertTrue(RegrasUgc.instrucao.contains("cortes secos e dinâmicos"))
        assertTrue(RegrasUgc.instrucao.contains("gancho curto, forte e enfático"))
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
        assertTrue(cenas[0].contains("0.0-0.8s"))
        assertTrue(cenas[1].contains("4.0-6.0s"))
    }
    @Test fun geminiUnicoDezSegundosComAsTresFasesETituloSemContaminarImagem() {
        val prompt = PromptFlow.gemini("Disney Marvel Avengers Motorola PRETO", "Rotate to show an invented back button", "Narração")
        regras(prompt)
        for (nome in listOf("Disney", "Marvel", "Avengers", "Motorola", "PRETO", "invented back button")) assertFalse(prompt.contains(nome))
        assertTrue(prompt.contains("10-second"))
        assertTrue(prompt.contains("0.0-0.8s"))
        assertTrue(prompt.contains("2.4-4.6s"))
        assertTrue(prompt.contains("7.0-10.0s"))
        assertTrue(prompt.contains("fade to black ending at 10.0s"))
    }
    @Test fun imagensSaoReferenciaObrigatoriaEGeminiAceitaTresVistasSemMisturarVariantes() {
        val gemini = PromptFlow.gemini("Vestido", "POV", "roteiro")
        assertTrue(gemini.contains("Use ALL attached reference photos (up to three)"))
        assertTrue(gemini.contains("Never combine different variants"))
        assertTrue(gemini.contains("numbered contact sheet"))
        assertTrue(PromptFlow.cenas("Vestido", "POV", "roteiro").all { it.contains("up to three") && it.contains("numbered contact sheet") })
        assertTrue(RegrasUgc.instrucao.contains("referência visual obrigatória"))
        assertTrue(RegrasUgc.instrucao.contains("TODAS as cenas"))
    }

    @Test fun tresCenasComTresFotosGeramTresPromptsDistintosDeSeisSegundos() {
        val cenas = PromptFlow.cenas("Suporte Veicular", "POV", "Roteiro comercial", quantidadeCenas = 3)
        assertEquals(3, cenas.size)
        assertEquals(3, cenas.toSet().size)
        cenas.forEach {
            regras(it)
            assertTrue(it.contains("6-second"))
            assertTrue(it.contains("Silent video"))
        }
        assertTrue(cenas[0].contains("scene 1 of 3"))
        assertTrue(cenas[1].contains("scene 2 of 3"))
        assertTrue(cenas[2].contains("scene 3 of 3"))
    }
}
