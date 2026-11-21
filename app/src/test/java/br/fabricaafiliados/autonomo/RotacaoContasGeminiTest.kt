package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class RotacaoContasGeminiTest {
    private val contas = listOf("a@example.com", "b@example.com", "c@example.com")

    @Test fun percorreCiclicamenteERecomecaDepoisDaUltima() {
        var ultima: String? = null
        val usadas = (1..7).map {
            RotacaoContasGemini.proxima(contas, ultima).also { ultima = it }
        }
        assertEquals(contas + contas + contas.first(), usadas)
    }

    @Test fun pulaBloqueadasETentadasSemRepetirQuandoTodasFalham() {
        val tentadas = mutableSetOf<String>()
        var ultima = contas[1]
        repeat(3) {
            val proxima = requireNotNull(RotacaoContasGemini.proxima(contas, ultima, tentadas))
            assertTrue(tentadas.add(proxima))
            ultima = proxima
        }
        assertNull(RotacaoContasGemini.proxima(contas, ultima, tentadas))
        assertEquals(contas[0], RotacaoContasGemini.proxima(contas, contas[1], setOf(contas[2])))
    }

    @Test fun lidaComContaRemovidaUmaContaENenhumaConta() {
        assertEquals(contas.first(), RotacaoContasGemini.proxima(contas, "removida@example.com"))
        assertEquals(contas.first(), RotacaoContasGemini.proxima(contas.take(1), contas.first()))
        assertNull(RotacaoContasGemini.proxima(contas.take(1), null, contas.toSet()))
        assertNull(RotacaoContasGemini.proxima(emptyList(), null))
    }
}
