package br.fabricaafiliados.autonomo

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext

/** Uma execução e uma única repetição. Cancelamentos nunca viram outra tentativa. */
internal object TentativaShopee {
    suspend fun <T> executar(
        podeRepetir: () -> Boolean = { true },
        aoRepetir: suspend (Exception) -> Unit = {},
        bloco: suspend (tentativa: Int) -> T,
    ): T {
        for (tentativa in 1..2) {
            coroutineContext.ensureActive()
            try {
                return bloco(tentativa)
            } catch (e: Exception) {
                coroutineContext.ensureActive()
                // Timeout de um passo é recuperável; cancelamento do usuário/da busca inteira não é.
                if (e is CancellationException && e !is TimeoutCancellationException) throw e
                val falha = if (e is TimeoutCancellationException) {
                    IllegalStateException("O elemento ou a tela esperada não apareceu a tempo.", e)
                } else e
                if (tentativa == 2 || !podeRepetir()) throw falha
                aoRepetir(falha)
            }
        }
        error("Tentativas encerradas.")
    }
}

/** Impede que a agenda recoloque indefinidamente uma macro que já encerrou seu fallback. */
internal class FalhaMacroShopee(val envioIniciado: Boolean, causa: Exception) :
    IllegalStateException(causa.message, causa)
