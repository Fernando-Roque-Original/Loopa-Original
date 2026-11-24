package br.fabricaafiliados.autonomo

import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Banco e preferências isolados. Não abre Shopee nem executa Publicar. */
class FallbackShopeeDeviceTest {
    @Test fun duasFalhasRetiramSomenteOProdutoProblematicoDaAgenda() = validarFalha(false)
    @Test fun envioIniciadoFicaParaConferenciaSemMarcarPublicado() = validarFalha(true)

    private fun validarFalha(envioIniciado: Boolean) = runBlocking {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(c, FabricaDb::class.java).build()
        try {
            val dao = db.dao()
            suspend fun pronto(itemId: Int): PostagemAgendada {
                val item = db.receber("https://shopee.com.br/product/990/$itemId")
                assertEquals(1, dao.iniciarPreparacao(item.id, 1))
                assertEquals(1, dao.salvarVideo(item.id, "content://teste/$itemId", "hash-$itemId", "roteiro", "legenda", null, 2))
                assertEquals(1, dao.aprovar(item.id, 3))
                return item
            }
            val primeiro = pronto(991)
            val proximo = pronto(992)
            assertEquals(1, dao.agendar(primeiro.id, 10_000, 4))
            assertTrue(Publicacao.reservar(dao, primeiro.id, 5))
            Publicacao.encerrarFallback(dao, primeiro.id, FalhaMacroShopee(envioIniciado, IllegalStateException("falha simulada")), 6)
            val depois = dao.postagem(primeiro.id)!!
            assertEquals(if (envioIniciado) Estado.CONFERIR_PUBLICACAO.name else Estado.PRONTO.name, depois.estado)
            assertNull(depois.horario)
            assertNull(depois.publicadaEm)
            if (!envioIniciado) assertNull(depois.aprovadaEm)
            assertFalse(dao.aprovados().any { it.id == primeiro.id })
            assertTrue(dao.aprovados().any { it.id == proximo.id })
            assertTrue(Publicacao.reservar(dao, proximo.id, 7))
            // Callback atrasado não deve ressuscitar um item removido.
            assertEquals(1, dao.removerDaFila(primeiro.id, 8))
            Publicacao.encerrarFallback(dao, primeiro.id, FalhaMacroShopee(envioIniciado, IllegalStateException("tardio")), 9)
            assertEquals(Estado.CANCELADO.name, dao.postagem(primeiro.id)!!.estado)
        } finally { db.close() }
    }

    @Test fun opcaoScrollTemPadraoAnteriorEPersisteAoReabrir() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val nome = "teste-scroll-${System.nanoTime()}"
        val c = object : ContextWrapper(base) {
            override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences(nome, mode)
        }
        try {
            assertTrue(Configuracoes.rolarVideoAposPostar(c))
            Configuracoes.definirRolarVideoAposPostar(c, false)
            assertFalse(Configuracoes.rolarVideoAposPostar(c))
            assertFalse(base.getSharedPreferences(nome, 0).getBoolean("rolarVideoAposPostar", true))
            Configuracoes.definirRolarVideoAposPostar(c, true)
            assertTrue(Configuracoes.rolarVideoAposPostar(c))
        } finally { base.deleteSharedPreferences(nome) }
    }
}
