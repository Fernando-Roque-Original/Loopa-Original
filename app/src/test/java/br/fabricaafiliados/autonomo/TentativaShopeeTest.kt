package br.fabricaafiliados.autonomo

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class TentativaShopeeTest {
    @Test fun sucessoNaPrimeiraNaoRepete() = runBlocking {
        var chamadas = 0
        val resultado = TentativaShopee.executar { chamadas++; "produto" }
        assertEquals("produto", resultado)
        assertEquals(1, chamadas)
    }

    @Test fun falhaTemUmaUnicaRepeticaoERecuperaMesmoProduto() = runBlocking {
        val chamadas = mutableListOf<Int>()
        var recuperacoes = 0
        val resultado = TentativaShopee.executar(aoRepetir = { recuperacoes++ }) { tentativa ->
            chamadas += tentativa
            if (tentativa == 1) error("Compartilhar ainda não carregou")
            "mesmo produto"
        }
        assertEquals("mesmo produto", resultado)
        assertEquals(listOf(1, 2), chamadas)
        assertEquals(1, recuperacoes)
    }

    @Test fun aposDuasFalhasSegueParaOutroProduto() = runBlocking {
        val chamadas = mutableListOf<String>()
        var escolhido: String? = null
        for (produto in listOf("indisponível", "próximo")) {
            try {
                escolhido = TentativaShopee.executar { tentativa ->
                    chamadas += "$produto:$tentativa"
                    if (produto == "indisponível") error("sem Compartilhar")
                    produto
                }
                break
            } catch (_: IllegalStateException) { }
        }
        assertEquals("próximo", escolhido)
        assertEquals(listOf("indisponível:1", "indisponível:2", "próximo:1"), chamadas)
    }

    @Test fun envioIniciadoImpedeSegundaTentativa() = runBlocking {
        var envio = false
        var chamadas = 0
        try {
            TentativaShopee.executar(podeRepetir = { !envio }) {
                chamadas++
                envio = true
                error("timeout depois de tocar Publicar")
            }
            fail("Deveria preservar a falha para conferência")
        } catch (_: IllegalStateException) { }
        assertEquals(1, chamadas)
    }

    @Test fun cancelamentoNaoRepete() = runBlocking {
        var chamadas = 0
        try {
            TentativaShopee.executar { chamadas++; throw CancellationException("usuário parou") }
            fail("Cancelamento deve propagar")
        } catch (_: CancellationException) { }
        assertEquals(1, chamadas)
    }

    @Test fun timeoutLocalDeElementoPermiteRepetir() = runBlocking {
        var chamadas = 0
        val resultado = TentativaShopee.executar {
            chamadas++
            if (chamadas == 1) withTimeout(20) { delay(1_000) }
            "ok"
        }
        assertEquals("ok", resultado)
        assertEquals(2, chamadas)
    }

    @Test fun doisTimeoutsLocaisViramFalhaDoProdutoSemCancelarBusca() = runBlocking {
        var chamadas = 0
        try {
            TentativaShopee.executar {
                chamadas++
                withTimeout(20) { delay(1_000) }
            }
            fail("Deveria esgotar as tentativas")
        } catch (e: IllegalStateException) {
            assertTrue(e.cause is TimeoutCancellationException)
        }
        assertEquals(2, chamadas)
    }

    @Test fun timeoutDaBuscaInteiraNaoIniciaOutraTentativa() = runBlocking {
        var chamadas = 0
        try {
            withTimeout(20) { TentativaShopee.executar { chamadas++; delay(1_000) } }
            fail("Limite externo deve propagar")
        } catch (_: TimeoutCancellationException) { }
        assertEquals(1, chamadas)
    }
}
