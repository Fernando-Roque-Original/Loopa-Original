package br.fabricaafiliados.autonomo

import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import androidx.room.withTransaction
import androidx.work.WorkManager
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Uma postagem exclusiva e mídia sintética. Só prepara, sem IA paga nem publicação. */
class MontagemNoturnaDeviceTest {
    @Test fun montagemNoturnaConcluiProntoSemAprovarOuAgendar() = runBlocking {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val db = FabricaDb.obter(c); val dao = db.dao()
        val produtoId = dao.inserirProduto(Produto(origem = "https://shopee.com.br/product/900000097/${System.currentTimeMillis()}", titulo = "Produto sintético noturno"))
        val id = dao.inserirPostagem(PostagemAgendada(produtoId = produtoId, estado = Estado.AGUARDANDO_INICIO.name, metodoGeracao = "local", modoNoturno = true))
        val pasta = File(c.cacheDir, "montagem-noturna-teste-$id").apply { mkdirs() }
        var exportado: Uri? = null
        try {
            check(dao.producoesAtivas() == 0) { "Uma produção real está em andamento; teste não deve disputar a fila." }
            val foto = File(pasta, "foto.jpg")
            val bmp = Bitmap.createBitmap(320, 320, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
            foto.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }; bmp.recycle()
            val conteudo = ConteudoUgc("Organize seus itens com este produto. Clica no carrinho laranja aqui embaixo", "Produto sintético noturno #casa #organizacao", "Use only the reference photo")
            val fotos = FotosBase.Conjunto(listOf(foto.path), listOf(foto.path)).toJson()
            db.withTransaction {
                dao.autorizarInicio(id, 1); dao.iniciarPreparacao(id, 1); dao.aguardarFlow(id, conteudo.roteiro, conteudo.legenda, fotos, 2)
            }
            val pacote = FlowRepositorio.preparar(c, id, "Produto sintético noturno", conteudo, motor = "local", ordem = listOf("local"))
            FlowAutoStore.iniciar(c, pacote)
            FlowAutoStore.alterar(c, id, pacote.versao) { it.copy(ultimoErro = "Montagem de teste iniciada diretamente pelo runner.") }
            FlowRepositorio.montar(c, id)
            val pronto = withTimeout(180_000) {
                var atual = dao.postagem(id)!!
                while (atual.estado in setOf(Estado.AGUARDANDO_FLOW.name, Estado.MONTANDO_FLOW.name)) { delay(500); atual = dao.postagem(id)!! }
                atual
            }
            exportado = pronto.videoUri?.let(Uri::parse)
            assertEquals(pronto.detalhe, Estado.PRONTO.name, pronto.estado)
            assertNotNull(exportado); assertTrue(pronto.modoNoturno); assertEquals("local", pronto.metodoGeracao)
            assertNull(pronto.aprovadaEm); assertNull(pronto.horario); assertNull(pronto.publicadaEm)
            assertEquals(0, dao.agendar(id, System.currentTimeMillis() + 60_000, 3))
            println("MONTAGEM_NOTURNA_OK estado=${pronto.estado} sem_aprovacao=true sem_agendamento=true")
        } finally {
            WorkManager.getInstance(c).cancelUniqueWork("montagem-flow-$id").result.get()
            exportado?.let { c.contentResolver.delete(it, null, null) }
            FlowRepositorio.limpar(c, id); pasta.deleteRecursively()
            db.openHelper.writableDatabase.execSQL("DELETE FROM PostagemAgendada WHERE id=?", arrayOf(id))
            db.openHelper.writableDatabase.execSQL("DELETE FROM Produto WHERE id=?", arrayOf(produtoId))
        }
    }
}
