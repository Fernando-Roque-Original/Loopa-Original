package br.fabricaafiliados.autonomo

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Room em memória e produtos fictícios. Não acessa rede, geradores, agenda ou fila real. */
class FarmacaoDeviceTest {
    private fun novoDb() = Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext, FabricaDb::class.java).build()
    private fun candidato(id: String, loja: String = "700001", tipo: TipoFarmacao = TipoFarmacao.COZINHA) = CandidatoFarmacao(
        Produto(origem = "https://shopee.com.br/product/$loja/$id", urlCanonica = "https://shopee.com.br/product/$loja/$id",
            lojaId = loja, itemId = id, titulo = "Panela de inox", imagens = "[]"), tipo, 80.0, "Evidência de teste")

    @Test fun apenasSepararNuncaAutorizaVideoENaoDuplicaEmOutraSessao() = runBlocking {
        val db = novoDb()
        try {
            val cfg = ConfigFarmacao(gerarVideos = false)
            val item = db.receberFarmacao(1, candidato("1"), cfg, 1)!!
            assertEquals(Estado.AGUARDANDO_INICIO.name, item.estado)
            assertEquals(1L, item.farmacaoSessao)
            assertEquals("COZINHA", item.farmacaoTipo)
            assertNull(FilaLocal.reservarProxima(db))
            assertNull(db.receberFarmacao(2, candidato("1"), cfg, 2))
            assertEquals(1, db.dao().todasPostagens().size)
            db.dao().autorizarInicio(item.id, 3)
            assertTrue(db.dao().postagem(item.id)!!.farmacaoManual)
            assertEquals(item.id, FilaLocal.reservarProxima(db))
        } finally { db.close() }
    }
    @Test fun historicoDeDiversidadeUsaSomenteProdutosDaSessaoAtual() = runBlocking {
        val db = novoDb()
        try {
            db.receberFarmacao(1, candidato("1"), ConfigFarmacao(), 1)
            db.receberFarmacao(1, candidato("2"), ConfigFarmacao(), 1)
            db.receberFarmacao(2, candidato("3"), ConfigFarmacao(), 1)
            assertEquals(listOf("1", "2"), db.dao().produtosFarmacao(1).map { it.itemId })
            assertEquals(listOf("3"), db.dao().produtosFarmacao(2).map { it.itemId })
            assertTrue(db.dao().produtosFarmacao(99).isEmpty())
        } finally { db.close() }
    }
    @Test fun producaoVaiParaLojaEApenasVideoProntoVaiParaPostagem() = runBlocking {
        val db = novoDb()
        try {
            val dao = db.dao()
            val item = db.receberFarmacao(1, candidato("1"), ConfigFarmacao(gerarVideos = true), 1)!!
            assertEquals(Estado.PENDENTE.name, item.estado)
            assertTrue(AgrupamentoFila.agruparPainel(dao.todasPostagens(), dao.todosProdutos().associateBy { it.id }).single().filaProducao)
            assertEquals(item.id, FilaLocal.reservarProxima(db))
            dao.salvarVideo(item.id, "content://video/farmacao", "hash-farmacao", "roteiro", "legenda", null, 2)
            val secao = AgrupamentoFila.agruparPainel(dao.todasPostagens(), dao.todosProdutos().associateBy { it.id }).single()
            assertFalse(secao.filaProducao); assertEquals(GrupoFila.ATENCAO, secao.grupo)
            assertNull(dao.postagem(item.id)!!.horario); assertNull(dao.postagem(item.id)!!.aprovadaEm)
        } finally { db.close() }
    }
    @Test fun quotaGlobalEPorTipoSaoAtomicasMesmoComInsercoesConcorrentes() = runBlocking {
        val db = novoDb()
        try {
            val cfg = ConfigFarmacao(maxProdutos = 2, porTipo = mapOf("COZINHA" to 1, "MODA" to 1))
            val resultados = coroutineScope { (1..8).map { i -> async {
                db.receberFarmacao(1, candidato("$i", tipo = if (i <= 4) TipoFarmacao.COZINHA else TipoFarmacao.MODA), cfg, i.toLong())
            } }.map { it.await() } }
            assertEquals(2, resultados.filterNotNull().size)
            assertEquals(mapOf("COZINHA" to 1, "MODA" to 1), db.dao().itensFarmacao(1).groupingBy { it.farmacaoTipo }.eachCount())
            assertEquals(2, db.dao().todosProdutos().size)
        } finally { db.close() }
    }
    @Test fun paradaPreservaEtapaRemotaELiberaExecutorParaOutraFila() = runBlocking {
        val db = novoDb()
        try {
            val dao = db.dao(); val cfg = ConfigFarmacao(gerarVideos = true)
            val a = db.receberFarmacao(1, candidato("1"), cfg, 1)!!
            val b = db.receberFarmacao(1, candidato("2"), cfg, 1)!!
            val outro = db.receberFarmacao(2, candidato("3", "700002"), cfg, 1)!!
            assertEquals(a.id, FilaLocal.reservarProxima(db))
            dao.aguardarFlow(a.id, "roteiro", "legenda", "{}", 2)
            assertEquals(2, dao.pausarFarmacao(1, 3))
            assertEquals(Estado.AGUARDANDO_FLOW.name, dao.postagem(a.id)!!.estado)
            assertTrue(dao.postagem(a.id)!!.farmacaoPausada)
            assertEquals(outro.id, FilaLocal.reservarProxima(db))
            assertFalse(dao.postagem(outro.id)!!.farmacaoPausada)
            assertEquals(0, dao.iniciarPreparacao(b.id, 4))
            dao.mudarEstado(outro.id, Estado.PREPARANDO.name, Estado.ERRO.name, "teste", 5)
            assertEquals(2, dao.retomarFarmacao(1, 6))
            assertEquals(a.id, dao.producaoAtual()!!.id)
            assertNull(FilaLocal.reservarProxima(db))
        } finally { db.close() }
    }
    @Test fun videosConcluidosEItensManuaisNaoSaoPausadosPeloModo() = runBlocking {
        val db = novoDb()
        try {
            val dao = db.dao(); val cfg = ConfigFarmacao(gerarVideos = true)
            val pronto = db.receberFarmacao(1, candidato("1"), cfg, 1)!!
            FilaLocal.reservarProxima(db)
            dao.salvarVideo(pronto.id, "content://video/1", "hash", "rot", "leg", null, 2)
            val manual = db.receberFarmacao(1, candidato("2"), cfg.copy(gerarVideos = false), 2)!!
            dao.autorizarInicio(manual.id, 3)
            assertEquals(0, dao.pausarFarmacao(1, 4))
            assertFalse(dao.postagem(pronto.id)!!.farmacaoPausada)
            assertFalse(dao.postagem(manual.id)!!.farmacaoPausada)
            assertEquals(manual.id, FilaLocal.reservarProxima(db))
        } finally { db.close() }
    }
    @Test fun resultadoAtrasadoAposParadaNaoInsereNadaNemConsomeQuota() = runBlocking {
        val db = novoDb()
        try {
            var verificacoes = 0
            try {
                db.receberFarmacao(1, candidato("1"), ConfigFarmacao(), 1) {
                    verificacoes++
                    if (verificacoes == 2) error("Limite atingido durante a consulta")
                }
                fail("Resultado atrasado deveria ser recusado")
            } catch (_: IllegalStateException) { }
            assertTrue(db.dao().todosProdutos().isEmpty())
            assertTrue(db.dao().itensFarmacao(1).isEmpty())
        } finally { db.close() }
    }
    @Test fun workerAtrasadoNaoConcluiProducaoPausada() = runBlocking {
        val db = novoDb()
        try {
            val dao = db.dao()
            val item = db.receberFarmacao(1, candidato("1"), ConfigFarmacao(gerarVideos = true), 1)!!
            FilaLocal.reservarProxima(db)
            dao.pausarFarmacao(1, 2)
            assertEquals(0, dao.salvarVideo(item.id, "content://atrasado", "sha", "rot", "leg", null, 3))
            assertEquals(0, dao.aguardarFlow(item.id, "rot", "leg", "{}", 3))
            assertTrue(dao.postagem(item.id)!!.farmacaoPausada)
            assertNull(dao.postagem(item.id)!!.videoUri)
            assertEquals(1, dao.liberarItemFarmacao(item.id, 4))
            assertTrue(dao.postagem(item.id)!!.farmacaoManual)
        } finally { db.close() }
    }
}
