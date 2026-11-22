package br.fabricaafiliados.autonomo

/** A edição inline escurece e bloqueia o formulário por meio de rl_overlay. */
internal object EdicaoLegendaShopee {
    fun campo(nos: List<CandidatoNo>) = nos.firstOrNull {
        it.visible && BoxDetector.idBate(it.resourceId, "com.shopee.br:id/et_caption")
    }
    fun mascara(nos: List<CandidatoNo>) = nos.firstOrNull {
        it.visible && it.clickable && BoxDetector.idBate(it.resourceId, "com.shopee.br:id/rl_overlay")
    }
    fun confirmar(nos: List<CandidatoNo>) = nos.firstOrNull {
        it.visible && it.enabled && !it.editable && (
            BoxDetector.normalizar(it.texto) in setOf("ok", "concluir", "salvar", "pronto") ||
                BoxDetector.normalizar(it.contentDesc) in setOf("ok", "concluir", "salvar", "pronto"))
    }
    /** Faixa superior da própria máscara, longe do botão Postar e dos switches. */
    fun pontoDaMascara(mascara: CandidatoNo, largura: Int, altura: Int): Pair<Float, Float>? {
        val caixa = mascara.caixa.recortarNaTela(largura, altura)
        if (!caixa.valida || caixa.top > altura * .8) return null
        val y = caixa.top + minOf(caixa.height * .07f, altura * .05f).coerceAtLeast(1f)
        return caixa.centerX.toFloat() / largura to y / altura
    }
}
