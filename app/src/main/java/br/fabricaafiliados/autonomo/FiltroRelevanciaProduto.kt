package br.fabricaafiliados.autonomo

import java.text.Normalizer

internal data class RelevanciaProduto(val bloqueios: List<String>, val alertas: List<String>, val quantidade: Int?) {
    val podeGarimpar: Boolean get() = bloqueios.isEmpty() && alertas.none { it.startsWith("Kit misto") || it.startsWith("Anúncio sortido") }
    val badges: List<String> get() = bloqueios.map { "RISCO RESTRITO: $it" } + alertas + listOfNotNull(quantidade?.let { "Kit com quantidade $it" })
    val instrucaoQuantidade: String get() = quantidade?.let {
        val un = if (it == 1) "1 unidade" else "$it unidades"
        val pc = if (it == 1) "1 peça" else "$it peças"
        "KIT NUMÉRICO OBRIGATÓRIO: este anúncio vende exatamente $un. " +
            "Informe a quantidade exata de forma natural escrevendo explicitamente \"$un\", \"$pc\" ou \"$it\" seguido da unidade do produto (ex.: copos, potes, pratos, panos, pares) TANTO no roteiro (e nas cenas) QUANTO logo no início da legenda para não ser cortado. " +
            "NUNCA mencione nenhuma outra contagem de unidades, peças ou pares (ignore qualquer menção a atacado, como \"a partir de 20 peças\", presente na descrição)."
    }.orEmpty()
}

/** Mesma decisão para links manuais e garimpo; manual sinaliza, garimpo rejeita. */
internal object FiltroRelevanciaProduto {
    private fun norm(t: String) = Normalizer.normalize(t, Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "").lowercase()
    private val restritos = linkedMapOf(
        "Suplemento ou medicamento" to "\\b(suplementos?|emagrecedor(?:es)?|medicamentos?|remedios?|anabolizantes?|whey|creatina|termogenicos?)\\b",
        "Promessa de saúde ou cosmético milagroso" to "\\b(cura(?:r)?|milagros[oa]s?|emagrec(?:e|er|imento)|elimina.*(?:rugas|gordura))\\b",
        "Cosmético fracionado ou tester" to "\\b(testers?|decants?|cosmeticos? fracionad[oa]s?|perfumes? fracionad[oa]s?)\\b",
        "Bebida alcoólica" to "\\b(cervejas?|vinhos?|vodka|whisk[ey]+|cachaca|bebidas? alcoolicas?|espumantes?)\\b",
        "Tabaco ou vape" to "\\b(tabaco|cigarros?|vapes?|pods? descartaveis|nicotina|narguile)\\b",
        "Caixa misteriosa" to "\\b(caixas?|box) (misterios[oa]s?|surpresas?)\\b|\\bmystery box\\b",
        "Réplica ou falsificação" to "\\b(replicas?|falsificad[oa]s?|falsificacoes|primeira linha|replica 1:1)\\b",
        "Planta viva ou muda" to "\\b(plantas? vivas?|mudas? de|sementes? para plantio)\\b",
        "Alimento caseiro ou fresco" to "\\b(alimentos? (caseiros?|frescos?)|comida caseira|bolos? caseiros?|carnes? frescas?|frutas? frescas?)\\b",
    ).mapValues { Regex(it.value) }
    fun avaliar(titulo: String?, descricao: String? = null, categorias: String? = null): RelevanciaProduto {
        val t = norm(titulo.orEmpty()); val texto = listOf(t, norm(descricao.orEmpty()), norm(categorias.orEmpty())).joinToString("\n")
        val bloqueios = restritos.filterValues { it.containsMatchIn(texto) }.keys.toList()
        val kit = Regex("\\b(kit|combo|conjunto)\\b").containsMatchIn(t)
        val tipos = listOf("escova", "pente", "shampoo", "condicionador", "panela", "frigideira", "faca", "garfo", "colher", "sabonete", "creme")
            .count { Regex("\\b" + it + "s?\\b").containsMatchIn(t) }
        val misto = kit && (tipos >= 2 || t.contains('+') || Regex("\\bcom\\b.+\\be\\b.+").containsMatchIn(t) || Regex("\\b(?:itens|produtos) (?:diferentes|diversos|mistos)\\b").containsMatchIn(t))
        val qtd = if (misto) null else Regex("\\b(?:kit|conjunto|pacote)(?:\\s+(?:de|com))?\\s+(\\d{1,4})\\b").find(t)?.groupValues?.get(1)?.toIntOrNull()
            ?: Regex("\\b(\\d{1,4})\\s*(?:unidades?|pecas?|copos|pratos|talheres|potes|panos|pares)\\b").find(t)?.groupValues?.get(1)?.toIntOrNull()
        val alertas = buildList {
            if (misto) add("Kit misto: todos os itens devem aparecer no vídeo")
            if (Regex("\\b(sortid[oa]s?|cor(?:es)? aleatoria(?:s)?|modelos? variad[oa]s?|envio aleatorio)\\b").containsMatchIn(texto)) add("Anúncio sortido: variante visual incerta")
            if (Regex("\\b(varias cores|multiplas variacoes|escolha (?:a cor|o modelo)|cores disponiveis)\\b").containsMatchIn(texto)) add("Múltiplas variações: confira cor e modelo")
            if (kit && !misto && qtd == null) add("Quantidade do kit não confirmada")
        }
        return RelevanciaProduto(bloqueios, alertas, qtd?.takeIf { it in 1..9999 })
    }
    fun avaliar(p: Produto) = avaliar(p.titulo, p.descricao, p.categoriasJson)

    fun validarQuantidade(texto: String, quantidade: Int) {
        val t = norm(texto)
        val porExtenso = mapOf(1 to "um|uma", 2 to "dois|duas", 3 to "tres", 4 to "quatro", 5 to "cinco", 6 to "seis", 7 to "sete", 8 to "oito", 9 to "nove", 10 to "dez", 11 to "onze", 12 to "doze")
        val termo = "(?:$quantidade|${porExtenso[quantidade] ?: quantidade.toString()})"
        require(Regex("\\b$termo\\s+(?:unidades?|pecas?|copos|pratos|talheres|potes|panos|pares)\\b").containsMatchIn(t)) { "Informe exatamente $quantidade unidades do kit na fala e na legenda." }
        val contagens = Regex("\\b(\\d+)\\s+(?:unidades?|pecas?|copos|pratos|talheres|potes|panos|pares)\\b").findAll(t)
        require(contagens.none { it.groupValues[1].toIntOrNull() != quantidade }) { "Quantidade divergente do anúncio." }
    }
}
