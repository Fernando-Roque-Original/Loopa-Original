package br.fabricaafiliados.autonomo

/** Dimensões visuais avaliadas na conferência de vídeo. */
internal data class FidelidadeVisual(
    val cor: Boolean, val formato: Boolean, val estampa: Boolean,
    val embalagem: Boolean, val proporcao: Boolean, val semExtras: Boolean,
) {
    val aprovada: Boolean get() = cor && formato && estampa && embalagem && proporcao && semExtras

    /**
     * Critério calibrado para vídeos gerados por IA (Gemini/Flow):
     * - Exige aprovação explícita da IA e fidelidade do produto em si (cor, formato, estampa, proporção e sem extras enganosos).
     * - Confiança mínima 0.65 quando todas as dimensões fecham.
     * - Quando apenas `embalagem` fica falsa (muito comum em vídeos que mostram o produto em uso sem a caixa de papelão),
     *   aprova se a IA aprovou com confiança >= 0.72 e o restante está fiel.
     */
    fun aprovadaParaVideo(aprovadoIa: Boolean, confianca: Double): Boolean {
        if (!aprovadoIa || !confianca.isFinite()) return false
        val nucleoFiel = cor && formato && estampa && proporcao && semExtras
        if (!nucleoFiel) return false
        return if (embalagem) confianca >= 0.65 else confianca >= 0.72
    }
}
