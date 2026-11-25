package br.fabricaafiliados.autonomo

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ModoTrabalhoTest {
    @Test fun bloqueiaTodasAsCombinacoesSemServicoPronto() {
        for (habilitada in listOf(false, true)) {
            for (conectado in listOf(false, true)) {
                for (respondendo in listOf(false, true)) {
                    val motivo = ModoTrabalho.motivoBloqueio(habilitada, conectado, respondendo)
                    if (habilitada && conectado && respondendo) assertNull(motivo)
                    else assertNotNull("habilitada=$habilitada conectado=$conectado respondendo=$respondendo", motivo)
                }
            }
        }
    }
}
