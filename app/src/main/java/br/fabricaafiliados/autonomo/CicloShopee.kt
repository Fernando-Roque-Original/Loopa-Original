package br.fabricaafiliados.autonomo

import java.text.Normalizer
import kotlin.random.Random

/** Gesto de deslize normalizado em frações da tela (0f..1f). */
internal data class GestoDeslize(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
    val duracaoMs: Long,
)

/**
 * Regras puras para localizar e fechar a Shopee nos aplicativos recentes do Android
 * antes de iniciar uma macro (e ao encerrar o fluxo pós-publicação).
 */
internal object RecentesShopee {
    private val REGEX_SHOPEE = Regex("""\bshopee\b""")
    private val TERMOS_NOSSO_APP = listOf(
        "fabrica", "autonoma", "afiliados", "br.fabricaafiliados",
    )
    private val TERMOS_OUTROS_APPS = listOf(
        "seller", "driver", "parceiro", "entregador", "chrome",
        "navegador", "play store", "configuracoes", "settings",
    )
    private val ROTULOS_FECHAR = listOf(
        "fechar", "dispensar", "remover", "descartar", "dismiss", "close",
    )

    internal fun normalizar(texto: String): String =
        Normalizer.normalize(texto.trim(), Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
            .lowercase()

    fun ehNossoApp(texto: String): Boolean {
        val norm = normalizar(texto)
        if (norm.isEmpty()) return false
        return TERMOS_NOSSO_APP.any(norm::contains)
    }

    fun ehRotuloShopee(texto: String): Boolean {
        val norm = normalizar(texto)
        if (norm.isEmpty() || ehNossoApp(norm)) return false
        if (TERMOS_OUTROS_APPS.any(norm::contains)) return false
        return norm == "shopee" ||
            norm.contains(MacroPadraoShopee.PACOTE_SHOPEE) ||
            REGEX_SHOPEE.containsMatchIn(norm)
    }

    fun ehAcaoFechar(rotulo: CharSequence?): Boolean {
        if (rotulo.isNullOrBlank()) return false
        val norm = normalizar(rotulo.toString())
        return ROTULOS_FECHAR.any(norm::contains)
    }

    /**
     * Localiza o card mais representativo da Shopee na tela de aplicativos recentes,
     * ignorando status bar, barra de navegação e o card do próprio app Fábrica.
     */
    fun encontrarCardShopee(
        nos: List<CandidatoNo>,
        larguraTela: Int,
        alturaTela: Int,
    ): CandidatoNo? {
        if (larguraTela <= 0 || alturaTela <= 0) return null
        val topoMin = (alturaTela * 0.05f).toInt()
        val baseMax = (alturaTela * 0.94f).toInt()
        return nos
            .asSequence()
            .filter { it.visible && it.caixa.valida }
            .filter { c ->
                c.caixa.bottom > topoMin &&
                    c.caixa.top < baseMax &&
                    c.caixa.right > 0 &&
                    c.caixa.left < larguraTela
            }
            .filter { c ->
                val combinado = "${c.texto} ${c.contentDesc}"
                !ehNossoApp(combinado) && (ehRotuloShopee(c.texto) || ehRotuloShopee(c.contentDesc))
            }
            .maxByOrNull { it.caixa.area }
    }

    /** Indica se o card largo está cortado nas laterais e convém centralizar antes do arraste. */
    fun cardPrecisaCentralizar(card: CaixaPx, larguraTela: Int): Boolean {
        if (larguraTela <= 0) return false
        val largo = card.width >= (larguraTela * 0.45f)
        return largo && (card.centerX < (larguraTela * 0.25f) || card.centerX > (larguraTela * 0.75f))
    }

    fun gestoCentralizarCard(card: CaixaPx, larguraTela: Int): GestoDeslize {
        val naEsquerda = card.centerX < (larguraTela / 2)
        return if (naEsquerda) {
            GestoDeslize(0.20f, 0.48f, 0.80f, 0.48f, 260L)
        } else {
            GestoDeslize(0.80f, 0.48f, 0.20f, 0.48f, 260L)
        }
    }

    /**
     * Calcula o gesto para dispensar o card da Shopee nos recentes:
     * - Carrossel horizontal (Pixel/AOSP/OneUI): desliza para cima.
     * - Grade em colunas (MIUI): desliza para fora na horizontal.
     */
    fun gestoFecharCard(card: CaixaPx, larguraTela: Int, alturaTela: Int): GestoDeslize {
        val w = larguraTela.coerceAtLeast(1).toFloat()
        val h = alturaTela.coerceAtLeast(1).toFloat()
        val visLeft = card.left.coerceIn(0, larguraTela)
        val visRight = card.right.coerceIn(0, larguraTela)
        val visTop = card.top.coerceIn(0, alturaTela)
        val visBottom = card.bottom.coerceIn(0, alturaTela)
        val cx = (((visLeft + visRight) / 2f) / w).coerceIn(0.15f, 0.85f)
        val cy = (((visTop + visBottom) / 2f) / h).coerceIn(0.25f, 0.75f)
        val cardLargo = card.width >= (larguraTela * 0.45f)
        return if (cardLargo) {
            GestoDeslize(
                x1 = cx,
                y1 = maxOf(cy, 0.56f).coerceAtMost(0.74f),
                x2 = cx,
                y2 = 0.06f,
                duracaoMs = 200L,
            )
        } else {
            GestoDeslize(
                x1 = cx,
                y1 = cy,
                x2 = if (cx < 0.5f) 0.04f else 0.96f,
                y2 = cy,
                duracaoMs = 200L,
            )
        }
    }
}

/**
 * Planejamento humanizado para navegar no feed Live e Vídeo da Shopee após publicar
 * (1 minuto simulando comportamento humano antes de sair, voltar ao app e desligar a tela).
 */
internal object NavegacaoPosPostagem {
    const val DURACAO_PADRAO_MS = 60_000L
    const val PAUSA_MIN_MS = 6_500L
    const val PAUSA_MAX_MS = 12_500L

    enum class EstadoTelaPosPostagem {
        FEED_CONFIRMADO,
        TECLADO_ABERTO,
        COMPARTILHAMENTO_ABERTO,
        SOBREPOSICAO_EDITAVEL,
        PUBLICANDO_OU_EDITOR,
        HOME_SHOPEE,
        OUTRA_TELA,
    }

    data class AcaoFeed(
        val pausaAntesMs: Long,
        val deslize: GestoDeslize?,
    )

    private val PALAVRAS_INPUT_EDITAVEL = listOf(
        "comment", "coment", "search", "pesquis", "busca", "mensagem", "diga", "caption", "legenda", "input",
    )

    /**
     * Ativa o pós-publicação apenas em macros reais da Shopee (não em testes seguros nem
     * no teste unitário de 1 passo da home).
     */
    fun deveExecutarPosPostagem(
        pacote: String,
        passos: List<PassoMacro>,
        modoTesteSeguro: Boolean,
    ): Boolean {
        if (pacote != MacroPadraoShopee.PACOTE_SHOPEE || modoTesteSeguro) return false
        return passos.size >= 3 || passos.any {
            it.seletor.removePrefix("box:").startsWith("btn_post", ignoreCase = true)
        }
    }

    /** Verifica se a árvore visível ainda pertence à tela de edição/publicação da Shopee. */
    fun estaEmTelaDePublicacao(nos: List<CandidatoNo>): Boolean = nos.any { n ->
        n.visible && (
            BoxDetector.idBate(n.resourceId, "com.shopee.br:id/btn_post") ||
                BoxDetector.idBate(n.resourceId, "com.shopee.br:id/et_caption") ||
                (n.resourceId.contains("publish", ignoreCase = true) && !n.resourceId.contains("tab_bar"))
            )
    }

    /**
     * Indica que o passo anterior (`btn_post`) já concluiu a publicação e devolveu
     * a Shopee ao feed ou à tela inicial, tornando `btn_post_final` redundante e arriscado.
     */
    fun publicacaoJaConcluidaNaTela(nos: List<CandidatoNo>): Boolean =
        !estaEmTelaDePublicacao(nos) &&
            (temCompartilhamentoAberto(nos) || estaNoFeedLiveEVideo(nos) || nos.any(ReinicioShopee::ancora))

    /** O painel pós-envio pode manter todos os marcadores do feed visíveis por baixo. */
    fun temCompartilhamentoAberto(nos: List<CandidatoNo>): Boolean = nos.any { n ->
        if (!n.visible) return@any false
        val rotulos = listOf(n.texto, n.contentDesc).map(RecentesShopee::normalizar)
        val id = n.resourceId.substringAfterLast('/').lowercase()
        id in setOf("share_sheet", "share_dialog", "share_panel", "share_layout", "resolver_list") ||
            rotulos.any { texto ->
                texto in setOf("whatsapp", "whatsapp business", "compartilhar com", "share with", "share to") ||
                    texto.startsWith("compartilhar no whatsapp") ||
                    texto.startsWith("compartilhar pelo whatsapp") ||
                    texto.startsWith("compartilhe seu video") ||
                    texto.startsWith("compartilhe o video") ||
                    texto.startsWith("compartilhar video") ||
                    texto.startsWith("compartilhar o video")
            }
    }

    /** Verifica se a tela atual da Shopee já está dentro do feed Live e Vídeo. */
    fun estaNoFeedLiveEVideo(nos: List<CandidatoNo>): Boolean {
        if (temCompartilhamentoAberto(nos) || estaEmTelaDePublicacao(nos)) return false
        val temMarcadorCriar = nos.any {
            it.visible && it.enabled && (
                it.contentDesc == "click top right create icon" ||
                    it.resourceId in setOf(
                        "com.shopee.br:id/iv_create",
                        "com.shopee.br:id/iv_post",
                        "com.shopee.br:id/btn_create",
                    )
                )
        }
        if (temMarcadorCriar) return true
        val naHomePrincipal = nos.any { it.visible && it.resourceId.endsWith("homepage_main_recycler") }
        if (naHomePrincipal) return false
        val temAbaVideos = nos.any { it.visible && (it.contentDesc == "click 0 tab" || it.texto.equals("Vídeos", true)) }
        val temAbaParaVoceOuLives = nos.any {
            it.visible && (
                it.contentDesc in setOf("click 1 tab", "click 2 tab") ||
                    it.texto.equals("Para você", true) ||
                    it.texto.equals("Lives", true)
                )
        }
        return temAbaVideos && temAbaParaVoceOuLives
    }

    /**
     * Detecta campo de texto/pesquisa/comentário ativo cobrindo o feed.
     * Ignora adesivos informativos passivos posicionados no topo da live quando
     * não são clicáveis, não têm foco nem metadado de entrada.
     */
    fun temSobreposicaoEditavel(nos: List<CandidatoNo>, alturaTela: Int = 2340): Boolean = nos.any { n ->
        if (!n.visible) return@any false
        val ehEditText = n.editable || n.className.endsWith("EditText", ignoreCase = true)
        if (!ehEditText) return@any false
        if (n.focused || n.clickable) return@any true
        val temPistaEntrada = PALAVRAS_INPUT_EDITAVEL.any { p ->
            n.resourceId.contains(p, ignoreCase = true) ||
                n.hintText.contains(p, ignoreCase = true) ||
                n.contentDesc.contains(p, ignoreCase = true)
        } || n.resourceId.contains("et_", ignoreCase = true)
        if (temPistaEntrada) return@any true
        val naMetadeInferior = n.caixa.top >= (alturaTela * 0.35f).toInt()
        if (naMetadeInferior) return@any true
        val adesivoPassivoLive = !n.clickable && !n.focused &&
            n.resourceId.isBlank() &&
            n.hintText.trim().isEmpty() &&
            n.caixa.bottom <= (alturaTela * 0.45f).toInt()
        !adesivoPassivoLive
    }

    /** Classifica a tela atual da Shopee para autorizar ou bloquear a navegação no feed. */
    fun diagnosticarTela(
        nos: List<CandidatoNo>,
        tecladoAberto: Boolean,
        alturaTela: Int = 2340,
    ): EstadoTelaPosPostagem = when {
        tecladoAberto -> EstadoTelaPosPostagem.TECLADO_ABERTO
        temCompartilhamentoAberto(nos) -> EstadoTelaPosPostagem.COMPARTILHAMENTO_ABERTO
        estaEmTelaDePublicacao(nos) -> EstadoTelaPosPostagem.PUBLICANDO_OU_EDITOR
        temSobreposicaoEditavel(nos, alturaTela) -> EstadoTelaPosPostagem.SOBREPOSICAO_EDITAVEL
        estaNoFeedLiveEVideo(nos) -> EstadoTelaPosPostagem.FEED_CONFIRMADO
        nos.any(ReinicioShopee::ancora) -> EstadoTelaPosPostagem.HOME_SHOPEE
        else -> EstadoTelaPosPostagem.OUTRA_TELA
    }

    fun podeDeslizarNoFeed(
        nos: List<CandidatoNo>,
        tecladoAberto: Boolean,
        alturaTela: Int = 2340,
    ): Boolean = diagnosticarTela(nos, tecladoAberto, alturaTela) == EstadoTelaPosPostagem.FEED_CONFIRMADO

    /**
     * Gera uma sequência de pausas de visualização e deslizes verticais naturais que
     * somam exatamente [duracaoTotalMs]. Mantém o gesto na faixa central segura
     * (acima da barra de comentários/rodapé e abaixo do topo de abas/stories).
     */
    fun planejar(
        duracaoTotalMs: Long = DURACAO_PADRAO_MS,
        random: Random = Random.Default,
    ): List<AcaoFeed> {
        require(duracaoTotalMs > 0) { "A duração da navegação pós-postagem deve ser positiva." }
        if (duracaoTotalMs < 4_000L) {
            return listOf(AcaoFeed(duracaoTotalMs, null))
        }
        val acoes = mutableListOf<AcaoFeed>()
        var restante = duracaoTotalMs
        while (restante > 0L) {
            val duracaoGesto = random.nextLong(290L, 460L)
            val margemMinimaAposGesto = 3_500L
            if (restante <= PAUSA_MIN_MS + duracaoGesto + margemMinimaAposGesto) {
                acoes += AcaoFeed(pausaAntesMs = restante, deslize = null)
                restante = 0L
                break
            }
            val pausaMaxPossivel = minOf(PAUSA_MAX_MS, restante - duracaoGesto - margemMinimaAposGesto)
            val pausa = if (pausaMaxPossivel <= PAUSA_MIN_MS) {
                PAUSA_MIN_MS
            } else {
                random.nextLong(PAUSA_MIN_MS, pausaMaxPossivel + 1L)
            }
            val x1 = 0.43f + random.nextFloat() * 0.14f // 0.43..0.57 (centro seguro)
            val drift = (random.nextFloat() - 0.5f) * 0.08f
            val x2 = (x1 + drift).coerceIn(0.38f, 0.62f)
            val y1 = 0.66f + random.nextFloat() * 0.06f // 0.66..0.72 (acima da área de comentário/rodapé)
            val y2 = 0.25f + random.nextFloat() * 0.07f // 0.25..0.32 (abaixo do carrossel/topo de abas)
            acoes += AcaoFeed(
                pausaAntesMs = pausa,
                deslize = GestoDeslize(x1 = x1, y1 = y1, x2 = x2, y2 = y2, duracaoMs = duracaoGesto),
            )
            restante -= (pausa + duracaoGesto)
        }
        return acoes
    }
}
