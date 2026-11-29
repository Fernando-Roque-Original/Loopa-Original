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

/** Fluxo completo de revisão em disco temporário e Room em memória, sem pedir vídeos reais. */
@RunWith(AndroidJUnit4::class)
class RevisaoVisualDeviceTest {
    @Test fun primeiraReprovacaoReenviaPromptCorrigidoESegundaSegueParaLocal() = runBlocking {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(base.cacheDir, "revisao-${System.nanoTime()}").apply { mkdirs() }
        val preferencias = mutableSetOf<String>()
        val c = object : ContextWrapper(base) {
            override fun getFilesDir() = dir
            override fun getSharedPreferences(name: String, mode: Int) =
                base.getSharedPreferences("${dir.name}-$name".also(preferencias::add), mode)
        }
        val db = Room.inMemoryDatabaseBuilder(base, FabricaDb::class.java).build()
        try {
            val dao = db.dao()
            val item = db.receber("https://shopee.com.br/product/904/1", "Vestido")
            dao.iniciarPreparacao(item.id, 1)
            dao.aguardarFlow(item.id, "roteiro", "legenda", "{}", 2)
            Configuracoes.definirNivelCriatividade(c, NivelCriatividade.EQUILIBRADO)
            val inicial = FlowRepositorio.preparar(c, item.id, "Vestido", ConteudoUgc("roteiro", "legenda", "POV"),
                "gemini", listOf("gemini", "local", "flow"))
            Configuracoes.definirNivelCriatividade(c, NivelCriatividade.FIEL)
            fun concluir(pacote: PacoteFlow) {
                FlowAutoStore.iniciar(c, pacote)
                FlowAutoStore.alterar(c, pacote.id, pacote.versao) { sessao ->
                    val cena = sessao.cenas.single().armarEnvio(10).observarEnvio(11)
                        .observarResultado("resultado").armarDownload(12, emptySet())
                        .observarDownload("content://media/external/video/media/999", 999)
                        .concluir("a".repeat(64))
                    sessao.atualizar(cena)
                }
            }
            concluir(inicial)
            FlowRepositorio.clipe(c, item.id, 0).writeText("clipe-primeiro")
            dao.mudarEstado(item.id, Estado.AGUARDANDO_FLOW.name, Estado.MONTANDO_FLOW.name, null, 3)
            val motivo = "Faltou a amarração nas costas."
            val segunda = RevisaoVisual.encaminhar(c, db, inicial, ParecerVideoProduto(false, motivo))
            assertEquals("gemini", segunda.motor)
            assertEquals(NivelCriatividade.EQUILIBRADO, segunda.nivelCriatividade)
            assertTrue(segunda.prompts.single().contains("camera motion"))
            assertFalse(segunda.prompts.single().contains("NO CLOSE-UPS OF ANY KIND"))
            assertTrue(segunda.versao > inicial.versao)
            assertEquals(listOf(motivo), segunda.correcoesVisuais)
            assertTrue(segunda.prompts.single().contains(motivo))
            assertFalse(FlowRepositorio.clipe(c, item.id, 0).exists())
            assertEquals("clipe-primeiro", File(dir, "flow/${item.id}/historico-${inicial.versao}/cena-1.mp4").readText())
            assertEquals(FaseCenaFlow.PREPARAR, FlowAutoStore.obter(c, item.id)!!.cenas.single().fase)
            assertEquals(Estado.AGUARDANDO_FLOW.name, dao.postagem(item.id)!!.estado)
            assertEquals(segunda, FlowRepositorio.carregar(c, item.id)) // contador sobrevive à leitura
            assertNull(FilaLocal.reservarProxima(db)) // a fila não avança entre as tentativas
            concluir(segunda)
            dao.mudarEstado(item.id, Estado.AGUARDANDO_FLOW.name, Estado.MONTANDO_FLOW.name, null, 4)
            val local = RevisaoVisual.encaminhar(c, db, segunda, ParecerVideoProduto(false, "Modelo ainda diferente."))
            assertEquals("local", local.motor)
            assertEquals(NivelCriatividade.EQUILIBRADO, local.nivelCriatividade)
            assertEquals(2, local.correcoesVisuais.size)
            assertEquals(local, FlowRepositorio.carregar(c, item.id))
            assertEquals(Estado.AGUARDANDO_FLOW.name, dao.postagem(item.id)!!.estado)
            assertNull(dao.postagem(item.id)!!.aprovadaEm)
        } finally {
            db.close()
            dir.deleteRecursively()
            preferencias.forEach(base::deleteSharedPreferences)
        }
    }
}
