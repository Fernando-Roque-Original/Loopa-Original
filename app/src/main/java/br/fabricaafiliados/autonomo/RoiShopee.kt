package br.fabricaafiliados.autonomo

import org.json.JSONArray
import java.util.Locale

internal data class AtribuicaoShopee(val postagemId: Long, val itemId: String, val publicadaEm: Long, val motor: String, val categorias: List<String>)
internal data class ResumoRoiShopee(
    val pendentes: Double,
    val validadas: Double,
    val semStatusConhecido: Double,
    val produtos: Map<String, Double>,
    val motores: Map<String, Double>,
    val categorias: Map<String, Double>,
    val semPostagem: Double,
    val atribuicoesExatasUtm: Int = 0,
    val clientesNovos: Int = 0,
)

internal object RoiShopee {
    private val validos = setOf("COMPLETED", "VALIDATED", "APPROVED", "PAID", "CONFIRMED")
    private val pendentes = setOf("PENDING", "UNPAID", "PROCESSING")
    fun aceita(status: String) = status.uppercase() in validos + pendentes
    fun resumir(conversoes: List<ConversaoShopee>, postagens: List<AtribuicaoShopee>): ResumoRoiShopee {
        var pendente = 0.0; var validada = 0.0; var desconhecida = 0.0; var semPostagem = 0.0
        var exatasUtm = 0; var clientesNovos = 0
        val produtos = linkedMapOf<String, Double>(); val motores = linkedMapOf<String, Double>(); val categorias = linkedMapOf<String, Double>()
        val postagensPorId = postagens.associateBy { it.postagemId }
        for (c in conversoes.distinctBy { it.conversionId to it.itemId }) {
            val status = c.conversionStatus.uppercase()
            val valor = c.itemCommission.takeIf { it.isFinite() && it >= 0 } ?: 0.0
            when (status) {
                in validos -> validada += valor
                in pendentes -> pendente += valor
                in setOf("CANCELLED","CANCELED","INVALID","REJECTED") -> continue
                else -> { desconhecida += valor; continue }
            }
            if (c.buyerType?.uppercase()?.contains("NEW") == true) clientesNovos++
            produtos[c.itemId] = (produtos[c.itemId] ?: 0.0) + valor

            // 1. Atribuição precisa por subIds/utmContent (post_<id> + m_<motor>)
            val (postIdUtm, motorUtm) = ShopeeGraphql.parsearUtmContent(c.utmContent)
            val postExato = postIdUtm?.let { postagensPorId[it] }?.takeIf { it.publicadaEm / 1000 <= c.purchaseTime }
            if (postExato != null) {
                exatasUtm++
                val motorFinal = motorUtm ?: postExato.motor
                motores[motorFinal] = (motores[motorFinal] ?: 0.0) + valor
                postExato.categorias.firstOrNull()?.let { categorias[it] = (categorias[it] ?: 0.0) + valor }
                continue
            }
            if (motorUtm != null) {
                motores[motorUtm] = (motores[motorUtm] ?: 0.0) + valor
                val postPorItem = postagens.filter { it.itemId == c.itemId && it.publicadaEm / 1000 <= c.purchaseTime }.maxByOrNull { it.publicadaEm }
                if (postPorItem == null) semPostagem += valor
                postPorItem?.categorias?.firstOrNull()?.let { categorias[it] = (categorias[it] ?: 0.0) + valor }
                continue
            }

            // 2. Fallback: cruzamento por itemId + última postagem publicada antes da compra
            val post = postagens.filter { it.itemId == c.itemId && it.publicadaEm / 1000 <= c.purchaseTime }.maxByOrNull { it.publicadaEm }
            if (post == null) { semPostagem += valor; continue }
            motores[post.motor] = (motores[post.motor] ?: 0.0) + valor
            // Categoria primária: não duplica a comissão em cada nível da hierarquia.
            post.categorias.firstOrNull()?.let { categorias[it] = (categorias[it] ?: 0.0) + valor }
        }
        return ResumoRoiShopee(pendente, validada, desconhecida, produtos, motores, categorias, semPostagem, exatasUtm, clientesNovos)
    }
}
internal object ResumoFinanceiroShopee {
    fun dinheiro(valor: Double?) = valor?.let { "R$ " + String.format(Locale.forLanguageTag("pt-BR"), "%.2f", it) } ?: "não informado"
    fun percentual(fracao: Double?) = fracao?.let { String.format(Locale.forLanguageTag("pt-BR"), "%.2f%%", it * 100) } ?: "não informada"
    fun texto(p: Produto): String = buildString {
        appendLine("Uso interno · preço: ${dinheiro(p.precoMin)} a ${dinheiro(p.precoMax)}")
        appendLine("Comissão estimada: ${dinheiro(p.comissaoValor)} · ${percentual(p.comissaoPct)}")
        appendLine("Extra da loja: ${percentual(p.comissaoLojaPct)} · vendas: ${p.vendas ?: "?"} · nota: ${p.nota ?: "?"}")
        if (p.precoMin != null && p.precoMax != null && kotlin.math.abs(p.precoMax - p.precoMin) > .01) appendLine("ATENÇÃO: preço varia por opção; confira a variante exata.")
        if ((p.comissaoPct ?: 0.0) <= .01) appendLine("ATENÇÃO: comissão baixa, zerada ou ainda não confirmada.")
        append("Métricas são estimativas e podem mudar. Não incluir no vídeo/legenda.")
    }
}
