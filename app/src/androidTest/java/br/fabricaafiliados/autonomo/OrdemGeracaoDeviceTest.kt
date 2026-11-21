package br.fabricaafiliados.autonomo

import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class OrdemGeracaoDeviceTest {
    @Test fun segueOrdemPreservaHistoricoEBloqueiaTrocaDeEnvioIncerto() = runBlocking {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(base.cacheDir, "ordem-${System.nanoTime()}").apply { mkdirs() }
        val pref = "teste-${dir.name}"
        val c = object : ContextWrapper(base) {
            override fun getFilesDir() = dir
            override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences(pref, mode)
        }
        val db = Room.inMemoryDatabaseBuilder(base, FabricaDb::class.java).build()
        try {
            val ordem = listOf("gemini", "flow", "local")
            FlowRepositorio.salvarOrdem(c, ordem)
            assertEquals(ordem, FlowRepositorio.ordem(c))
            val item = db.receber("https://shopee.com.br/product/77/88", "Capa para celular")
            val dao = db.dao()
            assertEquals(1, dao.iniciarPreparacao(item.id, 1))
            assertEquals(1, dao.aguardarFlow(item.id, "roteiro", "legenda", "{}", 2))
            val primeiro = FlowRepositorio.preparar(c, item.id, "Capa", ConteudoUgc("roteiro", "legenda", "Hands using the product"))
            FlowAutoStore.iniciar(c, primeiro)
            val segundo = OrdemGeracao.alternar(c, dao, primeiro, "cota indisponível")!!
            assertEquals("flow", segundo.motor)
            assertEquals(2, segundo.prompts.size)
            assertEquals(1, segundo.indisponiveis.size)
            assertTrue(File(dir, "flow/${item.id}/historico-${primeiro.versao}/pacote.json").isFile)
            FlowAutoStore.alterar(c, item.id, segundo.versao) { it.atualizar(it.cenas[0].armarEnvio(5)) }
            assertNull(OrdemGeracao.alternar(c, dao, segundo, "timeout"))
            assertEquals(segundo, FlowRepositorio.carregar(c, item.id))
            FlowAutoStore.alterar(c, item.id, segundo.versao) { it.atualizar(it.cenas[0].confirmarFalha("Falhou com reembolso", 6)) }
            val terceiro = OrdemGeracao.alternar(c, dao, segundo, "falha confirmada")!!
            assertEquals("local", terceiro.motor)
            assertEquals(2, terceiro.indisponiveis.size)
            assertNull(OrdemGeracao.alternar(c, dao, terceiro, "sem próxima opção"))
            assertEquals(Estado.AGUARDANDO_FLOW.name, dao.postagem(item.id)!!.estado)
        } finally { db.close(); dir.deleteRecursively(); base.deleteSharedPreferences(pref) }
    }

    @Test fun sincronizarComPreferenciaTrocaItemNaFilaDeGeminiParaFlow() = runBlocking {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(base.cacheDir, "ordem-sync-${System.nanoTime()}").apply { mkdirs() }
        val pref = "teste-${dir.name}"
        val c = object : ContextWrapper(base) {
            override fun getFilesDir() = dir
            override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences(pref, mode)
        }
        val db = Room.inMemoryDatabaseBuilder(base, FabricaDb::class.java).build()
        try {
            FlowRepositorio.salvarOrdem(c, listOf("gemini", "flow", "local"))
            val item = db.receber("https://shopee.com.br/product/77/99", "Produto fila")
            val dao = db.dao()
            assertEquals(1, dao.iniciarPreparacao(item.id, 1))
            assertEquals(1, dao.aguardarFlow(item.id, "roteiro", "legenda", "{}", 2))
            val inicial = FlowRepositorio.preparar(c, item.id, "Produto fila", ConteudoUgc("roteiro", "legenda", "Hands demonstrating"))
            FlowAutoStore.iniciar(c, inicial)
            assertEquals("gemini", inicial.motor)

            // Operador muda a preferência para Flow primeiro
            FlowRepositorio.salvarOrdem(c, listOf("flow", "local", "gemini"))
            val sincronizado = OrdemGeracao.sincronizarComPreferencia(c, dao, item.id, forcarMotor = "flow", permitirComErro = true)!!
            assertEquals("flow", sincronizado.motor)
            assertEquals(2, sincronizado.prompts.size)
            assertEquals("flow", FlowRepositorio.carregar(c, item.id)!!.motor)
            assertEquals(sincronizado.versao, FlowAutoStore.obter(c, item.id)!!.versaoPacote)
        } finally { db.close(); dir.deleteRecursively(); base.deleteSharedPreferences(pref) }
    }
}
