package br.fabricaafiliados.autonomo

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.*
import org.junit.Test

class JanelaFarmacaoNoturnaTest {
    private val fuso = ZoneId.of("America/Bahia")
    private fun hora(texto: String) = ZonedDateTime.parse(texto + "-03:00[America/Bahia]").toInstant().toEpochMilli()
    @Test fun todosSlotsDaMesmaNoiteCompartilhamIdentidadeELimiteDaSessao() {
        val cfg = AgendaNoturna.Config(ativo = true, usarFarmacao = true)
        val a = AgendaNoturna.janelaAtual(hora("2026-12-01T01:00:00"), fuso, cfg)!!
        assertEquals(a, AgendaNoturna.janelaAtual(hora("2026-12-01T07:59:59"), fuso, cfg))
        assertEquals(hora("2026-12-01T08:00:00"), a.fim)
        assertNull(AgendaNoturna.janelaAtual(a.fim, fuso, cfg))
        assertNotEquals(a.inicio, AgendaNoturna.janelaAtual(hora("2026-12-02T01:30:00"), fuso, cfg)!!.inicio)
    }
    @Test fun janelaQueCruzaMeiaNoitePertenceAMesmaSessao() {
        val cfg = AgendaNoturna.Config(true, 22 * 60, 6 * 60, usarFarmacao = true)
        assertEquals(AgendaNoturna.janelaAtual(hora("2026-12-01T23:00:00"), fuso, cfg),
            AgendaNoturna.janelaAtual(hora("2026-12-02T05:30:00"), fuso, cfg))
        assertNull(AgendaNoturna.janelaAtual(hora("2026-12-02T06:00:00"), fuso, cfg))
        assertNull(AgendaNoturna.janelaAtual(hora("2026-12-01T23:00:00"), fuso, cfg.copy(ativo = false)))
    }
    @Test fun configuracaoAntigaPreservaModoSimples() {
        assertFalse(AgendaNoturna.Config().usarFarmacao)
        val s = SessaoFarmacao(1, ConfigFarmacao(), "PAUSADA", false, 1)
        assertNull(SessaoFarmacao.de(s.json()).fimNoturno)
        assertEquals(s.copy(fimNoturno = 900), SessaoFarmacao.de(s.copy(fimNoturno = 900).json()))
    }
}
