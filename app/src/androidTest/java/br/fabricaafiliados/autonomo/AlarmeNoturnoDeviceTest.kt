package br.fabricaafiliados.autonomo

import android.app.UiAutomation
import android.content.ContextWrapper
import android.os.ParcelFileDescriptor
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

/** Preferências isoladas; alarme de teste a pelo menos 90 min. Restaura o alarme original. */
class AlarmeNoturnoDeviceTest {
    @Test fun ligaEAgendaDesligaECancelaSemExecutarBusca() = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation(); val base = inst.targetContext
        val nome = "teste-alarme-noturno-${System.nanoTime()}"
        val c = object : ContextWrapper(base) { override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences(nome, mode) }
        val ui = inst.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        fun alarmeExiste(): Boolean = ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand("dumpsys alarm"))
            .bufferedReader().use { it.readText() }.lineSequence().any { it.trim() == "tag=*walarm*:${ModoNoturno.ACAO}" }
        try {
            assertFalse(ModoNoturno.config(c).ativo)
            val hora = Instant.ofEpochMilli(System.currentTimeMillis()).atZone(ModoNoturno.fuso(c))
            val inicio = ((hora.hour * 60 + hora.minute) / 30 * 30 + 120) % 1440
            val cfg = AgendaNoturna.Config(true, inicio, (inicio + 30) % 1440, "local")
            ModoNoturno.salvar(c, cfg)
            assertEquals(cfg, ModoNoturno.config(c)); assertTrue("O AlarmManager deve conter o próximo horário.", alarmeExiste())
            ModoNoturno.salvar(c, cfg.copy(ativo = false))
            assertFalse(alarmeExiste()); assertFalse(ModoNoturno.config(c).ativo)
        } finally {
            base.deleteSharedPreferences(nome)
            ModoNoturno.agendar(base)
        }
    }
}
