package br.fabricaafiliados.autonomo

internal data class RecursoFlow(val titulo: String, val quantidade: Int)

/** O Flow agrupa referência e resultados: um cartão pode mudar de “1 item” para “2 itens”. */
internal object RecursosFlow {
    private val sufixo = Regex("^(.+), ([1-9][0-9]*) (?:item|itens|items)$", RegexOption.IGNORE_CASE)
    fun interpretar(descricao: String): RecursoFlow? {
        val m = sufixo.matchEntire(descricao.trim()) ?: return null
        val quantidade = m.groupValues[2].toIntOrNull() ?: return null
        val titulo = m.groupValues[1].trim().takeIf { it.isNotBlank() } ?: return null
        return RecursoFlow(titulo, quantidade)
    }
    fun valido(n: CandidatoNo): Boolean = n.visible && n.enabled && n.clickable && n.caixa.valida &&
        interpretar(n.contentDesc) != null && !n.contentDesc.contains("Falhou", true) && !n.contentDesc.contains("Failed", true)

    fun novo(descricao: String, referenciasAntes: Set<String>): Boolean {
        val atual = interpretar(descricao) ?: return false
        val quantidadeAntes = referenciasAntes.mapNotNull(::interpretar)
            .filter { it.titulo == atual.titulo }.maxOfOrNull { it.quantidade }
        return quantidadeAntes == null || atual.quantidade > quantidadeAntes
    }
    fun corresponde(descricao: String, identidade: String): Boolean {
        val atual = interpretar(descricao) ?: return false
        val esperado = interpretar(identidade)
        return atual.titulo == (esperado?.titulo ?: identidade) && atual.quantidade >= (esperado?.quantidade ?: 1)
    }
    fun opcaoItem(n: CandidatoNo, indice: Int): Boolean = n.visible && n.enabled && n.clickable &&
        listOf(n.contentDesc, n.texto).any {
            Regex("^(?:Ir para o item $indice de|Go to item $indice of) [1-9][0-9]*$", RegexOption.IGNORE_CASE).matches(it.trim())
        }
    fun itemSelecionado(n: CandidatoNo, indice: Int, total: Int): Boolean = n.visible &&
        listOf(n.contentDesc, n.texto).any { it.trim().equals("$indice de $total", true) || it.trim().equals("$indice of $total", true) }
}

/** Cada tentativa usa seu próprio cache; arquivos antigos só migram para o pacote que os criou. */
internal object CacheRecursosFlow {
    fun arquivo(pasta: java.io.File, prefixo: String, projeto: String, indice: Int, versao: Long, primeiraTentativa: Boolean): java.io.File {
        require(prefixo in setOf("referencia-flow", "storyboard-desc"))
        require(projeto.matches(Regex("[a-zA-Z0-9_-]{1,120}")) && indice >= 0 && versao > 0)
        val novo = java.io.File(pasta, "$prefixo-$projeto.txt")
        val legado = java.io.File(pasta, "$prefixo-$indice.txt")
        if (!novo.exists() && primeiraTentativa && legado.isFile && legado.lastModified() >= versao) {
            legado.copyTo(novo, overwrite = false)
        }
        return novo
    }
}
