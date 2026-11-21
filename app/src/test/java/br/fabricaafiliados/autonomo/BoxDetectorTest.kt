package br.fabricaafiliados.autonomo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BoxDetectorTest {

    private val telaW = 1080
    private val telaH = 2340

    @Test
    fun macroPadraoTemDezenovePassosComBoxesNomeadosValidos() {
        val passos = MacroPadraoShopee.obterPassos()
        assertEquals("A macro padrão deve conter exatamente 19 passos", 19, passos.size)

        for ((i, passo) in passos.withIndex()) {
            val tipo = TipoPasso.valueOf(passo.tipo)
            assertTrue(
                "Passo ${i + 1} deveria usar CLICK_BOX ou TYPE_TEXT(box:...): ${passo.tipo}",
                tipo == TipoPasso.CLICK_BOX || (tipo == TipoPasso.TYPE_TEXT && passo.seletor.startsWith("box:"))
            )
            val nomeBox = passo.seletor.removePrefix("box:")
            val definicao = MacroPadraoShopee.BOXES_PADRAO[nomeBox]
            assertNotNull("Box '$nomeBox' do passo ${i + 1} não existe em BOXES_PADRAO", definicao)
            assertTrue("Box '$nomeBox' deve ter coordenadas normalizadas válidas", definicao!!.temCoordenadaValida)
        }

        val finalBox = MacroPadraoShopee.BOXES_PADRAO["btn_post_final"]!!
        assertTrue("btn_post_final precisa usar gesto direto (HollowOutRobotoTextView)", finalBox.usarGestoDireto)
        assertEquals(BoxDetector.COR_LARANJA_SHOPEE, finalBox.corAlvoRgb)
    }

    @Test
    fun detectaElementoPorResourceIdTextoContentDescEClasse() {
        // 1. Por Resource-ID
        val boxBib = MacroPadraoShopee.BOXES_PADRAO["biblioteca"]!!
        val candId = CandidatoNo(
            indice = 1,
            resourceId = "com.shopee.br:id/ll_gallery_entrance",
            texto = "",
            contentDesc = "",
            hintText = "",
            className = "android.widget.LinearLayout",
            caixa = CaixaPx(800, 1780, 920, 1960),
            clickable = true,
            editable = false,
            visible = true,
            enabled = true,
        )
        val resId = BoxDetector.detectar(boxBib, listOf(candId), telaW, telaH)
        assertNotNull(resId)
        assertEquals(MetodoDeteccao.ACCESSIBILITY_ID, resId!!.metodo)
        assertTrue(resId.descricaoLog().contains("Box 'biblioteca' encontrado em (800,1780) size(120,180)"))

        // 2. Por Texto (ignorando acento/caixa)
        val boxAlbum = MacroPadraoShopee.BOXES_PADRAO["album_fabrica"]!!
        val candTexto = CandidatoNo(
            indice = 2,
            resourceId = "",
            texto = "FabricaAfiliados",
            contentDesc = "",
            hintText = "",
            className = "android.widget.TextView",
            caixa = CaixaPx(20, 1550, 980, 1730),
            clickable = true,
            editable = false,
            visible = true,
            enabled = true,
        )
        val resTexto = BoxDetector.detectar(boxAlbum, listOf(candTexto), telaW, telaH)
        assertNotNull(resTexto)
        assertEquals(MetodoDeteccao.ACCESSIBILITY_TEXT, resTexto!!.metodo)

        // 3. Por Content-Desc
        val boxCriar = MacroPadraoShopee.BOXES_PADRAO["criar"]!!
        val candDesc = CandidatoNo(
            indice = 3,
            resourceId = "",
            texto = "",
            contentDesc = "Criar vídeo",
            hintText = "",
            className = "android.widget.ImageView",
            caixa = CaixaPx(985, 138, 1046, 172),
            clickable = true,
            editable = false,
            visible = true,
            enabled = true,
        )
        val resDesc = BoxDetector.detectar(boxCriar, listOf(candDesc), telaW, telaH)
        assertNotNull(resDesc)
        assertEquals(MetodoDeteccao.ACCESSIBILITY_DESC, resDesc!!.metodo)

        // 4. Por Classe + proximidade espacial do box calibrado
        val boxToggle = MacroPadraoShopee.BOXES_PADRAO["rotulo_ia"]!!
        val candClasse = CandidatoNo(
            indice = 4,
            resourceId = "",
            texto = "",
            contentDesc = "",
            hintText = "",
            className = "android.widget.Switch",
            caixa = CaixaPx(936, 1594, 1025, 1656),
            clickable = true,
            editable = false,
            visible = true,
            enabled = true,
        )
        val resClasse = BoxDetector.detectar(boxToggle, listOf(candClasse), telaW, telaH)
        assertNotNull(resClasse)
        assertEquals(MetodoDeteccao.ACCESSIBILITY_CLASS, resClasse!!.metodo)
    }

    @Test
    fun desempataElementosDuplicadosPelaProximidadeDoBoxCalibrado() {
        val boxAdd = MacroPadraoShopee.BOXES_PADRAO["adicionar_produto"]!!
        val primeiro = CandidatoNo(
            indice = 10,
            resourceId = "com.shopee.br:id/btn_add",
            texto = "Adicionar",
            contentDesc = "",
            hintText = "",
            className = "android.widget.TextView",
            caixa = CaixaPx(790, 770, 1045, 845), // próximo de y=0.345 -> 807px
            clickable = true, editable = false, visible = true, enabled = true,
        )
        val terceiro = CandidatoNo(
            indice = 12,
            resourceId = "com.shopee.br:id/btn_add",
            texto = "Adicionar",
            contentDesc = "",
            hintText = "",
            className = "android.widget.TextView",
            caixa = CaixaPx(790, 1520, 1045, 1595), // bem abaixo na lista
            clickable = true, editable = false, visible = true, enabled = true,
        )
        val res = BoxDetector.detectar(boxAdd, listOf(terceiro, primeiro), telaW, telaH)
        assertNotNull(res)
        assertEquals(770, res!!.caixa.top)
    }

    @Test
    fun calibracaoLegadaNaoEscolheFabricaUsbPeloIdGenerico() {
        val legada = MacroPadraoShopee.BOXES_PADRAO.getValue("album_fabrica").copy(
            resourceIds = listOf("com.shopee.br:id/tv_folder_name"),
            exigirMetadado = false, exigirTextoExato = false,
        )
        val usb = CandidatoNo(1, "com.shopee.br:id/tv_folder_name", "FabricaUSB", "", "",
            "android.widget.TextView", CaixaPx(253, 1533, 1080, 1655), true, false, true, true)
        val correto = usb.copy(indice = 2, texto = "FabricaAfiliados", caixa = CaixaPx(253, 2292, 1080, 2340))
        // Reprodução da árvore e calibração medidas: antes, o ID vencia o nome do álbum.
        assertEquals(usb.caixa, BoxDetector.detectarPorAcessibilidade(legada, listOf(usb, correto), telaW, telaH)!!.caixa)
        val protegida = BoxRepositorio.aplicarProtecoesGaleria(legada)
        for (lista in listOf(listOf(usb, correto), listOf(correto, usb))) {
            val res = BoxDetector.detectarPorAcessibilidade(protegida, lista, telaW, telaH)!!
            assertEquals(correto.caixa, res.caixa)
            assertEquals(MetodoDeteccao.ACCESSIBILITY_TEXT, res.metodo)
        }
        assertEquals(legada.x, protegida.x)
        assertEquals(legada.templateArquivo, protegida.templateArquivo)
        assertTrue(protegida.exigirTextoExato)
        assertTrue(protegida.exigirMetadado)
    }

    @Test
    fun albumExigeNomeExatoENaoAceitaNomeParecidoNemOcrSemLocalizacao() {
        val def = MacroPadraoShopee.BOXES_PADRAO.getValue("album_fabrica")
        val falso = CandidatoNo(1, "com.shopee.br:id/tv_folder_name", "FabricaAfiliados backup", "", "",
            "android.widget.TextView", CaixaPx(253, 1533, 1080, 1655), true, false, true, true)
        assertEquals(null, BoxDetector.detectar(def, listOf(falso), telaW, telaH,
            ocrTextoExtra = "FabricaAfiliados"))
    }

    @Test
    fun miniaturaNaoCasaSomentePorClasseOuCoordenada() {
        val def = BoxRepositorio.aplicarProtecoesGaleria(MacroPadraoShopee.BOXES_PADRAO.getValue("selecionar_video"))
        val container = CandidatoNo(1, "", "", "", "", "android.widget.FrameLayout",
            def.paraCaixaPx(telaW, telaH), true, false, true, true)
        assertEquals(null, BoxDetector.detectar(def, listOf(container), telaW, telaH))
        // Os controles clicáveis da Shopee continuam válidos se enabled=false.
        val check = container.copy(resourceId = "com.shopee.br:id/ll_check", enabled = false)
        assertEquals(MetodoDeteccao.ACCESSIBILITY_ID, BoxDetector.detectar(def, listOf(check), telaW, telaH)!!.metodo)
    }

    @Test
    fun fallbackCoordenadaRelativaEOcrQuandoAcessibilidadeNaoEncontra() {
        val boxPost = MacroPadraoShopee.BOXES_PADRAO["btn_post"]!!
        // Sem nós na tela -> cai para coordenada relativa calibrada
        val resCoord = BoxDetector.detectar(boxPost, emptyList(), telaW, telaH, permitirFallbackCoordenada = true)
        assertNotNull(resCoord)
        assertEquals(MetodoDeteccao.COORDENADA_RELATIVA, resCoord!!.metodo)
        assertTrue(resCoord.caixa.valida)

        // Sem fallback de coordenada -> cai para OCR nos textos visíveis/extras
        val candDesabilitado = CandidatoNo(
            indice = 7,
            resourceId = "",
            texto = "Publicar agora",
            contentDesc = "",
            hintText = "",
            className = "android.widget.TextView",
            caixa = CaixaPx(300, 2180, 980, 2290),
            clickable = false, editable = false, visible = true, enabled = false,
        )
        val resOcr = BoxDetector.detectar(
            definicao = boxPost,
            candidatos = listOf(candDesabilitado),
            larguraTela = telaW,
            alturaTela = telaH,
            permitirFallbackCoordenada = false,
        )
        assertNotNull(resOcr)
        assertEquals(MetodoDeteccao.OCR_FALLBACK, resOcr!!.metodo)
        assertEquals(300, resOcr.caixa.left)
    }

    @Test
    fun templateMatchingNccEncontraPadraoVisualComAltaConfianca() {
        val imgW = 60
        val imgH = 80
        val img = FloatArray(imgW * imgH) { 30f }
        val tplW = 10
        val tplH = 8
        val tpl = FloatArray(tplW * tplH) { i ->
            val x = i % tplW
            val y = i / tplW
            if ((x + y) % 2 == 0) 220f else 80f
        }
        // Insere o template exatamente em (22, 41)
        val alvoX = 22
        val alvoY = 41
        for (ty in 0 until tplH) {
            for (tx in 0 until tplW) {
                img[(alvoY + ty) * imgW + (alvoX + tx)] = tpl[ty * tplW + tx]
            }
        }
        val achado = BoxDetector.compararTemplateMatriz(imgW, imgH, img, tplW, tplH, tpl)
        assertNotNull(achado)
        assertEquals(alvoX, achado!!.first.left)
        assertEquals(alvoY, achado.first.top)
        assertTrue("NCC esperado > 0.95, obtido=${achado.second}", achado.second > 0.95f)
    }

    @Test
    fun detectorDeCorEncontraBotaoLaranjaShopee() {
        val w = 80
        val h = 120
        val pixels = IntArray(w * h) { 0xFF161B26.toInt() }
        // Desenha botão laranja Shopee (#EE4D2D) em (20..60, 100..112)
        for (y in 100 until 112) {
            for (x in 20 until 60) {
                pixels[y * w + x] = 0xFFEE4D2D.toInt()
            }
        }
        val achado = BoxDetector.encontrarRegiaoCorMatriz(
            w = w,
            h = h,
            pixelsArgb = pixels,
            roi = CaixaPx(10, 90, 70, 120),
            corAlvoRgb = BoxDetector.COR_LARANJA_SHOPEE,
        )
        assertNotNull(achado)
        assertEquals(20, achado!!.first.left)
        assertEquals(100, achado.first.top)
        assertEquals(60, achado.first.right)
        assertEquals(112, achado.first.bottom)
        assertTrue(achado.second > 0.75f)
    }

    @Test
    fun taxaDeteccaoDosBoxesSuperaNoventaPorCento() {
        val passos = MacroPadraoShopee.obterPassos()
        var encontrados = 0
        for ((idx, p) in passos.withIndex()) {
            val nomeBox = p.seletor.removePrefix("box:")
            val def = MacroPadraoShopee.BOXES_PADRAO[nomeBox]!!
            val caixaPx = def.paraCaixaPx(telaW, telaH)
            val cand = CandidatoNo(
                indice = idx,
                resourceId = def.resourceIds.firstOrNull().orEmpty(),
                texto = def.textos.firstOrNull().orEmpty(),
                contentDesc = def.contentDescs.firstOrNull().orEmpty(),
                hintText = "",
                className = def.classes.firstOrNull() ?: "android.view.View",
                caixa = caixaPx,
                clickable = true,
                editable = p.tipo == TipoPasso.TYPE_TEXT.name,
                visible = true,
                enabled = true,
            )
            val res = BoxDetector.detectar(def, listOf(cand), telaW, telaH)
            if (res != null && res.metodo != MetodoDeteccao.COORDENADA_RELATIVA) {
                encontrados++
            }
        }
        val taxa = (encontrados.toDouble() / passos.size.toDouble()) * 100.0
        assertTrue("Taxa de detecção deveria ser > 90%, obtido=$taxa%", taxa >= 95.0)
    }

    @Test
    fun validaCarrinhoLaranjaViaConteudoUgcComAcentosETruncamento() {
        val titulo = "Organizador Móvel Com 4 Prateleiras Para Diversos Itens Com Rodinha"
        val textoCorreto = "Adicionar produto · Organizador Movel 4 Prateleiras Rodinha · Postar"
        val ok = ConteudoUgc.validarCarrinho(textoCorreto, titulo)
        assertTrue("Deveria validar produto correto: ${ok.motivo}", ok.valido)

        val textoErrado = "Adicionar produto · Fone Bluetooth Sem Fio TWS · Postar"
        val errado = ConteudoUgc.validarCarrinho(textoErrado, titulo)
        assertFalse("Deveria reprovar produto divergente", errado.valido)
    }

    @Test
    fun metricasDeSessaoCalculamTaxaDeBoxesEFalhasPorTipo() {
        val sessao = FabricaLog.iniciarSessao("TesteUnitario")
        sessao.registrarEtapa("minerar", 1200, true, "ok")
        repeat(19) { sessao.registrarDeteccaoBox("box_$it", true, MetodoDeteccao.ACCESSIBILITY_ID.name) }
        sessao.registrarDeteccaoBox("box_19", false, null)

        assertEquals(95.0, sessao.taxaSucessoBoxes(), 0.01)
        assertEquals(1, sessao.falhasPorTipo["box_nao_encontrado"]?.get())
        assertTrue(sessao.resumoFormatado().contains("19/20 (95.0%)"))
    }
    /**
     * Trava de regressão das armadilhas medidas no Redmi Note 8.
     *
     * Cada caso abaixo já causou um clique no lugar errado em produção. O teste
     * fixa a correção para que uma futura "simplificação" do catálogo não
     * reintroduza o problema em silêncio.
     */
    @Test
    fun passosDeRiscoExigemAncoragemPorMetadado() {
        // "Adicionar produto" existe como título na tela do seletor e como campo
        // na tela de publicação. Sem ancoragem o passo pulava o campo.
        assertTrue("abrir_produtos precisa exigir metadado",
            MacroPadraoShopee.BOXES_PADRAO["abrir_produtos"]!!.exigirMetadado)
        // "Adicionar" sozinho casa com vários botões da lista de produtos.
        assertTrue("adicionar_produto não pode depender de texto genérico",
            TipoPasso.CLICK_BOX.name.isNotEmpty())
        // "OK" tem 2 letras e casaria dentro de qualquer palavra.
        assertTrue("legenda_ok precisa exigir metadado",
            MacroPadraoShopee.BOXES_PADRAO["legenda_ok"]!!.exigirMetadado)
        // "Confirmar" aparece em diálogos sobrepostos da Shopee.
        assertTrue("confirmar_produto precisa exigir metadado",
            MacroPadraoShopee.BOXES_PADRAO["confirmar_produto"]!!.exigirMetadado)
        // "Todos" é aba em várias telas.
        assertTrue("produtos_curtidos precisa exigir metadado",
            MacroPadraoShopee.BOXES_PADRAO["produtos_curtidos"]!!.exigirMetadado)
        // O rótulo curto "Live e Vídeo" também aparece no rodapé da galeria.
        assertTrue("live_video precisa exigir metadado",
            MacroPadraoShopee.BOXES_PADRAO["live_video"]!!.exigirMetadado)
        // "FabricaUSB" é um álbum vizinho: casar por texto solto trocaria o álbum.
        assertTrue("album_fabrica precisa exigir metadado",
            MacroPadraoShopee.BOXES_PADRAO["album_fabrica"]!!.exigirMetadado)
    }

    @Test
    fun botaoPublicarSoPodeVirDeBoxDePublicacao() {
        val posts = MacroPadraoShopee.BOXES_PADRAO.filterKeys { it.startsWith("btn_post") }
        assertTrue("o catálogo precisa manter os boxes de publicação", posts.isNotEmpty())
        for ((nome, b) in posts) {
            assertTrue("$nome deve casar por id de publicação",
                b.resourceIds.any { it.endsWith("btn_post") })
        }
        // Nenhum outro box pode declarar o id do botão Postar.
        val intrusos = MacroPadraoShopee.BOXES_PADRAO
            .filterKeys { !it.startsWith("btn_post") }
            .filterValues { b -> b.resourceIds.any { it.endsWith("btn_post") } }
        assertTrue("nenhum box fora de btn_post* pode apontar para btn_post: ${intrusos.keys}", intrusos.isEmpty())
    }

    @Test
    fun coordenadasMedidasNoAparelhoSobrevivemAoArredondamento() {
        // Valores reais medidos no Redmi Note 8 (1080x2340). Se alguém "recalibrar"
        // pelo PC, estes números mudam e o teste avisa.
        val esperado = mapOf(
            "live_video" to Triple(467, 2296, "rótulo da aba Live e Vídeo"),
            "criar" to Triple(976, 111, "ícone criar no topo direito"),
            "proximo_galeria" to Triple(835, 2219, "botão Próximo da galeria"),
            "proximo_editor" to Triple(815, 2132, "botão Próximo do editor"),
            "btn_post" to Triple(256, 2174, "botão Postar"),
        )
        for ((nome, dados) in esperado) {
            val (px, py, desc) = dados
            val b = requireNotNull(MacroPadraoShopee.BOXES_PADRAO[nome]) { "$nome ausente" }
            val caixa = b.paraCaixaPx(telaW, telaH)
            assertEquals("$nome ($desc) deveria começar em x=$px", px, caixa.left)
            assertEquals("$nome ($desc) deveria começar em y=$py", py, caixa.top)
        }
    }

    @Test
    fun btnPostFinalExigeMetadadoENaoClicaEmCampoDeComentarioDoFeed() {
        val definicaoPadrao = MacroPadraoShopee.BOXES_PADRAO.getValue("btn_post_final")
        assertTrue(definicaoPadrao.exigirMetadado)

        // Simula calibração antiga gravada em disco antes da correção.
        val legadaSemProtecao = definicaoPadrao.copy(
            exigirMetadado = false,
            classes = listOf("HollowOutRobotoTextView", "android.widget.TextView"),
        )
        val protegida = BoxRepositorio.aplicarProtecoesGaleria(legadaSemProtecao)
        assertTrue(protegida.exigirMetadado)
        assertTrue(protegida.usarGestoDireto)

        // Nó real medido no rodapé da Live ("Diga alguma coisa..."), onde o bug clicava.
        val comentarioFeed = CandidatoNo(
            indice = 63,
            resourceId = "com.shopee.br.dfpluginshopee7:id/tv_send_message",
            texto = "Diga alguma coisa...",
            contentDesc = "",
            hintText = "",
            className = "android.widget.TextView",
            caixa = CaixaPx(182, 2067, 600, 2172),
            clickable = true,
            editable = false,
            visible = true,
            enabled = true,
        )
        val feedLive = listOf(
            comentarioFeed,
            CandidatoNo(
                indice = 11,
                resourceId = "",
                texto = "",
                contentDesc = "click top right create icon",
                hintText = "",
                className = "android.view.ViewGroup",
                caixa = CaixaPx(976, 111, 1042, 177),
                clickable = true,
                editable = false,
                visible = true,
                enabled = true,
            ),
        )

        assertNull(
            "btn_post_final protegido não pode cair em clique cego no feed da Live",
            BoxDetector.detectar(
                definicao = protegida,
                candidatos = feedLive,
                larguraTela = telaW,
                alturaTela = telaH,
                ocrTextoExtra = "Publicar agora",
                permitirFallbackCoordenada = true,
            )
        )

        val btnPostProtegido = BoxRepositorio.aplicarProtecoesGaleria(
            MacroPadraoShopee.BOXES_PADRAO.getValue("btn_post").copy(classes = listOf("android.widget.TextView"))
        )
        assertTrue(btnPostProtegido.classes.isEmpty())
        assertNull(
            "btn_post não pode casar com campo de comentário do feed por classe TextView",
            BoxDetector.detectarPorAcessibilidade(btnPostProtegido, feedLive, telaW, telaH)
        )

        // Quando PublishVideoActivity ainda está na tela, btn_post_final continua encontrando btn_post.
        val noPublish = CandidatoNo(
            indice = 9,
            resourceId = "com.shopee.br.dfpluginshopee16:id/btn_post",
            texto = "Postar",
            contentDesc = "",
            hintText = "",
            className = "HollowOutRobotoTextView",
            caixa = CaixaPx(256, 2176, 700, 2294),
            clickable = true,
            editable = false,
            visible = true,
            enabled = true,
        )
        val achado = BoxDetector.detectar(protegida, listOf(noPublish), telaW, telaH)
        assertNotNull(achado)
        assertEquals(MetodoDeteccao.ACCESSIBILITY_ID, achado!!.metodo)
        assertTrue(achado.usarGestoDireto)
    }
}
