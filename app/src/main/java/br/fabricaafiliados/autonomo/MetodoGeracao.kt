package br.fabricaafiliados.autonomo

internal object MetodoGeracao {
    val opcoes = listOf("padrao", OrdemGeracao.MOTOR_STORYBOARD, "gemini", "flow", OrdemGeracao.MOTOR_LOCAL_GEMINI, "local")
    fun opcoesAtivas(desativados: Set<String>): List<String> =
        listOf("padrao", OrdemGeracao.MOTOR_STORYBOARD) + OrdemGeracao.motores.filter { it !in desativados }.ifEmpty { listOf("local") }
    fun especifico(valor: String?): String? {
        require(valor == null || valor in opcoes) { "Método de geração inválido." }
        return valor?.takeUnless { it == "padrao" }
    }
    fun nome(valor: String?) = especifico(valor)?.let(OrdemGeracao::nome) ?: "Padrão — seguir a ordem configurada"
    fun ordem(valor: String?, padrao: List<String>, desativados: Set<String> = emptySet()): List<String> =
        especifico(valor)?.let(::listOf) ?: OrdemGeracao.normalizar(padrao, desativados = desativados)
}
