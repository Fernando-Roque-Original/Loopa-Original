package br.fabricaafiliados.autonomo

/** Switch desenhado em Canvas: encontra o trilho cinza/verde ao lado do título acessível. */
internal object RotuloIaDetector {
    data class Controle(val caixa: CaixaPx, val ativo: Boolean)

    fun regiao(candidatos: List<CandidatoNo>, largura: Int, altura: Int): CaixaPx? {
        val titulo = candidatos.firstOrNull { it.visible &&
            BoxDetector.idBate(it.resourceId, "com.shopee.br:id/tv_ai_generated_title") &&
            BoxDetector.normalizar(it.texto) == "rotulo de conteudo gerado por ia" } ?: return null
        val descricao = candidatos.firstOrNull { it.visible &&
            BoxDetector.idBate(it.resourceId, "com.shopee.br:id/tv_ai_generated_desc") } ?: return null
        if (descricao.caixa.top < titulo.caixa.top || descricao.caixa.bottom <= titulo.caixa.bottom) return null
        val esquerda = maxOf(titulo.caixa.right + (largura * .015f).toInt(), (largura * .80f).toInt())
        val direita = (largura * .98f).toInt()
        if (esquerda >= direita) return null
        return CaixaPx(esquerda, titulo.caixa.top, direita, descricao.caixa.bottom).recortarNaTela(largura, altura)
            .takeIf { it.valida }
    }

    fun detectar(largura: Int, altura: Int, pixels: IntArray, regiao: CaixaPx): Controle? {
        require(pixels.size == largura * altura)
        val roi = regiao.recortarNaTela(largura, altura)
        if (!roi.valida) return null
        fun cor(x: Int, y: Int): Int {
            val p = pixels[y * largura + x]
            val r = (p shr 16) and 255; val g = (p shr 8) and 255; val b = p and 255
            return when {
                g >= 130 && g - r >= 65 && g - b >= 50 -> 2
                r in 195..235 && maxOf(r, g, b) - minOf(r, g, b) <= 12 -> 1
                else -> 0
            }
        }
        val visitados = BooleanArray(roi.width * roi.height)
        val fila = IntArray(visitados.size)
        val encontrados = mutableListOf<Controle>()
        for (y in roi.top until roi.bottom) for (x in roi.left until roi.right) {
            val idx = (y - roi.top) * roi.width + x - roi.left
            if (visitados[idx]) continue
            val tipo = cor(x, y)
            visitados[idx] = true
            if (tipo == 0) continue
            var inicio = 0; var fim = 1; fila[0] = idx
            var l = x; var t = y; var r = x; var b = y
            while (inicio < fim) {
                val atual = fila[inicio++]
                val cx = roi.left + atual % roi.width; val cy = roi.top + atual / roi.width
                l = minOf(l, cx); t = minOf(t, cy); r = maxOf(r, cx); b = maxOf(b, cy)
                for ((nx, ny) in arrayOf(cx - 1 to cy, cx + 1 to cy, cx to cy - 1, cx to cy + 1)) {
                    if (nx !in roi.left until roi.right || ny !in roi.top until roi.bottom) continue
                    val n = (ny - roi.top) * roi.width + nx - roi.left
                    if (!visitados[n] && cor(nx, ny) == tipo) {
                        visitados[n] = true; fila[fim++] = n
                    }
                }
            }
            val caixa = CaixaPx(l, t, r + 1, b + 1)
            val proporcao = caixa.width.toFloat() / caixa.height.coerceAtLeast(1)
            if (caixa.width in (largura * .07f).toInt()..(largura * .17f).toInt() &&
                caixa.height in (altura * .015f).toInt()..(altura * .05f).toInt() &&
                proporcao in 1.4f..2.8f && fim > caixa.area * .25f) {
                encontrados.add(Controle(caixa, tipo == 2))
            }
        }
        // Ambiguidade visual exige conferência, sem escolher outro switch pela proximidade.
        return encontrados.singleOrNull()
    }
}
