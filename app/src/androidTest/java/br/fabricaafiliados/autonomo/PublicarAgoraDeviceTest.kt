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

/** Banco isolado: testa o caminho real da reserva, sem tocar na Shopee ou nos vídeos do usuário. */
@RunWith(AndroidJUnit4::class)
class PublicarAgoraDeviceTest {
    @Test fun reconexaoDevolveExecucaoInterrompidaParaConferenciaSemRepublicar() = runBlocking {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(c, FabricaDb::class.java).build()
        try {
            val dao = db.dao()
            val item = db.receber("https://shopee.com.br/product/900/993")
            assertEquals(1, dao.iniciarPreparacao(item.id, 1))
            assertEquals(1, dao.salvarVideo(item.id, "content://teste/video", "hash", "roteiro", "legenda", null, 2))
            assertTrue(Publicacao.reservar(dao, item.id, 3, aprovarNaConferencia = true))
            assertEquals(1, dao.recuperarExecucoesInterrompidas("Confira antes de repetir."))
            val depois = dao.postagem(item.id)!!
            assertEquals(Estado.CONFERIR_PUBLICACAO.name, depois.estado)
            assertNull(depois.publicadaEm)
            assertEquals("content://teste/video", depois.videoUri)
            assertEquals(0, dao.recuperarExecucoesInterrompidas("Segunda conexão."))
        } finally { db.close() }
    }
    @Test fun prontoExigeConfirmacaoHumanaEReservaSomenteUmaExecucao() = runBlocking {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(c, FabricaDb::class.java).build()
        try {
            val dao = db.dao()
            val item = db.receber("https://shopee.com.br/product/900/990")
            assertEquals(1, dao.iniciarPreparacao(item.id, 1))
            assertEquals(1, dao.salvarVideo(item.id, "content://teste/video", "hash", "roteiro", "legenda", null, 2))
            assertFalse(Publicacao.reservar(dao, item.id, 3))
            assertNull(dao.postagem(item.id)!!.aprovadaEm)
            val tentativas = coroutineScope {
                listOf(async { Publicacao.reservar(dao, item.id, 4, aprovarNaConferencia = true) },
                    async { Publicacao.reservar(dao, item.id, 4, aprovarNaConferencia = true) }).map { it.await() }
            }
            assertEquals(1, tentativas.count { it })
            val depois = dao.postagem(item.id)!!
            assertEquals(Estado.EXECUTANDO.name, depois.estado)
            assertEquals(4L, depois.aprovadaEm)
            assertNull(depois.horario)
            assertFalse(Publicacao.reservar(dao, item.id, 5, aprovarNaConferencia = true))
        } finally { db.close() }
    }
    @Test fun agendaContinuaExigindoAprovacaoEItemRemovidoNaoRessuscita() = runBlocking {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(c, FabricaDb::class.java).build()
        try {
            val dao = db.dao()
            val item = db.receber("https://shopee.com.br/product/900/991")
            assertEquals(1, dao.iniciarPreparacao(item.id, 1))
            assertEquals(1, dao.salvarVideo(item.id, "content://teste/video", "hash", "roteiro", "legenda", null, 2))
            assertEquals(1, dao.aprovar(item.id, 3))
            assertEquals(1, dao.agendar(item.id, 1000, 4))
            assertTrue(Publicacao.reservar(dao, item.id, 5))
            val cancelado = db.receber("https://shopee.com.br/product/900/992")
            assertEquals(1, dao.removerDaFila(cancelado.id, 6))
            assertFalse(Publicacao.reservar(dao, cancelado.id, 7, aprovarNaConferencia = true))
            assertEquals(Estado.CANCELADO.name, dao.postagem(cancelado.id)!!.estado)
            assertNull(dao.postagem(cancelado.id)!!.aprovadaEm)
        } finally { db.close() }
    }
}
