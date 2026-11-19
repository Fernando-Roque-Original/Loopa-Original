package br.fabricaafiliados.autonomo

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate
import java.time.ZoneId

/**
 * Contagem do resumo permanente contra o banco real.
 *
 * Um erro aqui inflaria o numero mostrado na tela de bloqueio sem nenhum
 * sintoma visivel, entao os estados terminais precisam ser verificados.
 */
@RunWith(AndroidJUnit4::class)
class ResumoAgendaTest {
    private val c get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val dao get() = FabricaDb.obter(c).dao()
    private val fuso = ZoneId.of("America/Bahia")

    @Before fun limpar() = runBlocking {
        val db = FabricaDb.obter(c)
        db.openHelper.writableDatabase.execSQL("DELETE FROM PostagemAgendada")
        db.openHelper.writableDatabase.execSQL("DELETE FROM Produto")
        dao.salvarConfig(ConfiguracaoApp(id = 1, setupCompleto = true, agendaLigada = true, fuso = fuso.id))
    }

    @After fun encerrar() = runBlocking {
        val db = FabricaDb.obter(c)
        db.openHelper.writableDatabase.execSQL("DELETE FROM PostagemAgendada")
        db.openHelper.writableDatabase.execSQL("DELETE FROM Produto")
        db.openHelper.writableDatabase.execSQL("DELETE FROM ConfiguracaoApp")
        c.getSystemService(android.app.NotificationManager::class.java)
            .cancel(ResumoAgenda.ID_NOTIFICACAO)
    }

    private val hoje = LocalDate.now(fuso)
    private fun inicio(dia: LocalDate) = dia.atStartOfDay(fuso).toInstant().toEpochMilli()
    private fun fim(dia: LocalDate) = dia.plusDays(1).atStartOfDay(fuso).toInstant().toEpochMilli()

    private suspend fun criarAgendado(origem: String, dia: LocalDate, estado: String,
                                      minutoDoDia: Int, publicadaEm: Long? = null) {
        val p = FabricaDb.obter(c).receber(origem)
        dao.iniciarPreparacao(p.id, System.currentTimeMillis())
        dao.salvarVideo(p.id, "content://v/$origem", "sha-$origem", "r", "Legenda #a #b", null, System.currentTimeMillis())
        dao.aprovar(p.id, System.currentTimeMillis())
        // A coluna horario tem indice unico: cada postagem precisa do seu.
        val horario = inicio(dia) + minutoDoDia * 60_000L
        dao.agendar(p.id, horario, System.currentTimeMillis())
        if (estado != Estado.AGENDADO.name) {
            FabricaDb.obter(c).openHelper.writableDatabase.execSQL(
                "UPDATE PostagemAgendada SET estado=?, publicadaEm=? WHERE id=?", arrayOf(estado, publicadaEm, p.id))
        }
    }

    @Test fun contaSomentePlanejadosNaoTerminais() = runBlocking {
        criarAgendado("https://shopee.com.br/product/1/1", hoje, Estado.AGENDADO.name, 601)
        criarAgendado("https://shopee.com.br/product/1/2", hoje, Estado.AGENDADO.name, 602)
        // Publicado no mesmo dia NAO pode contar como planejado.
        criarAgendado("https://shopee.com.br/product/1/3", hoje, Estado.PUBLICADO.name, 603, System.currentTimeMillis())
        // Descartado tambem nao.
        criarAgendado("https://shopee.com.br/product/1/4", hoje, Estado.DESCARTADO.name, 604)

        val n = dao.planejadosNoIntervalo(inicio(hoje), fim(hoje))
        assertEquals("somente os dois AGENDADO devem contar", 2, n)

        // Amanha tambem entra no resumo.
        val amanha = hoje.plusDays(1)
        criarAgendado("https://shopee.com.br/product/1/5", amanha, Estado.AGENDADO.name, 601)
        assertEquals(1, dao.planejadosNoIntervalo(inicio(amanha), fim(amanha)))
        assertEquals("hoje nao muda", 2, dao.planejadosNoIntervalo(inicio(hoje), fim(hoje)))
    }

    @Test fun notificacaoEhDesenhadaEVisivelNaTelaDeBloqueio() = runBlocking {
        criarAgendado("https://shopee.com.br/product/2/1", hoje, Estado.AGENDADO.name, 601)
        val amanha = hoje.plusDays(1)
        criarAgendado("https://shopee.com.br/product/2/2", amanha, Estado.AGENDADO.name, 601)

        ResumoAgenda.atualizar(c)

        val nm = c.getSystemService(android.app.NotificationManager::class.java)
        val ativas = nm.activeNotifications
        val resumo = ativas.firstOrNull { it.id == ResumoAgenda.ID_NOTIFICACAO }
        assertNotNull("a notificacao permanente precisa existir", resumo)
        // ongoing = nao pode ser dispensada pelo usuario.
        assertTrue("deve ser permanente", (resumo!!.notification.flags and
            android.app.Notification.FLAG_ONGOING_EVENT) != 0)

        val texto = resumo.notification.extras.getCharSequence(android.app.Notification.EXTRA_TEXT).toString()
        val titulo = resumo.notification.extras.getCharSequence(android.app.Notification.EXTRA_TITLE).toString()
        println("RESUMO_TITULO=$titulo")
        println("RESUMO_TEXTO=$texto")

        // Virada do dia aparece no resumo.
        assertTrue("o resumo deve citar amanha", texto.contains(amanha.format(java.time.format.DateTimeFormatter.ofPattern("dd/MM"))))
        assertTrue("deve contar 1 hoje", titulo.contains("1"))
    }

    @Test fun semSetupRemove_aNotificacao() = runBlocking {
        ResumoAgenda.atualizar(c)
        c.getSystemService(android.app.NotificationManager::class.java)
            .let { assertNotNull(it.activeNotifications.firstOrNull { n -> n.id == ResumoAgenda.ID_NOTIFICACAO }) }

        dao.salvarConfig(ConfiguracaoApp(id = 1, setupCompleto = false, agendaLigada = false, fuso = fuso.id))
        ResumoAgenda.atualizar(c)
        val depois = c.getSystemService(android.app.NotificationManager::class.java).activeNotifications
        assertNull("sem setup a notificacao deve sumir", depois.firstOrNull { it.id == ResumoAgenda.ID_NOTIFICACAO })
    }
}
