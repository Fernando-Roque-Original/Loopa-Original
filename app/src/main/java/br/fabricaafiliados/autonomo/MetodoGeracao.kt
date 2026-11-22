package br.fabricaafiliados.autonomo

internal object MetodoGeracao {
    val opcoes = listOf("padrao", "gemini", "flow", "local")
    fun especifico(valor: String?): String? {
        require(valor == null || valor in opcoes) { "Método de geração inválido." }
        return valor?.takeUnless { it == "padrao" }
    }
    fun nome(valor: String?) = especifico(valor)?.let(OrdemGeracao::nome) ?: "Padrão — seguir a ordem configurada"
    fun ordem(valor: String?, padrao: List<String>): List<String> =
        especifico(valor)?.let(::listOf) ?: OrdemGeracao.normalizar(padrao)
}
