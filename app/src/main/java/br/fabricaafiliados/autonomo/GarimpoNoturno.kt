package br.fabricaafiliados.autonomo

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONArray
import okhttp3.HttpUrl.Companion.toHttpUrl

/** Somente navegação de leitura. Nunca favorita, compra, publica ou envia mensagem. */
internal object GarimpoNoturno {
    private const val SHOPEE = MacroPadraoShopee.PACOTE_SHOPEE
    suspend fun buscar(svc: ShopeeAutoPosterService, slot: Long, aceitar: (Produto) -> Boolean = { true },
        verificar: () -> Unit): ProdutoGarimpado? {
        VolumeAutomacao.zerar(svc)
        val ui = FlowInterface(svc, SHOPEE)
        val vistos = mutableSetOf<String>()
        val principal = AgendaNoturna.fonte(slot)
        fontes@ for (fonte in listOf(principal, if (principal == "tendencia") "mais_vendidos" else "tendencia")) {
            verificar()
            try {
                TentativaShopee.executar(aoRepetir = { verificar() }) { verificar(); abrirRanking(svc, ui, fonte) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                verificar()
                FabricaLog.w("GarimpoNoturno", "Fonte $fonte indisponível após duas tentativas: ${e.message}")
                continue
            }
            for (pagina in 0..2) {
                verificar()
                val tela = svc.tamanhoTela()
                val candidatos = aguardarLista(ui, fonte, tela.y)
                for (candidato in candidatos) {
                    verificar()
                    if (vistos.size >= 10) return null
                    if (!vistos.add(candidato.titulo)) continue
                    svc.atualizarPopupTrabalho("Conferindo produto: ${candidato.titulo.take(65)}")
                    val produto = try {
                        TentativaShopee.executar(aoRepetir = { erro ->
                            verificar()
                            FabricaLog.w("GarimpoNoturno", "${candidato.titulo.take(65)}: ${erro.message}; repetindo uma vez.")
                            svc.atualizarPopupTrabalho("Tentando novamente o mesmo produto (2/2)…")
                            restaurarRanking(svc, ui, fonte, pagina)
                        }) {
                            val alvoAtual = ui.nos().firstOrNull { it.texto.trim() == candidato.titulo }
                                ?: error("O produto selecionado não está mais visível no ranking.")
                            ui.tocar(alvoAtual)
                            val fimDetalhe = android.os.SystemClock.elapsedRealtime() + 20_000
                            while (ui.nos().none { it.resourceId.substringAfterLast('/') == "labelProductPageProductName" || it.texto.equals("Compartilhe para Ganhar", true) }) {
                                check(android.os.SystemClock.elapsedRealtime() < fimDetalhe) { "O detalhe do produto não carregou." }
                                delay(300)
                            }
                            val paginaNormal = ui.nos().any { it.resourceId.substringAfterLast('/') == "labelProductPageProductName" }
                            if (!paginaNormal) {
                                val nome = ui.esperar("O detalhe do afiliado não confirmou o produto selecionado.", 20_000) {
                                    it.texto.length >= 20 && RegrasUgc.validarProdutoNoTexto(it.texto, candidato.titulo).valido &&
                                        !it.texto.contains("Compartilhe", true)
                                }
                                // Caminho solicitado: tocar novamente no nome, antes de compartilhar.
                                ui.tocar(nome)
                            }
                            val nomeNormal = ui.esperar("A página normal do anúncio não abriu. Nenhum link foi copiado.", 25_000) {
                                it.resourceId.substringAfterLast('/') == "labelProductPageProductName" &&
                                    RegrasUgc.validarProdutoNoTexto(it.texto, candidato.titulo).valido
                            }
                            verificar()
                            val fotosNativas = ui.nos().filter { it.resourceId.substringAfterLast('/').startsWith("imageProduct_") }
                                .map { it.resourceId.substringAfterLast('/').removePrefix("imageProduct_") }
                                .filter { it.matches(Regex("[A-Za-z0-9_-]{20,100}")) }
                                .distinct().take(3).map { "https://down-br.img.susercontent.com/file/$it" }
                            // O título pode carregar antes dos ícones da barra. Aguarda a barra sem
                            // supor que qualquer ícone da direita seja Compartilhar.
                            val limiteCompartilhar = android.os.SystemClock.elapsedRealtime() + 8_000
                            var compartilhar = RankingNoturno.compartilharAnuncio(ui.nos(), tela.x)
                            while (compartilhar == null && android.os.SystemClock.elapsedRealtime() < limiteCompartilhar) {
                                verificar()
                                delay(350)
                                compartilhar = RankingNoturno.compartilharAnuncio(ui.nos(), tela.x)
                            }
                            checkNotNull(compartilhar) { "Não foi possível identificar Compartilhar na página normal do anúncio." }
                            ui.tocar(compartilhar)
                            val copiar = ui.esperar("Copiar Link indisponível na página normal do anúncio.", 15_000) {
                                it.texto.equals("Copiar Link", true) || it.contentDesc.equals("Copiar Link", true)
                            }
                            ui.tocar(copiar)
                            val texto = LeituraLinkNoturno.ler(svc)
                            val link = LinkShopee.doTexto(texto) ?: error("A Shopee não copiou um link de anúncio válido.")
                            verificar()
                            val produto = withContext(Dispatchers.IO) {
                                val canonica = ExtratorShopee.resolverAnuncio(link.toString())
                                val ids = requireNotNull(LinkShopee.ids(canonica.toHttpUrl()))
                                if (fotosNativas.isNotEmpty()) Produto(origem = link.toString(), urlCanonica = canonica,
                                    lojaId = ids.first, itemId = ids.second, titulo = candidato.titulo, imagens = JSONArray(fotosNativas).toString())
                                else ExtratorShopee.extrair(Produto(origem = canonica, titulo = nomeNormal.texto))
                            }
                            check(RegrasUgc.validarProdutoNoTexto(produto.titulo.orEmpty(), candidato.titulo).valido) {
                                "O link copiado não corresponde ao produto selecionado. Busca interrompida."
                            }
                            produto
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        verificar()
                        FabricaLog.w("GarimpoNoturno", "Produto pulado após duas tentativas: ${candidato.titulo.take(65)}: ${e.message}")
                        svc.atualizarPopupTrabalho("Produto indisponível após duas tentativas; buscando outro…")
                        if (!retornarAoRanking(svc, ui, fonte, pagina)) continue@fontes
                        continue
                    }
                    val dao = FabricaDb.obter(svc).dao()
                    val duplicado = dao.produtoPeloPar(requireNotNull(produto.lojaId), requireNotNull(produto.itemId)) != null ||
                        dao.produtoPelaOrigem(produto.origem) != null || dao.produtoPelaCanonica(requireNotNull(produto.urlCanonica)) != null
                    if (!duplicado && FiltroRelevanciaProduto.avaliar(produto).podeGarimpar && aceitar(produto)) {
                        val evidencia = JSONObject().put("fonte", fonte).put("titulo", candidato.titulo)
                            .put("vendas_exibidas", candidato.vendas).put("nota", candidato.nota).put("comissao_percentual", candidato.comissao)
                            .put("coletado_em", System.currentTimeMillis()).put("anuncio_normal_confirmado", true)
                            .put("url", produto.urlCanonica).toString()
                        return ProdutoGarimpado(produto.copy(vendas = candidato.vendas.coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                            nota = candidato.nota, comissaoPct = candidato.comissao / 100.0), evidencia)
                    }
                    svc.atualizarPopupTrabalho("Produto já visto; procurando outro anúncio…")
                    if (!retornarAoRanking(svc, ui, fonte, pagina)) continue@fontes
                }
                if (vistos.size >= 10) return null
                svc.despacharGesto(.5f, .79f, .5f, .43f, 420)
                delay(900)
            }
        }
        return null
    }

    private suspend fun retornarAoRanking(svc: ShopeeAutoPosterService, ui: FlowInterface, fonte: String, pagina: Int): Boolean = try {
        restaurarRanking(svc, ui, fonte, pagina)
        true
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        FabricaLog.w("GarimpoNoturno", "Ranking $fonte indisponível ao voltar: ${e.message}; seguindo para a outra fonte.")
        false
    }

    private suspend fun restaurarRanking(svc: ShopeeAutoPosterService, ui: FlowInterface, fonte: String, pagina: Int) {
        abrirRanking(svc, ui, fonte)
        aguardarLista(ui, fonte, svc.tamanhoTela().y)
        repeat(pagina) { svc.despacharGesto(.5f, .79f, .5f, .43f, 420); delay(900) }
        aguardarLista(ui, fonte, svc.tamanhoTela().y)
    }

    private suspend fun abrirRanking(svc: ShopeeAutoPosterService, ui: FlowInterface, fonte: String) {
        svc.atualizarPopupTrabalho("Abrindo ${if (fonte == "tendencia") "Tendências" else "Mais vendidos"} da Shopee…")
        svc.reiniciarAplicativo(SHOPEE)
        ui.tocar(ui.esperar("A aba Eu da Shopee não apareceu.") { it.contentDesc == "tab_bar_button_me" })
        var portal: CandidatoNo? = null
        repeat(4) {
            if (portal == null) {
                portal = ui.nos().firstOrNull { it.texto.trim() in setOf("Criadores & Afiliados", "Programa de Afiliados", "Programa de afiliados") }
                if (portal == null) { svc.despacharGesto(.5f, .78f, .5f, .43f, 400); delay(700) }
            }
        }
        ui.tocar(portal ?: error("Programa de Afiliados não encontrado na aba Eu."))
        ui.tocar(ui.esperar("Mais Vendidos indisponível no portal de afiliados.", 25_000) {
            it.texto.equals("Mais Vendidos", true) || it.texto.equals("Produtos Mais Vendidos", true)
        })
        ui.tocar(ui.esperar("Lista oficial indisponível.", 25_000) {
            if (fonte == "tendencia") it.texto.trim() in setOf("Tendência", "Tendências") else it.texto.equals("Mais Vendidos", true)
        })
    }

    private suspend fun aguardarLista(ui: FlowInterface, fonte: String, altura: Int): List<CandidatoNoturno> {
        val limite = android.os.SystemClock.elapsedRealtime() + 20_000
        var assinatura = ""; var desde = 0L
        do {
            val nos = ui.nos()
            val fonteConfirmada = nos.any { if (fonte == "tendencia") it.texto.contains("aumento de vendas nos últimos 7 dias", true)
                else it.texto.contains("itens vendidos nos últimos 30 dias", true) }
            val lista = if (fonteConfirmada) RankingNoturno.candidatos(nos, altura) else emptyList()
            val atual = lista.joinToString { "${it.titulo}:${it.vendas}:${it.alvo.caixa}" }
            val agora = android.os.SystemClock.elapsedRealtime()
            if (atual != assinatura) { assinatura = atual; desde = agora }
            if (lista.isNotEmpty() && agora - desde >= 1_200) return lista
            delay(300)
        } while (android.os.SystemClock.elapsedRealtime() < limite)
        return emptyList()
    }
}
