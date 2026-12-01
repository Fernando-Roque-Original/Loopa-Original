package br.fabricaafiliados.autonomo

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Banco em memória, sem rede, sem WorkManager e sem tocar em filas do operador. */
class RetomadaFilasDeviceTest {
    private fun db() = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, FabricaDb::class.java).build()

    @Test fun sessaoEncerradaNaoOcupaExecutorMasPreservaEtapaEPedido() = runBlocking {
        val db = db()
        try {
            val dao = db.dao()
            val pid = dao.inserirProduto(Produto(origem = "https://shopee.com.br/product/71001/1"))
            val preso = dao.inserirPostagem(PostagemAgendada(produtoId = pid, estado = Estado.AGUARDANDO_FLOW.name,
                roteiro = "Texto preservado", fotosBase = "{}", farmacaoSessao = 10))
            val manual = db.receber("https://shopee.com.br/product/71002/2", aguardarInicio = true)
            dao.autorizarInicio(manual.id, 1)
            assertNull(FilaLocal.reservarProxima(db))
            assertEquals(1, dao.pausarFarmacaoOrfa(null, 2))
            assertEquals(0, dao.pausarFarmacaoOrfa(null, 3))
            assertEquals(manual.id, FilaLocal.reservarProxima(db))
            assertEquals(Estado.AGUARDANDO_FLOW.name, dao.postagem(preso)!!.estado)
            assertEquals("Texto preservado", dao.postagem(preso)!!.roteiro)
            assertTrue(dao.postagem(preso)!!.farmacaoPausada)
            assertEquals(1, FilaLocal.autorizarSelecionadas(db, listOf(preso), true))
            val retomada = dao.postagem(preso)!!
            assertEquals(Estado.PENDENTE.name, retomada.estado)
            assertTrue(retomada.retomarPacote); assertTrue(retomada.farmacaoManual); assertFalse(retomada.farmacaoPausada)
            assertNull(FilaLocal.reservarProxima(db)) // não disputa com a produção manual
            dao.mudarEstado(manual.id, Estado.PREPARANDO.name, Estado.ERRO.name, null, 4)
            assertEquals(preso, FilaLocal.reservarProxima(db))
            assertEquals(1, dao.consumirRetomada(preso, Estado.AGUARDANDO_FLOW.name, 5))
            assertEquals(0, dao.consumirRetomada(preso, Estado.AGUARDANDO_FLOW.name, 6))
            assertFalse(dao.postagem(preso)!!.retomarPacote)
        } finally { db.close() }
    }

    @Test fun loteSelecionadoEhSnapshotNaoIncluiOutrasLojasNemProntosEDuploToqueNaoDuplica() = runBlocking {
        val db = db()
        try {
            val dao = db.dao()
            val a = db.receber("https://shopee.com.br/product/72001/1", aguardarInicio = true)
            val b = db.receber("https://shopee.com.br/product/72002/2", aguardarInicio = true)
            val fora = db.receber("https://shopee.com.br/product/72003/3", aguardarInicio = true)
            val erro = db.receber("https://shopee.com.br/product/72001/4", aguardarInicio = true)
            dao.mudarEstado(erro.id, erro.estado, Estado.ERRO.name, "Interrompido", 1)
            val pronto = db.receber("https://shopee.com.br/product/72001/5", aguardarInicio = true)
            dao.mudarEstado(pronto.id, pronto.estado, Estado.PRONTO.name, null, 1)
            val ids = listOf(a.id, b.id, erro.id, pronto.id)
            val novo = db.receber("https://shopee.com.br/product/72001/6", aguardarInicio = true)
            val resultados = coroutineScope { listOf(async { FilaLocal.autorizarSelecionadas(db, ids, false) },
                async { FilaLocal.autorizarSelecionadas(db, ids, false) }).map { it.await() } }
            assertEquals(2, resultados.sum())
            assertEquals(Estado.ERRO.name, dao.postagem(erro.id)!!.estado)
            assertEquals(1, FilaLocal.autorizarSelecionadas(db, ids, true))
            assertEquals(0, FilaLocal.autorizarSelecionadas(db, ids, true))
            assertEquals(Estado.AGUARDANDO_INICIO.name, dao.postagem(fora.id)!!.estado)
            assertEquals(Estado.AGUARDANDO_INICIO.name, dao.postagem(novo.id)!!.estado)
            assertEquals(Estado.PRONTO.name, dao.postagem(pronto.id)!!.estado)
            assertEquals(a.id, FilaLocal.reservarProxima(db))
            assertNull(FilaLocal.reservarProxima(db))
        } finally { db.close() }
    }

    @Test fun reconciliacaoPreservaSessaoAtivaItensManuaisEPostagens() = runBlocking {
        val db = db()
        try {
            val dao = db.dao()
            for ((i, item) in listOf(
                PostagemAgendada(produtoId = 0, farmacaoSessao = 20),
                PostagemAgendada(produtoId = 0, farmacaoSessao = 10, farmacaoManual = true),
                PostagemAgendada(produtoId = 0, farmacaoSessao = 10, estado = Estado.AGENDADO.name),
            ).withIndex()) {
                val pid = dao.inserirProduto(Produto(origem = "https://shopee.com.br/product/73001/$i"))
                dao.inserirPostagem(item.copy(produtoId = pid))
            }
            assertEquals(0, dao.pausarFarmacaoOrfa(20, 1))
            assertEquals(1, dao.pausarFarmacaoOrfa(null, 2))
        } finally { db.close() }
    }
}
