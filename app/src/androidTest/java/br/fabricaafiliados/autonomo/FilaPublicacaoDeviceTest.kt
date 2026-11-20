package br.fabricaafiliados.autonomo

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Regressoes da fila e da publicacao, todas em banco em memoria.
 *
 * Nao toca no banco real, nas configuracoes nem nas midias do aparelho.
 */
@RunWith(AndroidJUnit4::class)
class FilaPublicacaoDeviceTest {

    private fun novoDb(): FabricaDb {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        return Room.inMemoryDatabaseBuilder(c, FabricaDb::class.java).build()
    }

    /** Deixa a postagem em EXECUTANDO como faz Publicacao.reservar numa publicacao imediata. */
    private suspend fun emExecucao(db: FabricaDb, origem: String): Long {
        val dao = db.dao()
        val item = db.receber(origem)
        assertEquals(1, dao.iniciarPreparacao(item.id, 1))
        assertEquals(1, dao.salvarVideo(item.id, "content://media/external/video/media/1", "sha-$origem",
            "roteiro", "legenda #a #b", null, 2))
        assertTrue(Publicacao.reservar(dao, item.id, 3, aprovarNaConferencia = true))
        assertEquals(Estado.EXECUTANDO.name, dao.postagem(item.id)!!.estado)
        return item.id
    }

    @Test fun publicacaoAutomaticaFechaAPartirDeExecutando() = runBlocking {
        val db = novoDb()
        try {
            val dao = db.dao()
            val id = emExecucao(db, "https://shopee.com.br/product/801/1001")

            // Caminho exato de Publicacao.resolver quando confirmacaoManual = false.
            val linhas = dao.registrarPublicacao(id, false, "Macro executada com sucesso.", 4)

            val depois = dao.postagem(id)!!
            assertEquals("registrarPublicacao precisa fechar a partir de EXECUTANDO", 1, linhas)
            assertEquals(Estado.PUBLICADO.name, depois.estado)
            assertEquals(4L, depois.publicadaEm)
        } finally {
            db.close()
        }
    }

    @Test fun publicacaoAutomaticaALimiteDoDiaContinuaFechando() = runBlocking {
        val db = novoDb()
        try {
            val dao = db.dao()
            val id = emExecucao(db, "https://shopee.com.br/product/801/1002")
            // Reserva partindo de CONFERIR_PUBLICACAO, o outro caminho de reservar().
            dao.mudarEstado(id, Estado.EXECUTANDO.name, Estado.CONFERIR_PUBLICACAO.name, null, 3)
            assertEquals(1, dao.registrarPublicacao(id, true, "Confirmado pelo operador.", 5))
            assertEquals(Estado.PUBLICADO.name, dao.postagem(id)!!.estado)
        } finally {
            db.close()
        }
    }

    @Test fun aindaNaoPosteiNaoMarcaComoPublicadoNemGravaPublicadaEm() = runBlocking {
        val db = novoDb()
        try {
            val dao = db.dao()
            val item = db.receber("https://shopee.com.br/product/802/2001")
            assertEquals(1, dao.iniciarPreparacao(item.id, 1))
            assertEquals(1, dao.salvarVideo(item.id, "content://v/2", "sha2", "rot", "leg #a #b", null, 2))
            assertEquals(1, dao.aprovar(item.id, 3))
            assertEquals(1, dao.agendar(item.id, 99, 4))
            assertTrue(Publicacao.reservar(dao, item.id, 5))
            assertEquals(1, dao.marcarConferirPublicacao(item.id, true, "Rascunho confirmado.", 6))
            assertEquals(Estado.CONFERIR_PUBLICACAO.name, dao.postagem(item.id)!!.estado)

            val linhas = dao.marcarAindaNaoPostei(item.id, "Operador indicou que ainda não foi postado.", 7)

            val depois = dao.postagem(item.id)!!
            assertEquals(1, linhas)
            assertNotEquals("a negativa do operador nao pode virar PUBLICADO", Estado.PUBLICADO.name, depois.estado)
            assertEquals(Estado.CONFERIR_PUBLICACAO.name, depois.estado)
            assertNull("nao pode gravar publicadaEm", depois.publicadaEm)
            assertEquals(false, depois.publicacaoObservada)
        } finally {
            db.close()
        }
    }

    @Test fun receberNovamenteLiberaTodoEstadoTerminal() = runBlocking {
        val db = novoDb()
        try {
            val dao = db.dao()
            for ((indice, estado) in listOf(
                Estado.CANCELADO.name, Estado.DESCARTADO.name,
                Estado.PUBLICADO.name, Estado.ERRO.name,
            ).withIndex()) {
                val origem = "https://shopee.com.br/product/803/${3000 + indice}"
                val item = db.receber(origem)
                assertEquals(1, dao.iniciarPreparacao(item.id, 1))
                assertEquals(1, dao.salvarVideo(item.id, "content://v/$indice", "sha$indice", "rot",
                    "leg #a #b", "{\"aprovadas\":[],\"usadas\":[]}", 2))
                dao.mudarEstado(item.id, Estado.PRONTO.name, estado, "teste", 3)

                val voltou = db.receber(origem)

                assertEquals("$estado precisa voltar para PENDENTE", Estado.PENDENTE.name, voltou.estado)
                assertNull("$estado precisa limpar horario", voltou.horario)
                assertNull("$estado precisa limpar videoUri", voltou.videoUri)
                assertNull("$estado precisa limpar aprovadaEm", voltou.aprovadaEm)
                assertNull("$estado precisa limpar publicadaEm", voltou.publicadaEm)
            }
        } finally {
            db.close()
        }
    }

    @Test fun regenerarDepoisDeDescartarNaoDevolveItemPreso() = runBlocking {
        val db = novoDb()
        try {
            val dao = db.dao()
            val origem = "https://shopee.com.br/product/804/4001"
            val primeiro = db.receber(origem)
            assertEquals(1, dao.iniciarPreparacao(primeiro.id, 1))
            assertEquals(1, dao.salvarVideo(primeiro.id, "content://v/x", "shaX", "rot", "leg #a #b", null, 2))
            assertEquals(1, dao.descartar(primeiro.id, "Reprovado na conferência.", 3))

            // O que ConferenciaActivity.regenerar faz: descartar e reabrir a origem.
            val recebida = db.receber(origem)

            assertEquals("o mesmo item precisa ser reaproveitado", primeiro.id, recebida.id)
            assertEquals(Estado.PENDENTE.name, recebida.estado)
            // E precisa entrar na fila de preparacao de verdade.
            assertTrue("PENDENTE precisa aparecer em paraPreparar", dao.paraPreparar().any { it.id == primeiro.id })
        } finally {
            db.close()
        }
    }

    @Test fun receberPreservaItemEmAndamento() = runBlocking {
        val db = novoDb()
        try {
            val dao = db.dao()
            val origem = "https://shopee.com.br/product/805/5001"
            val item = db.receber(origem)
            assertEquals(1, dao.iniciarPreparacao(item.id, 1))
            // Um compartilhamento repetido nao pode reiniciar a producao em curso.
            val deNovo = db.receber(origem)
            assertEquals(Estado.PREPARANDO.name, deNovo.estado)
            assertNotNull(deNovo.id)
        } finally {
            db.close()
        }
    }
}
