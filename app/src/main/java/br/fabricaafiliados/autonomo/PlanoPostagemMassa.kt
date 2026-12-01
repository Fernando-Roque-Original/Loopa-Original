package br.fabricaafiliados.autonomo

import kotlin.random.Random

internal data class ConfigPostagemMassa(val intervaloSeg: Int = 120, val variacaoSeg: Int = 30) {
    init {
        require(intervaloSeg in 30..86400) { "Intervalo base: de 30 a 86.400 segundos." }
        require(variacaoSeg in 0..(intervaloSeg - 10)) { "A variação deve manter pelo menos 10 segundos entre postagens." }
    }
    val minimoSeg get() = intervaloSeg - variacaoSeg
    val maximoSeg get() = intervaloSeg + variacaoSeg
}

internal object PlanoPostagemMassa {
    /** Sorteio estável por lote e posição: uma retomada mantém o intervalo já escolhido. */
    fun intervaloMs(cfg: ConfigPostagemMassa, loteId: Long, indice: Int): Long {
        val deslocamento = if (cfg.variacaoSeg == 0) 0 else
            Random(loteId xor (indice.toLong() * 1_000_003)).nextInt(-cfg.variacaoSeg, cfg.variacaoSeg + 1)
        return (cfg.intervaloSeg + deslocamento) * 1000L
    }
}
