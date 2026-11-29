package br.fabricaafiliados.autonomo

internal object ControlesFlow {
    fun opcaoConfiguracao(n: CandidatoNo, rotulo: String): Boolean =
        n.visible && n.enabled && n.clickable && n.caixa.valida &&
            n.contentDesc.ifBlank { n.texto }.lineSequence().first().trim().equals(rotulo, true)

    fun seletorModelo(n: CandidatoNo): Boolean {
        val rotulo = n.contentDesc.ifBlank { n.texto }
        return n.visible && n.enabled && n.clickable && (
            rotulo.startsWith("Veo ", true) ||
                rotulo.startsWith("Omni", true) ||
                listOf("Animar\n", "Animate\n", "Vídeo\n", "Video\n", "Imagem\n", "Image\n", "Nano Banana", "Imagen")
                    .any { rotulo.startsWith(it, true) } && Regex("x[1-4]").containsMatchIn(rotulo)
            )
    }

    fun abaModoImagem(n: CandidatoNo): Boolean {
        if (!n.visible || !n.enabled || !n.clickable || seletorModelo(n)) return false
        val r = n.contentDesc.ifBlank { n.texto }.trim().lowercase()
        val primeiraLinha = r.lineSequence().firstOrNull().orEmpty().trim()
        return primeiraLinha in setOf("imagem", "image", "imagens", "images", "criar imagem", "create image")
    }

    fun abaModoVideo(n: CandidatoNo): Boolean {
        if (!n.visible || !n.enabled || !n.clickable || seletorModelo(n)) return false
        val r = n.contentDesc.ifBlank { n.texto }.trim().lowercase()
        val primeiraLinha = r.lineSequence().firstOrNull().orEmpty().trim()
        return primeiraLinha in setOf("vídeo", "video", "vídeos", "videos", "animar", "animate")
    }

    fun ehModeloVideoAceito(n: CandidatoNo): Boolean {
        if (!n.visible || !n.enabled) return false
        val r = n.contentDesc.ifBlank { n.texto }
        return r.contains("Veo", ignoreCase = true) || r.contains("Omni", ignoreCase = true)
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
