package br.fabricaafiliados.autonomo

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class RemoverFilaDeviceTest {
    @Test fun remocaoSomeDaFilaBloqueiaWorkerEPermiteCompartilharNovamente() = runBlocking {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(c, FabricaDb::class.java).build()
        try {
            val item = db.receber("https://shopee.com.br/product/901/902", "Produto de teste")
            val dao = db.dao()
            assertEquals(1, dao.removerDaFila(item.id, 10))
            assertTrue(dao.fila().first().isEmpty())
            assertEquals(0, dao.iniciarPreparacao(item.id, 11))
            assertEquals(0, dao.salvarVideo(item.id, "content://teste", "hash", "roteiro", "legenda", null, 12))
            assertEquals(0, dao.marcarConferirPublicacao(item.id, false, "callback atrasado", 13))
            val novo = db.receber(item.let { "https://shopee.com.br/product/901/902" })
            assertEquals(item.id, novo.id)
            assertEquals(Estado.PENDENTE.name, novo.estado)
            assertEquals(1, dao.fila().first().size)
            dao.mudarEstado(novo.id, Estado.PENDENTE.name, Estado.EXECUTANDO.name, null, 14)
            assertEquals(0, dao.removerDaFila(novo.id, 15))
            dao.mudarEstado(novo.id, Estado.EXECUTANDO.name, Estado.MONTANDO_FLOW.name, null, 16)
            assertEquals(1, dao.removerDaFila(novo.id, 17))
            assertEquals(0, dao.salvarMontagemFlow(novo.id, "content://teste", "hash-flow", 18))
        } finally { db.close() }
    }
}
