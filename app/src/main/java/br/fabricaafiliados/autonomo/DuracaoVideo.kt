package br.fabricaafiliados.autonomo

/** Alvos alinhados a 30 fps. O mesmo roteiro mantém seu ritmo em uma remontagem. */
internal object DuracaoVideo {
    const val MIN_SEG = 11.0
    const val MAX_SEG = 12.0
    const val PADRAO_SEG = 11.5

    fun alvoSeg(roteiro: String): Double = (333 + Math.floorMod(roteiro.hashCode(), 25)) / 30.0
    fun cenas(quantidade: Int, total: Double): List<Double> {
        require(quantidade in 1..3 && total in MIN_SEG..MAX_SEG)
        val pesos = when (quantidade) {
            3 -> listOf(.15, .55, .30)
            2 -> listOf(.70, .30)
            else -> listOf(1.0)
        }
        val duracoes = pesos.dropLast(1).map { it * total }
        return duracoes + (total - duracoes.sum())
    }
}
