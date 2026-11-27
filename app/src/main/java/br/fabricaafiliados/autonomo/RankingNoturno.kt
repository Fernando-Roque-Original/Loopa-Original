package br.fabricaafiliados.autonomo

internal data class CandidatoNoturno(val titulo: String, val alvo: CandidatoNo, val vendas: Long, val nota: Double, val comissao: Double)

/** Lê sinais exibidos na lista oficial. Nunca estima idade, vendas ou viralidade com IA. */
internal object RankingNoturno {
    fun quantidade(texto: String): Long? {
        val n = Regex("(?i)([0-9]+(?:[.,][0-9]+)?)\\s*(mil|k)?").find(texto) ?: return null
        val valor = n.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
        return (valor * if (n.groupValues[2].isNotBlank()) 1000 else 1).toLong()
    }
    fun candidatos(nos: List<CandidatoNo>, altura: Int): List<CandidatoNoturno> {
        val visiveis = nos.filter { it.visible && it.enabled && it.caixa.valida }
        return visiveis.filter { it.texto.contains("Itens Vendidos", true) }.mapNotNull { vendido ->
            val titulo = visiveis.filter {
                it.texto.length >= 20 && it.caixa.bottom <= vendido.caixa.top &&
                    vendido.caixa.top - it.caixa.bottom in 0..150 &&
                    !it.texto.contains("Ordenar por", true)
            }.maxByOrNull { it.caixa.bottom } ?: return@mapNotNull null
            val proximoTitulo = visiveis.filter { it.texto.length >= 20 && it.caixa.top > vendido.caixa.bottom + 180 }
                .minOfOrNull { it.caixa.top } ?: altura
            val nota = visiveis.filter { it.caixa.top >= vendido.caixa.bottom && it.caixa.top <= vendido.caixa.bottom + 150 }
                .firstOrNull { it.texto.matches(Regex("(?:[0-4][.,][0-9]|5(?:[.,]0)?)")) }
                ?.texto?.replace(',', '.')?.toDoubleOrNull() ?: return@mapNotNull null
            val comissao = visiveis.filter { it.caixa.top > vendido.caixa.bottom && it.caixa.bottom < proximoTitulo }
                .firstOrNull { it.texto.matches(Regex("[0-9]+(?:[.,][0-9]+)?%")) }
                ?.texto?.removeSuffix("%")?.replace(',', '.')?.toDoubleOrNull() ?: return@mapNotNull null
            val vendas = quantidade(vendido.texto) ?: return@mapNotNull null
            if (!FiltroRelevanciaProduto.avaliar(titulo.texto).podeGarimpar || nota < 4.5 || vendas < 20 || comissao <= 0 || titulo.caixa.top < 0 || titulo.caixa.bottom >= altura) null
            else CandidatoNoturno(titulo.texto.trim(), titulo, vendas, nota, comissao)
        }.distinctBy { it.titulo }.sortedWith(compareBy<CandidatoNoturno> {
            val risco = FiltroRelevanciaProduto.avaliar(it.titulo)
            risco.alertas.size * 100 + if (risco.quantidade != null) 10 else 0
        }.thenByDescending { it.vendas })
    }
    fun compartilharAnuncio(nos: List<CandidatoNo>, largura: Int): CandidatoNo? {
        // Só depois de confirmar a página normal; nunca o botão "Compartilhe para Ganhar".
        if (nos.none { it.visible && it.resourceId.substringAfterLast('/') == "labelProductPageProductName" }) return null
        val rotulos = setOf("compartilhar", "compartilhar produto", "compartilhar anúncio", "share", "share product")
        nos.firstOrNull { it.visible && it.enabled && it.caixa.valida &&
            (it.contentDesc.trim().lowercase() in rotulos || it.texto.trim().lowercase() in rotulos)
        }?.let { return it }
        val direita = nos.filter { it.visible && it.enabled && it.resourceId.substringAfterLast('/') == "buttonActionBarIconItem" && it.caixa.left > largura / 2 }
            .distinctBy { it.caixa }.sortedBy { it.caixa.left }
        return direita.takeIf { it.size == 3 }?.get(1)
    }
}
