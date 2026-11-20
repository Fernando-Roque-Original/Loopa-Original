package br.fabricaafiliados.autonomo

import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import kotlinx.coroutines.runBlocking

@RunWith(AndroidJUnit4::class)
class FlowAutoStoreDeviceTest {
    @Test fun novaTentativaAutorizadaPreservaHistoricoAoReabrir() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(base.cacheDir, "teste-flow-retry-${System.nanoTime()}").apply { mkdirs() }
        val c = object : ContextWrapper(base) { override fun getFilesDir() = dir }
        val pacote = PacoteFlow(1, 123, listOf("a", "b"))
        try {
            FlowAutoStore.iniciar(c, pacote)
            fun alterar(f: (CenaFlowAuto) -> CenaFlowAuto) = FlowAutoStore.alterar(c, 1, 123) { s -> s.atualizar(f(s.cenas[0])) }
            alterar { it.armarEnvio(1).confirmarFalha("falha 1", 2) }
            alterar { it.repetirFalhaConfirmada() }
            alterar { it.armarEnvio(3).confirmarFalha("falha 2", 4) }
            alterar { it.novaTentativaAutorizada() }
            val cena = FlowAutoStore.obter(c, 1)!!.cenas[0]
            assertTrue(cena.projeto.endsWith("-T3"))
            assertEquals(2, cena.falhas.size)
        } finally { dir.deleteRecursively() }
    }
    @Test fun cancelamentoIsoladoImpedeSalvarCallback() = runBlocking {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(base.cacheDir, "teste-flow-cancelamento-${System.nanoTime()}").apply { mkdirs() }
        val c = object : ContextWrapper(base) { override fun getFilesDir() = dir }
        val db = Room.inMemoryDatabaseBuilder(base, FabricaDb::class.java).build(); val dao = db.dao()
        val item = db.receber("https://shopee.com.br/product/999/${System.nanoTime()}", "Teste isolado de cancelamento Flow")
        try {
            assertEquals(1, dao.iniciarPreparacao(item.id, 1))
            assertEquals(1, dao.aguardarFlow(item.id, "roteiro", "legenda", "{}", 2))
            val p = PacoteFlow(item.id, 123, listOf("a", "b"))
            FlowAutoStore.iniciar(c, p)
            FlowAutoStore.alterar(c, item.id, 123) { it.atualizar(it.cenas[0].armarEnvio(10)) }
            assertEquals(1, dao.removerDaFila(item.id, System.currentTimeMillis()))
            FlowAutoStore.cancelar(c, item.id)
            assertEquals(Estado.CANCELADO.name, dao.postagem(item.id)!!.estado)
            assertTrue(FlowAutoStore.obter(c, item.id)!!.cancelada)
            assertThrows(IllegalStateException::class.java) { FlowAutoStore.alterar(c, item.id, 123) { it } }
            assertEquals(0, dao.salvarMontagemFlow(item.id, "content://teste", "hash", 20))
            assertEquals(0, dao.agendar(item.id, 30, 20))
        } finally {
            db.close()
            dir.deleteRecursively()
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
