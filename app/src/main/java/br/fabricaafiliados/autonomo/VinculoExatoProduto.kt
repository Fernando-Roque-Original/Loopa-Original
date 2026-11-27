package br.fabricaafiliados.autonomo

/** Foto idêntica não comprova vendedor: prioriza IDs, e recusa qualquer identidade contraditória. */
internal object VinculoExatoProduto {
    fun textoCompativel(texto: String, titulo: String): Boolean {
        val v = RegrasUgc.validarProdutoNoTexto(texto, titulo)
        if (!v.valido || v.cobertura < .75) return false
        val modelo = Regex("(?i)\\b\\d+(?:[x×]\\d+)*(?:cm|mm|ml|kg|gb|tb|v|w|l)\\b")
        val esperado = modelo.findAll(titulo).map { it.value.lowercase() }.toSet()
        val informado = modelo.findAll(texto).map { it.value.lowercase() }.toSet()
        return esperado.isEmpty() || informado.isEmpty() || esperado.all { it in informado }
    }
    fun contradizIds(texto: String, lojaId: String?, itemId: String?): Boolean {
        if (lojaId.isNullOrBlank() || itemId.isNullOrBlank()) return false
        val ids = Regex("(?:/product/|-i\\.)([0-9]+)[/.]([0-9]+)").findAll(texto)
        return ids.any { it.groupValues[1] != lojaId || it.groupValues[2] != itemId }
    }
    fun podeSelecionar(texto: String, titulo: String, lojaId: String?, itemId: String?,
        curtidaRenovada: Boolean, confirmadoVisual: Boolean, nomeLoja: String? = null): Boolean {
        if (contradizIds(texto, lojaId, itemId) || !textoCompativel(texto, titulo)) return false
        val idsExatos = !lojaId.isNullOrBlank() && !itemId.isNullOrBlank() &&
            Regex("(?:/product/|-i\\.)$lojaId[/.]$itemId(?:\\D|$)").containsMatchIn(texto)
        val vendedor = !nomeLoja.isNullOrBlank() && RegrasUgc.removerAcentos(texto).lowercase()
            .contains(RegrasUgc.removerAcentos(nomeLoja).lowercase())
        return idsExatos || (confirmadoVisual && (curtidaRenovada || vendedor))
    }
}
