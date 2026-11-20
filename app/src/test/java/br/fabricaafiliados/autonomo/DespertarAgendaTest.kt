package br.fabricaafiliados.autonomo

import org.junit.Assert.assertEquals
import org.junit.Test

class DespertarAgendaTest {
    @Test fun telaLigadaELivreJaPermiteContinuarMesmoComSenhaConfigurada() {
        for (segura in listOf(true, false)) assertEquals(RegraDespertarAgenda.Acao.PRONTA,
            RegraDespertarAgenda.decidir(interativa = true, bloqueada = false, segura = segura))
    }

    @Test fun telaApagadaSemSenhaPrecisaDespertarAntesDaMacro() {
        for (bloqueada in listOf(true, false)) assertEquals(RegraDespertarAgenda.Acao.DESPERTAR,
            RegraDespertarAgenda.decidir(interativa = false, bloqueada = bloqueada, segura = false))
    }

    @Test fun bloqueioDeDeslizarSemSenhaPodeSerDispensado() {
        assertEquals(RegraDespertarAgenda.Acao.DESPERTAR,
            RegraDespertarAgenda.decidir(interativa = true, bloqueada = true, segura = false))
    }

    @Test fun senhaComTelaIndisponivelContinuaExigindoOperador() {
        for (estado in listOf(false to false, false to true, true to true)) {
            assertEquals(RegraDespertarAgenda.Acao.DESBLOQUEIO_MANUAL,
                RegraDespertarAgenda.decidir(estado.first, estado.second, segura = true))
        }
    }
}
