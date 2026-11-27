package br.fabricaafiliados.autonomo

import kotlinx.coroutines.delay
import kotlin.random.Random

/**
 * Intervalos humanizados entre ações de automação de interface no aparelho.
 * Evita rajadas rígidas no Flutter/Flow/Shopee e acompanha o ritmo de renderização do dispositivo.
 */
internal object PausaAcao {
    @Volatile private var escala: Float = 1.0f

    fun definirEscala(valor: Float) {
        escala = valor.coerceIn(0.60f, 2.00f)
    }

    fun escalaAtual(): Float = escala

    fun sortear(minMs: Long, maxMs: Long, random: Random = Random.Default): Long {
        require(minMs >= 0L && maxMs >= minMs) { "Janela de tempo inválida: $minMs..$maxMs" }
        if (minMs == maxMs) return minMs
        return random.nextLong(minMs, maxMs + 1L)
    }

    fun aplicarEscala(ms: Long, fator: Float = escala): Long =
        (ms * fator.coerceIn(0.60f, 2.00f)).toLong().coerceAtLeast(100L)

    suspend fun aguardar(minMs: Long, maxMs: Long) {
        PausaAutomacao.aguardarLiberacao()
        delay(aplicarEscala(sortear(minMs, maxMs)))
    }

    suspend fun entreToques() = aguardar(650L, 1_550L)
    suspend fun aposAbrirTela() = aguardar(1_000L, 2_100L)
    suspend fun aposDigitar() = aguardar(550L, 1_300L)
    suspend fun aposVoltar() = aguardar(750L, 1_500L)
    suspend fun aposArrastar() = aguardar(650L, 1_350L)
    suspend fun retryCurto() = aguardar(320L, 750L)
    suspend fun polling() = aguardar(2_400L, 4_200L)
}
