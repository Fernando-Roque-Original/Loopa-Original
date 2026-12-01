package br.fabricaafiliados.autonomo

import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class PlanoStoryboardDeviceTest {
    private fun isolado(bloco: (android.content.Context) -> Unit) {
        val alvo = InstrumentationRegistry.getInstrumentation().targetContext
        val prefixo = "storyboard_fluxo_${System.nanoTime()}_"
        val pasta = File(alvo.cacheDir, prefixo).apply { mkdirs() }
        val prefs = mutableSetOf<String>()
        val c = object : android.content.ContextWrapper(alvo) {
            override fun getFilesDir() = pasta
            override fun getSharedPreferences(nome: String, modo: Int) = alvo.getSharedPreferences((prefixo + nome).also(prefs::add), modo)
        }
        try { bloco(c) } finally { pasta.deleteRecursively(); prefs.forEach(alvo::deleteSharedPreferences) }
    }
    private fun pacote(c: android.content.Context) = FlowRepositorio.preparar(c, 987654322L, "Perfume",
        ConteudoUgc("Veja o perfume. Clica no carrinho.", "Perfume #beleza #achados", "Use real photos", "Voz clara"),
        OrdemGeracao.MOTOR_STORYBOARD, listOf(OrdemGeracao.MOTOR_STORYBOARD),
        planoStoryboard = PlanoStoryboard(GeradorStoryboard.FLOW, GeradorStoryboard.GEMINI))
    private fun recibo(p: PacoteFlow) = ImagemStoryboard(p.versao, p.storyboard!!)
        .armar(setOf("Referência, 1 item"), 1000).receber("Referência, 2 itens")

    @Test fun importacaoRecusaHorizontalEPreservaPedidoDepoisConcluiVertical() = isolado { c ->
        val p = pacote(c)
        StoryboardStore.salvar(c, p, recibo(p).baixar(emptySet(), 2000))
        fun imagem(w: Int, h: Int): android.net.Uri {
            val b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888)
            val f = File(c.filesDir, "entrada.png")
            try { f.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
            finally { b.recycle() }
            return android.net.Uri.fromFile(f)
        }
        assertThrows(IllegalArgumentException::class.java) { StoryboardStore.importar(c, p, imagem(1280, 720)) }
        assertEquals(FaseImagemStoryboard.BAIXANDO, StoryboardStore.obter(c, p).fase)
        assertFalse(StoryboardStore.imagem(c, p).exists())
        StoryboardStore.importar(c, p, imagem(720, 1280))
        assertEquals(FaseImagemStoryboard.PRONTA, StoryboardStore.obter(c, p).fase)
        assertTrue(StoryboardStore.imagemPronta(c, p).isFile)
    }
    @Test fun novaImagemMantemRoteiroPlanoEHistoricoSemReenviarPedidoIncerto() = isolado { c ->
        val p = pacote(c)
        val incerto = ImagemStoryboard(p.versao, p.storyboard!!).armar(setOf("Referência, 1 item"), 1000)
        StoryboardStore.salvar(c, p, incerto)
        assertThrows(IllegalStateException::class.java) { FlowRepositorio.renovarImagemStoryboard(c, p) }
        StoryboardStore.salvar(c, p, recibo(p))
        FlowAutoStore.iniciar(c, p)
        val novo = FlowRepositorio.renovarImagemStoryboard(c, p)
        assertTrue(novo.versao > p.versao)
        assertEquals(p, novo.copy(versao = p.versao))
        assertEquals(novo, FlowRepositorio.carregar(c, p.id))
        assertTrue(File(c.filesDir, "flow/${p.id}/historico-${p.versao}/pacote.json").isFile)
        assertEquals(FaseImagemStoryboard.RESULTADO, StoryboardStore.obter(c, p).fase)
        assertEquals(FaseImagemStoryboard.PREPARAR, StoryboardStore.obter(c, novo).fase)
    }
    @Test fun imagemComFalhaConfirmadaPodeSerPreparadaNovamenteSemPerderHistorico() = isolado { c ->
        val p = pacote(c)
        val falha = ImagemStoryboard(p.versao, p.storyboard!!).armar(setOf("Referência, 1 item"), 1000)
            .confirmarFalha("Não foi possível gerar a imagem.")
        StoryboardStore.salvar(c, p, falha)
        FlowAutoStore.iniciar(c, p)
        val novo = FlowRepositorio.renovarImagemStoryboard(c, p)
        assertTrue(novo.versao > p.versao)
        assertEquals(falha, StoryboardStore.obter(c, p))
        assertEquals(FaseImagemStoryboard.PREPARAR, StoryboardStore.obter(c, novo).fase)
    }
    @Test fun roupaNoPadraoGeralNaoRecebeModeloEPacotePreparadoPreservaEscolha() = isolado { c ->
        fun preparar() = FlowRepositorio.preparar(c, 987654324L, "Vestido feminino",
            ConteudoUgc("Veja o vestido. Clica no carrinho.", "Vestido #moda #achados", "Use real photos", "Voz clara"),
            OrdemGeracao.MOTOR_STORYBOARD, listOf(OrdemGeracao.MOTOR_STORYBOARD))
        Configuracoes.definirStoryboardRoupas(c, false)
        val padrao = preparar()
        assertFalse(padrao.roupaComModelo)
        assertFalse(padrao.promptStoryboard.contains(DirecaoComercial.MODELO))
        Configuracoes.definirStoryboardRoupas(c, true)
        assertFalse(FlowRepositorio.carregar(c, padrao.id)!!.roupaComModelo)
        val personalizado = preparar()
        assertTrue(personalizado.roupaComModelo)
        assertTrue(personalizado.promptStoryboard.contains(DirecaoComercial.MODELO))
        Configuracoes.definirStoryboardRoupas(c, false)
        assertTrue(FlowRepositorio.carregar(c, personalizado.id)!!.roupaComModelo)
    }
    @Test fun pausaDoFlowPersisteSemVirarFaltaDeCreditoOuRenovarPrazoEmCadaConsulta() = isolado { c ->
        val texto = "Detectamos atividade incomum. Tente novamente em 30 minutos."
        val e = assertThrows(FlowRecusaException::class.java) { PausaFlow.conferirResposta(c, texto) }
        assertFalse(e.confirmada)
        assertTrue(e.temporaria)
        val ate = requireNotNull(PausaFlow.bloqueadoAte(c))
        assertThrows(FlowRecusaException::class.java) { PausaFlow.exigirDisponivel(c) }
        PausaFlow.registrar(c, texto)
        assertEquals(ate, PausaFlow.bloqueadoAte(c))
        assertNull(PausaFlow.bloqueadoAte(c, ate))
        assertThrows(FlowSemCreditosException::class.java) { PausaFlow.conferirResposta(c, "0 créditos restantes") }
        val falha = assertThrows(FlowRecusaException::class.java) {
            PausaFlow.conferirResposta(c, "Não foi possível gerar a imagem. Atividade incomum. Tente novamente mais tarde.")
        }
        assertTrue(falha.confirmada)
        assertTrue(falha.temporaria)
        val avisoForaDoProjeto = assertThrows(FlowRecusaException::class.java) {
            PausaFlow.conferirResposta(c, "Failed. Unusual activity. Try again later.", reconhecerFalha = false)
        }
        assertFalse(avisoForaDoProjeto.confirmada)
    }

    @Test fun videoComEnvioArmadoImpedeNovaImagem() = isolado { c ->
        val p = pacote(c)
        StoryboardStore.salvar(c, p, recibo(p))
        FlowAutoStore.iniciar(c, p)
        FlowAutoStore.alterar(c, p.id, p.versao) { s -> s.atualizar(s.cenas.single().armarEnvio(3000)) }
        assertThrows(IllegalStateException::class.java) { FlowRepositorio.renovarImagemStoryboard(c, p) }
        assertEquals(p, FlowRepositorio.carregar(c, p.id))
    }

    @Test fun pacoteCongelaCombinacaoEAudioMesmoAposAlteracaoDoPainel() {
        // Namespace e pasta exclusivos: não altera configurações nem produções reais.
        val alvo = InstrumentationRegistry.getInstrumentation().targetContext
        val pasta = File(alvo.cacheDir, "teste-storyboard-pacotes").apply { mkdirs() }
        val c = object : android.content.ContextWrapper(alvo) {
            override fun getFilesDir() = pasta
            override fun getSharedPreferences(nome: String, modo: Int) = alvo.getSharedPreferences("teste_storyboard_$nome", modo)
        }
        val id = 987654321L
        try {
            for (plano in PlanoStoryboard.combinacoes) {
                PlanoStoryboard.salvar(c, plano)
                val p = FlowRepositorio.preparar(c, id, "Produto", ConteudoUgc("Conheça este produto. Confira já!", "Confira já!", "Clean studio", "Voz clara"),
                    OrdemGeracao.MOTOR_STORYBOARD, listOf(OrdemGeracao.MOTOR_STORYBOARD))
                PlanoStoryboard.salvar(c, PlanoStoryboard.combinacoes.first { it != plano })
                val recarregado = requireNotNull(FlowRepositorio.carregar(c, id))
                assertEquals(p, recarregado)
                assertEquals(plano, recarregado.storyboard)
                assertEquals(plano.video == GeradorStoryboard.GEMINI, recarregado.vozNoGemini)
                assertEquals(if (plano.video == GeradorStoryboard.FLOW) 3 else 1, recarregado.prompts.size)
                assertTrue(recarregado.promptStoryboard.contains("2"))
                val sessao = FlowAutoStore.iniciar(c, recarregado)
                assertEquals(recarregado.prompts.size, sessao.cenas.size)
                assertEquals(sessao.cenas.size, sessao.cenas.map { it.projeto }.toSet().size)
            }
        } finally {
            pasta.deleteRecursively()
            c.getSharedPreferences("storyboard", 0).edit().clear().commit()
        }
    }

    @Test fun flowComercialTambemPreparaUmaImagemETresTrechos() = isolado { c ->
        val p = FlowRepositorio.preparar(c, 987654323L, "Organizador",
            ConteudoUgc("Veja este organizador. Clica no carrinho.", "Organizador #casa #achados", "Use real photos"),
            "flow", listOf("flow"), forcarModoComercial = true)
        assertEquals(PlanoStoryboard(GeradorStoryboard.FLOW, GeradorStoryboard.FLOW), p.storyboard)
        assertEquals(3, p.prompts.size)
        assertFalse(p.vozNoGemini)
        assertEquals(p, FlowRepositorio.carregar(c, p.id))
        assertEquals(3, FlowAutoStore.iniciar(c, p).cenas.size)
        assertEquals(FaseImagemStoryboard.PREPARAR, StoryboardStore.obter(c, p).fase)
        StoryboardStore.salvar(c, p, recibo(p).baixar(emptySet(), 2000))
        val entrada = File(c.filesDir, "storyboard-teste.png")
        val bitmap = android.graphics.Bitmap.createBitmap(720, 1280, android.graphics.Bitmap.Config.ARGB_8888)
        try { entrada.outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) } }
        finally { bitmap.recycle() }
        StoryboardStore.importar(c, p, android.net.Uri.fromFile(entrada))
        val reciboImagem = StoryboardStore.obter(c, p)
        val imagem = StoryboardStore.imagemPronta(c, p)
        for (i in p.prompts.indices) {
            val sessao = FlowAutoStore.iniciar(c, requireNotNull(FlowRepositorio.carregar(c, p.id)))
            assertEquals(i, sessao.proximaCena?.indice)
            assertEquals(imagem, StoryboardStore.imagemPronta(c, p))
            assertEquals(reciboImagem, StoryboardStore.obter(c, p))
            // Recibos sintéticos isolados: nenhuma interface remota ou vídeo real é usado.
            FlowAutoStore.alterar(c, p.id, p.versao) { s -> s.atualizar(s.cenas[i]
                .armarEnvio(3000L + i).observarResultado("Resultado $i")
                .armarDownload(4000L + i, emptySet()).observarDownload("content://media/external/video/media/${i + 1}", i + 1L)
                .concluir(i.toString().repeat(64))) }
        }
        assertTrue(FlowAutoStore.iniciar(c, p).concluida)
        assertEquals(reciboImagem, StoryboardStore.obter(c, p))
    }

    @Test fun tresTrechosAprovadosChegamAImagemEVideoEPersistemNaRetomada() {
        val alvo = InstrumentationRegistry.getInstrumentation().targetContext
        val pasta = File(alvo.cacheDir, "teste-storyboard-ugc-${System.nanoTime()}").apply { mkdirs() }
        val prefixo = "teste_storyboard_ugc_${System.nanoTime()}_"
        val c = object : android.content.ContextWrapper(alvo) {
            override fun getFilesDir() = pasta
            override fun getSharedPreferences(nome: String, modo: Int) = alvo.getSharedPreferences(prefixo + nome, modo)
        }
        val cenas = listOf(CenaNarracao("Organizador pra separar os talheres?", "curioso"),
            CenaNarracao("São dois compartimentos pra manter cada tipo no seu lugar na gaveta.", "precisao"),
            CenaNarracao("Clica no carrinho.", "conclusao"))
        val roteiro = cenas.joinToString(" ") { it.texto }
        val conteudo = ConteudoUgc(roteiro, "Organizador de talheres #cozinha #organizacao", "Use the reference", cenas = cenas)
        try {
            for ((i, plano) in PlanoStoryboard.combinacoes.withIndex()) {
                val id = 987654330L + i
                NarracaoRepositorio.salvar(c, id, roteiro, cenas)
                // Simula retomada: ConteudoUgc sem cenas precisa recuperar o arquivo do mesmo roteiro.
                val pacote = FlowRepositorio.preparar(c, id, "Organizador", conteudo.copy(cenas = emptyList()),
                    OrdemGeracao.MOTOR_STORYBOARD, listOf(OrdemGeracao.MOTOR_STORYBOARD), planoStoryboard = plano)
                val salvo = requireNotNull(FlowRepositorio.carregar(c, id))
                assertEquals(pacote, salvo)
                for (pedido in listOf(salvo.promptStoryboard) + salvo.prompts) {
                    cenas.forEach { assertTrue(pedido.contains(it.texto)); assertTrue(pedido.contains(it.clima!!)) }
                    assertTrue(pedido.contains("1-2 HOOK"))
                    assertTrue(pedido.contains("3-5 DETAIL"))
                    assertTrue(pedido.contains("6 CLOSING"))
                }
                assertEquals(plano.video == GeradorStoryboard.GEMINI, salvo.vozNoGemini)
            }
            println("STORYBOARD_UGC_OK quatroCombinacoes falaEClimasPersistidos retomadaSemCenas")
        } finally {
            pasta.deleteRecursively()
            alvo.deleteSharedPreferences(prefixo + "storyboard")
            alvo.deleteSharedPreferences(prefixo + "geracao_video")
            alvo.deleteSharedPreferences(prefixo + "configuracoes")
        }
    }
}
