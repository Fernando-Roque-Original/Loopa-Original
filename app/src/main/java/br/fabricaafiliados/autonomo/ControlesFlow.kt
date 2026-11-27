package br.fabricaafiliados.autonomo

internal object ControlesFlow {
    fun seletorModelo(n: CandidatoNo): Boolean {
        val rotulo = n.contentDesc.ifBlank { n.texto }
        return n.visible && n.enabled && n.clickable && (
            rotulo.startsWith("Veo ", true) ||
                listOf("Animar\n", "Animate\n", "Vídeo\n", "Video\n", "Imagem\n", "Image\n", "Nano Banana", "Imagen")
                    .any { rotulo.startsWith(it, true) } && Regex("x[1-4]").containsMatchIn(rotulo)
            )
    }

    fun botaoGerar(nos: List<CandidatoNo>): CandidatoNo? {
        val alvos = nos.filter {
            it.visible && it.enabled && it.caixa.valida &&
                (it.contentDesc.ifBlank { it.texto }.trim().lowercase() in setOf("gerar", "generate"))
        }
        check(alvos.map { it.indiceAcionavel ?: it.indice }.distinct().size <= 1) {
            "Há mais de um botão Gerar na tela do Flow."
        }
        return alvos.firstOrNull()
    }
}
