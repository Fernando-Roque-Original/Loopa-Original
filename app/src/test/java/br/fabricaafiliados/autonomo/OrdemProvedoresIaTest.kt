package br.fabricaafiliados.autonomo

import org.junit.Assert.assertEquals
import org.junit.Test

class OrdemProvedoresIaTest {
    @Test fun identificaSlotCorretoParaOsTresProvedores() {
        assertEquals(SlotIa.GEMINI, SlotIa.deConfig(Provedor.GEMINI.name, ""))
        assertEquals(SlotIa.NVIDIA, SlotIa.deConfig(Provedor.OPENAI_COMPATIVEL.name, "https://integrate.api.nvidia.com/v1"))
        assertEquals(SlotIa.RIVER, SlotIa.deConfig(Provedor.OPENAI_COMPATIVEL.name, "https://api.river.ai/v1"))
    }

    @Test fun ordenaPrincipalPrimeiroESegueComFallbacksRestantes() {
        val todos = mapOf(
            SlotIa.GEMINI to "g",
            SlotIa.NVIDIA to "n",
            SlotIa.RIVER to "r",
        )
        assertEquals(
            listOf(SlotIa.RIVER, SlotIa.GEMINI, SlotIa.NVIDIA),
            OrdemProvedoresIa.ordenar(SlotIa.RIVER, todos).map { it.first },
        )
        assertEquals(
            listOf(SlotIa.GEMINI, SlotIa.RIVER, SlotIa.NVIDIA),
            OrdemProvedoresIa.ordenar(SlotIa.GEMINI, todos).map { it.first },
        )
        assertEquals(
            listOf(SlotIa.NVIDIA, SlotIa.RIVER, SlotIa.GEMINI),
            OrdemProvedoresIa.ordenar(SlotIa.NVIDIA, todos).map { it.first },
        )
    }

    @Test fun quandoPrincipalNaoEstaSalvoUsaProximoDisponivel() {
        val parcial = mapOf(SlotIa.GEMINI to "g", SlotIa.NVIDIA to "n")
        assertEquals(
            listOf(SlotIa.GEMINI, SlotIa.NVIDIA),
            OrdemProvedoresIa.ordenar(SlotIa.RIVER, parcial).map { it.first },
        )
    }
}
