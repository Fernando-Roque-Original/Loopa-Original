package br.fabricaafiliados.autonomo

/** Decisão de bloqueio para um gesto durante o teste sem postagem. */
internal object ProtecaoTeste {
    fun permiteGesto(candidatos: List<CandidatoNo>, largura: Int, altura: Int,
                      x: Float, y: Float, x2: Float, y2: Float): Boolean {
        if (candidatos.isEmpty() || largura <= 0 || altura <= 0) return false
        val visiveis = candidatos.filter { it.visible }
        if (visiveis.isEmpty()) return false
        val postar = visiveis.filter {
            it.resourceId.endsWith(":id/btn_post") ||
                it.texto.equals("Postar", true) || it.texto.equals("Publicar", true) ||
                it.contentDesc.equals("Postar", true) || it.contentDesc.equals("Publicar", true)
        }
        val formulario = postar.isNotEmpty() || visiveis.any {
            it.resourceId.endsWith(":id/et_caption") || it.resourceId.endsWith(":id/ll_add_product_symbol")
        }
        if (postar.any { !it.caixa.valida }) return false
        if (postar.any { it.caixa.contem(x * largura, y * altura) || it.caixa.contem(x2 * largura, y2 * altura) }) return false
        return !(formulario && (y >= 0.90f || y2 >= 0.90f || x != x2 || y != y2))
    }
}
