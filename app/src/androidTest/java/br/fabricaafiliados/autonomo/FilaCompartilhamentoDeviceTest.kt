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

/**
 * Fila de compartilhamento FIFO e deduplicacao por par loja/item.
 *
 * A fila usa um `ContextWrapper` com `filesDir` temporario e o banco e em
 * memoria: nem as preferencias reais nem o banco do aparelho sao tocados.
 */
@RunWith(AndroidJUnit4::class)
class FilaCompartilhamentoDeviceTest {
    private val preferenciasDeTeste = mutableSetOf<String>()

    /**
     * Contexto com `filesDir` temporario.
     *
     * `getSharedPreferences` TAMBEM precisa ser desviado: sobrescrever so o
     * `filesDir` nao isola as preferencias, e o teste gravava na
     * `shared_prefs/share_queue.xml` real do aplicativo. Uma execucao anterior
     * deixou dois links de teste na fila do usuario.
     */
    private fun contextoIsolado(): ContextWrapper {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(base.cacheDir, "teste-fila-${System.nanoTime()}").apply { mkdirs() }
        val prefixo = "teste-isolado-${dir.name}-"
        return object : ContextWrapper(base) {
            override fun getFilesDir() = dir
            override fun getCacheDir() = dir
            override fun getSharedPreferences(name: String, mode: Int) =
                base.getSharedPreferences((prefixo + name).also { preferenciasDeTeste.add(it) }, mode)
        }
    }

    @org.junit.After fun limparPreferenciasDeTeste() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        for (nome in preferenciasDeTeste) base.deleteSharedPreferences(nome)
    }

    @Test fun compartilharDoisAnunciosNaoPerdeOPrimeiro() {
        val c = contextoIsolado()
        try {
            FilaCompartilhamento.limpar(c)
            FilaCompartilhamento.enfileirar(c, "https://shopee.com.br/product/1/1", "Anúncio A")
            FilaCompartilhamento.enfileirar(c, "https://shopee.com.br/product/2/2", "Anúncio B")

            assertEquals("o segundo share nao pode sobrescrever o primeiro", 2, FilaCompartilhamento.tamanho(c))

            val primeiro = FilaCompartilhamento.retirar(c)!!
            assertEquals("https://shopee.com.br/product/1/1", primeiro.url)
            assertEquals("Anúncio A", primeiro.titulo)

            val segundo = FilaCompartilhamento.retirar(c)!!
            assertEquals("https://shopee.com.br/product/2/2", segundo.url)

            assertNull(FilaCompartilhamento.retirar(c))
            assertEquals(0, FilaCompartilhamento.tamanho(c))
        } finally {
            c.filesDir.deleteRecursively()
        }
    }

    @Test fun filaRespeitaOLimiteEDescartaOMaisAntigo() {
        val c = contextoIsolado()
        try {
            FilaCompartilhamento.limpar(c)
            for (i in 1..25) FilaCompartilhamento.enfileirar(c, "https://shopee.com.br/product/9/$i", "t$i")

            val itens = FilaCompartilhamento.listar(c)
            assertEquals(20, itens.size)
            // O mais recente sempre sobrevive; os antigos saem primeiro.
            assertEquals("https://shopee.com.br/product/9/6", itens.first().url)
            assertEquals("https://shopee.com.br/product/9/25", itens.last().url)
        } finally {
            c.filesDir.deleteRecursively()
        }
    }

    @Test fun tituloComSeparadorNaoCorrompeAFila() {
        val c = contextoIsolado()
        try {
            FilaCompartilhamento.limpar(c)
            FilaCompartilhamento.enfileirar(c, "https://shopee.com.br/product/3/3", "Titulo\u001Fcom\u001Eseparador")
            FilaCompartilhamento.enfileirar(c, "https://shopee.com.br/product/4/4", "Outro")

            val itens = FilaCompartilhamento.listar(c)
            assertEquals(2, itens.size)
            assertEquals("https://shopee.com.br/product/3/3", itens[0].url)
            assertEquals("https://shopee.com.br/product/4/4", itens[1].url)
        } finally {
            c.filesDir.deleteRecursively()
        }
    }

    @Test fun devolverRecolocaNaFrente() {
        val c = contextoIsolado()
        try {
            FilaCompartilhamento.limpar(c)
            FilaCompartilhamento.enfileirar(c, "https://shopee.com.br/product/5/5", "A")
            val item = FilaCompartilhamento.retirar(c)!!
            FilaCompartilhamento.enfileirar(c, "https://shopee.com.br/product/6/6", "B")
            FilaCompartilhamento.devolver(c, item)

            val lista = FilaCompartilhamento.listar(c)
            assertEquals(2, lista.size)
            assertEquals("https://shopee.com.br/product/5/5", lista[0].url)
            assertEquals("https://shopee.com.br/product/6/6", lista[1].url)
        } finally {
            c.filesDir.deleteRecursively()
        }
    }

    // ------------------------------------------------------------------ BUG-09

    private fun novoDb(): FabricaDb {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        return Room.inMemoryDatabaseBuilder(c, FabricaDb::class.java).build()
    }

    @Test fun extracaoDuplicadaPreservaOriginalESuspendeProducao() = runBlocking {
        val db = novoDb()
        try {
            val dao = db.dao()
            val original = db.receber("https://shopee.com.br/product/111/222")
            val originalProduto = dao.produto(original.produtoId)!!
            dao.atualizarProduto(originalProduto.copy(lojaId = "111", itemId = "222"))
            val copia = db.receber("https://shope.ee/abc")
            assertEquals(1, dao.iniciarPreparacao(copia.id, 1))
            val extraido = dao.produto(copia.produtoId)!!.copy(lojaId = "111", itemId = "222")

            assertFalse(db.registrarProdutoExtraido(copia.id, extraido, 2))
            assertEquals(Estado.CANCELADO.name, dao.postagem(copia.id)!!.estado)
            assertTrue(dao.postagem(copia.id)!!.detalhe!!.contains("#${original.id}"))
            assertEquals(Estado.PENDENTE.name, dao.postagem(original.id)!!.estado)
            assertEquals(original.produtoId, dao.produtoPeloPar("111", "222")!!.id)
        } finally { db.close() }
    }

    @Test fun indiceUnicoDoParLojaItemImpedeProdutoDuplicado() = runBlocking {
        val db = novoDb()
        try {
            val dao = db.dao()
            // Mesmo anuncio por dois links diferentes: mesma loja, mesmo item,
            // origens distintas. O par tem de casar.
            val a = dao.inserirProduto(Produto(
                origem = "https://shopee.com.br/product/1925695008/58217919368",
                lojaId = "1925695008", itemId = "58217919368", titulo = "Anúncio real"))
            assertTrue(a > 0)

            val porPar = dao.produtoPeloPar("1925695008", "58217919368")
            assertNotNull("o par loja/item precisa localizar o produto", porPar)
            assertEquals(a, porPar!!.id)

            // A origem diferente gera outra linha se ninguem consultar o par.
            val b = dao.inserirProduto(Produto(
                origem = "https://s.shopee.com.br/20xA5TGYFd",
                lojaId = "1925695008", itemId = "58217919368", titulo = "Anúncio real"))
            assertEquals("o indice unico (lojaId,itemId) precisa recusar a segunda linha", -1L, b)

            // O par continua apontando para o registro original.
            assertEquals(a, dao.produtoPeloPar("1925695008", "58217919368")!!.id)
        } finally {
            db.close()
        }
    }

    @Test fun postagemPodeSerApontadaParaOProdutoCanonico() = runBlocking {
        val db = novoDb()
        try {
            val dao = db.dao()
            val canonico = dao.inserirProduto(Produto(
                origem = "https://shopee.com.br/product/111/222",
                lojaId = "111", itemId = "222", titulo = "Canônico"))
            val duplicado = dao.inserirProduto(Produto(
                origem = "https://s.shopee.com.br/xyz",
                lojaId = "111", itemId = "333", titulo = "Duplicado"))
            val item = db.receber("https://s.shopee.com.br/xyz")
            assertEquals(duplicado, item.produtoId)

            assertEquals(1, dao.apontarPostagemParaProduto(item.id, canonico, 1))

            assertEquals(canonico, dao.postagem(item.id)!!.produtoId)
        } finally {
            db.close()
        }
    }

    @Test fun produtoRemovidoOuDescartadoPodeSerReenviadoPorNovoLinkCurto() = runBlocking {
        val db = novoDb()
        try {
            val dao = db.dao()
            val original = db.receber("https://s.shopee.com.br/linkAntigo1")
            val prodOriginal = dao.produto(original.produtoId)!!
            dao.atualizarProduto(prodOriginal.copy(lojaId = "1630962576", itemId = "22594932978"))
            // Operador remove o produto da fila (estado CANCELADO), mas o par loja/item antigo ainda existia no banco.
            assertEquals(1, dao.removerDaFila(original.id, 10))

            // Operador compartilha o mesmo produto novamente pela Shopee (novo link curto -> nova origem).
            val reenvio = db.receber("https://s.shopee.com.br/linkNovo2")
            assertEquals(1, dao.iniciarPreparacao(reenvio.id, 11))
            val extraido = dao.produto(reenvio.produtoId)!!.copy(lojaId = "1630962576", itemId = "22594932978")

            assertTrue("Produto já apagado do app não pode dar duplicado", db.registrarProdutoExtraido(reenvio.id, extraido, 12))
            assertEquals(Estado.PREPARANDO.name, dao.postagem(reenvio.id)!!.estado)
            assertEquals(reenvio.produtoId, dao.produtoPeloPar("1630962576", "22594932978")!!.id)
            assertNull(dao.produto(original.produtoId)!!.lojaId)
        } finally {
            db.close()
        }
    }
}
