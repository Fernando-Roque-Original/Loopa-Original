package br.fabricaafiliados.autonomo

import java.text.Normalizer
import kotlin.math.ln

internal data class PontuacaoOferta(
    val elegivel: Boolean,
    val score: Double,
    val subcategoria: String,
    val motivoRecusa: String? = null,
)

/**
 * Motor de inteligência multifatorial 100% no celular (assimilado e evoluído do `offer_intelligence.py`).
 *
 * Avalia ofertas da Shopee em 5 fatores objetivos para vídeo curto vertical:
 * 1. Demanda e volume de vendas (escala logarítmica, 0..28)
 * 2. Comissão estimada em R$ + faixa de compra por impulso R$ 25–190 (0..24)
 * 3. Nota suavizada do produto (0..18)
 * 4. Potencial visual para demonstração em vídeo curto de 8–15s (0..14)
 * 5. Diversidade de subcategoria para evitar sequência repetitiva no perfil (0..-15)
 *
 * Também bloqueia anúncios de baixíssima conversão em vídeo (link de pagamento, frete,
 * diferença de valor, peça avulsa, ebook/PDF) e marcadores de indisponibilidade.
 */
internal object InteligenciaOfertasShopee {
    private val MARCADORES_INDISPONIVEL = listOf(
        "esgotado", "indisponivel", "sem estoque", "fora de estoque", "sold out", "out of stock",
        "produto nao encontrado", "item nao encontrado", "anuncio encerrado", "anuncio pausado",
        "anuncio removido", "nao esta mais disponivel",
    )

    private val TERMOS_BAIXA_CONVERSAO = listOf(
        "cabo avulso", "parafuso avulso", "peca reposicao", "manual pdf", "ebook",
        "assinatura", "frete", "diferenca de valor", "link de pagamento",
        "personalizado sob encomenda", "taxa de envio", "complemento de valor",
    )

    private val TERMOS_ALTO_APELO_VISUAL = listOf(
        "organizador", "suporte", "dispenser", "luminaria", "led", "sensor",
        "triturador", "processador", "mini", "portatil", "eletrico", "eletrica",
        "termica", "termico", "seladora", "escova", "limpeza", "mop", "aspirador",
        "silicone", "air fryer", "fritadeira", "cafeteira", "moedor", "pipoqueira",
        "panela", "frigideira", "pote", "kit", "garrafa", "copo", "marmita",
        "tapete", "toalha", "umidificador", "ventilador", "massageador", "pet",
        "dobravel", "retratil", "giratorio", "magnetico", "inox", "ceramica",
        "tenis", "bolsa", "mochila", "relogio", "fone", "caixa de som",
    )

    private val SUBCATEGORIAS: List<Pair<String, List<String>>> = listOf(
        "toalha_banho" to listOf("toalha", "banho", "roupao", "lencol", "cama"),
        "xicara_taca_copo" to listOf("xicara", "taca", "caneca", "copo", "garrafa"),
        "panela_forma" to listOf("panela", "frigideira", "forma", "assadeira", "tapioqueira"),
        "eletro_cozinha" to listOf("air fryer", "fritadeira", "pipoqueira", "cafeteira", "liquidificador", "mixer", "sanduicheira", "processador", "triturador"),
        "pote_organizador" to listOf("pote", "tigela", "organizador", "porta tempero", "porta condimento", "dispenser", "marmita"),
        "limpeza_casa" to listOf("percarbonato", "limpeza", "mop", "escova", "aspirador", "tira manchas", "sabao"),
        "moda_calcado" to listOf("tenis", "sapato", "sandalia", "chinelo", "bota", "camiseta", "vestido", "calca", "cropped", "short"),
        "gadget_tech" to listOf("fone", "lampada", "led", "camera", "sensor", "carregador", "ventilador", "umidificador", "relogio"),
        "talher_utensilio" to listOf("faqueiro", "talher", "faca", "espatula", "tabua", "peneira", "ralador"),
    )

    internal fun normalizar(texto: String?): String {
        if (texto.isNullOrBlank()) return ""
        return Normalizer.normalize(texto, Normalizer.Form.NFD)
            .replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
            .lowercase()
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    fun ehBaixaConversaoVideo(titulo: String?): Boolean {
        val norm = normalizar(titulo)
        if (norm.isBlank()) return false
        return TERMOS_BAIXA_CONVERSAO.any { norm.contains(it) } ||
            MARCADORES_INDISPONIVEL.any { norm.contains(it) }
    }

    fun subcategoria(titulo: String?): String {
        val norm = normalizar(titulo)
        return SUBCATEGORIAS.firstOrNull { (_, termos) -> termos.any { norm.contains(it) } }?.first ?: "geral"
    }

    fun bonusVisual(titulo: String?): Double {
        val norm = normalizar(titulo)
        if (norm.isBlank()) return 0.0
        val acertos = TERMOS_ALTO_APELO_VISUAL.count { norm.contains(it) }
        val visual = (acertos * 3.5).coerceAtMost(10.0)
        // Títulos concisos e diretos funcionam melhor na busca/legenda da Shopee
        val clareza = if (norm.length in 15..110) 4.0 else 1.5
        return visual + clareza
    }

    fun bonusFaixaImpulso(preco: Double?): Double {
        if (preco == null || !preco.isFinite() || preco <= 0.0) return 0.0
        return when {
            preco in 25.0..190.0 -> 8.0
            preco in 15.0..250.0 -> 4.5
            else -> 1.0
        }
    }

    fun pontuarProduto(p: Produto, subcategoriasRecentes: Map<String, Int> = emptyMap()): PontuacaoOferta {
        val titulo = p.titulo.orEmpty()
        if (ehBaixaConversaoVideo(titulo)) {
            return PontuacaoOferta(false, 0.0, subcategoria(titulo), "Baixa conversão em vídeo curto ou indisponível.")
        }
        val vendas = (p.vendas ?: 0).coerceAtLeast(0)
        val scoreDemanda = (ln(1.0 + vendas) * 4.2).coerceAtMost(28.0)

        val preco = p.precoMin ?: p.precoMax
        val comissaoReais = p.comissaoValor ?: if (preco != null && p.comissaoPct != null) preco * p.comissaoPct else 0.0
        val scoreComissao = (comissaoReais.coerceAtMost(24.0) * 0.7 + bonusFaixaImpulso(preco)).coerceAtMost(24.0)

        val nota = (p.nota ?: 4.5).coerceIn(0.0, 5.0)
        val scoreNota = ((nota - 3.5).coerceAtLeast(0.0) / 1.5 * 18.0).coerceAtMost(18.0)

        val scoreVisual = bonusVisual(titulo)
        val sub = subcategoria(titulo)
        val repeticoes = subcategoriasRecentes[sub] ?: 0
        val penalidadeDiversidade = if (sub != "geral") (repeticoes * 5.0).coerceAtMost(15.0) else 0.0

        val total = (scoreDemanda + scoreComissao + scoreNota + scoreVisual - penalidadeDiversidade).coerceIn(0.0, 100.0)
        return PontuacaoOferta(true, total, sub)
    }

    /**
     * Ordena uma lista de produtos (ex: catálogo de uma loja) combinando score multifatorial
     * com diversidade de subcategorias, deixando os melhores para vídeo no topo.
     */
    fun ranquearComDiversidade(produtos: List<Produto>): List<Pair<Produto, PontuacaoOferta>> {
        val restantes = produtos.filter { !ehBaixaConversaoVideo(it.titulo) }.toMutableList()
        val ordenados = mutableListOf<Pair<Produto, PontuacaoOferta>>()
        val contagemSub = mutableMapOf<String, Int>()
        while (restantes.isNotEmpty()) {
            var melhorIdx = 0
            var melhorPont = pontuarProduto(restantes[0], contagemSub)
            for (i in 1 until restantes.size) {
                val cand = pontuarProduto(restantes[i], contagemSub)
                if (cand.score > melhorPont.score) {
                    melhorIdx = i
                    melhorPont = cand
                }
            }
            val escolhido = restantes.removeAt(melhorIdx)
            ordenados += escolhido to melhorPont
            if (melhorPont.subcategoria != "geral") {
                contagemSub[melhorPont.subcategoria] = (contagemSub[melhorPont.subcategoria] ?: 0) + 1
            }
        }
        return ordenados
    }
}
