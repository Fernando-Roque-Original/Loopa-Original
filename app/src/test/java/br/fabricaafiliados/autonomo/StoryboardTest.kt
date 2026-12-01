package br.fabricaafiliados.autonomo

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class StoryboardTest {
    private val plano = PlanoStoryboard(GeradorStoryboard.FLOW, GeradorStoryboard.GEMINI)
    private fun pedido() = ImagemStoryboard(123, plano).armar(setOf("Produto, 1 item"), 1000)
    private fun download() = pedido().receber("Produto, 2 itens").baixar(setOf(9), 2000)
    private val hash = "ab".repeat(32)

    @Test fun quatroCombinacoesIndependentesPersistemSemAlterarOrdemLegada() {
        assertEquals(4, PlanoStoryboard.combinacoes.distinct().size)
        for (p in PlanoStoryboard.combinacoes) assertEquals(p, PlanoStoryboard.de(p.json()))
        assertEquals(listOf("storyboard"), MetodoGeracao.ordem("storyboard", listOf("gemini", "flow")))
        assertFalse(OrdemGeracao.normalizar(emptyList()).contains("storyboard"))
        assertEquals("Storyboard", MetodoGeracao.nome("storyboard"))
    }
    @Test fun provedorDesconhecidoNaoTrocaSilenciosamenteParaOutro() {
        try { PlanoStoryboard.de(JSONObject("{imagem:outro,video:flow}")); fail() } catch (_: NoSuchElementException) {}
    }
    @Test fun intencaoIncompletaSobreviveReinicioSemPermitirSegundoEnvio() {
        val retomado = StoryboardStore.decodificar(StoryboardStore.codificar(pedido()))
        assertEquals(pedido(), retomado)
        try { retomado.armar(setOf("Produto, 1 item"), 2000); fail() } catch (_: IllegalStateException) {}
    }
    @Test fun referenciaEnviadaJamaisViraStoryboardGerado() {
        for (referencia in listOf("Produto, 1 item", "Outro, 0 itens")) {
            try { pedido().receber(referencia); fail() } catch (_: IllegalArgumentException) {}
        }
        assertEquals(FaseImagemStoryboard.RESULTADO, pedido().receber("Produto, 2 itens").fase)
    }
    @Test fun confirmacaoDeDownloadDoFlowSobreviveInterrupcaoSemNovoPedido() {
        val opcoes = pedido().receber("Produto, 2 itens").abrirOpcoesDownload(setOf(9), 2000)
        val retomado = StoryboardStore.decodificar(StoryboardStore.codificar(opcoes))
        assertEquals(FaseImagemStoryboard.OPCOES_DOWNLOAD, retomado.fase)
        val baixando = retomado.confirmarDownload()
        assertEquals(FaseImagemStoryboard.BAIXANDO, baixando.fase)
        assertEquals(setOf(9L), baixando.imagensAntes)
        try { baixando.confirmarDownload(); fail() } catch (_: IllegalStateException) {}
    }
    @Test fun imagemProntaMantemHashVersaoECombinacaoAposReinicio() {
        val pronto = download().concluir(hash)
        assertEquals(pronto, StoryboardStore.decodificar(StoryboardStore.codificar(pronto)))
        assertEquals(plano, pronto.plano)
        try { pronto.baixar(emptySet(), 3000); fail() } catch (_: IllegalStateException) {}
        try { pronto.armar(setOf("x"), 3000); fail() } catch (_: IllegalStateException) {}
    }
    @Test fun reciboCorrompidoNaoRetornaAoEstadoDeNovoPedido() {
        for (j in listOf(
            JSONObject(StoryboardStore.codificar(download())).put("envioEm", -1),
            JSONObject(StoryboardStore.codificar(download().concluir(hash))).removeEDevolver("sha256"),
            JSONObject(StoryboardStore.codificar(pedido())).put("fase", "PRONTA")
        )) {
            try { StoryboardStore.decodificar(j.toString()); fail() } catch (_: IllegalArgumentException) {}
        }
    }
    @Test fun falhaConfirmadaDaImagemSobreviveReinicioEPermiteNovaPreparacao() {
        val falha = pedido().confirmarFalha("Não foi possível gerar a imagem. Tente novamente mais tarde.")
        val retomado = StoryboardStore.decodificar(StoryboardStore.codificar(falha))
        assertEquals(falha, retomado)
        assertEquals(FaseImagemStoryboard.FALHOU_CONFIRMADO, retomado.fase)
        assertTrue(retomado.permiteNovaImagem)
        assertFalse(pedido().permiteNovaImagem)
        assertFalse(ImagemStoryboard(123, plano).permiteNovaImagem)
        assertThrows(IllegalStateException::class.java) { retomado.armar(setOf("Produto, 1 item"), 2000) }
        assertThrows(IllegalStateException::class.java) { download().confirmarFalha("Falhou") }
        assertThrows(IllegalArgumentException::class.java) { pedido().confirmarFalha(" ") }
    }
    @Test fun reciboDeFalhaSemMotivoNaoAutorizaNovoPedido() {
        val invalido = JSONObject(StoryboardStore.codificar(pedido())).put("fase", "FALHOU_CONFIRMADO")
        assertThrows(IllegalArgumentException::class.java) { StoryboardStore.decodificar(invalido.toString()) }
    }
    private fun JSONObject.removeEDevolver(k: String) = apply { remove(k) }
    @Test fun downloadAntigoDeOutroAppOuPendenteNaoEAssociado() {
        val r = download()
        val bom = ImagemBaixadaStoryboard(10, "content://media/10", FlowRepositorio.PACOTE_GOOGLE, 2, false, 100)
        val velhos = listOf(bom.copy(id = 9), bom.copy(criada = 1), bom.copy(dono = "outro.app"))
        assertNull(DownloadsImagemStoryboard.selecionar(velhos, r))
        assertNull(DownloadsImagemStoryboard.selecionar(listOf(bom.copy(pendente = true)), r))
        assertEquals(bom, DownloadsImagemStoryboard.selecionar(velhos + bom, r))
        try { DownloadsImagemStoryboard.selecionar(listOf(bom, bom.copy(id = 11)), r); fail() } catch (_: IllegalStateException) {}
    }
    @Test fun saidaDoGeminiNaoConfundeMiniaturaOuFotoAnexadaComImagemGerada() {
        val n = CandidatoNo(1, "", "", "Generated image", "", "android.widget.ImageView", CaixaPx(0, 0, 300, 500),
            clickable = true, editable = false, visible = true, enabled = true)
        assertTrue(ControlesImagemGemini.resultado(n))
        assertTrue(ControlesImagemGemini.resultado(n.copy(contentDesc = "Imagem gerada")))
        assertFalse(ControlesImagemGemini.resultado(n.copy(resourceId = "app:id/input_generated_image")))
        assertFalse(ControlesImagemGemini.resultado(n.copy(contentDesc = "Uploaded image")))
        assertFalse(ControlesImagemGemini.resultado(n.copy(contentDesc = "Image attachment")))
        assertFalse(ControlesImagemGemini.resultado(n.copy(visible = false)))
        val usuario = n.copy(contentDesc = "", resourceId = "app:id/assistant_robin_user_message_text", texto = "Outro pedido")
        assertFalse(ControlesImagemGemini.pedidoVisivel(listOf(usuario), "FAB123-abc-IMG"))
        assertFalse(ControlesImagemGemini.pedidoVisivel(listOf(usuario.copy(editable = true, texto = "FAB123-abc-IMG")), "FAB123-abc-IMG"))
        assertTrue(ControlesImagemGemini.pedidoVisivel(listOf(usuario.copy(texto = "Referência FAB123-abc-IMG")), "FAB123-abc-IMG"))
    }
    @Test fun promptGeminiPreservaStoryboardENarracaoSemInstrucaoDeSilencio() {
        val roteiro = "Conheça este produto. Confira já!"
        val gemini = PromptFlow.videoStoryboard("Produto", "Clean studio", roteiro, "Voz animada", GeradorStoryboard.GEMINI)
        assertTrue(gemini.contains("2x3 storyboard"))
        assertTrue(gemini.contains("one full-frame shot at a time"))
        assertTrue(gemini.contains(roteiro))
        assertTrue(gemini.contains("pt-BR"))
        assertFalse(gemini.contains("Silent commercial video"))
        val flow = PromptFlow.videoStoryboard("Produto", "Clean studio", roteiro, "Voz animada", GeradorStoryboard.FLOW)
        assertTrue(flow.contains("Silent commercial video"))
    }
}
