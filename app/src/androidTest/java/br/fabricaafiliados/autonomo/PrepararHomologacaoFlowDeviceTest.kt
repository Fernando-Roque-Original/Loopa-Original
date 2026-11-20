package br.fabricaafiliados.autonomo

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.room.withTransaction
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.json.JSONObject
import java.io.File

/** OPT-IN: cria uma cópia isolada de um anúncio real para a UI gerar usando créditos existentes.
 * Não roda na suíte normal, não aprova e não publica. A prova final é o registro PRONTO + sessão.
 */
@RunWith(AndroidJUnit4::class)
class PrepararHomologacaoFlowDeviceTest {
    @Test fun cancelarPreparacaoIncompleta() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("cancelarPreparacao") != null)
        val id = requireNotNull(args.getString("cancelarPreparacao")?.toLongOrNull())
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val dao = FabricaDb.obter(c).dao()
        val item = requireNotNull(dao.postagem(id))
        check(dao.produto(item.produtoId)!!.origem.startsWith("teste-flow-real://"))
        check(item.estado == Estado.PENDENTE.name && FlowAutoStore.obter(c, id) == null)
        assertTrue(FilaLocal.remover(c, id))
    }

    @Test fun removerSomenteCopiaHomologada() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("limparHomologacaoFlow") == "true")
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val registro = JSONObject(File(c.filesDir, "homologacao-flow.json").readText())
        val id = registro.getLong("id")
        val dao = FabricaDb.obter(c).dao()
        val item = requireNotNull(dao.postagem(id))
        val produto = requireNotNull(dao.produto(item.produtoId))
        check(produto.origem.startsWith("teste-flow-real://"))
        assertEquals(Estado.PRONTO.name, item.estado)
        assertNull(item.aprovadaEm); assertNull(item.horario)
        assertTrue(FlowAutoStore.obter(c, id)!!.concluida)
        assertTrue(FilaLocal.remover(c, id))
        assertEquals(Estado.CANCELADO.name, dao.postagem(id)!!.estado)
        assertTrue(FlowAutoStore.obter(c, id)!!.cancelada)
        assertTrue(dao.fila().first().none { it.id == id })
        c.contentResolver.openAssetFileDescriptor(android.net.Uri.parse(item.videoUri), "r").use { assertNotNull(it) }
        println("FLOW_REAL_REMOVIDO id=$id; vídeo exportado preservado")
    }
    @Test fun prepararCopiaIsoladaParaCicloReal() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("permitirGeracaoReal") == "true")
        val fonteId = args.getString("fonteFlow")?.toLongOrNull() ?: error("Informe fonteFlow.")
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val db = FabricaDb.obter(c); val dao = db.dao()
        val fonte = requireNotNull(dao.postagem(fonteId))
        val produto = requireNotNull(dao.produto(fonte.produtoId))
        val fotos = FotosBase.Conjunto.de(fonte.fotosBase).usadas
        check(fotos.isNotEmpty() && fotos.all { File(it).isFile })
        val motor = args.getString("motorHomologacao") ?: "flow"
        require(motor in setOf("flow", "gemini"))
        val conteudo = ConteudoUgc(requireNotNull(fonte.roteiro), requireNotNull(fonte.legenda), "Referência visual anexada")
        PromptFlow.cenas(produto.titulo.orEmpty(), conteudo.promptVisual, conteudo.roteiro)
        var idCriado: Long? = null
        val preparado = try {
            db.withTransaction {
                val novoProduto = dao.inserirProduto(produto.copy(id = 0,
                    origem = "teste-flow-real://${System.nanoTime()}", lojaId = null, itemId = null,
                    titulo = "[TESTE FLOW] ${produto.titulo}"))
                check(novoProduto > 0)
                val id = dao.inserirPostagem(PostagemAgendada(produtoId = novoProduto))
                check(id > 0)
                idCriado = id
                // A referência é a foto real. Exigir uma linha de um prompt antigo impedia
                // homologar pacotes novos e contrariava a regra de não descrever o produto.
                val pacote = FlowRepositorio.preparar(c, id, produto.titulo.orEmpty(), conteudo,
                    motor = motor, ordem = listOf(motor))
                assertTrue(pacote.automatico)
                assertEquals(1, dao.iniciarPreparacao(id, System.currentTimeMillis()))
                assertEquals(1, dao.aguardarFlow(id, conteudo.roteiro, conteudo.legenda, requireNotNull(fonte.fotosBase), System.currentTimeMillis()))
                assertNull(dao.postagem(id)!!.aprovadaEm)
                assertNull(dao.postagem(id)!!.horario)
                id to pacote
            }
        } catch (e: Exception) {
            idCriado?.let { FlowRepositorio.limpar(c, it) }
            throw e
        }
        val (id, pacote) = preparado
        File(c.filesDir, "homologacao-flow.json").writeText(JSONObject().put("id", id).put("fonte", fonteId).put("versao", pacote.versao).toString())
        println("FLOW_REAL_PREPARADO id=$id fonte=$fonteId versao=${pacote.versao}; aguardando executor nativo")
    }
}
