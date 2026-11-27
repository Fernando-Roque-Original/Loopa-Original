package br.fabricaafiliados.autonomo

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first

/**
 * Pausa manual da automação, acionada pelo botão flutuante.
 *
 * Cada toque, gesto e espera da macro passa por [aguardarLiberacao]: enquanto
 * pausado, a automação fica parada antes da próxima ação e continua do mesmo
 * ponto quando o operador toca em Continuar.
 */
internal object PausaAutomacao {
    private val estado = MutableStateFlow(false)
    val pausado: StateFlow<Boolean> get() = estado

    fun pausar() { estado.value = true }
    fun continuar() { estado.value = false }
    fun alternar() { estado.value = !estado.value }

    suspend fun aguardarLiberacao() {
        if (estado.value) estado.first { !it }
    }
}
