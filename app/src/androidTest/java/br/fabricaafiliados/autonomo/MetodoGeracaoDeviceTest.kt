package br.fabricaafiliados.autonomo

import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class MetodoGeracaoDeviceTest {
    @Test fun refazerPreservaFotosEscolheMetodoESomenteAposConferenciaVoltaAProduzir() = runBlocking {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(base, FabricaDb::class.java).build()
        val pasta = File(base.cacheDir, "metodo-${System.nanoTime()}").apply { mkdirs() }
        val c = object : ContextWrapper(base) { override fun getFilesDir() = pasta }
        try {
            val dao = db.dao()
            val item = db.receber("https://shopee.com.br/product/10/20", "Produto teste")
            dao.iniciarPreparacao(item.id, 1)
            dao.salvarVideo(item.id, "content://teste/antigo", "hash", "roteiro", "legenda", "{}", 2)
            val fotos = FotosBase.Conjunto(listOf("foto1", "foto2"), listOf("foto2", "foto1")).toJson()
            assertEquals(1, dao.refazerVideo(item.id, "gemini", fotos, 3))
            val novo = dao.postagem(item.id)!!
            assertEquals(Estado.PENDENTE.name, novo.estado)
            assertEquals("gemini", novo.metodoGeracao)
            assertEquals(fotos, novo.fotosBase)
            assertNull(novo.aprovadaEm); assertNull(novo.horario); assertNull(novo.videoUri)
            assertEquals(0, dao.refazerVideo(item.id, "local", fotos, 4))
            dao.iniciarPreparacao(item.id, 5)
            dao.aguardarFlow(item.id, "roteiro", "legenda", fotos, 6)
            val pacote = FlowRepositorio.preparar(c, item.id, "Produto teste", ConteudoUgc("roteiro", "legenda", "referência"),
                motor = "gemini", ordem = listOf("gemini"))
            FlowAutoStore.iniciar(c, pacote)
            assertNull(OrdemGeracao.alternar(c, dao, pacote, "cota esgotada"))
            assertEquals(pacote, OrdemGeracao.sincronizarComPreferencia(c, dao, item.id))
            assertEquals(pacote, FlowRepositorio.carregar(c, item.id))
        } finally { db.close(); pasta.deleteRecursively() }
    }
}
