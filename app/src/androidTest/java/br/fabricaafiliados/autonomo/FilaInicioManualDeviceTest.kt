package br.fabricaafiliados.autonomo

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Banco em memória; não opera geradores, WorkManager, agenda ou dados reais. */
@RunWith(AndroidJUnit4::class)
class FilaInicioManualDeviceTest {
    private fun novoDb() = Room.inMemoryDatabaseBuilder(
        InstrumentationRegistry.getInstrumentation().targetContext, FabricaDb::class.java).build()

    private suspend fun adicionarDaLoja(db: FabricaDb, lojaId: String, itemId: String): PostagemAgendada {
        ImportacaoLojaShopee.enfileirar(db, listOf(Produto(
            origem = "https://shopee.com.br/product/$lojaId/$itemId", lojaId = lojaId, itemId = itemId,
        )))
        return requireNotNull(db.dao().postagemDoProduto(requireNotNull(db.dao().produtoPeloPar(lojaId, itemId)).id))
    }

    @Test fun inicioPorLojaNaoAutorizaOutrasLojasENovasEntradasContinuamEmEspera() = runBlocking {
        val db = novoDb()
        try {
            val dao = db.dao()
            val a = adicionarDaLoja(db, "910", "1")
            val b = adicionarDaLoja(db, "920", "2")
            val c = adicionarDaLoja(db, "910", "3")
            assertEquals(2, dao.autorizarLoja("910", 1))
            assertEquals(0, dao.autorizarLoja("910", 2))
            assertEquals(Estado.AGUARDANDO_INICIO.name, dao.postagem(b.id)!!.estado)
            val novo = adicionarDaLoja(db, "910", "4")
            assertEquals(a.id, FilaLocal.reservarProxima(db))
            assertEquals(1, dao.autorizarLoja("920", 3))
            assertNull(FilaLocal.reservarProxima(db)) // filas distintas compartilham o executor
            assertEquals(1, dao.salvarVideo(a.id, "content://video/1", "hash", "roteiro", "legenda", null, 4))
            val secoes = AgrupamentoFila.agruparPainel(dao.todasPostagens(), dao.todosProdutos().associateBy { it.id })
            assertEquals(listOf(c.id, novo.id), secoes.first { it.filaProducao && it.lojaId == "910" }.itens.map { it.id })
            assertEquals(listOf(a.id), secoes.filterNot { it.filaProducao }.flatMap { it.itens }.map { it.id })
            assertEquals(b.id, FilaLocal.reservarProxima(db))
            assertEquals(Estado.AGUARDANDO_INICIO.name, dao.postagem(novo.id)!!.estado)
        } finally { db.close() }
    }

    @Test fun iniciarAvulsosNaoAutorizaLojasIdentificadas() = runBlocking {
        val db = novoDb()
        try {
            val dao = db.dao()
            val loja = adicionarDaLoja(db, "930", "1")
            for ((i, lojaId) in listOf(null, "", "  ").withIndex()) {
                val id = dao.inserirProduto(Produto(origem = "avulso-$i", lojaId = lojaId))
                dao.inserirPostagem(PostagemAgendada(produtoId = id, estado = Estado.AGUARDANDO_INICIO.name))
            }
            assertEquals(3, dao.autorizarLoja(null, 1))
            assertEquals(Estado.AGUARDANDO_INICIO.name, dao.postagem(loja.id)!!.estado)
        } finally { db.close() }
    }

    @Test fun receberNaoProduzEInicioIndividualNaoAutorizaOutros() = runBlocking {
        val db = novoDb()
        try {
            val dao = db.dao()
            val a = db.receber("https://shopee.com.br/product/900/1", aguardarInicio = true)
            val b = db.receber("https://shopee.com.br/product/900/2", aguardarInicio = true)
            assertEquals(Estado.AGUARDANDO_INICIO.name, a.estado)
            assertTrue(dao.paraPreparar().isEmpty())
            assertEquals(0, dao.iniciarPreparacao(a.id, 1))
            assertNull(FilaLocal.reservarProxima(db))
            assertEquals(1, dao.autorizarInicio(b.id, 2))
            assertEquals(0, dao.autorizarInicio(b.id, 3)) // duplo toque
            assertEquals(b.id, FilaLocal.reservarProxima(db))
            assertEquals(Estado.AGUARDANDO_INICIO.name, dao.postagem(a.id)!!.estado)
        } finally { db.close() }
    }

    @Test fun loteSegueFifoEsperaMontagemECompartilhamentoNovoFicaFora() = runBlocking {
        val db = novoDb()
        try {
            val dao = db.dao()
            val a = db.receber("https://shopee.com.br/product/901/1", aguardarInicio = true)
            val b = db.receber("https://shopee.com.br/product/901/2", aguardarInicio = true)
            assertEquals(2, dao.autorizarTodos(1))
            assertEquals(0, dao.autorizarTodos(2))
            val c = db.receber("https://shopee.com.br/product/901/3", aguardarInicio = true)
            val reservas = coroutineScope { listOf(async { FilaLocal.reservarProxima(db) }, async { FilaLocal.reservarProxima(db) }).map { it.await() } }
            assertEquals(listOf(a.id), reservas.filterNotNull())
            assertNull(FilaLocal.reservarProxima(db))
            assertEquals(1, dao.aguardarFlow(a.id, "roteiro", "legenda", "{}", 3))
            assertNull(FilaLocal.reservarProxima(db))
            dao.mudarEstado(a.id, Estado.AGUARDANDO_FLOW.name, Estado.MONTANDO_FLOW.name, null, 4)
            assertNull(FilaLocal.reservarProxima(db))
            dao.salvarMontagemFlow(a.id, "content://v/1", "hash", 5)
            assertEquals(b.id, FilaLocal.reservarProxima(db))
            assertEquals(Estado.AGUARDANDO_INICIO.name, dao.postagem(c.id)!!.estado)
        } finally { db.close() }
    }

    @Test fun reenvioDeTerminalAguardaInicioMasDuplicadoEmProducaoNaoReinicia() = runBlocking {
        val db = novoDb()
        try {
            val dao = db.dao()
            val url = "https://shopee.com.br/product/902/1"
            val item = db.receber(url, aguardarInicio = true)
            dao.autorizarInicio(item.id, 1)
            FilaLocal.reservarProxima(db)
            assertEquals(Estado.PREPARANDO.name, db.receber(url, aguardarInicio = true).estado)
            dao.mudarEstado(item.id, Estado.PREPARANDO.name, Estado.ERRO.name, null, 2)
            val recebido = db.receber(url, aguardarInicio = true)
            assertEquals(item.id, recebido.id)
            assertEquals(Estado.AGUARDANDO_INICIO.name, recebido.estado)
            assertNull(FilaLocal.reservarProxima(db))
        } finally { db.close() }
    }
}
