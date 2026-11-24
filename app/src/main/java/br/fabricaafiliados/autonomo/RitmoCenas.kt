package br.fabricaafiliados.autonomo

import kotlin.math.ceil

/** Fotos completas, corte inicial rápido e cadência sem zoom ou reconstrução do produto. */
internal object RitmoCenas {
    data class Cena(val foto: Int, val duracaoSeg: Double)

    fun planejar(quantidadeFotos: Int, totalSeg: Double): List<Cena> {
        require(quantidadeFotos in 1..3)
        require(totalSeg.isFinite() && totalSeg > 0)
        if (quantidadeFotos == 1 || totalSeg <= .8) return listOf(Cena(0, totalSeg))
        val restante = totalSeg - .8
        val quantidade = ceil(restante / 2.4).toInt().coerceAtLeast(1)
        return listOf(Cena(0, .8)) + (1..quantidade).map { i ->
            Cena(i % quantidadeFotos, restante / quantidade)
        }
    }
}
