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

    data class AcaoFeed(
        val pausaAntesMs: Long,
        val deslize: GestoDeslize?,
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

    /** Verifica se a tela atual da Shopee já está dentro do feed Live e Vídeo. */
    fun estaNoFeedLiveEVideo(nos: List<CandidatoNo>): Boolean = nos.any {
        it.visible && it.enabled && (
            it.contentDesc == "click top right create icon" ||
                it.resourceId in setOf(
                    "com.shopee.br:id/iv_create",
                    "com.shopee.br:id/iv_post",
                    "com.shopee.br:id/btn_create",
                )
            )
    }

    /**
     * Gera uma sequência de pausas de visualização e deslizes verticais naturais que
     * somam exatamente [duracaoTotalMs]. Mantém o gesto na faixa central para não acionar
     * botões laterais (curtir, seguir, compartilhar, loja).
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
            val y1 = 0.70f + random.nextFloat() * 0.08f // 0.70..0.78
            val y2 = 0.22f + random.nextFloat() * 0.08f // 0.22..0.30
            acoes += AcaoFeed(
                pausaAntesMs = pausa,
                deslize = GestoDeslize(x1 = x1, y1 = y1, x2 = x2, y2 = y2, duracaoMs = duracaoGesto),
            )
            restante -= (pausa + duracaoGesto)
        }
        return acoes
    }
}
