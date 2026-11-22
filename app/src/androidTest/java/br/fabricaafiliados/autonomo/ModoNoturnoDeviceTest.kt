package br.fabricaafiliados.autonomo

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class ModoNoturnoDeviceTest {
    @Test fun reinicioEncerraBuscaMasNaoPerdeProdutoJaSelecionado() = runBlocking {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(c, FabricaDb::class.java).build()
        try {
            val dao = db.dao()
            dao.reservarCiclo(CicloNoturno(1000)); dao.reservarCiclo(CicloNoturno(2000))
            dao.concluirCiclo(2000, "NA_FILA", 10, "evidência", "selecionado", 3)
            assertEquals(1, dao.recuperarBuscasNoturnas(4))
            assertEquals("INTERROMPIDO", dao.cicloNoturno(1000)!!.resultado)
            assertEquals("NA_FILA", dao.cicloNoturno(2000)!!.resultado)
            assertEquals(10L, dao.cicloNoturno(2000)!!.postagemId)
            assertEquals(-1L, dao.reservarCiclo(CicloNoturno(1000)))
        } finally { db.close() }
    }
    @Test fun horarioUnicoRecebeSomenteUmProdutoSemAprovarNemAgendar() = runBlocking {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(c, FabricaDb::class.java).build()
        try {
            val dao = db.dao(); val slot = 1000L
            val reservas = coroutineScope { listOf(async { dao.reservarCiclo(CicloNoturno(slot)) }, async { dao.reservarCiclo(CicloNoturno(slot)) }).map { it.await() } }
            assertEquals(1, reservas.count { it != -1L })
            val produto = Produto(origem = "https://shopee.com.br/product/55/66", urlCanonica = "https://shopee.com.br/product/55/66",
                lojaId = "55", itemId = "66", titulo = "Produto de teste", imagens = "[\"foto\"]")
            val item = db.receberNoturno(slot, produto, "flow", "evidência observada", 2)!!
            assertEquals(Estado.PENDENTE.name, item.estado); assertTrue(item.modoNoturno); assertEquals("flow", item.metodoGeracao)
            assertNull(item.aprovadaEm); assertNull(item.horario); assertNull(item.publicadaEm)
            assertEquals(0, dao.agendar(item.id, 5000, 3))
            assertNull(db.receberNoturno(slot, produto.copy(origem = "https://shopee.com.br/product/55/67", itemId = "67"), "local", "outro", 4))
            val ciclo = dao.cicloNoturno(slot)!!
            assertEquals(item.id, ciclo.postagemId); assertEquals("NA_FILA", ciclo.resultado)
            assertEquals(0, dao.concluirCiclo(slot, "ERRO", null, null, "callback atrasado", 5))
            assertEquals(ciclo, dao.cicloNoturno(slot))
        } finally { db.close() }
    }
    @Test fun naoReutilizaAnuncioNemDepoisDeRemovidoComOutroLink() = runBlocking {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(c, FabricaDb::class.java).build()
        try {
            val dao = db.dao()
            val original = db.receber("https://shopee.com.br/product/88/99", aguardarInicio = true)
            val p = dao.produto(original.produtoId)!!
            dao.atualizarProduto(p.copy(lojaId = "88", itemId = "99", urlCanonica = p.origem))
            dao.removerDaFila(original.id, 1); dao.liberarParProduto(p.id)
            dao.reservarCiclo(CicloNoturno(2000))
            val duplicado = Produto(origem = "https://s.shopee.com.br/outro", urlCanonica = p.origem, lojaId = "88", itemId = "99")
            assertNull(db.receberNoturno(2000, duplicado, "padrao", "evidência", 2))
            assertEquals(Estado.CANCELADO.name, dao.postagem(original.id)!!.estado)
        } finally { db.close() }
    }
}
