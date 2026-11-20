package br.fabricaafiliados.autonomo

import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.SystemClock
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeout
import kotlin.coroutines.coroutineContext
import kotlin.coroutines.resume
import kotlin.math.roundToInt

internal class MacroEngine(private val svc: ShopeeAutoPosterService, private val modoTesteSeguro: Boolean = false) {
    suspend fun reproduzir(macro: Macro, passos: List<PassoMacro>, variaveis: Map<String, String> = emptyMap()) {
        require(passos.isNotEmpty() && passos.size <= 100)
        require(macro.pacote != svc.packageName) { "Escolha outro aplicativo para a macro." }
        if (modoTesteSeguro) {
            require(macro.pacote == MacroPadraoShopee.PACOTE_SHOPEE && passos.any {
                it.seletor.removePrefix("box:").startsWith("btn_post", ignoreCase = true)
            }) { "Teste seguro exige marco explícito antes da publicação." }
        }
        if (macro.pacote == MacroPadraoShopee.PACOTE_SHOPEE) svc.reiniciarAplicativo(macro.pacote)
        else svc.abrirAplicativo(macro.pacote)
        esperarJanela(macro.pacote)

        var carrinhoValidado = false
        val produtoTitulo = variaveis["PRODUTO"] ?: variaveis["produto"]

        for ((i, p) in passos.withIndex()) {
            coroutineContext.ensureActive()
            val inicioPasso = System.currentTimeMillis()
            val rotuloPasso = "passo_${i + 1}_${p.seletor.ifBlank { p.tipo }}"
            val nomeAmigavel = p.seletor.removePrefix("box:").ifBlank { p.tipo }
            svc.atualizarPopupTrabalho("Passo ${i + 1}/${passos.size} · $nomeAmigavel")
            FabricaLog.i("MacroEngine", "Passo ${i + 1}/${passos.size} ${p.tipo} seletor='${p.seletor}' (${p.texto.take(40)})")

            // Antes de clicar em Publicar (btn_post), valida o carrinho laranja via OCR/acessibilidade + cor
            if (!carrinhoValidado &&
                macro.pacote == MacroPadraoShopee.PACOTE_SHOPEE &&
                !produtoTitulo.isNullOrBlank() &&
                (p.seletor.equals("btn_post", ignoreCase = true) || p.seletor.endsWith("btn_post"))
            ) {
                carrinhoValidado = true
                val inicioCarrinho = System.currentTimeMillis()
                val resCarrinho = runCatching {
                    svc.validarCarrinhoLaranja(produtoTitulo, macro.pacote)
                }.getOrNull()
                val durCarrinho = System.currentTimeMillis() - inicioCarrinho
                FabricaLog.sessaoAtual.registrarEtapa(
                    "validar_carrinho_laranja",
                    durCarrinho,
                    resCarrinho?.valido == true,
                    resCarrinho?.motivo ?: "Validação não pôde ser executada."
                )
            }

            // A execução anterior publicou por engano; o teste precisa chegar
            // à validação do carrinho, mas nunca executar os passos de postar.
            if (modoTesteSeguro && p.seletor.removePrefix("box:").startsWith("btn_post", ignoreCase = true)) {
                check(carrinhoValidado && svc.ultimoResultadoCarrinho != null) {
                    "Teste seguro não alcançou a validação do carrinho."
                }
                FabricaLog.i("MacroEngine", "Teste seguro encerrado antes de postar.")
                return
            }

            try {
                executar(macro.pacote, p, variaveis)
                val dur = System.currentTimeMillis() - inicioPasso
                FabricaLog.d("MacroEngine", "Passo ${i + 1}/${passos.size} concluído em ${dur}ms")
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalStateException) {
                FabricaLog.sessaoAtual.registrarFalha("passo_falhou", "Passo ${i + 1} (${p.seletor}): ${e.message}")
                svc.salvarScreenshotFalha(rotuloPasso)
                throw IllegalStateException("Passo ${i + 1}: ${e.message}", e)
            } catch (e: Throwable) {
                // Sem isto uma falha inesperada (regex, por exemplo) some sem
                // deixar rastro e a macro parece ter travado sozinha.
                FabricaLog.sessaoAtual.registrarFalha("passo_excecao", "Passo ${i + 1} (${p.seletor}): ${e.message}")
                svc.salvarScreenshotFalha(rotuloPasso)
                throw IllegalStateException("Passo ${i + 1} falhou: ${e.message}", e)
            }
            delay(p.esperaMs.coerceIn(0, 120_000))
        }

        // Se for publicação na Shopee: após publicar, aguarda 10 segundos, fecha a Shopee e volta para o app
        if (macro.pacote == "com.shopee.br") {
            delay(10_000)
            svc.fecharShopeeEVoltar()
        }
    }

    private suspend fun abrirLiveVideo(pacote: String) {
        val (nos, mapa) = svc.coletarCandidatosComMapa(pacote, apenasJanelaAtiva = true)
        check(ReinicioShopee.decidir(svc.rootInActiveWindow?.packageName?.toString(), nos, 0, false) == ReinicioShopee.Acao.PRONTO) {
            "A home da Shopee mudou antes do passo live_video; nenhum clique foi executado."
        }
        val alvo = nos.filter(ReinicioShopee::ancora).minBy { it.caixa.area }
        val no = mapa[alvo.indice] ?: error("A aba Live e Vídeo deixou de existir.")
        check(tocarNo(pacote, no)) { "A aba Live e Vídeo não aceitou o clique por acessibilidade." }
        val prazo = SystemClock.elapsedRealtime() + 10_000L
        do {
            delay(300)
            val (atuais, _) = svc.coletarCandidatosComMapa(pacote, apenasJanelaAtiva = true)
            if (atuais.any { it.visible && it.enabled &&
                (it.contentDesc == "click top right create icon" ||
                    it.resourceId in setOf("com.shopee.br:id/iv_create", "com.shopee.br:id/iv_post", "com.shopee.br:id/btn_create")) }) {
                FabricaLog.i("MacroEngine", "Box 'live_video' metodo=ACCESSIBILITY_TEXT/DESC exigirMetadado=true; pós-condição Criar confirmada.")
                return
            }
        } while (SystemClock.elapsedRealtime() < prazo)
        error("A aba Live e Vídeo não confirmou a tela com Criar; macro interrompida.")
    }

    suspend fun executar(pacote: String, p: PassoMacro, vars: Map<String, String> = emptyMap()) {
        val tipo = TipoPasso.valueOf(p.tipo)
        if (tipo == TipoPasso.DELAY) { delay(p.duracaoMs.coerceIn(0, 120_000)); return }
        esperarJanela(pacote)
        val seletor = substituir(p.seletor, vars)
        val texto = substituir(p.texto, vars)
        val temCoord = p.x in 0.001f..0.999f && p.y in 0.001f..0.999f

        when (tipo) {
            TipoPasso.CLICK_BOX -> {
                val nomeBox = seletor.removePrefix("box:").trim()
                if (nomeBox == "live_video" && pacote == MacroPadraoShopee.PACOTE_SHOPEE) {
                    abrirLiveVideo(pacote)
                    return
                }
                if (nomeBox == "album_fabrica") {
                    abrirAlbumFabrica(pacote)
                    return
                }
                if (nomeBox == "rotulo_ia") {
                    garantirRotuloIa(pacote)
                    return
                }
                val videoGaleria = if (nomeBox == "selecionar_video") {
                    val nome = GaleriaHelper.validarAlvoIsolado(svc, vars["VIDEO"] ?: vars["video"])
                    esperarMiniaturaUnica(pacote)
                    nome
                } else null
                val def = BoxRepositorio.obter(svc, nomeBox)
                if (def != null && def.pularSeIds.isNotEmpty()) {
                    val (cands, _) = svc.coletarCandidatosComMapa(pacote)
                    val jaAvancou = cands.any { c -> c.visible && def.pularSeIds.any { BoxDetector.idBate(c.resourceId, it) } }
                    if (jaAvancou) {
                        FabricaLog.i("MacroEngine", "Box '$nomeBox' pulado: a tela já avançou (${def.pularSeIds.joinToString()}).")
                        return
                    }
                }
                val semFallback = def?.exigirMetadado == true
                val box = svc.detectarBox(
                    nomeBox = nomeBox,
                    pacote = pacote,
                    timeoutMs = if (temCoord) 3_500L else 8_000L,
                    fallbackX = p.x,
                    fallbackY = p.y,
                )
                if (box != null) {
                    if (videoGaleria != null) {
                        val (candidatos, _) = svc.coletarCandidatosComMapa(pacote)
                        val alvo = SelecaoGaleria.miniaturaUnica(candidatos)
                        check(box.metodo == MetodoDeteccao.ACCESSIBILITY_ID && box.caixa == alvo.caixa) {
                            "Detecção não corresponde à miniatura única do vídeo isolado."
                        }
                    }
                    // O primeiro ensaio retomou a Shopee na tela de postar;
                    // coordenadas genéricas ali poderiam atingir outro botão.
                    if (modoTesteSeguro && box.metodo == MetodoDeteccao.COORDENADA_RELATIVA && nomeBox != "rotulo_ia") {
                        error("Teste seguro recusou coordenada sem identificação para '$nomeBox'.")
                    }
                    val tocou = if (box.usarGestoDireto || box.no == null) {
                        esperarTelaEstavel(450)
                        gesto(pacote, box.centroX, box.centroY, box.centroX, box.centroY, p.duracaoMs.coerceIn(35, 900))
                    } else {
                        tocarNo(pacote, box.no) || gesto(
                            pacote, box.centroX, box.centroY, box.centroX, box.centroY, p.duracaoMs.coerceIn(35, 900)
                        )
                    }
                    check(tocou) { "Não foi possível clicar no box '$nomeBox'." }
                    if (videoGaleria != null) {
                        val prazo = System.currentTimeMillis() + 3_000L
                        var confirmado = false
                        do {
                            delay(150)
                            val (candidatos, _) = svc.coletarCandidatosComMapa(pacote)
                            confirmado = SelecaoGaleria.selecaoConfirmada(candidatos)
                        } while (!confirmado && System.currentTimeMillis() < prazo)
                        check(confirmado) { "A Shopee não confirmou a seleção de um vídeo." }
                        FabricaLog.i("Galeria", "Vídeo selecionado e confirmado: $videoGaleria | bounds=${box.caixa}")
                        svc.salvarScreenshotEvidencia("video_selecionado")
                    }
                } else if (semFallback) {
                    if (modoTesteSeguro && nomeBox !in setOf("confirmar_video", "legenda_ok", "legenda_editar")) {
                        error("Teste seguro: box obrigatório '$nomeBox' ausente; tela inesperada.")
                    }
                    FabricaLog.w("MacroEngine", "Box '$nomeBox' (exigirMetadado) ausente; passo ignorado sem clique cego.")
                } else if (temCoord) {
                    check(!modoTesteSeguro) { "Teste seguro recusou fallback cego para '$nomeBox'." }
                    esperarTelaEstavel(450)
                    gesto(pacote, p.x, p.y, p.x, p.y, p.duracaoMs.coerceIn(35, 900))
                } else {
                    error("Box '$nomeBox' ausente na tela.")
                }
            }
            TipoPasso.CLICK_COORD -> {
                check(!modoTesteSeguro) { "Teste seguro recusou clique por coordenada sem identificação." }
                // Um clique cego em coordenada acerta o que estiver naquele
                // ponto, sem conferir se e o alvo. Uma pausa curta deixa a
                // transicao anterior terminar antes do toque.
                esperarTelaEstavel()
                gesto(pacote, p.x, p.y, p.x, p.y, p.duracaoMs.coerceIn(35, 900))
            }
            TipoPasso.SWIPE -> {
                esperarTelaEstavel()
                gesto(pacote, p.x, p.y, p.x2, p.y2, p.duracaoMs.coerceIn(100, 3000))
            }
            TipoPasso.CLICK_NODE_TEXT, TipoPasso.CLICK_NODE_ID -> {
                val n = if (seletor.isNotBlank()) {
                    buscarNo(pacote, timeoutMs = if (temCoord) 3500 else 8000) {
                        val txt = it.text?.toString().orEmpty()
                        val desc = it.contentDescription?.toString().orEmpty()
                        val resId = it.viewIdResourceName.orEmpty()
                        if (tipo == TipoPasso.CLICK_NODE_ID) {
                            idBate(resId, seletor) ||
                            (seletor.endsWith("tv_pick_top_next") && (resId.endsWith("tv_pick_next") || txt.startsWith("Próximo", ignoreCase = true))) ||
                            (seletor.endsWith("btn_post") && (txt.equals("Postar", ignoreCase = true) || txt.equals("Publicar", ignoreCase = true)))
                        } else {
                            txt.contains(seletor, ignoreCase = true) || desc.contains(seletor, ignoreCase = true)
                        }
                    }
                } else null

                val tocou = n != null && tocarNo(pacote, n)
                if (!tocou) {
                    if (temCoord) {
                        gesto(pacote, p.x, p.y, p.x, p.y, p.duracaoMs.coerceIn(35, 900))
                    } else {
                        error("Elemento “$seletor” ausente na tela.")
                    }
                }
            }
            TipoPasso.TYPE_TEXT -> {
                var n: AccessibilityNodeInfo? = null
                var alvoX = p.x
                var alvoY = p.y

                if (seletor.startsWith("box:")) {
                    val nomeBox = seletor.removePrefix("box:").trim()
                    val box = svc.detectarBox(
                        nomeBox = nomeBox,
                        pacote = pacote,
                        timeoutMs = 3_000L,
                        fallbackX = p.x,
                        fallbackY = p.y,
                    )
                    if (box != null) {
                        alvoX = box.centroX
                        alvoY = box.centroY
                        if (box.no != null && box.no.isEditable && !box.no.isPassword) {
                            n = box.no
                        }
                    }
                } else if (seletor.isNotBlank()) {
                    n = buscarNo(pacote, timeoutMs = if (temCoord) 2500 else 6000) {
                        it.isEditable && !it.isPassword && (idBate(it.viewIdResourceName, seletor) ||
                            it.hintText?.toString()?.contains(seletor, ignoreCase = true) == true ||
                            it.text?.toString()?.contains(seletor, ignoreCase = true) == true)
                    }
                }

                val temAlvoCoord = alvoX in 0.001f..0.999f && alvoY in 0.001f..0.999f
                if (n == null && temAlvoCoord) {
                    gesto(pacote, alvoX, alvoY, alvoX, alvoY, 85)
                    delay(400)
                    n = buscarNo(pacote, timeoutMs = 2500) { it.isEditable && !it.isPassword && it.isFocused }
                        ?: buscarNo(pacote, timeoutMs = 2000) { it.isEditable && !it.isPassword }
                }

                if (n != null) {
                    val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, texto) }
                    val ok = n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
                    if (!ok && temAlvoCoord) {
                        val clip = svc.getSystemService(android.content.ClipboardManager::class.java)
                        clip?.setPrimaryClip(android.content.ClipData.newPlainText("texto", texto))
                        n.performAction(AccessibilityNodeInfo.ACTION_PASTE)
                    }
                } else if (temAlvoCoord) {
                    val clip = svc.getSystemService(android.content.ClipboardManager::class.java)
                    clip?.setPrimaryClip(android.content.ClipData.newPlainText("texto", texto))
                    gesto(pacote, alvoX, alvoY, alvoX, alvoY, 85)
                }

                val ehBusca = p.texto.contains("{BUSCA}", ignoreCase = true) ||
                              p.texto.contains("busca", ignoreCase = true) ||
                              p.seletor.contains("search", ignoreCase = true) ||
                              p.seletor.contains("pesquisar", ignoreCase = true)
                if (ehBusca) {
                    delay(600)
                    pressionarEnterOuPesquisar(pacote, n)
                }
            }
            TipoPasso.DELAY -> Unit
        }
    }

    private suspend fun pressionarEnterOuPesquisar(pacote: String, no: AccessibilityNodeInfo?) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R && no != null) {
            if (no.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)) {
                delay(1000)
                return
            }
        }

        for (win in svc.windows) {
            val r = win.root ?: continue
            val fila = ArrayDeque<AccessibilityNodeInfo>().apply { add(r) }
            while (fila.isNotEmpty()) {
                val item = fila.removeFirst()
                val id = item.viewIdResourceName.orEmpty()
                val desc = item.contentDescription?.toString().orEmpty()
                val txt = item.text?.toString().orEmpty()
                if (id.contains("key_pos_ime_action") ||
                    desc.contains("pesquisar", ignoreCase = true) ||
                    desc.contains("search", ignoreCase = true) ||
                    desc.contains("enter", ignoreCase = true) ||
                    txt.equals("pesquisar", ignoreCase = true) ||
                    txt.equals("ir", ignoreCase = true)) {
                    if (item.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        delay(1000)
                        return
                    }
                }
                for (i in 0 until item.childCount) item.getChild(i)?.let(fila::addLast)
            }
        }

        delay(400)
        gesto(pacote, 0.916f, 0.965f, 0.916f, 0.965f, 85)
        delay(1000)
    }

    private fun idBate(viewId: String?, seletor: String): Boolean = BoxDetector.idBate(viewId, seletor)

    suspend fun esperarJanela(pacote: String) = withTimeout(12_000) {
        while (svc.raizAlvo(pacote) == null) {
            check(svc.telaLivre()) { "Desbloqueie o Android para executar a macro." }
            delay(220)
        }
    }

    /**
     * Pausa curta para a transicao anterior terminar antes do proximo toque.
     *
     * A versao anterior comparava assinaturas da arvore de acessibilidade para
     * detectar "tela estavel". Isso travava a macro: percorrer a arvore inteira
     * (ate 4000 nos) a cada 200 ms e lento, e a Shopee anima contadores o tempo
     * todo, entao a assinatura nunca repetia e o passo ficava preso. Aqui a
     * espera e simples e sempre termina.
     */
    internal suspend fun esperarTelaEstavel(ms: Long = 700) {
        delay(ms.coerceIn(0, 5_000))
    }

    suspend fun buscarNo(pacote: String, timeoutMs: Long = 6_000, filtro: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? =
        try {
            withTimeout(timeoutMs) {
                while (true) {
                    val encontrados = nos(pacote).filter { it.isVisibleToUser && it.isEnabled && filtro(it) }
                    if (encontrados.isNotEmpty()) return@withTimeout encontrados.first()
                    delay(200)
                }
                @Suppress("UNREACHABLE_CODE")
                null
            }
        } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
            null
        }

    fun nos(pacote: String): List<AccessibilityNodeInfo> {
        val raizes = buildList {
            svc.raizAlvo(pacote)?.let { add(it) }
            for (win in svc.windows) {
                win.root?.let { r ->
                    if (r.packageName?.toString() == pacote && !contains(r)) {
                        add(r)
                    }
                }
            }
        }
        if (raizes.isEmpty()) return emptyList()
        val fila = ArrayDeque<AccessibilityNodeInfo>().apply { addAll(raizes) }
        return buildList {
            while (fila.isNotEmpty() && size < 4000) {
                val n = fila.removeFirst()
                add(n)
                for (i in 0 until n.childCount) n.getChild(i)?.let(fila::addLast)
            }
        }
    }

    /** Procura o nome exato com rolagem, sem coordenada de clique de álbum. */
    internal suspend fun abrirAlbumFabrica(pacote: String) {
        // A Shopee pode lembrar a posição anterior da lista. Se o álbum não
        // estiver visível, volte ao início antes de procurar para baixo.
        for (volta in 0 until 30) {
            coroutineContext.ensureActive()
            val (candidatos, _) = svc.coletarCandidatosComMapa(pacote)
            if (SelecaoGaleria.albumAberto(candidatos)) return
            val atuais = nos(pacote).filter { it.isVisibleToUser && it.isEnabled }
            val encontrou = atuais.any { idBate(it.viewIdResourceName, "com.shopee.br:id/tv_folder_name") &&
                (it.text?.toString() == SelecaoGaleria.ALBUM || it.contentDescription?.toString() == SelecaoGaleria.ALBUM) }
            if (encontrou) break
            val lista = atuais.firstOrNull { idBate(it.viewIdResourceName, "com.shopee.br:id/rv_folder") }
                ?: error("O seletor de álbuns da Shopee não está aberto.")
            check(svc.rootInActiveWindow?.packageName?.toString() == pacote) { "A Shopee saiu da tela durante a busca do álbum." }
            if (!lista.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) break
            delay(350)
        }
        var assinaturaAnterior: List<String>? = null
        var repeticoes = 0
        repeat(30) { pagina ->
            coroutineContext.ensureActive()
            val (candidatos, _) = svc.coletarCandidatosComMapa(pacote)
            if (SelecaoGaleria.albumAberto(candidatos)) return
            val atuais = nos(pacote).filter { it.isVisibleToUser && it.isEnabled }
            check(atuais.any { idBate(it.viewIdResourceName, "com.shopee.br:id/rv_folder") }) {
                "O seletor de álbuns da Shopee não está aberto."
            }
            val alvo = atuais.firstOrNull { n ->
                idBate(n.viewIdResourceName, "com.shopee.br:id/tv_folder_name") &&
                    (n.text?.toString() == SelecaoGaleria.ALBUM || n.contentDescription?.toString() == SelecaoGaleria.ALBUM)
            }
            if (alvo != null) {
                check(alvo.refresh() && (alvo.text?.toString() == SelecaoGaleria.ALBUM || alvo.contentDescription?.toString() == SelecaoGaleria.ALBUM)) {
                    "O álbum mudou durante a busca. Nenhum vídeo foi selecionado."
                }
                check(tocarNo(pacote, alvo)) { "A Shopee não aceitou abrir o álbum FabricaAfiliados." }
                val fim = System.currentTimeMillis() + 5_000
                do {
                    delay(200)
                    if (SelecaoGaleria.albumAberto(svc.coletarCandidatosComMapa(pacote).first)) {
                        FabricaLog.i("Galeria", "Álbum FabricaAfiliados aberto e confirmado após $pagina rolagem(ns).")
                        return
                    }
                } while (System.currentTimeMillis() < fim)
                error("A Shopee não confirmou a abertura do álbum FabricaAfiliados. Nenhum vídeo foi selecionado.")
            }
            val assinatura = atuais.map { it.text?.toString().orEmpty() + "|" + it.contentDescription?.toString().orEmpty() }
                .filter { it != "|" }
            repeticoes = if (assinatura == assinaturaAnterior) repeticoes + 1 else 0
            check(repeticoes < 3) { "Álbum FabricaAfiliados não encontrado: a lista parou de avançar. Nenhum vídeo foi selecionado." }
            assinaturaAnterior = assinatura
            val lista = atuais.firstOrNull { idBate(it.viewIdResourceName, "com.shopee.br:id/rv_folder") }
                ?: error("A lista de álbuns não permite rolagem. Nenhum vídeo foi selecionado.")
            check(svc.rootInActiveWindow?.packageName?.toString() == pacote) { "A Shopee saiu da tela durante a busca do álbum." }
            if (!lista.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) {
                val r = Rect().also(lista::getBoundsInScreen)
                val tela = svc.tamanhoTela()
                check(r.width() > 0 && r.height() > 100) { "Lista de álbuns fora da tela." }
                val x = r.centerX().toFloat() / tela.x
                val y1 = (r.top + r.height() * .8f) / tela.y
                val y2 = (r.top + r.height() * .25f) / tela.y
                check(gesto(pacote, x, y1, x, y2, 450)) { "Não foi possível rolar a lista de álbuns." }
            }
            FabricaLog.i("Galeria", "Procurando FabricaAfiliados: rolagem ${pagina + 1}.")
            delay(700)
        }
        error("Álbum FabricaAfiliados não encontrado após 30 rolagens. Nenhum vídeo foi selecionado.")
    }

    private suspend fun esperarMiniaturaUnica(pacote: String) {
        val prazo = System.currentTimeMillis() + 5_000L
        var motivo = "Galeria indisponível."
        do {
            val (candidatos, _) = svc.coletarCandidatosComMapa(pacote)
            try {
                SelecaoGaleria.miniaturaUnica(candidatos)
                return
            } catch (e: IllegalStateException) { motivo = e.message.orEmpty() }
            delay(200)
        } while (System.currentTimeMillis() < prazo)
        FabricaLog.sessaoAtual.registrarDeteccaoBox("selecionar_video", false, null)
        error(motivo)
    }

    private suspend fun lerRotuloIa(pacote: String): RotuloIaDetector.Controle? {
        val (candidatos, _) = svc.coletarCandidatosComMapa(pacote)
        val tela = svc.tamanhoTela()
        val roi = RotuloIaDetector.regiao(candidatos, tela.x, tela.y) ?: return null
        val bmp = svc.capturarTelaBitmap() ?: return null
        return try {
            if (bmp.width != tela.x || bmp.height != tela.y) return null
            withContext(Dispatchers.Default) {
                val pixels = IntArray(bmp.width * bmp.height)
                bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
                RotuloIaDetector.detectar(bmp.width, bmp.height, pixels, roi)
            }
        } finally { bmp.recycle() }
    }

    /** Ativa uma vez e verifica o verde; repetir o passo nunca desliga um rótulo já ativo. */
    private suspend fun garantirRotuloIa(pacote: String) {
        try {
            val controle = lerRotuloIa(pacote) ?: error("Controle de conteúdo gerado por IA não identificado ao lado do título.")
            FabricaLog.i("BoxDetector", "Box 'rotulo_ia' identificado por título + COR_REGIAO bounds=${controle.caixa} ativo=${controle.ativo}")
            if (!controle.ativo) {
                val tela = svc.tamanhoTela()
                val x = controle.caixa.centerX.toFloat() / tela.x
                val y = controle.caixa.centerY.toFloat() / tela.y
                check(gesto(pacote, x, y, x, y, 85)) { "Falha ao ativar o rótulo de IA." }
            }
            var ativo = controle.ativo
            val prazo = System.currentTimeMillis() + 3_000L
            while (!ativo && System.currentTimeMillis() < prazo) {
                delay(400)
                ativo = lerRotuloIa(pacote)?.ativo == true
            }
            check(ativo) { "A Shopee não confirmou o rótulo de conteúdo gerado por IA ativo." }
            FabricaLog.sessaoAtual.registrarDeteccaoBox("rotulo_ia", true, MetodoDeteccao.COR_REGIAO.name)
            FabricaLog.i("RotuloIA", "Rótulo de conteúdo gerado por IA confirmado ATIVO.")
            delay(400)
            svc.salvarScreenshotEvidencia("rotulo_ia_ativo")
        } catch (e: CancellationException) { throw e
        } catch (e: Exception) {
            FabricaLog.sessaoAtual.registrarDeteccaoBox("rotulo_ia", false, null)
            throw e
        }
    }

    suspend fun tocarNo(pacote: String, n: AccessibilityNodeInfo): Boolean {
        if (!n.refresh() || !n.isVisibleToUser) return false
        if (modoTesteSeguro && pacote == MacroPadraoShopee.PACOTE_SHOPEE) {
            // Evita ACTION_CLICK em um ancestral amplo que possa postar.
            val r = Rect().apply(n::getBoundsInScreen)
            val tela = svc.tamanhoTela()
            return gesto(pacote, r.exactCenterX() / tela.x, r.exactCenterY() / tela.y,
                r.exactCenterX() / tela.x, r.exactCenterY() / tela.y, 85)
        }
        var atual: AccessibilityNodeInfo? = n
        repeat(5) {
            val alvo = atual ?: return@repeat
            if (alvo.isClickable && alvo.isEnabled && alvo.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
            atual = alvo.parent
        }
        val r = Rect().apply(n::getBoundsInScreen)
        val tela = svc.tamanhoTela()
        if (!r.intersect(0, 0, tela.x, tela.y)) return false
        return gesto(pacote, r.exactCenterX() / tela.x, r.exactCenterY() / tela.y,
            r.exactCenterX() / tela.x, r.exactCenterY() / tela.y, 85)
    }

    private suspend fun gesto(pacote: String, x: Float, y: Float, x2: Float, y2: Float, ms: Long): Boolean {
        require(listOf(x, y, x2, y2).all { it in 0f..1f }) { "Coordenadas fora da tela." }
        check(svc.raizAlvo(pacote) != null) { "O aplicativo alvo saiu do primeiro plano." }
        val tela = svc.tamanhoTela()
        if (modoTesteSeguro && pacote == MacroPadraoShopee.PACOTE_SHOPEE) {
            val (candidatos, _) = svc.coletarCandidatosComMapa(pacote)
            check(ProtecaoTeste.permiteGesto(candidatos, tela.x, tela.y, x, y, x2, y2)) {
                "Teste seguro bloqueou gesto na área de publicação."
            }
        }
        fun escalar(v: Float, limite: Int) = (v * (limite - 1)).roundToInt().toFloat()
        val path = Path().apply {
            moveTo(escalar(x, tela.x), escalar(y, tela.y))
            if (x != x2 || y != y2) lineTo(escalar(x2, tela.x), escalar(y2, tela.y))
        }
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, ms)).build()
        val ok = try {
            withTimeout(ms + 4_000) {
                suspendCancellableCoroutine { c ->
                    val callback = object : android.accessibilityservice.AccessibilityService.GestureResultCallback() {
                        override fun onCompleted(gestureDescription: GestureDescription?) {
                            if (c.isActive) c.resume(true)
                        }
                        override fun onCancelled(gestureDescription: GestureDescription?) {
                            if (c.isActive) c.resume(false)
                        }
                    }
                    val despachado = svc.dispatchGesture(g, callback, null)
                    if (!despachado && c.isActive) c.resume(false)
                }
            }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            // O callback do gesto nem sempre chega (o Android cancela a
            // contagem sem avisar). Sem isso a macro ficava presa para sempre
            // esperando um retorno que nunca vinha.
            true
        }
        check(ok) { "O Android cancelou o gesto." }
        return true
    }

    private fun substituir(s: String, vars: Map<String, String>): String = Variaveis.aplicar(s, vars)
}

/**
 * Troca `{NOME}` pelos valores informados no passo da macro.
 *
 * Fica fora do motor para poder ser testado sem um servico de acessibilidade.
 */
internal object Variaveis {
    /**
     * A chave tem de ser escapada nos dois lados.
     *
     * Antes era `\{[a-zA-Z_0-9]+}`: o `}` solto no fim faz o compilador do
     * Android (ICU) recusar a expressao inteira com "Syntax error in regexp
     * pattern near index 16". Como isto roda em todo passo, a macro morria no
     * primeiro, sem aviso na tela e sem nada no log.
     */
    private val PADRAO = Regex("""\{[a-zA-Z_0-9]+\}""")

    fun aplicar(texto: String, vars: Map<String, String>): String {
        if (texto.isEmpty()) return texto
        return PADRAO.replace(texto) { m ->
            val chave = m.value.removeSurrounding("{", "}")
            vars[chave] ?: vars[chave.uppercase()] ?: vars[chave.lowercase()] ?: vars[m.value] ?: m.value
        }
    }
}
