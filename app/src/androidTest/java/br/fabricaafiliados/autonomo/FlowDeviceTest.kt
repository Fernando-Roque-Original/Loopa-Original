package br.fabricaafiliados.autonomo

import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Usa um produto exclusivo de teste e remove somente seus próprios registros e arquivos. */
@RunWith(AndroidJUnit4::class)
class FlowDeviceTest {
    @Test fun importaDuasCenasMontaVideoEMantemPortaoDeAprovacao() = runBlocking {
        withContext(Dispatchers.IO) {
            val c = InstrumentationRegistry.getInstrumentation().targetContext
            val db = FabricaDb.obter(c); val dao = db.dao()
            val item = db.receber("https://shopee.com.br/product/900000001/${System.currentTimeMillis()}", "Produto de teste Flow")
            val pasta = File(c.cacheDir, "teste-flow-${item.id}").apply { mkdirs() }
            val amostras = mutableListOf<android.net.Uri>()
            try {
                val conteudo = ConteudoUgc("Organize seus itens com praticidade e veja cada detalhe deste produto em uso. Clica no carrinho laranja aqui embaixo", "Produto de teste Flow #casa #organizacao", "Hands using the referenced product")
                val pacote = FlowRepositorio.preparar(c, item.id, "Produto de teste Flow", conteudo, motor = "flow")
                assertEquals(pacote, FlowRepositorio.carregar(c, item.id))
                assertEquals(1, dao.iniciarPreparacao(item.id, 1))
                val foto = File(pasta, "produto.jpg")
                val bmp = android.graphics.Bitmap.createBitmap(320, 320, android.graphics.Bitmap.Config.ARGB_8888)
                bmp.eraseColor(android.graphics.Color.BLUE)
                foto.outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }; bmp.recycle()
                val fotos = FotosBase.Conjunto(listOf(foto.path), listOf(foto.path)).toJson()
                assertEquals(1, dao.aguardarFlow(item.id, conteudo.roteiro, conteudo.legenda, fotos, 2))
                val amostra = File(pasta, "cena.mp4")
                InstrumentationRegistry.getInstrumentation().context.assets.open("flow-cena.mp4").use { entrada -> amostra.outputStream().use { entrada.copyTo(it) } }
                val render = VideoRenderEngine(c)
                val amostraUri = render.exportar(amostra, "FAB-TESTE-FLOW-${item.id}.mp4").also { amostras.add(it) }
                FlowRepositorio.importar(c, pacote, 0, amostraUri)
                assertFalse(FlowRepositorio.completos(c, item.id))
                try { FlowRepositorio.importar(c, pacote, 1, amostraUri); fail("Não deve aceitar o mesmo arquivo nas duas cenas.") }
                catch (e: IllegalStateException) { assertTrue(e.message.orEmpty().contains("outra cena")) }
                val segunda = File(pasta, "cena-2.mp4")
                InstrumentationRegistry.getInstrumentation().context.assets.open("flow-cena-2.mp4").use { entrada -> segunda.outputStream().use { entrada.copyTo(it) } }
                val segundoUri = render.exportar(segunda, "FAB-TESTE-FLOW-${item.id}-2.mp4").also { amostras.add(it) }
                FlowRepositorio.importar(c, pacote, 1, segundoUri)
                assertTrue(FlowRepositorio.completos(c, item.id))
                assertEquals(0, dao.agendar(item.id, 1000, 3))
                assertEquals(1, dao.mudarEstado(item.id, Estado.AGUARDANDO_FLOW.name, Estado.MONTANDO_FLOW.name, null, 4))
                FlowRepositorio.montar(c, item.id)
                val prazo = System.currentTimeMillis() + 120_000
                while (System.currentTimeMillis() < prazo && dao.postagem(item.id)?.estado == Estado.MONTANDO_FLOW.name) delay(300)
                val montado = dao.postagem(item.id)!!
                assertEquals(montado.detalhe, Estado.PRONTO.name, montado.estado)
                val videoUri = android.net.Uri.parse(requireNotNull(montado.videoUri)).also { amostras.add(it) }
                val ex = MediaExtractor()
                try {
                    ex.setDataSource(c, videoUri, null)
                    val formatos = (0 until ex.trackCount).map(ex::getTrackFormat)
                    val v = formatos.first { it.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
                    assertEquals(1080, v.getInteger(MediaFormat.KEY_WIDTH)); assertEquals(1920, v.getInteger(MediaFormat.KEY_HEIGHT))
                    assertTrue(v.getLong(MediaFormat.KEY_DURATION) >= 10_000_000L)
                    assertTrue(formatos.any { it.getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true })
                } finally { ex.release() }
                val final = dao.postagem(item.id)!!
                assertEquals(Estado.PRONTO.name, final.estado)
                assertNull(final.aprovadaEm); assertNull(final.horario)
                assertEquals(0, dao.agendar(item.id, 1000, 6))
                println("FLOW_MONTAGEM_OK uri=$videoUri estado=${final.estado} aprovacao=${final.aprovadaEm}")
            } finally {
                androidx.work.WorkManager.getInstance(c).cancelUniqueWork("montagem-flow-${item.id}").result.get()
                amostras.forEach { c.contentResolver.delete(it, null, null) }
                FlowRepositorio.limpar(c, item.id); pasta.deleteRecursively()
                db.openHelper.writableDatabase.execSQL("DELETE FROM PostagemAgendada WHERE id=?", arrayOf(item.id))
                db.openHelper.writableDatabase.execSQL("DELETE FROM Produto WHERE id=?", arrayOf(item.produtoId))
            }
        }
    }
}
