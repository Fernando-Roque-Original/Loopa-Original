package br.fabricaafiliados.autonomo

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Prova o portao de conferencia contra o banco real do aparelho:
 * PRONTO nao consome horario; APROVADO consome.
 */
@RunWith(AndroidJUnit4::class)
class PortaoConferenciaTest {
    private val c get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val dao get() = FabricaDb.obter(c).dao()

    @Before fun limpar() = runBlocking {
        val db = FabricaDb.obter(c)
        db.openHelper.writableDatabase.execSQL("DELETE FROM PostagemAgendada")
        db.openHelper.writableDatabase.execSQL("DELETE FROM Produto")
        // distribuir() retorna cedo sem configuracao: o teste cria a sua propria
        // para nao depender do estado deixado por outra execucao.
        dao.salvarConfig(ConfiguracaoApp(id = 1, setupCompleto = true, agendaLigada = true, fuso = "America/Bahia"))
    }

    @After fun encerrar() = runBlocking {
        val db = FabricaDb.obter(c)
        db.openHelper.writableDatabase.execSQL("DELETE FROM PostagemAgendada")
        db.openHelper.writableDatabase.execSQL("DELETE FROM Produto")
        db.openHelper.writableDatabase.execSQL("DELETE FROM ConfiguracaoApp")
    }

    private suspend fun criar(origem: String): PostagemAgendada =
        FabricaDb.obter(c).receber(origem).let { p ->
            // Reproduz a sequencia real do ProducaoWorker: PENDENTE -> PREPARANDO -> PRONTO.
            assertEquals(1, dao.iniciarPreparacao(p.id, System.currentTimeMillis()))
            assertEquals(1, dao.salvarVideo(p.id, "content://v/$origem", "sha-$origem", "roteiro de teste",
                "Legenda de teste #a #b", "{\"aprovadas\":[],\"usadas\":[]}", System.currentTimeMillis()))
            requireNotNull(dao.postagem(p.id))
        }

    @Test fun prontoNaoRecebeHorarioEAprovadoRecebe() = runBlocking {
        val item = criar("https://shopee.com.br/product/900/901")
        assertEquals(Estado.PRONTO.name, item.estado)

        // distribuir() deve ignorar PRONTO por completo.
        FilaLocal.distribuir(c)
        assertNull("PRONTO nao pode receber horario", dao.postagem(item.id)!!.horario)

        // Aprovado entra na grade.
        assertEquals(1, dao.aprovar(item.id, System.currentTimeMillis()))
        FilaLocal.distribuir(c)
        val depois = dao.postagem(item.id)!!
        assertEquals(Estado.AGENDADO.name, depois.estado)
        assertNotNull("APROVADO deve receber horario", depois.horario)
        println("PORTAO_OK estado=${depois.estado} horario=${depois.horario}")
    }

    @Test fun descartadoNaoVoltaParaAGrade() = runBlocking {
        val item = criar("https://shopee.com.br/product/900/902")
        assertEquals(1, dao.descartar(item.id, "teste", System.currentTimeMillis()))
        assertEquals(Estado.DESCARTADO.name, dao.postagem(item.id)!!.estado)
        FilaLocal.distribuir(c)
        assertNull(dao.postagem(item.id)!!.horario)
        // Aprovacao posterior nao pode ressuscitar um descartado.
        assertEquals(0, dao.aprovar(item.id, System.currentTimeMillis()))
    }
}
