package br.fabricaafiliados.autonomo

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Controle operacional opt-in para que uma agenda já existente não dispute a tela com a homologação. */
class AgendaStoryboardDeviceTest {
    @Test fun ajustarAgendaDuranteValidacao() = runBlocking {
        val acao = InstrumentationRegistry.getArguments().getString("agendaStoryboard")
        assumeTrue(acao in setOf("pausar", "restaurar"))
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val dao = FabricaDb.obter(c).dao(); val cfg = requireNotNull(dao.config())
        val p = c.getSharedPreferences("storyboard_validacao", 0)
        if (acao == "pausar") {
            if (!p.contains("agenda_original")) check(p.edit().putBoolean("agenda_original", cfg.agendaLigada).commit())
            dao.salvarConfig(cfg.copy(agendaLigada = false))
        } else {
            check(p.contains("agenda_original"))
            dao.salvarConfig(cfg.copy(agendaLigada = p.getBoolean("agenda_original", false)))
            check(p.edit().remove("agenda_original").commit())
        }
        FilaLocal.atualizarAlarme(c)
        println("AGENDA_STORYBOARD_$acao")
    }
}
