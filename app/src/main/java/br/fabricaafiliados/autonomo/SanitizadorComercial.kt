package br.fabricaafiliados.autonomo

/** Regras puras. Números técnicos como 60x40, 220V e 1,5 L não são preços. */
internal object SanitizadorComercial {
    private val proibido = Regex("""(?iu)[\p{Sc}]|\b(?:reais?|centavos?|d[oó]lares?|pre[cç]os?|cust(?:a|am|o|os|ando)|parcelas?|parcelad[oa]s?|barat[oa]s?|descontos?|cupons?|cupom|promo[cç][aã]o|promo[cç][oõ]es|oferta\s+rel[aâ]mpago|promo[cç][aã]o\s+imperd[ií]vel|cashback|prices?|discounts?|coupons?|cheap|dollars?|BRL|USD|por\s+cento|frete\s+gr[aá]tis)\b|\d+(?:[.,]\d+)?\s*(?:%|por\s+cento)|\b\d{1,3}\s*[x×]\s*(?:de\s+|sem\s+juros|com\s+juros|R\$)|\b(?:[1-9]|1[0-2])\s*[x×]\s+\d+(?:[,.]\d{2})?\b|\bem\s+\d{1,3}\s*[x×]\b|\b\d{1,5},\d{2}\b|\b(?:por|apenas|s[oó])\s+\d+(?:[.,]\d{2})?\b""")
    /** Títulos preservam identidade; valores com contexto monetário saem por inteiro. */
    fun nomeSeguro(texto: String?): String {
        val semValores = texto.orEmpty().replace(Regex("""(?iu)(?:R\$|[\p{Sc}])\s*\d[\d.,]*|\b\d+(?:[.,]\d+)?\s*(?:reais?|centavos?|d[oó]lares?)\b|\b\d+(?:[.,]\d+)?\s*%\s*(?:off)?"""), " ")
        return proibido.replace(semValores, " ").replace(Regex("\\s+"), " ").trim(' ', '-', '|', ':', ',', '.')
    }
    fun contem(texto: String): Boolean = proibido.containsMatchIn(texto)
    fun ocorrencias(texto: String): List<String> = proibido.findAll(texto).map { it.value }.distinct().take(8).toList()
    fun exigirSeguro(texto: String) = require(!contem(texto)) { "Conteúdo contém preço, desconto ou promoção proibida." }

    /** Descarta a frase inteira: remover só o valor poderia mudar o sentido da alegação. */
    fun limpar(texto: String?): String = partes(texto.orEmpty()).filterNot(::contem).joinToString(". ").trim()
    internal fun partes(texto: String): List<String> = texto.take(30_000)
        .split(Regex("""[\r\n;!?]+|(?<!\d)\.(?!\d)|(?<=\d)\.(?!\d)"""))
        .map(String::trim).filter(String::isNotEmpty)
}

/** Só atributos perenes expressamente presentes no anúncio/fotos, sem alegações comerciais. */
internal object EspecificacoesProduto {
    private val tecnico = Regex("""(?iu)\b(?:material|dimens[oõ]es|medidas|altura|largura|comprimento|capacidade|voltagem|tens[aã]o|pot[eê]ncia|peso|itens\s+inclusos|conte[uú]do\s+da\s+embalagem|modo\s+de\s+uso|composi[cç][aã]o)\b|\b\d+(?:[.,]\d+)?\s*(?:cm|mm|metros?|ml|litros?|kg|gramas?|volts?|[vwl])\b""")
    private val alegacao = Regex("""(?iu)\b(?:milagre|milagros[oa]|cura|curar|emagrece|garantid[oa]|depoimento|avalia[cç][aã]o|melhor\s+do\s+mundo|resultado\s+comprovado|nunca\s+quebra|indestrut[ií]vel)\b""")
    fun extrair(descricao: String?): String = SanitizadorComercial.partes(descricao.orEmpty())
        .filter { tecnico.containsMatchIn(it) && !alegacao.containsMatchIn(it) && !SanitizadorComercial.contem(it) }
        .take(18).joinToString("\n").take(3500)
}
