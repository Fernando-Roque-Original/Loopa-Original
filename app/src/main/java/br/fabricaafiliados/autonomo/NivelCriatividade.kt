package br.fabricaafiliados.autonomo

/**
 * Quanto os pedidos de vídeo (Gemini, Flow e Storyboard) podem ousar na direção visual.
 *
 * Em todos os níveis o produto continua sendo copiado das fotos reais: mesma forma,
 * cor, estampa e proporção, sem flutuar, sem acessórios inventados e sem demonstrar
 * funções que uma foto não comprova. O que muda é câmera, enquadramento e cenário.
 */
enum class NivelCriatividade(val rotulo: String, val descricao: String) {
    FIEL(
        "🔒 Fiel",
        "Produto inteiro, mãos apresentando, câmera na mão e cortes entre vistas fotografadas. Sem close ou zoom de textura.",
    ),
    EQUILIBRADO(
        "⚖️ Equilibrado",
        "Aproximações moderadas e planos médios com mãos, cenário coerente e cortes conectados. Sem macro ou zoom de textura.",
    ),
    CRIATIVO(
        "✨ Criativo",
        "Tudo do Equilibrado + transições mais expressivas e voz animada, mantendo o cenário e o produto reconhecíveis. Sem macro ou zoom de textura.",
    );

    companion object {
        val PADRAO = FIEL
        fun deNome(nome: String?): NivelCriatividade = entries.firstOrNull { it.name == nome } ?: PADRAO
    }
}
