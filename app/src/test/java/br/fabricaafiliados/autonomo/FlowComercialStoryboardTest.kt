package br.fabricaafiliados.autonomo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FlowComercialStoryboardTest {

    @Test fun promptStoryboardComercialPedeGrade2x3FielESemTexto() {
        val prompt = PromptFlow.storyboardComercial(
            produto = "Garrafa Térmica Inox 800ml",
            visual = "Minimalist studio lighting on warm wood surface",
        )
        assertTrue(prompt.contains("2x3"))
        assertTrue(prompt.contains("9:16"))
        assertTrue(prompt.contains("Panel 1"))
        assertTrue(prompt.contains("Panel 6"))
        assertTrue(prompt.contains("no text", ignoreCase = true))
        assertTrue(prompt.contains("no watermarks", ignoreCase = true))
        assertFalse(SanitizadorComercial.contem(prompt))
    }

    @Test fun promptVideoComercialECurtoDiretoECinematografico() {
        val roteiro = "Essa garrafa térmica mantém sua bebida gelada o dia inteiro. Clica no carrinho laranja aqui embaixo."
        val prompt = PromptFlow.videoComercialStoryboard(
            produto = "Garrafa Térmica Inox 800ml",
            visual = "Smooth commercial studio glide",
            roteiro = roteiro,
        )
        assertTrue(prompt.contains("2x3 storyboard"))
        assertTrue(prompt.contains("9:16"))
        assertTrue(prompt.contains("6 storyboard scenes"))
        assertTrue("Prompt com direção, referência e fala deve ser enxuto (<3000 chars), atual=${prompt.length}", prompt.length < 3000)
        assertFalse(SanitizadorComercial.contem(prompt))
    }

    @Test fun storyboardNaoInjetaTituloOuPromptLivreNemInventaAngulosParaVariar() {
        val titulo = "Disney Marvel Motorola PRETO"
        val visual = "Invented green hidden buttons and rear view"
        val imagem = PromptFlow.storyboardComercial(titulo, visual)
        val video = PromptFlow.videoComercialStoryboard(titulo, visual, "Veja este produto. Clica no carrinho.")
        listOf(imagem, video).forEach {
            assertTrue(it.contains(PromptFlow.NEGATIVO))
            for (termo in listOf("Disney", "Marvel", "Motorola", "PRETO", "Invented green")) assertFalse(it.contains(termo))
            assertTrue(it.contains("HOOK"))
            assertTrue(it.contains("DETAIL"))
            assertTrue(it.contains("CLOSING"))
        }
        assertTrue(imagem.contains("Only use photographed views"))
        assertTrue(imagem.contains("NO CLOSE-UPS OF ANY KIND"))
        assertTrue(imagem.contains("With one photo, reuse its framing"))
    }

    @Test fun controlesFlowReconhecemModoImagemVideoEOmni() {
        val caixa = CaixaPx(10, 10, 200, 80)
        fun no(idx: Int, desc: String, cls: String = "android.view.View") = CandidatoNo(
            indice = idx,
            resourceId = "",
            texto = "",
            contentDesc = desc,
            hintText = "",
            className = cls,
            caixa = caixa,
            clickable = true,
            editable = false,
            visible = true,
            enabled = true,
        )
        val noImagem = no(0, "Imagem\nGuia 1 de 2")
        val noVideo = no(1, "Vídeo\nGuia 2 de 2")
        val noOmni = no(2, "Omni 1.0 x1", "android.widget.Button")
        val noVeo = no(3, "Veo 3.1 - Fast x1", "android.widget.Button")

        assertTrue(ControlesFlow.abaModoImagem(noImagem))
        assertFalse(ControlesFlow.abaModoVideo(noImagem))
        assertTrue(ControlesFlow.abaModoVideo(noVideo))
        assertTrue(ControlesFlow.seletorModelo(noOmni))
        assertTrue(ControlesFlow.seletorModelo(noVeo))
        assertTrue(ControlesFlow.ehModeloVideoAceito(noOmni))
        assertTrue(ControlesFlow.ehModeloVideoAceito(noVeo))
    }

    @Test fun fatiadorStoryboard2x3CalculaSeisQuadrosLimposNaOrdemDeLeitura() {
        val quadros = StoryboardFatiador.calcularQuadros2x3(largura = 1080, altura = 1920, margemFracao = 0.03)
        assertEquals(6, quadros.size)
        // Linha 0: quadros 0 (esq) e 1 (dir); Linha 2: quadros 4 (esq) e 5 (dir)
        assertTrue(quadros[0].left < quadros[1].left)
        assertEquals(quadros[0].top, quadros[1].top)
        assertTrue(quadros[0].top < quadros[2].top)
        assertTrue(quadros[2].top < quadros[4].top)
        for (q in quadros) {
            assertTrue(q.left >= 0 && q.top >= 0)
            assertTrue(q.left + q.width <= 1080)
            assertTrue(q.top + q.height <= 1920)
            assertTrue(q.width > 450 && q.height > 550)
        }

        // RitmoCenas aceita os 6 quadros editoriais
        val ritmo = RitmoCenas.planejar(6, 12.0)
        assertEquals(12.0, ritmo.sumOf { it.duracaoSeg }, 0.001)
        assertTrue(ritmo.all { it.foto in 0..5 })
    }
}
