package br.fabricaafiliados.autonomo

internal object SelecaoCurtidos {
    private fun rotulo(texto: String): String = RecusaGeracao.normalizar(texto).trim()
        .replace(Regex("\\s*\\(\\s*\\d+\\s*\\)$"), "")
    fun ehAba(n: CandidatoNo): Boolean = n.visible && n.enabled && n.caixa.valida && !n.editable &&
        listOf(n.texto, n.contentDesc).any {
            rotulo(it) in setOf("curtidos", "curtidas", "minhas curtidas", "meus curtidos", "favoritos", "meus favoritos", "produtos curtidos")
        }
    fun marcada(n: CandidatoNo): Boolean = n.selected || n.checked ||
        rotulo(n.stateDescription) in setOf("selecionado", "selecionada", "selected")
    fun confirmada(nos: List<CandidatoNo>): Boolean = nos.filter(::ehAba).any { aba ->
        marcada(aba) || nos.any {
            it.visible && marcada(it) && aba.indiceAcionavel != null && it.indice == aba.indiceAcionavel
        }
    }

    /** O seletor WebView da Shopee expõe selected=false até na aba ativa. */
    fun confirmadaVisual(w: Int, h: Int, pixels: IntArray, aba: CandidatoNo): Boolean {
        if (!ehAba(aba) || w <= 0 || h <= 0 || pixels.size != w * h) return false
        val r = aba.caixa.recortarNaTela(w, h)
        if (!r.valida) return false
        fun laranja(p: Int): Boolean {
            val red = p shr 16 and 255; val green = p shr 8 and 255; val blue = p and 255
            return red > 180 && green in 35..155 && blue < 125 && red - green > 65
        }
        var textoLaranja = 0
        for (y in r.top until r.bottom) for (x in r.left until r.right) {
            if (laranja(pixels[y * w + x])) textoLaranja++
        }
        if (textoLaranja < maxOf(8, (r.area / 100).toInt())) return false
        // Sublinhado da aba, abaixo do rótulo, sem confundir com o filtro Mais Recente.
        val fim = minOf(h, r.bottom + r.height)
        return (r.bottom until fim).any { y ->
            (r.left until r.right).count { x -> laranja(pixels[y * w + x]) } >= r.width * .6
        }
    }
}
