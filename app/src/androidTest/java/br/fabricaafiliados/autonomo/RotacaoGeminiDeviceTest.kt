package br.fabricaafiliados.autonomo

import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Exercita reservas, recibos e fallback sem abrir o Gemini nem consumir gerações. */
class RotacaoGeminiDeviceTest {
    @Test fun falhasSemCotaPercorremTodasAsContasAntesDoFlowEPersistemAoRetomar() = runBlocking {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(base.cacheDir, "rotacao-gemini-${System.nanoTime()}").apply { mkdirs() }
        val preferencias = mutableSetOf<String>()
        val c = object : ContextWrapper(base) {
            override fun getFilesDir() = dir
            override fun getSharedPreferences(name: String, mode: Int) =
                base.getSharedPreferences("${dir.name}-$name".also(preferencias::add), mode)
        }
        val db = Room.inMemoryDatabaseBuilder(base, FabricaDb::class.java).build()
        try {
            val contas = listOf("a@example.com", "b@example.com", "c@example.com")
            ContasGemini.salvar(c, contas)
            val dao = db.dao()
            val item = db.receber("https://shopee.com.br/product/900001/1", "Produto de teste")
            dao.iniciarPreparacao(item.id, 1)
            dao.aguardarFlow(item.id, "roteiro", "legenda", "{}", 2)
            Configuracoes.definirNivelCriatividade(c, NivelCriatividade.CRIATIVO)
            var pacote = FlowRepositorio.preparar(c, item.id, "Produto", ConteudoUgc("roteiro", "legenda", "Product"),
                "gemini", listOf("gemini", "flow", "local"))
            Configuracoes.definirNivelCriatividade(c, NivelCriatividade.FIEL)
            for ((indice, conta) in contas.withIndex()) {
                val sessao = FlowAutoStore.iniciar(c, pacote)
                assertEquals(conta, ContasGemini.reservar(c, pacote, true))
                assertEquals(conta, ContasGemini.reservar(c, pacote, true)) // Retomada mantém conta e cursor.
                val versao = pacote.versao
                FlowAutoStore.alterar(c, item.id, versao) { it.atualizar(sessao.cenas.single().armarEnvio(10)) }
                assertNull(GeminiAutomatico.alternarConta(c, dao, pacote)) // Envio incerto.
                FlowAutoStore.alterar(c, item.id, versao) {
                    it.atualizar(it.cenas.single().confirmarFalha("Respondeu sem vídeo", 20))
                }
                val proximo = GeminiAutomatico.alternarConta(c, dao, pacote)
                if (indice < contas.lastIndex) {
                    assertNotNull(proximo)
                    pacote = requireNotNull(FlowRepositorio.carregar(c, item.id))
                    assertEquals(proximo, pacote)
                    assertEquals(contas.take(indice + 1), pacote.contasGeminiTentadas)
                    assertEquals("gemini", pacote.motor)
                    assertEquals(NivelCriatividade.CRIATIVO, pacote.nivelCriatividade)
                    assertTrue(pacote.prompts.single().contains("enthusiastic creator"))
                } else {
                    assertNull(proximo)
                    val fallback = OrdemGeracao.alternar(c, dao, pacote, "Todas as contas falharam")!!
                    assertEquals("flow", fallback.motor)
                    assertEquals(NivelCriatividade.CRIATIVO, fallback.nivelCriatividade)
                    assertEquals(fallback, FlowRepositorio.carregar(c, item.id))
                }
            }
            // O próximo vídeo volta ao início do ciclo; uma seleção malsucedida também avança.
            val outro = pacote.copy(id = item.id + 1, versao = pacote.versao + 10, contasGeminiTentadas = emptyList())
            assertEquals(contas[0], ContasGemini.reservar(c, outro, true))
            assertEquals(contas[1], ContasGemini.disponivel(c))
            // Falha antes do envio permite trocar sem registrar uma cota fictícia.
            pacote = FlowRepositorio.preparar(c, item.id, "Produto", ConteudoUgc("roteiro", "legenda", "Product"), "gemini")
            assertEquals(NivelCriatividade.FIEL, pacote.nivelCriatividade) // Nova produção usa o painel.
            FlowAutoStore.iniciar(c, pacote)
            assertEquals(contas[1], ContasGemini.reservar(c, pacote, true))
            assertNotNull(GeminiAutomatico.alternarConta(c, dao, pacote))
            assertNull(CotaGemini.bloqueadoAte(c))
        } finally {
            db.close()
            dir.deleteRecursively()
            preferencias.forEach(base::deleteSharedPreferences)
        }
    }
}
