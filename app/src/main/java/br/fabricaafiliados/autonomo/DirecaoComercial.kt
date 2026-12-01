package br.fabricaafiliados.autonomo

internal enum class FotoIdentificacao(val rotulo: String) {
    FIXA("Fixa no canto"), TRANSICOES("Nas transições"), FINAL("No fechamento"),
    TRANSICOES_FINAL("Transições + fechamento"), DESLIGADA("Desligada");
    companion object {
        fun de(nome: String?) = entries.firstOrNull { it.name == nome } ?: FIXA
    }
}

/** Tempos e enquadramentos compartilhados pelos prompts e pela montagem. */
internal object DirecaoComercial {
    const val DURACAO = 10.0
    const val FIM_CAPA = 0.20
    private val roupas = Regex("\\b(?:vestidos?|camisetas?|camisas?|blusas?|calcas?|bermudas?|shorts?|saias?|jaquetas?|casacos?|moletons?|moletom|macacoes|macacao|pijamas?|bikinis?|biquinis?|maios?|lingerie|conjuntos? de roupa)\\b")
    fun roupa(titulo: String): Boolean {
        val nome = InteligenciaOfertasShopee.normalizar(titulo)
        if (Regex("^(?:cabides?|organizadores?|organizador|capas?|sacos?|sacolas?|cabideiros?)\\b").containsMatchIn(nome)) return false
        return roupas.containsMatchIn(nome)
    }
    fun ordem(titulo: String, metodo: String?, storyboardRoupas: Boolean, padrao: List<String>): List<String> =
        if (MetodoGeracao.especifico(metodo) == null && storyboardRoupas && roupa(titulo)) listOf(OrdemGeracao.MOTOR_STORYBOARD) else padrao

    fun personalizarRoupa(titulo: String, motor: String, ativo: Boolean): Boolean =
        ativo && motor == OrdemGeracao.MOTOR_STORYBOARD && roupa(titulo)

    fun janelaFoto(modo: FotoIdentificacao, totalSeg: Double = DURACAO): String {
        fun n(valor: Double) = String.format(java.util.Locale.ROOT, "%.5f", valor)
        val fim = n(totalSeg - .22)
        fun transicao(fracao: Double): String {
            val inicio = totalSeg * fracao
            return "between(t,${n(inicio)},${n(inicio + .18)})"
        }
        return when (modo) {
            FotoIdentificacao.FIXA -> "gte(t,0.20)*lt(t,$fim)"
            FotoIdentificacao.TRANSICOES -> listOf(.15, .42, .66).joinToString("+") { transicao(it) }
            FotoIdentificacao.FINAL -> "between(t,${n(totalSeg * .7)},$fim)"
            FotoIdentificacao.TRANSICOES_FINAL -> janelaFoto(FotoIdentificacao.TRANSICOES, totalSeg) + "+" + janelaFoto(FotoIdentificacao.FINAL, totalSeg)
            FotoIdentificacao.DESLIGADA -> "0"
        }
    }

    fun ritmo(nivel: NivelCriatividade): String = when (nivel) {
        NivelCriatividade.FIEL -> "Purposeful hard cuts, small handheld reframing and gentle lateral camera motion; keep the entire photographed product visible."
        NivelCriatividade.EQUILIBRADO -> "Clean match cuts, gentle push-ins that keep the product recognizable and handheld lateral camera motion in one plausible everyday setting."
        NivelCriatividade.CRIATIVO -> "Energetic match cuts and short whip-pan transitions, restrained handheld movement and varied wide/medium compositions in one lifestyle setting."
    }

    const val SEM_TEXTURA = "NO TEXTURE CLOSE-UPS, NO MACRO, NO TEXTURE ZOOM, NO DETAIL-ONLY CROPS. Never magnify fabric weave, fibers, grain, pores or surface texture. Gentle approaches keep the product recognizable and never reveal an unphotographed side."
    const val REFERENCIAS = "Before generating, compare every attached photo and choose the view that best represents the advertised product. Do not automatically choose the first photo. Assign each compatible reference to a different shot: opening from the strongest whole-product view, middle shots from the other matching photographed views, closing from the clearest complete view. Use ALL compatible attached reference photos (up to three), never only reference 1 when other usable views exist. If there is only one usable photo, vary hand placement and framing without inventing another side. Never combine different variants, colors or models. A numbered contact sheet contains separate references, not a scene to reproduce."
    const val MAOS = "First-person POV filmed with a handheld phone, subtle natural camera shake. Only hands and the product may appear, never faces, full bodies, presenters, human models or mannequins, even if present in a reference. Hands may hold, place or slide the product gently on a surface without deforming it. No throwing, dropping, unboxing or unproven operation."
    const val MODELO = "CLOTHING STORYBOARD: one adult male or female model wears the EXACT referenced garment in every panel. Crop the face out, frame only the body area needed to show the garment. Preserve its photographed cut, color, print, length and fit; do not invent hidden fabric, pockets, fasteners, accessories or unseen back/interior views. The model may shift weight or move hands gently, but never turn to an unphotographed side. No jewelry, bags, shoes or extra outfit pieces presented as part of the product."
    const val TEMPOS = "0.0-1.5s HOOK: product visible immediately, no fade-in or black frame; hands quickly place or present it, narration starts at time zero. 1.5-7.0s DETAIL: purposeful quick cuts between matching photographed views, wide/medium framing and simple hand interaction; same product and setting throughout. 7.0-10.0s CLOSING: settle on the complete product, steady and aligned. The final editor adds CONFIRA JÁ, at most two uppercase words centered in the safe zone, and a fade to black ending at 10.0s. Do not generate text or fade early."
}
