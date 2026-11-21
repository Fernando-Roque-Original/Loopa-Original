package br.fabricaafiliados.autonomo

import kotlin.math.abs

/**
 * Busca progressiva de produtos no seletor da Shopee Vídeo.
 *
 * Quando o nome completo (ou o prefixo de 6 palavras) não retorna o anúncio na
 * pesquisa da Shopee, gera consultas progressivamente mais curtas — removendo
 * palavras aos poucos do fim e, se necessário, tentando termos distintivos do
 * título — e avalia os cards visíveis na tela para escolher exatamente o botão
 * "Adicionar" do produto correto.
 *
 * Sem dependências de Android para permitir testes completos na JVM.
 */
internal object BuscaProgressivaProduto {
    private val CONECTIVOS_FINAIS = setOf(
        "de", "da", "do", "dos", "das", "e", "a", "o", "as", "os",
        "com", "sem", "para", "pra", "pro", "em", "no", "na", "nos", "nas",
        "por", "ao", "aos", "ou", "um", "uma",
    )

    private val RUIDO_INICIAL = setOf(
        "promocao", "oferta", "envio", "original", "novo", "nova", "lancamento",
        "super", "mega", "pronta", "entrega", "confira", "barato", "barata",
        "melhor", "queima", "estoque", "frete", "gratis", "imperdivel", "top",
    )

    private val CONECTIVOS_DISTINTIVOS = CONECTIVOS_FINAIS + RUIDO_INICIAL + setOf(
        "kit", "conjunto", "unidade", "unidades", "peca", "pecas",
        "cor", "cores", "tamanho", "tamanhos", "modelo", "modelos",
        "varias", "varios", "multiuso", "atacado", "varejo",
    )

    private val FRASES_SEM_RESULTADO = listOf(
        "nenhum produto", "nenhum resultado", "sem resultado", "nao encontrado",
        "nada encontrado", "nao encontramos", "no product", "no result", "not found",
    )

    internal data class CardProdutoResultado(
        val botao: CandidatoNo,
        val jaAdicionado: Boolean,
        val textoCard: String,
        val corresponde: Boolean,
        val cobertura: Double,
        val palavrasCasadas: Int,
        val scoreTexto: Double = cobertura,
    )

    internal data class ResultadoTelaProduto(
        val botoesAdicionar: List<CardProdutoResultado>,
        val semResultadosExplicito: Boolean,
        val temTextosDeCard: Boolean,
    ) {
        val melhorCorrespondente: CardProdutoResultado?
            get() = botoesAdicionar
                .filter { it.corresponde }
                .maxWithOrNull(compareBy<CardProdutoResultado>({ it.scoreTexto }, { it.cobertura }, { it.palavrasCasadas }, { -it.botao.caixa.centerY }))

        val melhorParcial: CardProdutoResultado?
            get() = botoesAdicionar
                .filter { it.palavrasCasadas > 0 }
                .maxWithOrNull(compareBy<CardProdutoResultado>({ it.scoreTexto }, { it.palavrasCasadas }, { it.cobertura }, { -it.botao.caixa.centerY }))

        val primeiroBotao: CardProdutoResultado?
            get() = botoesAdicionar.firstOrNull()
    }

    /**
     * Gera a sequência ordenada de consultas para tentar na busca da Shopee:
     * 1. Consulta inicial (normalmente 6 palavras de [ExtratorShopee.nomeCurto]).
     * 2. Encurtamento progressivo removendo palavras do fim (5 -> 4 -> 3 -> 2 palavras),
     *    eliminando preposições soltas no final (ex.: "Com", "Para", "De").
     * 3. Se o título começar com palavras promocionais/ruído (ex.: "Promoção", "Envio"),
     *    tenta também sem o ruído inicial.
     * 4. Versão sem acentos (quando houver acentos) e núcleo de palavras distintivas (2–3 palavras),
     *    terminando em 1 palavra distintiva forte como último recurso.
     */
    fun gerarConsultas(titulo: String, buscaInicial: String = "", limite: Int = 8): List<String> {
        val resultado = ArrayList<String>()
        val vistos = HashSet<String>()

        fun adicionar(q: String) {
            val limpa = q.trim().replace(Regex("""\s+"""), " ")
            if (limpa.length < 2) return
            val chave = normalizarChave(limpa)
            if (chave.length >= 2 && vistos.add(chave)) {
                resultado.add(limpa)
            }
        }

        fun apararConectivosFinais(palavras: List<String>): List<String> {
            val lista = palavras.toMutableList()
            while (lista.size > 1 && normalizarChave(lista.last()) in CONECTIVOS_FINAIS) {
                lista.removeAt(lista.lastIndex)
            }
            return lista
        }

        fun temPalavraUtil(palavras: List<String>): Boolean =
            palavras.any { p ->
                val norm = normalizarChave(p)
                norm.length >= 3 && norm !in CONECTIVOS_FINAIS && norm !in RUIDO_INICIAL
            }

        val palavrasTitulo = tokenizar(titulo)
        val palavrasIniciais = tokenizar(buscaInicial).ifEmpty { palavrasTitulo.take(6) }

        if (buscaInicial.isNotBlank()) {
            adicionar(buscaInicial)
        }
        if (palavrasIniciais.isNotEmpty()) {
            val maxInicio = minOf(6, palavrasIniciais.size)
            for (qtd in maxInicio downTo 2) {
                val trecho = apararConectivosFinais(palavrasIniciais.take(qtd))
                if (trecho.size >= 2 && temPalavraUtil(trecho)) adicionar(trecho.joinToString(" "))
            }
        }

        // Se começar com palavra promocional/ruído, gera prefixos pulando o ruído inicial.
        val semRuido = palavrasTitulo.dropWhile { normalizarChave(it) in RUIDO_INICIAL }
        if (semRuido.isNotEmpty() && semRuido.size < palavrasTitulo.size) {
            for (qtd in minOf(4, semRuido.size) downTo 2) {
                val trecho = apararConectivosFinais(semRuido.take(qtd))
                if (trecho.size >= 2 && temPalavraUtil(trecho)) adicionar(trecho.joinToString(" "))
            }
        }

        // Fallback sem acentos caso o título tenha acentuação (ex.: "Mesa de Cabeceira Retrô" -> "Mesa de Cabeceira Retro").
        val baseAcentuada = resultado.firstOrNull { q ->
            val toks = tokenizar(q)
            toks.size in 2..4 &&
                normalizarChave(toks.first()) !in RUIDO_INICIAL &&
                RegrasUgc.removerAcentos(q) != q
        } ?: resultado.firstOrNull { q ->
            tokenizar(q).size in 2..4 && RegrasUgc.removerAcentos(q) != q
        }
        if (baseAcentuada != null) {
            val semAcentos = RegrasUgc.removerAcentos(baseAcentuada)
            if (resultado.none { it.equals(semAcentos, ignoreCase = true) }) {
                resultado.add(semAcentos)
            }
        }

        // Palavras distintivas do título (ignora números soltos curtos e conectivos).
        val distintivas = palavrasTitulo.filter { p ->
            val norm = normalizarChave(p)
            norm.length >= 4 && norm !in CONECTIVOS_DISTINTIVOS && !norm.all(Char::isDigit)
        }.distinctBy(::normalizarChave)

        if (distintivas.size >= 3) adicionar(distintivas.take(3).joinToString(" "))
        if (distintivas.size >= 2) adicionar(distintivas.take(2).joinToString(" "))

        // Último recurso: primeira palavra distintiva forte (ou primeira palavra >= 3 chars).
        val unica = distintivas.firstOrNull() ?: palavrasIniciais.firstOrNull { it.length >= 3 }
        if (unica != null) adicionar(unica)

        return resultado.take(limite.coerceAtLeast(1))
    }

    /**
     * Inspeciona os nós visíveis da tela de busca de produtos da Shopee Vídeo e
     * associa cada botão "Adicionar" / "Adicionado" ao texto do seu card.
     */
    fun avaliarTela(
        candidatos: List<CandidatoNo>,
        tituloProduto: String,
        larguraTela: Int,
        alturaTela: Int,
    ): ResultadoTelaProduto {
        val topoLista = (alturaTela * 0.18f).toInt()
        val fundoLista = (alturaTela * 0.92f).toInt()
        val xMinBotao = (larguraTela * 0.45f).toInt()

        val visiveis = candidatos.filter { it.visible && it.caixa.valida }

        val semResultados = visiveis.any { c ->
            c.caixa.centerY in topoLista..fundoLista &&
                FRASES_SEM_RESULTADO.any { frase ->
                    normalizarChave("${c.texto} ${c.contentDesc}").contains(frase)
                }
        }

        // Localiza todos os botões "Adicionar" / "Adicionado" dentro da lista de resultados.
        val brutos = visiveis.filter { c ->
            c.enabled &&
                c.caixa.centerY in topoLista..fundoLista &&
                c.caixa.centerX >= xMinBotao &&
                ehRotuloAdicionar(c)
        }.sortedBy { it.caixa.centerY }

        // Deduplica nós sobrepostos no mesmo botão (ex.: TextView dentro de container clicável).
        val botoesUnicos = ArrayList<CandidatoNo>()
        for (b in brutos) {
            val idxExistente = botoesUnicos.indexOfFirst { abs(it.caixa.centerY - b.caixa.centerY) <= 45 }
            if (idxExistente < 0) {
                botoesUnicos.add(b)
            } else {
                val atual = botoesUnicos[idxExistente]
                // Prefere nó clicável ou menor área com rótulo exato.
                if ((!atual.clickable && b.clickable) || (atual.clickable == b.clickable && b.caixa.area < atual.caixa.area)) {
                    botoesUnicos[idxExistente] = b
                }
            }
        }

        val margemAcima = (alturaTela * 0.16f).toInt()
        val margemAbaixo = (alturaTela * 0.04f).toInt()
        var temTextosDeCard = false

        val cards = botoesUnicos.mapIndexed { idx, btn ->
            val limiteSuperiorAnterior = if (idx > 0) botoesUnicos[idx - 1].caixa.bottom else topoLista
            val yMin = maxOf(topoLista, limiteSuperiorAnterior, btn.caixa.top - margemAcima)
            val yMax = minOf(fundoLista, btn.caixa.bottom + margemAbaixo)

            val textosCard = visiveis.filter { n ->
                n.indice != btn.indice &&
                    !n.editable &&
                    !ehRotuloAdicionar(n) &&
                    n.caixa.centerY in yMin..yMax
            }.mapNotNull { n ->
                n.texto.trim().ifBlank { n.contentDesc.trim() }.takeIf { it.isNotBlank() }
            }.distinct()

            if (textosCard.any { it.length >= 10 && !it.startsWith("R$", ignoreCase = true) }) {
                temTextosDeCard = true
            }

            val textoUnido = textosCard.joinToString(" ")
            val validacao = if (tituloProduto.isNotBlank() && textoUnido.isNotBlank()) {
                RegrasUgc.validarProdutoNoTexto(textoUnido, tituloProduto)
            } else null
            val scoreTxt = calcularScoreTexto(textoUnido, tituloProduto, validacao)

            CardProdutoResultado(
                botao = btn,
                jaAdicionado = ehRotuloAdicionado(btn),
                textoCard = textoUnido,
                corresponde = validacao?.valido == true,
                cobertura = validacao?.cobertura ?: 0.0,
                palavrasCasadas = validacao?.palavrasCasadas?.size ?: 0,
                scoreTexto = scoreTxt,
            )
        }

        return ResultadoTelaProduto(
            botoesAdicionar = cards,
            semResultadosExplicito = semResultados,
            temTextosDeCard = temTextosDeCard,
        )
    }

    internal fun calcularScoreTexto(
        textoCard: String,
        tituloProduto: String,
        validacao: ValidacaoCarrinhoUgc?,
    ): Double {
        if (tituloProduto.isBlank() || textoCard.isBlank()) return 0.0
        val cobertura = validacao?.cobertura ?: 0.0
        val normCard = normalizarChave(textoCard)
        val normTitulo = normalizarChave(tituloProduto)

        val palavrasTitulo = tokenizar(normTitulo).filter { it.length >= 4 && it !in CONECTIVOS_FINAIS }.distinct()
        val palavrasCard = tokenizar(normCard).filter { it.length >= 4 && it !in CONECTIVOS_FINAIS }.distinct()
        val precisao = if (palavrasCard.isEmpty()) 0.0
        else palavrasCard.count { pc -> palavrasTitulo.any { it == pc } }.toDouble() / palavrasCard.size.toDouble()

        val prefixo3 = tokenizar(normTitulo).take(3).joinToString(" ")
        val prefixo2 = tokenizar(normTitulo).take(2).joinToString(" ")
        val bonusPrefixo = when {
            prefixo3.length >= 8 && normCard.contains(prefixo3) -> 0.25
            prefixo2.length >= 6 && normCard.contains(prefixo2) -> 0.12
            else -> 0.0
        }
        return (0.55 * cobertura + 0.25 * precisao + bonusPrefixo).coerceIn(0.0, 1.0)
    }

    private fun ehRotuloAdicionar(c: CandidatoNo): Boolean {
        val t = c.texto.trim()
        val d = c.contentDesc.trim()
        return t.equals("Adicionar", ignoreCase = true) ||
            t.equals("Adicionado", ignoreCase = true) ||
            d.equals("Adicionar", ignoreCase = true) ||
            d.equals("Adicionado", ignoreCase = true)
    }

    private fun ehRotuloAdicionado(c: CandidatoNo): Boolean =
        c.texto.trim().equals("Adicionado", ignoreCase = true) ||
            c.contentDesc.trim().equals("Adicionado", ignoreCase = true)

    private fun tokenizar(texto: String): List<String> =
        texto.replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
            .split(Regex("""\s+"""))
            .filter(String::isNotBlank)

    private fun normalizarChave(texto: String): String =
        RegrasUgc.removerAcentos(texto).lowercase().trim().replace(Regex("""\s+"""), " ")
}
