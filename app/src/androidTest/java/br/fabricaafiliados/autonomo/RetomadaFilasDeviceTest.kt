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

    @Test fun comecarSelecionadasIniciaEsperaFalhadosEPausadosIndependenteDaFarmacao() = runBlocking {
        val db = db()
        try {
            val dao = db.dao()
            val esperaManual = db.receber("https://shopee.com.br/product/74001/1", aguardarInicio = true)
            val erroManual = db.receber("https://shopee.com.br/product/74001/2", aguardarInicio = true)
            dao.mudarEstado(erroManual.id, erroManual.estado, Estado.ERRO.name, "HTTP 429", 1)

            val pFarm = dao.inserirProduto(Produto(origem = "https://shopee.com.br/product/74001/3", lojaId = "74001", itemId = "3"))
            val erroFarm = dao.inserirPostagem(PostagemAgendada(produtoId = pFarm, estado = Estado.ERRO.name, farmacaoSessao = 50))
            val pPausado = dao.inserirProduto(Produto(origem = "https://shopee.com.br/product/74001/4", lojaId = "74001", itemId = "4"))
            val pausadoFarm = dao.inserirPostagem(PostagemAgendada(produtoId = pPausado, estado = Estado.PREPARANDO.name, farmacaoSessao = 50, farmacaoPausada = true))
            val pPend = dao.inserirProduto(Produto(origem = "https://shopee.com.br/product/74001/5", lojaId = "74001", itemId = "5"))
            val pendenteFarm = dao.inserirPostagem(PostagemAgendada(produtoId = pPend, estado = Estado.PENDENTE.name, farmacaoSessao = 50, farmacaoManual = false))

            val todosIds = listOf(esperaManual.id, erroManual.id, erroFarm, pausadoFarm, pendenteFarm)
            assertTrue(todosIds.all { FilaLocal.podeIniciarNaFila(dao.postagem(it)!!) })

            // É a operação padrão de todos os botões Começar, sem flag de retomada.
            assertEquals(5, FilaLocal.autorizarSelecionadas(db, todosIds))
            assertEquals(0, FilaLocal.autorizarSelecionadas(db, todosIds))
            for (id in todosIds) {
                val p = dao.postagem(id)!!
                assertEquals(Estado.PENDENTE.name, p.estado)
                assertTrue(p.farmacaoManual)
                assertFalse(p.farmacaoPausada)
            }
        } finally { db.close() }
    }

    @Test fun inicioPadraoPreservaPedidosRemotosEIgnoraVideosConcluidos() = runBlocking {
        val db = db()
        try {
            val dao = db.dao()
            val pausados = listOf(Estado.PREPARANDO, Estado.AGUARDANDO_FLOW,
                Estado.MONTANDO_FLOW, Estado.IMPORTANDO_VIDEO).mapIndexed { i, estado ->
                val produto = dao.inserirProduto(Produto(origem = "https://shopee.com.br/product/76001/$i"))
                dao.inserirPostagem(PostagemAgendada(produtoId = produto, estado = estado.name,
                    farmacaoSessao = 70, farmacaoPausada = true, roteiro = "Roteiro já aprovado",
                    fotosBase = "referências preservadas", legenda = "Legenda preservada"))
            }
            val concluidos = listOf(Estado.PRONTO, Estado.PUBLICADO, Estado.ERRO).mapIndexed { i, estado ->
                val produto = dao.inserirProduto(Produto(origem = "https://shopee.com.br/product/76002/$i"))
                dao.inserirPostagem(PostagemAgendada(produtoId = produto, estado = estado.name,
                    videoUri = "content://media/external_primary/video/media/99", videoSha256 = "hash-preservado"))
            }
            val antes = concluidos.map { dao.postagem(it) }
            val resultados = coroutineScope {
                listOf(async { FilaLocal.autorizarSelecionadas(db, pausados + concluidos) },
                    async { FilaLocal.autorizarSelecionadas(db, pausados + concluidos) }).map { it.await() }
            }
            assertEquals(4, resultados.sum())
            for (id in pausados) {
                val item = dao.postagem(id)!!
                assertEquals(Estado.PENDENTE.name, item.estado)
                assertTrue(item.retomarPacote)
                assertTrue(item.farmacaoManual)
                assertFalse(item.farmacaoPausada)
                assertEquals("Roteiro já aprovado", item.roteiro)
                assertEquals("referências preservadas", item.fotosBase)
                assertEquals("Legenda preservada", item.legenda)
            }
            assertEquals(antes, concluidos.map { dao.postagem(it) })
            assertEquals(pausados.first(), FilaLocal.reservarProxima(db))
            assertNull(FilaLocal.reservarProxima(db))
        } finally { db.close() }
    }

    @Test fun pararFarmacaoEnviaPoolEPendentesParaEsperaProntosParaPreparar() = runBlocking {
        val db = db()
        try {
            val dao = db.dao()
            val cfg = ConfigFarmacao(gerarVideos = true, maxProdutos = 3)
            fun cand(itemId: String) = CandidatoFarmacao(
                Produto(
                    origem = "https://shopee.com.br/product/75001/$itemId",
                    urlCanonica = "https://shopee.com.br/product/75001/$itemId",
                    lojaId = "75001", itemId = itemId, titulo = "Panela inox $itemId", imagens = "[]",
                ),
                TipoFarmacao.COZINHA, 85.0, "Teste",
            )
            val jaNaFila = db.receberFarmacao(99L, cand("1"), cfg, 1)!!
            assertEquals(Estado.PENDENTE.name, jaNaFila.estado)
            assertFalse(jaNaFila.farmacaoManual)

            val salvos = db.salvarSeparadosFarmacaoParaPreparo(99L, listOf(cand("1"), cand("2"), cand("3"), cand("4")), cfg, 2)
            assertEquals(2, salvos) // respeita maxProdutos=3 (1 já estava + 2 do pool; item 4 fica fora)
            val liberados = dao.liberarPendentesFarmacaoParaEspera(99L, 3)
            assertEquals(1, liberados)

            val itens = dao.itensFarmacao(99L)
            assertEquals(3, itens.size)
            assertTrue(itens.all { it.estado == Estado.AGUARDANDO_INICIO.name && it.farmacaoManual && !it.farmacaoPausada })
        } finally { db.close() }
    }

    @Test fun ordemEscolhidaRespeitaSequenciaENaoEhFuradaPorSemOrdem() = runBlocking {
        val db = db()
        try {
            val dao = db.dao()
            val a = db.receber("https://shopee.com.br/product/77001/1", aguardarInicio = true)
            val b = db.receber("https://shopee.com.br/product/77001/2", aguardarInicio = true)
            val c = db.receber("https://shopee.com.br/product/77001/3", aguardarInicio = true)
            val pSemOrdem = dao.inserirProduto(Produto(origem = "https://shopee.com.br/product/77001/4", comissaoValor = 99.0))
            val semOrdem = dao.inserirPostagem(PostagemAgendada(produtoId = pSemOrdem, estado = Estado.PENDENTE.name))

            assertEquals(3, FilaLocal.autorizarSelecionadas(db, listOf(c.id, a.id, b.id)))
            assertNull(dao.postagem(semOrdem)!!.ordemFila)

            // Ordem escolhida (c -> a -> b) vence tanto no modo padrão quanto por comissão, sem ser furada por NULL.
            assertEquals(c.id, dao.proximaProducaoPorComissao()!!.id)
            assertEquals(c.id, FilaLocal.reservarProxima(db, priorizarComissao = false))
            dao.mudarEstado(c.id, Estado.PREPARANDO.name, Estado.PUBLICADO.name, null, 10)

            assertEquals(a.id, FilaLocal.reservarProxima(db, priorizarComissao = true))
            dao.mudarEstado(a.id, Estado.PREPARANDO.name, Estado.PUBLICADO.name, null, 11)

            assertEquals(b.id, FilaLocal.reservarProxima(db, priorizarComissao = false))
            dao.mudarEstado(b.id, Estado.PREPARANDO.name, Estado.PUBLICADO.name, null, 12)

            assertEquals(semOrdem, FilaLocal.reservarProxima(db, priorizarComissao = true))

            // Ao receber novamente, ordemFila antiga é limpa.
            assertEquals(1, dao.receberNovamente(c.id, 13, Estado.AGUARDANDO_INICIO.name))
            assertNull(dao.postagem(c.id)!!.ordemFila)
        } finally { db.close() }
    }
}
