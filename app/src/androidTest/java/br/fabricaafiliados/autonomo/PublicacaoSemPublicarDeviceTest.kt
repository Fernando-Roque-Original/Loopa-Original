package br.fabricaafiliados.autonomo

import android.content.Context
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PublicacaoSemPublicarDeviceTest {
    @Test fun sucessoSemPublicarNaoContaPublicacaoENaoLiberaProximaDaAgenda() = runBlocking {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(c, FabricaDb::class.java).build()
        try {
            val item = db.receber("https://shopee.com.br/product/900000099/1", "Teste manual")
            val dao = db.dao()
            dao.mudarEstado(item.id, Estado.PENDENTE.name, Estado.EXECUTANDO.name, null, 1)
            Publicacao.resolver(c, item.id, true, false, false, banco = db, semPublicar = true)
            val final = requireNotNull(dao.postagem(item.id))
            assertEquals(Estado.CONFERIR_PUBLICACAO.name, final.estado)
            assertNull(final.publicadaEm)
            assertEquals(1, dao.preparacoesManuaisPendentes())
            assertEquals(0, dao.publicadosNoIntervalo(0, Long.MAX_VALUE))
        } finally { db.close() }
    }
    @Test fun falhaNoModoSemPublicarExigeNovaConferencia() = runBlocking {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(c, FabricaDb::class.java).build()
        try {
            val item = db.receber("https://shopee.com.br/product/900000099/2", "Teste falha manual")
            val dao = db.dao()
            dao.mudarEstado(item.id, Estado.PENDENTE.name, Estado.EXECUTANDO.name, null, 1)
            Publicacao.resolver(c, item.id, false, false, false, "Produto não localizado", banco = db, semPublicar = true)
            val final = requireNotNull(dao.postagem(item.id))
            assertEquals(Estado.PRONTO.name, final.estado)
            assertNull(final.aprovadaEm); assertNull(final.publicadaEm); assertNull(final.horario)
        } finally { db.close() }
    }
}
