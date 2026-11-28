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

    @Test fun identificaEOrdenaNovosSlotsCerebrasGroqCohereOpenRouter() {
        assertEquals(SlotIa.CEREBRAS, SlotIa.deConfig(Provedor.OPENAI_COMPATIVEL.name, "https://api.cerebras.ai/v1"))
        assertEquals(SlotIa.GROQ, SlotIa.deConfig(Provedor.OPENAI_COMPATIVEL.name, "https://api.groq.com/openai/v1"))
        assertEquals(SlotIa.COHERE, SlotIa.deConfig(Provedor.OPENAI_COMPATIVEL.name, "https://api.cohere.ai/compatibility/v1"))
        assertEquals(SlotIa.OPENROUTER, SlotIa.deConfig(Provedor.OPENAI_COMPATIVEL.name, "https://openrouter.ai/api/v1"))

        val todos7 = SlotIa.entries.associateWith { it.id }
        assertEquals(
            listOf(SlotIa.RIVER, SlotIa.GEMINI, SlotIa.CEREBRAS, SlotIa.GROQ, SlotIa.COHERE, SlotIa.NVIDIA, SlotIa.OPENROUTER),
            OrdemProvedoresIa.ordenar(SlotIa.RIVER, todos7).map { it.first },
        )
        assertEquals(
            listOf(SlotIa.CEREBRAS, SlotIa.RIVER, SlotIa.GEMINI, SlotIa.GROQ, SlotIa.COHERE, SlotIa.NVIDIA, SlotIa.OPENROUTER),
            OrdemProvedoresIa.ordenar(SlotIa.CEREBRAS, todos7).map { it.first },
        )
    }
}
