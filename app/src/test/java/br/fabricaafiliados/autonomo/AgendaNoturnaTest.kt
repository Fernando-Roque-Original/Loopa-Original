package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test
import java.time.*

class AgendaNoturnaTest {
    private val fuso = ZoneId.of("America/Bahia")
    private val dia = LocalDate.of(2026, 11, 23)
    private val cfg = AgendaNoturna.Config(ativo = true)
    private fun instante(hora: Int, minuto: Int = 0) = dia.atTime(hora, minuto).atZone(fuso).toInstant().toEpochMilli()

    @Test fun janelaPadraoTemQuatorzeBuscasSemIniciarAsOito() {
        val slots = AgendaNoturna.horarios(dia, fuso, cfg)
        assertEquals(14, slots.size); assertEquals(instante(1), slots.first()); assertEquals(instante(7, 30), slots.last())
        assertTrue(slots.zipWithNext().all { it.second - it.first == AgendaNoturna.INTERVALO_MS })
    }
    @Test fun naoRecuperaHorariosPerdidosENaoDisparaDesligado() {
        assertEquals(instante(1, 30), AgendaNoturna.proximo(instante(1, 17), fuso, cfg))
        assertEquals(instante(1, 30), AgendaNoturna.proximo(instante(1), fuso, cfg))
        assertEquals(dia.plusDays(1).atTime(1, 0).atZone(fuso).toInstant().toEpochMilli(), AgendaNoturna.proximo(instante(8), fuso, cfg))
        assertNull(AgendaNoturna.proximo(instante(0), fuso, cfg.copy(ativo = false)))
        assertFalse(AgendaNoturna.vigente(instante(7, 30), instante(8), fuso, cfg))
        assertFalse(AgendaNoturna.vigente(instante(1), instante(0, 59), fuso, cfg))
        assertFalse(AgendaNoturna.vigente(instante(1, 10), instante(1, 20), fuso, cfg))
        assertTrue(AgendaNoturna.vigente(instante(1), instante(1, 29), fuso, cfg))
    }
    @Test fun respeitaFusoEJanelaQueCruzaMeiaNoite() {
        assertEquals(Instant.parse("2026-11-23T04:00:00Z").toEpochMilli(), AgendaNoturna.horarios(dia, fuso, cfg).first())
        val noite = cfg.copy(inicioMin = 23 * 60, fimMin = 2 * 60)
        assertEquals(6, AgendaNoturna.horarios(dia.minusDays(1), fuso, noite).size)
        assertTrue(AgendaNoturna.vigente(instante(0, 30), instante(0, 45), fuso, noite))
        assertEquals(instante(1), AgendaNoturna.proximo(instante(0, 45), fuso, noite))
    }
    @Test fun alternaDuasTendenciasParaUmMaisVendido() {
        val fontes = (0L..2L).map { AgendaNoturna.fonte(it * AgendaNoturna.INTERVALO_MS) }
        assertEquals(2, fontes.count { it == "tendencia" }); assertEquals(1, fontes.count { it == "mais_vendidos" })
    }
    @Test(expected = IllegalArgumentException::class) fun janelaVaziaNaoEPermitida() {
        cfg.copy(inicioMin = 480)
    }
}
