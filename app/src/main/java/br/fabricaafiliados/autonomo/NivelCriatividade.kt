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
        "Só as vistas fotografadas, produto inteiro, cortes secos e sem close. Mais seguro, menos criativo.",
    ),
    EQUILIBRADO(
        "⚖️ Equilibrado",
        "Câmera em movimento (aproximação lenta, paralaxe, foco), close de detalhes que aparecem nas fotos e um cenário coerente com o produto.",
    ),
    CRIATIVO(
        "✨ Criativo",
        "Tudo do Equilibrado + cenário de estilo de vida, transições mais ousadas, mãos segurando o produto e voz mais animada.",
    );

    companion object {
        val PADRAO = FIEL
        fun deNome(nome: String?): NivelCriatividade = entries.firstOrNull { it.name == nome } ?: PADRAO
    }
}
