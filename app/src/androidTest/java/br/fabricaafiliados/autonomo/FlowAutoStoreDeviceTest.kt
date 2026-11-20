package br.fabricaafiliados.autonomo

import android.content.ContextWrapper
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlinx.coroutines.runBlocking

@RunWith(AndroidJUnit4::class)
class FlowAutoStoreDeviceTest {
    @Test fun lixeiraRealCancelaSessaoEImpedeSalvarCallback() = runBlocking {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val db = FabricaDb.obter(c); val dao = db.dao()
        val item = db.receber("https://shopee.com.br/product/999/${System.nanoTime()}", "Teste isolado de cancelamento Flow")
        try {
            assertEquals(1, dao.iniciarPreparacao(item.id, 1))
            assertEquals(1, dao.aguardarFlow(item.id, "roteiro", "legenda", "{}", 2))
            val p = PacoteFlow(item.id, 123, listOf("a", "b"))
            FlowAutoStore.iniciar(c, p)
            FlowAutoStore.alterar(c, item.id, 123) { it.atualizar(it.cenas[0].armarEnvio(10)) }
            assertTrue(FilaLocal.remover(c, item.id))
            assertEquals(Estado.CANCELADO.name, dao.postagem(item.id)!!.estado)
            assertTrue(FlowAutoStore.obter(c, item.id)!!.cancelada)
            assertThrows(IllegalStateException::class.java) { FlowAutoStore.alterar(c, item.id, 123) { it } }
            assertEquals(0, dao.salvarMontagemFlow(item.id, "content://teste", "hash", 20))
            assertEquals(0, dao.agendar(item.id, 30, 20))
        } finally {
            FlowRepositorio.limpar(c, item.id)
            db.openHelper.writableDatabase.execSQL("DELETE FROM PostagemAgendada WHERE id=?", arrayOf(item.id))
            db.openHelper.writableDatabase.execSQL("DELETE FROM Produto WHERE id=?", arrayOf(item.produtoId))
        }
    }
    @Test fun intencaoSobreviveReaberturaECancelamentoImpedeCallbackAtrasado() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(base.cacheDir, "teste-flow-store-${System.nanoTime()}").apply { mkdirs() }
        val c = object : ContextWrapper(base) { override fun getFilesDir() = dir }
        val p = PacoteFlow(1, 123, listOf("a", "b"))
        try {
            FlowAutoStore.iniciar(c, p)
            FlowAutoStore.alterar(c, 1, 123) { it.atualizar(it.cenas[0].armarEnvio(100)) }
            assertEquals(AcaoCenaFlow.OBSERVAR_GERACAO, FlowAutoStore.iniciar(c, p).proximaCena!!.proximaAcao)
            FlowAutoStore.cancelar(c, 1)
            assertTrue(FlowAutoStore.obter(c, 1)!!.cancelada)
            assertThrows(IllegalStateException::class.java) {
                FlowAutoStore.alterar(c, 1, 123) { it.copy(cancelada = false) }
            }
            assertTrue(FlowAutoStore.iniciar(c, p).cancelada)
            assertFalse(FlowAutoStore.iniciar(c, p.copy(versao = 124)).cancelada)
            assertTrue(File(dir, "flow/1/sessao-auto-123.json").isFile)
        } finally { dir.deleteRecursively() }
    }
    @Test fun registroCorrompidoNaoAutorizaNovaGeracao() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(base.cacheDir, "teste-flow-invalido-${System.nanoTime()}").apply { mkdirs() }
        val c = object : ContextWrapper(base) { override fun getFilesDir() = dir }
        try {
            FlowAutoStore.iniciar(c, PacoteFlow(1, 123, listOf("a", "b")))
            val f = File(dir, "flow/1/sessao-auto.json")
            f.writeText(f.readText().replace("\"PREPARAR\"", "\"ENVIO_ARMADO\""))
            assertThrows(IllegalStateException::class.java) { FlowAutoStore.iniciar(c, PacoteFlow(1, 123, listOf("a", "b"))) }
        } finally { dir.deleteRecursively() }
    }
}
