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
import kotlin.math.abs
import kotlin.math.roundToInt
import java.io.File

internal class MacroEngine(private val svc: ShopeeAutoPosterService, private val modoTesteSeguro: Boolean = false, private var perfilMacroId: Long? = Configuracoes.macroDePublicacao(svc)) {
    private data class CardConfirmadoBusca(
        val textoCard: String,
        val centerY: Int,
        val metodo: String,
    )
    private var cardConfirmadoNaBusca: CardConfirmadoBusca? = null
    private var usandoCurtidos = false
    private var curtidaRenovada = false
    var publicacaoIniciada: Boolean = false
        private set

    suspend fun reproduzir(macro: Macro, passos: List<PassoMacro>, variaveis: Map<String, String> = emptyMap()) {
        perfilMacroId = macro.id
        usandoCurtidos = false
        curtidaRenovada = false
        cardConfirmadoNaBusca = null
        publicacaoIniciada = false
        require(passos.isNotEmpty() && passos.size <= 100)
        require(macro.pacote != svc.packageName) { "Escolha outro aplicativo para a macro." }
        VolumeAutomacao.zerar(svc)
        val semPublicar = variaveis["SEM_PUBLICAR"] == "true"
        if (semPublicar) {
            require(macro.pacote == MacroPadraoShopee.PACOTE_SHOPEE &&
                passos.map { it.seletor.removePrefix("box:") } == MacroPadraoShopee.obterPassos().map { it.seletor.removePrefix("box:") }) {
                "Preparar sem publicar exige a macro padrão atual da Shopee. Selecione-a no painel."
            }
        }
        if (modoTesteSeguro) {
            require(macro.pacote == MacroPadraoShopee.PACOTE_SHOPEE && passos.any {
                it.seletor.removePrefix("box:").startsWith("btn_post", ignoreCase = true)
            }) { "Teste seguro exige marco explícito antes da publicação." }
        }
        if (macro.pacote == MacroPadraoShopee.PACOTE_SHOPEE) svc.reiniciarAplicativo(macro.pacote)
        else svc.abrirAplicativo(macro.pacote)
        esperarJanela(macro.pacote)

        if (macro.pacote == MacroPadraoShopee.PACOTE_SHOPEE && !variaveis["LINK_PRODUTO"].isNullOrBlank()) {
            curtirProduto(variaveis.getValue("LINK_PRODUTO"), variaveis["PRODUTO"].orEmpty())
        }
        var vincularManualmente = false
        var carrinhoValidado = false
        val produtoTitulo = variaveis["PRODUTO"] ?: variaveis["produto"]

        for ((i, p) in passos.withIndex()) {
            coroutineContext.ensureActive()
            val inicioPasso = System.currentTimeMillis()
            val rotuloPasso = "passo_${i + 1}_${p.seletor.ifBlank { p.tipo }}"
            val nomeAmigavel = p.seletor.removePrefix("box:").ifBlank { p.tipo }
            svc.atualizarPopupTrabalho("Passo ${i + 1}/${passos.size} · $nomeAmigavel")
            FabricaLog.i("MacroEngine", "Passo ${i + 1}/${passos.size} ${p.tipo} seletor='${p.seletor}' (${p.texto.take(40)})")

            val nomeBox = p.seletor.removePrefix("box:")
            val passoProduto = nomeBox in setOf("abrir_produtos", "produtos_todos", "produtos_curtidos", "pesquisar_produto", "adicionar_produto", "confirmar_produto")
            if (vincularManualmente && passoProduto) continue
            // A entrega manual pára antes de qualquer ação de publicação, inclusive sem carrinho.
            if (semPublicar && nomeBox.startsWith("btn_post", true)) {
                svc.atualizarPopupTrabalho("Pronto para revisão manual na Shopee")
                return
            }
            if (macro.pacote == MacroPadraoShopee.PACOTE_SHOPEE && nomeBox.equals("btn_post_final", ignoreCase = true)) {
                val (nosAtuais, _) = svc.coletarCandidatosComMapa(macro.pacote, apenasJanelaAtiva = true)
                if ((!NavegacaoPosPostagem.estaEmTelaDePublicacao(nosAtuais) && temCompartilhamentoAtivo(macro.pacote)) ||
                    NavegacaoPosPostagem.publicacaoJaConcluidaNaTela(nosAtuais)) {
                    FabricaLog.i("MacroEngine", "Passo ${i + 1}: publicação já concluída no passo anterior; pulando '$nomeBox'.")
                    continue
                }
            }

            // Antes de clicar em Publicar (btn_post), valida o carrinho laranja via OCR/acessibilidade + cor
            if (!carrinhoValidado &&
                macro.pacote == MacroPadraoShopee.PACOTE_SHOPEE &&
                !produtoTitulo.isNullOrBlank() &&
                (p.seletor.removePrefix("box:").startsWith("btn_post", ignoreCase = true))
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
                check(resCarrinho?.valido == true) { "Produto vinculado não confirmado. ${resCarrinho?.motivo.orEmpty()}" }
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
                // Marca ANTES do toque: uma falha/timeout depois dele pode esconder um envio real.
                if (macro.pacote == MacroPadraoShopee.PACOTE_SHOPEE && nomeBox.startsWith("btn_post", true)) {
                    publicacaoIniciada = true
                }
                executar(macro.pacote, p, variaveis)
                val dur = System.currentTimeMillis() - inicioPasso
                FabricaLog.d("MacroEngine", "Passo ${i + 1}/${passos.size} concluído em ${dur}ms")
            } catch (e: CancellationException) {
                throw e
            } catch (e: IllegalStateException) {
                if (semPublicar && passoProduto) {
                    vincularManualmente = true
                    repeat(4) {
                        if (svc.coletarCandidatosComMapa(macro.pacote).first.none { it.resourceId.endsWith("/et_caption") }) {
                            svc.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
                            delay(700)
                        }
                    }
                    check(svc.coletarCandidatosComMapa(macro.pacote).first.any { it.resourceId.endsWith("/et_caption") }) {
                        "Escolha o produto manualmente na tela aberta da Shopee."
                    }
                    continue
                }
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

        // Ao fim da publicação na Shopee: navega por 1 minuto no Live e Vídeo como humano,
        // depois fecha a Shopee e volta para o app (e executarMacro desliga a tela em seguida).
        if (!semPublicar && NavegacaoPosPostagem.deveExecutarPosPostagem(macro.pacote, passos, modoTesteSeguro)) {
            executarPosPostagemShopee(macro.pacote)
        }
    }

    internal suspend fun abaCurtidosConfirmada(pacote: String): Boolean {
        val (nos, _) = svc.coletarCandidatosComMapa(pacote)
        if (SelecaoCurtidos.confirmada(nos)) return true
        val abas = nos.filter(SelecaoCurtidos::ehAba)
        if (abas.isEmpty()) return false
        val bmp = svc.capturarTelaBitmap() ?: return false
        return try {
            val tela = svc.tamanhoTela()
            if (bmp.width != tela.x || bmp.height != tela.y) return false
            val pixels = IntArray(bmp.width * bmp.height)
            bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
            abas.any { SelecaoCurtidos.confirmadaVisual(bmp.width, bmp.height, pixels, it) }
        } finally { bmp.recycle() }
    }

    private suspend fun selecionarAbaCurtidos(pacote: String) {
        usandoCurtidos = false
        cardConfirmadoNaBusca = null
        val fim = SystemClock.elapsedRealtime() + 15_000L
        var ultimoToque = 0L
        do {
            coroutineContext.ensureActive()
            val (nos, _) = svc.coletarCandidatosComMapa(pacote)
            if (abaCurtidosConfirmada(pacote)) {
                // A lista precisa mostrar o curtido mais recente, mesmo se a Shopee recordar outro filtro.
                val recente = nos.firstOrNull { it.visible && it.enabled && it.texto.equals("Mais Recente", true) }
                if (recente != null) {
                    val tela = svc.tamanhoTela()
                    val x = recente.caixa.centerX.toFloat() / tela.x
                    val y = recente.caixa.centerY.toFloat() / tela.y
                    check(gesto(pacote, x, y, x, y, 85)) { "Não foi possível ordenar os curtidos por Mais Recente." }
                    delay(1_000)
                }
                FabricaLog.i("MacroEngine", "Aba Curtidos confirmada; será usado o primeiro produto, sem busca.")
                return
            }
            val aba = nos.filter(SelecaoCurtidos::ehAba).minByOrNull { it.caixa.area }
            if (aba != null && SystemClock.elapsedRealtime() - ultimoToque >= 2_500L) {
                val tela = svc.tamanhoTela()
                // Toca o próprio rótulo: ACTION_CLICK num ancestral pode manter a aba Todos.
                val x = aba.caixa.centerX.toFloat() / tela.x
                val y = aba.caixa.centerY.toFloat() / tela.y
                check(gesto(pacote, x, y, x, y, 85)) { "Não foi possível tocar na aba Curtidos." }
                ultimoToque = SystemClock.elapsedRealtime()
            }
            delay(350)
        } while (SystemClock.elapsedRealtime() < fim)
        error("A Shopee não confirmou a aba Curtidos. A seleção do produto foi interrompida.")
    }

    private suspend fun curtirProduto(link: String, titulo: String) {
        val url = requireNotNull(LinkShopee.doTexto(link)) { "Link do produto inválido." }
        svc.atualizarPopupTrabalho("Abrindo e curtindo o produto do anúncio…")
        svc.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url.toString()))
            .setPackage(MacroPadraoShopee.PACOTE_SHOPEE).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
        val ui = FlowInterface(svc, MacroPadraoShopee.PACOTE_SHOPEE)
        suspend fun controleEstavel(): CandidatoNo {
            val fim = SystemClock.elapsedRealtime() + 30_000
            var anterior: CandidatoNo? = null
            var estavelDesde = 0L
            var rolou = false
            val inicio = SystemClock.elapsedRealtime()
            do {
                coroutineContext.ensureActive()
                val nos = ui.nos()
                val pagina = CurtidaProduto.paginaConfirmada(nos, titulo)
                val atual = if (pagina) nos.firstOrNull(CurtidaProduto::ehControle) else null
                val agora = SystemClock.elapsedRealtime()
                if (atual != null && anterior?.let { CurtidaProduto.controleEstavel(it, atual) } == true) {
                    if (agora - estavelDesde >= 1_200) return atual
                } else estavelDesde = agora
                anterior = atual
                // O coração pode ficar abaixo da dobra no anúncio internacional.
                if (pagina && atual == null && !rolou && agora - inicio >= 5_000) {
                    gesto(MacroPadraoShopee.PACOTE_SHOPEE, .5f, .70f, .5f, .48f, 380)
                    rolou = true
                }
                delay(300)
            } while (SystemClock.elapsedRealtime() < fim)
            svc.despejarArvoreRemota(MacroPadraoShopee.PACOTE_SHOPEE)
            error("Página e botão Curtir não ficaram estáveis para o produto do anúncio. Confira a Shopee; nenhum vídeo foi publicado.")
        }
        suspend fun tocarCoracao(alvo: CandidatoNo) {
            val nos = ui.nos()
            check(CurtidaProduto.paginaConfirmada(nos, titulo)) { "A página do produto mudou antes da curtida." }
            val atual = nos.firstOrNull { CurtidaProduto.ehControle(it) && it.resourceId == alvo.resourceId }
            check(atual != null && CurtidaProduto.controleEstavel(alvo, atual)) { "O coração mudou de posição; confira a página antes de tentar novamente." }
            val tela = svc.tamanhoTela()
            // Toca o coração medido na árvore atual, sem ACTION_CLICK em ancestrais do layout.
            val x = atual.caixa.centerX.toFloat() / tela.x
            val y = atual.caixa.centerY.toFloat() / tela.y
            check(gesto(MacroPadraoShopee.PACOTE_SHOPEE, x, y, x, y, 85)) { "Não foi possível tocar no coração do produto." }
        }
        suspend fun confirmarCurtida(curtido: Boolean) {
            val fim = SystemClock.elapsedRealtime() + 12_000
            do {
                val nos = ui.nos()
                if (CurtidaProduto.paginaConfirmada(nos, titulo) && nos.any {
                        CurtidaProduto.ehControle(it) && CurtidaProduto.jaCurtido(it) == curtido
                    }) return
                delay(300)
            } while (SystemClock.elapsedRealtime() < fim)
            error("A Shopee não confirmou ${if (curtido) "a nova curtida" else "a remoção da curtida anterior"}. Confira o produto antes de repetir.")
        }
        val alvo = controleEstavel()
        if (CurtidaProduto.jaCurtido(alvo)) {
            tocarCoracao(alvo)
            confirmarCurtida(false)
        }
        val descurtido = controleEstavel()
        check(!CurtidaProduto.jaCurtido(descurtido)) { "A curtida mudou antes da renovação; confira o produto." }
        tocarCoracao(descurtido)
        confirmarCurtida(true)
        curtidaRenovada = true
        // Volta à página inicial para iniciar os passos de publicação já calibrados.
        svc.reiniciarAplicativo(MacroPadraoShopee.PACOTE_SHOPEE)
        esperarJanela(MacroPadraoShopee.PACOTE_SHOPEE)
    }

    private suspend fun tentarFecharTecladoOuSobreposicao(): Boolean {
        val tinhaTeclado = svc.tecladoAberto()
        val acao = if (tinhaTeclado) "Fechando teclado virtual (IME)" else "Fechando sobreposição do feed"
        FabricaLog.i("MacroEngine", "$acao durante preparação/navegação pós-postagem…")
        val ok = runCatching {
            svc.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
        }.getOrDefault(false)
        delay(650L)
        return ok
    }

    private fun temCompartilhamentoAtivo(pacote: String): Boolean {
        val ativo = svc.rootInActiveWindow?.packageName?.toString() ?: return false
        // Apenas o painel da Shopee ou o seletor do sistema. Nunca voltar de outro app,
        // nem tocar em destinatários, WhatsApp ou qualquer opção de envio.
        if (ativo != pacote && ativo !in setOf("android", "com.android.intentresolver", "com.android.systemui")) return false
        val (nos, _) = svc.coletarCandidatosComMapa(ativo, apenasJanelaAtiva = true)
        return NavegacaoPosPostagem.temCompartilhamentoAberto(nos)
    }

    /**
     * Garante que a Shopee esteja claramente no feed `Live e Vídeo`, sem teclado (IME)
     * aberto nem campo editável cobrindo a tela, antes de disparar qualquer deslize.
     */
    internal suspend fun prepararFeedLimpoPosPostagem(pacote: String): Boolean {
        val prazo = SystemClock.elapsedRealtime() + 15_000L
        var tentativasBack = 0
        var tocouAbaLive = false

        while (SystemClock.elapsedRealtime() < prazo) {
            coroutineContext.ensureActive()
            if (!svc.telaLivre()) return false

            val teclado = svc.tecladoAberto()
            val ativo = svc.rootInActiveWindow?.packageName?.toString()
            if (temCompartilhamentoAtivo(pacote)) {
                if (tentativasBack >= 2) return false
                tentativasBack++
                if (!tentarFecharTecladoOuSobreposicao()) return false
                continue
            }
            if (!teclado && ativo != null && ativo != pacote) {
                FabricaLog.w("MacroEngine", "Pós-postagem interrompida: janela ativa pertence a '$ativo'.")
                return false
            }

            val (nos, mapa) = svc.coletarCandidatosComMapa(pacote, apenasJanelaAtiva = true)
            val tela = svc.tamanhoTela()
            when (val estado = NavegacaoPosPostagem.diagnosticarTela(nos, teclado, tela.y)) {
                NavegacaoPosPostagem.EstadoTelaPosPostagem.FEED_CONFIRMADO -> {
                    FabricaLog.i("MacroEngine", "Feed Live e Vídeo confirmado sem teclado nem campo editável.")
                    return true
                }
                NavegacaoPosPostagem.EstadoTelaPosPostagem.TECLADO_ABERTO,
                NavegacaoPosPostagem.EstadoTelaPosPostagem.COMPARTILHAMENTO_ABERTO,
                NavegacaoPosPostagem.EstadoTelaPosPostagem.SOBREPOSICAO_EDITAVEL -> {
                    if (tentativasBack >= 2) {
                        FabricaLog.w("MacroEngine", "Feed bloqueado após $tentativasBack tentativas de fechar ${estado.name}; abortando deslizes.")
                        return false
                    }
                    tentativasBack++
                    tentarFecharTecladoOuSobreposicao()
                }
                NavegacaoPosPostagem.EstadoTelaPosPostagem.PUBLICANDO_OU_EDITOR -> {
                    delay(800L)
                }
                NavegacaoPosPostagem.EstadoTelaPosPostagem.HOME_SHOPEE -> {
                    if (!tocouAbaLive) {
                        val abaLive = nos.filter(ReinicioShopee::ancora).minByOrNull { it.caixa.area }
                        val noAba = abaLive?.let { mapa[it.indice] }
                        val tocou = when {
                            noAba != null -> tocarNo(pacote, noAba)
                            abaLive != null -> svc.despacharGesto(
                                abaLive.caixa.centerX.toFloat() / tela.x,
                                abaLive.caixa.centerY.toFloat() / tela.y,
                                abaLive.caixa.centerX.toFloat() / tela.x,
                                abaLive.caixa.centerY.toFloat() / tela.y,
                                85L,
                            )
                            else -> false
                        }
                        if (tocou) {
                            tocouAbaLive = true
                            FabricaLog.i("MacroEngine", "Aba Live e Vídeo acionada; aguardando confirmação real do feed…")
                            delay(2_000L)
                            continue
                        }
                    }
                    delay(600L)
                }
                NavegacaoPosPostagem.EstadoTelaPosPostagem.OUTRA_TELA -> {
                    delay(600L)
                }
            }
        }
        FabricaLog.w("MacroEngine", "Feed Live e Vídeo não confirmado dentro do prazo; nenhum deslize será executado.")
        return false
    }

    internal suspend fun confirmarFeedParaDeslize(pacote: String, alturaTela: Int): Boolean {
        var fechouCompartilhamento = false
        repeat(3) { tentativa ->
            if (!svc.telaLivre()) return false
            val teclado = svc.tecladoAberto()
            val ativo = svc.rootInActiveWindow?.packageName?.toString()
            if (temCompartilhamentoAtivo(pacote)) {
                if (tentativa >= 2 || !tentarFecharTecladoOuSobreposicao()) return false
                fechouCompartilhamento = true
                return@repeat
            }
            if (!teclado && ativo != pacote) return false
            val (nos, _) = svc.coletarCandidatosComMapa(pacote, apenasJanelaAtiva = true)
            val estado = NavegacaoPosPostagem.diagnosticarTela(nos, teclado, alturaTela)
            if (estado == NavegacaoPosPostagem.EstadoTelaPosPostagem.FEED_CONFIRMADO) return true
            // O feed pode levar mais que a animação do painel para reaparecer.
            if (fechouCompartilhamento) return prepararFeedLimpoPosPostagem(pacote)
            if (tentativa < 2 && (estado == NavegacaoPosPostagem.EstadoTelaPosPostagem.TECLADO_ABERTO ||
                    estado == NavegacaoPosPostagem.EstadoTelaPosPostagem.COMPARTILHAMENTO_ABERTO ||
                    estado == NavegacaoPosPostagem.EstadoTelaPosPostagem.SOBREPOSICAO_EDITAVEL)) {
                if (!tentarFecharTecladoOuSobreposicao()) return false
            } else {
                FabricaLog.w("MacroEngine", "Deslize pós-postagem bloqueado: estado=${estado.name} ativo=$ativo teclado=$teclado.")
                return false
            }
        }
        return false
    }

    private suspend fun executarPosPostagemShopee(pacote: String) {
        try {
            if (!Configuracoes.rolarVideoAposPostar(svc)) {
                svc.atualizarPopupTrabalho("Saindo da Shopee e voltando ao app…")
                svc.fecharShopeeEVoltar()
                return
            }
            FabricaLog.i("MacroEngine", "Iniciando navegação humanizada de 60s no Live e Vídeo da Shopee…")
            svc.atualizarPopupTrabalho("Navegando no Live e Vídeo (60s)…", "NÃO MEXA · Pós-postagem")

            if (!prepararFeedLimpoPosPostagem(pacote)) {
                svc.atualizarPopupTrabalho("Saindo da Shopee e voltando ao app…")
                svc.fecharShopeeEVoltar()
                return
            }

            val acoes = NavegacaoPosPostagem.planejar(NavegacaoPosPostagem.DURACAO_PADRAO_MS)
            val fimAlvo = SystemClock.elapsedRealtime() + NavegacaoPosPostagem.DURACAO_PADRAO_MS
            val alturaTela = svc.tamanhoTela().y
            var deslizesExecutados = 0
            var abortadoPorTela = false

            loop@ for (acao in acoes) {
                var esperaRestante = acao.pausaAntesMs
                while (esperaRestante > 0L) {
                    coroutineContext.ensureActive()
                    val faltaTotal = fimAlvo - SystemClock.elapsedRealtime()
                    if (faltaTotal <= 0L || !svc.telaLivre()) break@loop
                    if ((svc.tecladoAberto() || temCompartilhamentoAtivo(pacote)) &&
                        !confirmarFeedParaDeslize(pacote, alturaTela)) {
                        abortadoPorTela = true
                        break@loop
                    }
                    val segs = ((faltaTotal + 999L) / 1_000L).coerceAtLeast(1L)
                    svc.atualizarPopupTrabalho("Navegando no Live e Vídeo (${segs}s)…")
                    val fatia = minOf(1_000L, esperaRestante, faltaTotal)
                    delay(fatia)
                    esperaRestante -= fatia
                }
                if (SystemClock.elapsedRealtime() >= fimAlvo || !svc.telaLivre()) break
                val d = acao.deslize ?: continue
                if (!confirmarFeedParaDeslize(pacote, alturaTela)) {
                    abortadoPorTela = true
                    break
                }
                if (SystemClock.elapsedRealtime() >= fimAlvo) break
                val ok = runCatching {
                    svc.despacharGesto(d.x1, d.y1, d.x2, d.y2, d.duracaoMs)
                }.getOrDefault(false)
                if (ok) deslizesExecutados++
            }

            val sufixo = if (abortadoPorTela) " (interrompida por tela insegura)" else ""
            FabricaLog.i("MacroEngine", "Navegação pós-postagem concluída ($deslizesExecutados deslizes em 60s$sufixo). Saindo da Shopee…")
            svc.atualizarPopupTrabalho("Saindo da Shopee e voltando ao app…")
            svc.fecharShopeeEVoltar()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A postagem já foi concluída; falha na navegação pós-postagem não deve invalidar o envio.
            FabricaLog.w("MacroEngine", "Navegação pós-postagem encerrada com ressalva: ${e.message}")
            runCatching { svc.fecharShopeeEVoltar() }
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
                if (pacote == MacroPadraoShopee.PACOTE_SHOPEE) {
                    if (nomeBox in setOf("legenda_editar", "legenda_ok")) {
                        finalizarEdicaoLegenda(pacote)
                        return
                    }
                    if (nomeBox == "abrir_produtos" || nomeBox == "rotulo_ia" || nomeBox.startsWith("btn_post")) {
                        val nos = svc.coletarCandidatosComMapa(pacote, apenasJanelaAtiva = true).first
                        if (EdicaoLegendaShopee.campo(nos) != null) finalizarEdicaoLegenda(pacote)
                    }
                }
                if (nomeBox == "live_video" && pacote == MacroPadraoShopee.PACOTE_SHOPEE) {
                    abrirLiveVideo(pacote)
                    return
                }
                if (nomeBox == "album_fabrica") {
                    val uriAlvo = vars["VIDEO"] ?: vars["video"]
                    if (!uriAlvo.isNullOrBlank() && runCatching { GaleriaHelper.validarAlvoIsolado(svc, uriAlvo) }.isFailure) {
                        FabricaLog.w("MacroEngine", "Álbum mudou antes de abrir FabricaAfiliados; limpando e re-isolando vídeo alvo.")
                        GaleriaHelper.garantirAlvoIsoladoParaPublicacao(svc, uriAlvo)
                    }
                    abrirAlbumFabrica(pacote)
                    return
                }
                if (nomeBox == "rotulo_ia") {
                    garantirRotuloIa(pacote)
                    return
                }
                if (nomeBox in setOf("produtos_curtidos", "produtos_todos") && pacote == MacroPadraoShopee.PACOTE_SHOPEE) {
                    selecionarAbaCurtidos(pacote)
                    usandoCurtidos = true
                    return
                }
                if (nomeBox == "adicionar_produto" && pacote == MacroPadraoShopee.PACOTE_SHOPEE) {
                    selecionarProdutoNosResultados(pacote, p, vars)
                    return
                }
                val videoGaleria = if (nomeBox == "selecionar_video") {
                    val uriAlvo = vars["VIDEO"] ?: vars["video"]
                    val nome = runCatching { GaleriaHelper.validarAlvoIsolado(svc, uriAlvo) }.getOrElse {
                        FabricaLog.w("MacroEngine", "Álbum ambíguo em selecionar_video (${it.message}); limpando e re-isolando antes de selecionar.")
                        GaleriaHelper.garantirAlvoIsoladoParaPublicacao(svc, uriAlvo)
                    }
                    esperarMiniaturaUnica(pacote)
                    nome
                } else null
                val def = BoxRepositorio.obter(svc, nomeBox, perfilMacroId)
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
                    macroId = perfilMacroId,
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
                val ehBusca = p.texto.contains("{BUSCA}", ignoreCase = true) ||
                    p.texto.contains("busca", ignoreCase = true) ||
                    p.seletor.contains("search", ignoreCase = true) ||
                    p.seletor.contains("pesquisar", ignoreCase = true)

                if (ehBusca && pacote == MacroPadraoShopee.PACOTE_SHOPEE) {
                    if (usandoCurtidos) return // Compatibilidade com macros antigas que ainda têm busca.
                    pesquisarProdutoProgressivamente(pacote, seletor, p, texto, temCoord, vars)
                    return
                }

                val (campo, _) = preencherCampoTexto(pacote, seletor, p, texto, temCoord)
                if (ehBusca) {
                    delay(600)
                    pressionarEnterOuPesquisar(pacote, campo)
                }
            }
            TipoPasso.DELAY -> Unit
        }
    }

    private suspend fun preencherCampoTexto(
        pacote: String,
        seletor: String,
        p: PassoMacro,
        texto: String,
        temCoord: Boolean,
        reutilizarEditavelAberto: Boolean = false,
        coordConhecida: Pair<Float, Float>? = null,
    ): Pair<AccessibilityNodeInfo?, Pair<Float, Float>?> {
        var n: AccessibilityNodeInfo? = null
        var alvoX = coordConhecida?.first ?: p.x
        var alvoY = coordConhecida?.second ?: p.y

        if (reutilizarEditavelAberto) {
            n = buscarNo(pacote, timeoutMs = 1_200) { it.isEditable && !it.isPassword }
        }

        if (n == null && seletor.startsWith("box:")) {
            val nomeBox = seletor.removePrefix("box:").trim()
            val box = svc.detectarBox(
                    macroId = perfilMacroId,
                nomeBox = nomeBox,
                pacote = pacote,
                timeoutMs = if (reutilizarEditavelAberto) 1_500L else 3_000L,
                fallbackX = alvoX,
                fallbackY = alvoY,
            )
            if (box != null) {
                alvoX = box.centroX
                alvoY = box.centroY
                if (box.no != null && box.no.isEditable && !box.no.isPassword) {
                    n = box.no
                }
            }
        } else if (n == null && seletor.isNotBlank()) {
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
            if (!n.isFocused) {
                n.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                delay(150)
                n.refresh()
            }
            val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, texto) }
            val ok = n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            delay(150)
            val atual = if (n.refresh()) n.text?.toString().orEmpty().trim() else ""
            if ((!ok || (texto.isNotBlank() && !atual.equals(texto.trim(), ignoreCase = true))) && temAlvoCoord) {
                val clip = svc.getSystemService(android.content.ClipboardManager::class.java)
                clip?.setPrimaryClip(android.content.ClipData.newPlainText("texto", texto))
                n.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, Bundle().apply {
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
                    putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, atual.length)
                })
                n.performAction(AccessibilityNodeInfo.ACTION_PASTE)
            }
        } else if (temAlvoCoord) {
            val clip = svc.getSystemService(android.content.ClipboardManager::class.java)
            clip?.setPrimaryClip(android.content.ClipData.newPlainText("texto", texto))
            gesto(pacote, alvoX, alvoY, alvoX, alvoY, 85)
        }
        val coordFinal = if (temAlvoCoord) alvoX to alvoY else coordConhecida
        return n to coordFinal
    }

    private fun fotosReferenciaDe(vars: Map<String, String>): List<File> =
        (vars["FOTOS_BASE"] ?: vars["fotos_base"]).orEmpty()
            .split('|')
            .map(String::trim)
            .filter(String::isNotBlank)
            .map(::File)
            .filter(File::isFile)

    /**
     * Pesquisa o produto na Shopee encurtando progressivamente o nome e validando
     * os cards encontrados tanto pelo TÍTULO quanto pelas IMAGENS de referência
     * (comparação visual local + visão de IA + rolagem da lista de resultados).
     */
    private suspend fun pesquisarProdutoProgressivamente(
        pacote: String,
        seletor: String,
        p: PassoMacro,
        buscaInicial: String,
        temCoord: Boolean,
        vars: Map<String, String>,
    ) {
        cardConfirmadoNaBusca = null
        val tituloProduto = (vars["PRODUTO"] ?: vars["produto"]).orEmpty().trim()
        val fotosBase = fotosReferenciaDe(vars)
        val consultas = BuscaProgressivaProduto.gerarConsultas(tituloProduto, buscaInicial)
        if (consultas.isEmpty()) {
            val (campo, _) = preencherCampoTexto(pacote, seletor, p, buscaInicial, temCoord)
            delay(600)
            pressionarEnterOuPesquisar(pacote, campo)
            return
        }

        var melhorConsultaFallback: String? = null
        var melhorScoreFallback = -1.0
        var ultimaAvaliacao: BuscaProgressivaProduto.ResultadoTelaProduto? = null
        var coordBusca: Pair<Float, Float>? = null

        for ((idx, consulta) in consultas.withIndex()) {
            coroutineContext.ensureActive()
            svc.atualizarPopupTrabalho("Buscando produto (${idx + 1}/${consultas.size}): ${consulta.take(26)}")
            FabricaLog.i("MacroEngine", "Busca progressiva ${idx + 1}/${consultas.size}: '$consulta' (fotosRef=${fotosBase.size})")

            val (campo, coordAtual) = preencherCampoTexto(
                pacote = pacote,
                seletor = seletor,
                p = p,
                texto = consulta,
                temCoord = temCoord,
                reutilizarEditavelAberto = idx > 0,
                coordConhecida = coordBusca,
            )
            if (coordAtual != null) coordBusca = coordAtual
            delay(450)
            pressionarEnterOuPesquisar(pacote, campo)

            val avaliacao = aguardarResultadoBusca(
                pacote = pacote,
                tituloProduto = tituloProduto,
                esperaInicialMs = if (idx == 0) 900L else 1_200L,
                timeoutMs = 3_500L,
                temFotosBase = fotosBase.isNotEmpty(),
            )
            ultimaAvaliacao = avaliacao

            if (avaliacao.botoesAdicionar.isNotEmpty() && fotosBase.isNotEmpty()) {
                // Analisa visualmente a tela atual e, se não achar, rola até 2 páginas nos resultados.
                val confirmado = procurarProdutoVisualmenteNaLista(
                    pacote = pacote,
                    tituloProduto = tituloProduto,
                    fotosBase = fotosBase,
                    maxRolagens = 2,
                )
                if (confirmado != null) {
                    cardConfirmadoNaBusca = confirmado
                    FabricaLog.i(
                        "MacroEngine",
                        "Produto CONFIRMADO (${confirmado.metodo}) na busca ${idx + 1}/${consultas.size} ('$consulta'): '${confirmado.textoCard.take(60)}'"
                    )
                    return
                }
                if (idx < consultas.lastIndex) {
                    FabricaLog.i(
                        "MacroEngine",
                        "Nenhum card da busca '$consulta' bateu com a foto do produto; encurtando para '${consultas[idx + 1]}'."
                    )
                }
                continue
            }

            // Sem fotos de referência disponíveis: mantém seleção aprimorada por título (precisão + prefixo).
            val exato = avaliacao.melhorCorrespondente
            if (exato != null && exato.scoreTexto >= 0.55) {
                cardConfirmadoNaBusca = CardConfirmadoBusca(exato.textoCard, exato.botao.caixa.centerY, "TEXTO")
                FabricaLog.i(
                    "MacroEngine",
                    "Produto encontrado na busca ${idx + 1}/${consultas.size} ('$consulta'): " +
                        "scoreTxt=${"%.2f".format(exato.scoreTexto)} card='${exato.textoCard.take(60)}'"
                )
                return
            }

            if (avaliacao.botoesAdicionar.isNotEmpty()) {
                if (!avaliacao.temTextosDeCard || tituloProduto.isBlank()) {
                    FabricaLog.i(
                        "MacroEngine",
                        "Resultados encontrados na busca ${idx + 1}/${consultas.size} ('$consulta'): " +
                            "${avaliacao.botoesAdicionar.size} botão(ões) Adicionar visíveis."
                    )
                    return
                }
                val parcial = avaliacao.melhorParcial
                val score = parcial?.scoreTexto ?: 0.0
                if (score > melhorScoreFallback) {
                    melhorScoreFallback = score
                    melhorConsultaFallback = consulta
                }
            }

            if (idx < consultas.lastIndex) {
                FabricaLog.i(
                    "MacroEngine",
                    "Busca '$consulta' sem correspondência (botões=${avaliacao.botoesAdicionar.size}, " +
                        "vazio=${avaliacao.semResultadosExplicito}); encurtando para '${consultas[idx + 1]}'."
                )
            }
        }

        // Apenas sem fotosBase: restaura melhor consulta textual caso a última tentativa tenha ficado vazia.
        if (fotosBase.isEmpty() &&
            ultimaAvaliacao?.botoesAdicionar.isNullOrEmpty() &&
            melhorConsultaFallback != null &&
            melhorConsultaFallback != consultas.last()
        ) {
            FabricaLog.i("MacroEngine", "Restaurando melhor consulta com resultados: '$melhorConsultaFallback'")
            val (campo, _) = preencherCampoTexto(
                pacote = pacote,
                seletor = seletor,
                p = p,
                texto = melhorConsultaFallback,
                temCoord = temCoord,
                reutilizarEditavelAberto = true,
                coordConhecida = coordBusca,
            )
            delay(450)
            pressionarEnterOuPesquisar(pacote, campo)
            aguardarResultadoBusca(pacote, tituloProduto, esperaInicialMs = 1_200L, timeoutMs = 3_000L, temFotosBase = false)
        }
    }

    private suspend fun procurarProdutoVisualmenteNaLista(
        pacote: String,
        tituloProduto: String,
        fotosBase: List<File>,
        maxRolagens: Int,
    ): CardConfirmadoBusca? {
        val tela = svc.tamanhoTela()
        var assinaturaAnterior: List<String>? = null
        for (pagina in 0..maxRolagens) {
            coroutineContext.ensureActive()
            if (pagina > 0) {
                svc.atualizarPopupTrabalho("Comparando fotos (página ${pagina + 1})…")
                rolarListaResultados(pacote)
                delay(850)
            } else {
                svc.atualizarPopupTrabalho("Comparando imagens dos produtos…")
                // Breve pausa para as miniaturas terminarem de carregar na tela.
                delay(450)
            }
            val (candidatos, _) = svc.coletarCandidatosComMapa(pacote)
            val avaliacao = BuscaProgressivaProduto.avaliarTela(candidatos, tituloProduto, tela.x, tela.y)
            if (avaliacao.botoesAdicionar.isEmpty()) break

            val assinatura = avaliacao.botoesAdicionar.map { it.textoCard.take(40) }
            if (pagina > 0 && assinatura == assinaturaAnterior) {
                FabricaLog.i("MacroEngine", "Lista de produtos chegou ao fim na rolagem $pagina.")
                break
            }
            assinaturaAnterior = assinatura

            val decisao = svc.identificarProdutoVisualmente(
                tituloProduto = tituloProduto,
                cards = avaliacao.botoesAdicionar,
                candidatos = candidatos,
                fotosBase = fotosBase,
            )
            if (decisao.confirmado && decisao.escolhido != null) {
                return CardConfirmadoBusca(
                    textoCard = decisao.escolhido.card.textoCard,
                    centerY = decisao.escolhido.card.botao.caixa.centerY,
                    metodo = decisao.metodo,
                )
            }
        }
        return null
    }

    private suspend fun rolarListaResultados(pacote: String) {
        val tela = svc.tamanhoTela()
        val (candidatos, mapa) = svc.coletarCandidatosComMapa(pacote)
        val rolavel = candidatos.filter { c ->
            val no = mapa[c.indice] ?: return@filter false
            c.visible && no.isScrollable && c.caixa.height >= tela.y / 3 && c.caixa.bottom > tela.y / 2
        }.maxByOrNull { it.caixa.area }
        if (rolavel != null && mapa[rolavel.indice]?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD) == true) {
            return
        }
        gesto(pacote, 0.50f, 0.78f, 0.50f, 0.30f, 450)
    }

    private suspend fun aguardarResultadoBusca(
        pacote: String,
        tituloProduto: String,
        esperaInicialMs: Long,
        timeoutMs: Long,
        temFotosBase: Boolean,
    ): BuscaProgressivaProduto.ResultadoTelaProduto {
        delay(esperaInicialMs)
        val tela = svc.tamanhoTela()
        val fim = SystemClock.elapsedRealtime() + timeoutMs
        var ultima = BuscaProgressivaProduto.ResultadoTelaProduto(emptyList(), false, false)
        while (true) {
            coroutineContext.ensureActive()
            val (candidatos, _) = svc.coletarCandidatosComMapa(pacote)
            ultima = BuscaProgressivaProduto.avaliarTela(candidatos, tituloProduto, tela.x, tela.y)
            if (temFotosBase) {
                // Com fotos de referência, assim que os cards aparecerem já passamos à comparação visual.
                if (ultima.botoesAdicionar.isNotEmpty()) return ultima
            } else {
                if (ultima.melhorCorrespondente != null && ultima.melhorCorrespondente!!.scoreTexto >= 0.55) return ultima
                if (ultima.botoesAdicionar.isNotEmpty() && (!ultima.temTextosDeCard || tituloProduto.isBlank())) return ultima
            }
            if (ultima.semResultadosExplicito && ultima.botoesAdicionar.isEmpty()) return ultima
            if (SystemClock.elapsedRealtime() >= fim) return ultima
            delay(300)
        }
    }

    /**
     * Seleciona o botão "Adicionar" do card confirmado visualmente (ou por título).
     * Nunca clica em produto errado quando há fotos de referência e nenhum card foi confirmado.
     */
    private suspend fun selecionarProdutoNosResultados(
        pacote: String,
        p: PassoMacro,
        vars: Map<String, String>,
    ) {
        val tituloProduto = (vars["PRODUTO"] ?: vars["produto"]).orEmpty().trim()
        val fotosBase = fotosReferenciaDe(vars)
        val confirmadoAntes = cardConfirmadoNaBusca
        cardConfirmadoNaBusca = null
        val tela = svc.tamanhoTela()

        val fim = SystemClock.elapsedRealtime() + 4_000L
        var avaliacao = BuscaProgressivaProduto.ResultadoTelaProduto(emptyList(), false, false)
        var candidatosAtuais: List<CandidatoNo> = emptyList()
        var mapaAtual: Map<Int, AccessibilityNodeInfo> = emptyMap()

        while (true) {
            coroutineContext.ensureActive()
            val (candidatos, mapa) = svc.coletarCandidatosComMapa(pacote)
            candidatosAtuais = candidatos
            mapaAtual = mapa
            avaliacao = BuscaProgressivaProduto.avaliarTela(candidatos, tituloProduto, tela.x, tela.y)
            if (avaliacao.botoesAdicionar.isNotEmpty()) break
            if (SystemClock.elapsedRealtime() >= fim) break
            delay(250)
        }

        val alvo: BuscaProgressivaProduto.CardProdutoResultado? = when {
            usandoCurtidos -> {
                check(abaCurtidosConfirmada(pacote)) { "A aba Curtidos deixou de estar selecionada." }
                check(fotosBase.isNotEmpty()) { "Sem foto aprovada para conferir o curtido. Confira o anúncio antes de publicar." }

                suspend fun procurarNosCurtidosVisiveis(
                    cards: List<BuscaProgressivaProduto.CardProdutoResultado>,
                    cands: List<CandidatoNo>,
                ): BuscaProgressivaProduto.CardProdutoResultado? {
                    val compativeisTexto = cards.filter { VinculoExatoProduto.textoCompativel(it.textoCard, tituloProduto) }
                    for (cand in compativeisTexto) {
                        val visual = svc.identificarProdutoVisualmente(tituloProduto, listOf(cand), cands, fotosBase)
                        if (VinculoExatoProduto.podeSelecionar(
                                cand.textoCard, tituloProduto,
                                vars["LOJA_ID"], vars["ITEM_ID"],
                                curtidaRenovada = curtidaRenovada,
                                confirmadoVisual = visual.confirmado,
                                nomeLoja = vars["NOME_LOJA"],
                            )
                        ) {
                            return cand
                        }
                    }
                    return null
                }

                var encontradoCurtido = procurarNosCurtidosVisiveis(avaliacao.botoesAdicionar, candidatosAtuais)
                if (encontradoCurtido == null) {
                    // Cache de "Minhas Curtidas" da Shopee pode demorar 1–2s para refletir o coração recém-clicado.
                    // Toca novamente em "Mais Recente" para forçar recarga e reavalia os cards visíveis.
                    val recente = candidatosAtuais.firstOrNull {
                        it.visible && it.enabled && it.texto.equals("Mais Recente", true)
                    }
                    if (recente != null) {
                        val rx = recente.caixa.centerX.toFloat() / tela.x
                        val ry = recente.caixa.centerY.toFloat() / tela.y
                        runCatching { gesto(pacote, rx, ry, rx, ry, 85) }
                        delay(1_600)
                        val (candsRefresh, mapaRefresh) = svc.coletarCandidatosComMapa(pacote)
                        candidatosAtuais = candsRefresh
                        mapaAtual = mapaRefresh
                        avaliacao = BuscaProgressivaProduto.avaliarTela(candsRefresh, tituloProduto, tela.x, tela.y)
                        encontradoCurtido = procurarNosCurtidosVisiveis(avaliacao.botoesAdicionar, candsRefresh)
                    }
                }
                encontradoCurtido ?: error(
                    "produto_exato_nao_encontrado: Produto do anúncio não apareceu na aba Curtidos " +
                        "(pode estar sem comissão/elegibilidade no Shopee Vídeo). Nenhum produto será vinculado."
                )
            }
            confirmadoAntes != null && avaliacao.botoesAdicionar.isNotEmpty() -> {
                avaliacao.botoesAdicionar.firstOrNull {
                    confirmadoAntes.textoCard.isNotBlank() && it.textoCard == confirmadoAntes.textoCard
                } ?: error("O card confirmado mudou de posição ou conteúdo. Selecione novamente o anúncio.")
            }
            fotosBase.isNotEmpty() && avaliacao.botoesAdicionar.isNotEmpty() -> {
                val decisao = svc.identificarProdutoVisualmente(
                    tituloProduto = tituloProduto,
                    cards = avaliacao.botoesAdicionar,
                    candidatos = candidatosAtuais,
                    fotosBase = fotosBase,
                )
                if (!decisao.confirmado || decisao.escolhido == null) {
                    svc.salvarScreenshotFalha("produto_nao_confirmado")
                    error("Produto exato não confirmado pelas imagens na busca da Shopee (${decisao.motivo}). Publicação interrompida para não vincular produto errado.")
                }
                decisao.escolhido.card
            }
            else -> {
                avaliacao.melhorCorrespondente?.takeIf {
                    VinculoExatoProduto.podeSelecionar(it.textoCard, tituloProduto, vars["LOJA_ID"], vars["ITEM_ID"],
                        curtidaRenovada = false, confirmadoVisual = false, nomeLoja = vars["NOME_LOJA"])
                }
            }
        }

        if (alvo != null) {
            check(!VinculoExatoProduto.contradizIds(alvo.textoCard, vars["LOJA_ID"], vars["ITEM_ID"])) {
                "O card aponta para outro item ou vendedor."
            }
            if (!usandoCurtidos) check(VinculoExatoProduto.podeSelecionar(alvo.textoCard, tituloProduto,
                vars["LOJA_ID"], vars["ITEM_ID"], false, confirmadoAntes?.metodo != "TEXTO" && fotosBase.isNotEmpty(), vars["NOME_LOJA"])) {
                "Vendedor exato não confirmado na busca. Use a curtida renovada do anúncio original."
            }
            FabricaLog.sessaoAtual.registrarDeteccaoBox("adicionar_produto", true, MetodoDeteccao.ACCESSIBILITY_TEXT.name)
            if (alvo.jaAdicionado) {
                FabricaLog.i("MacroEngine", "Produto já estava marcado como Adicionado: '${alvo.textoCard.take(60)}'")
                return
            }
            FabricaLog.i(
                "MacroEngine",
                "Selecionando produto confirmado (${confirmadoAntes?.metodo ?: "DIRETO"}, scoreTxt=${"%.2f".format(alvo.scoreTexto)}): " +
                    "'${alvo.textoCard.take(60)}' bounds=${alvo.botao.caixa}"
            )
            val no = mapaAtual[alvo.botao.indice]
            val cx = alvo.botao.caixa.centerX.toFloat() / tela.x
            val cy = alvo.botao.caixa.centerY.toFloat() / tela.y
            val tocou = if (no != null) {
                tocarNo(pacote, no) || gesto(pacote, cx, cy, cx, cy, p.duracaoMs.coerceIn(35, 900))
            } else {
                gesto(pacote, cx, cy, cx, cy, p.duracaoMs.coerceIn(35, 900))
            }
            check(tocou) { "Não foi possível tocar em Adicionar no produto encontrado." }
            return
        }

        if (fotosBase.isNotEmpty()) {
            svc.salvarScreenshotFalha("produto_nao_encontrado")
            error("Produto exato não encontrado na busca da Shopee mesmo encurtando o nome e comparando imagens.")
        }

        error("Nenhum produto encontrado na busca da Shopee mesmo após encurtar o nome.")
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

    internal suspend fun finalizarEdicaoLegenda(pacote: String) {
        val prazo = SystemClock.elapsedRealtime() + 8_000
        val inicial = EdicaoLegendaShopee.campo(svc.coletarCandidatosComMapa(pacote, apenasJanelaAtiva = true).first)?.texto
        do {
            coroutineContext.ensureActive()
            val nos = svc.coletarCandidatosComMapa(pacote, apenasJanelaAtiva = true).first
            val campo = EdicaoLegendaShopee.campo(nos)
            val mascara = EdicaoLegendaShopee.mascara(nos)
            when {
                svc.tecladoAberto() -> {
                    check(svc.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)) { "O Android não fechou o teclado da legenda." }
                    delay(500)
                }
                campo != null && mascara != null -> {
                    val tela = svc.tamanhoTela()
                    val ponto = EdicaoLegendaShopee.pontoDaMascara(mascara, tela.x, tela.y)
                        ?: error("A máscara da legenda mudou; confira o formulário.")
                    gesto(pacote, ponto.first, ponto.second, ponto.first, ponto.second, 85)
                    delay(500)
                }
                campo != null -> {
                    check(inicial == null || campo.texto == inicial) { "A legenda mudou ao encerrar a edição. Confira o texto." }
                    FabricaLog.i("LegendaShopee", "Legenda preservada; teclado fechado e máscara de edição ausente.")
                    return
                }
                else -> {
                    val confirmar = EdicaoLegendaShopee.confirmar(nos)
                    if (confirmar != null) FlowInterface(svc, pacote).tocar(confirmar) else delay(300)
                }
            }
        } while (SystemClock.elapsedRealtime() < prazo)
        error("A Shopee não confirmou o fechamento da edição da legenda. O formulário foi preservado sem publicar.")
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
            finalizarEdicaoLegenda(pacote)
            var controle = lerRotuloIa(pacote)
            val fimLeitura = SystemClock.elapsedRealtime() + 6_000
            while (controle == null && SystemClock.elapsedRealtime() < fimLeitura) {
                delay(650)
                controle = lerRotuloIa(pacote)
            }
            checkNotNull(controle) { "Controle de IA indisponível após fechar a legenda e aguardar a tela. O formulário foi preservado." }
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
        PausaAutomacao.aguardarLiberacao()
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
        PausaAutomacao.aguardarLiberacao()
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
