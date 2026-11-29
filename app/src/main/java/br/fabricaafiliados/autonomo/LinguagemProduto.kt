package br.fabricaafiliados.autonomo

/** Restrições de fala/legenda, separadas da nota usada internamente para ranquear ofertas. */
internal object LinguagemProduto {
    private fun norm(texto: String) = RegrasUgc.removerAcentos(texto).lowercase(java.util.Locale.ROOT)
        .replace(Regex("[^a-z0-9]+"), " ").trim().replace(Regex("\\s+"), " ")
    private val avaliacao = Regex("""(?iu)\b(?:avalia[cç][aã]o|avalia[cç][oõ]es|rating[s]?|reviews?|bem\s+avaliad[oa]s?|melhor\s+avaliad[oa]s?|nota\s+m[aá]xima)\b|\b(?:nota|pontua[cç][aã]o)\s*(?:(?:m[eé]dia|de|do\s+produto|[eé])\s*)*(?:\d+(?:[.,]\d+)?|zero|um|uma|dois|duas|tr[eê]s|quatro|cinco|dez)\b|\b(?:[0-5](?:[.,]\d+)?|zero|um|uma|dois|duas|tr[eê]s|quatro|cinco)(?:\s+de\s+(?:5|cinco))?\s*(?:estrelas?|estrelinhas?|stars?)\b|\b[0-5][.,]\d+\s*/\s*5\b""")
    fun contemAvaliacao(texto: String): Boolean = avaliacao.containsMatchIn(texto)
    fun exigirSemAvaliacao(texto: String) = require(!contemAvaliacao(texto)) {
        "Não cite notas, estrelas, avaliações ou classificação do produto. Descreva o uso de forma natural."
    }

    private val nomes = listOf(
        "air fryer", "caixa de som", "fone de ouvido", "fita led", "porta temperos", "porta tempero",
        "papel de parede", "jogo de cama", "garrafa", "caneca", "panela", "frigideira", "cafeteira",
        "liquidificador", "processador", "triturador", "mixer", "pipoqueira", "marmita", "organizador",
        "suporte", "prateleira", "tapete", "toalha", "lençol", "cortina", "luminária", "lâmpada",
        "ventilador", "umidificador", "aspirador", "mop", "escova", "dispenser", "pote", "copo",
        "xícara", "taça", "talher", "faca", "forma", "vestido", "camiseta", "calça", "cropped",
        "short", "tênis", "sandália", "chinelo", "sapato", "bolsa", "mochila", "relógio", "fone",
        "carregador", "câmera", "teclado", "mouse", "capinha", "brinquedo", "comedouro", "coleira",
        "parafusadeira", "furadeira", "alicate", "seladora", "massageador", "travesseiro", "almofada",
    )
    fun nomeComum(titulo: String?): String {
        val limpo = norm(SanitizadorComercial.nomeSeguro(titulo))
        val nome = nomes.mapNotNull { nome ->
            Regex("\\b${Regex.escape(norm(nome))}s?\\b").find(limpo)?.let { Triple(nome, it.range.first, it.value.length) }
        }.minWithOrNull(compareBy<Triple<String, Int, Int>> { it.second }.thenByDescending { it.third })?.first
            ?: limpo.split(' ').firstOrNull { it.length >= 3 && it !in setOf("kit", "conjunto", "pacote", "combo", "novo", "nova", "original", "para", "com") && it.none(Char::isDigit) }
            ?: "produto"
        return nome.replaceFirstChar { it.uppercaseChar() }
    }
    fun leTituloDoAnuncio(texto: String, titulo: String?): Boolean {
        val t = norm(SanitizadorComercial.nomeSeguro(titulo))
        val tokens = t.split(' ').filter(String::isNotBlank)
        // Nomes comuns curtos continuam permitidos; a leitura do catálogo não.
        if (tokens.size < 4 || t == norm(nomeComum(titulo))) return false
        return norm(texto).contains(tokens.take(6).joinToString(" "))
    }
    fun exigirNatural(texto: String, titulo: String? = null) {
        exigirSemAvaliacao(texto)
        require(!leTituloDoAnuncio(texto, titulo)) { "Não leia o título do anúncio. Use só o nome comum do produto em uma frase natural." }
    }
}
