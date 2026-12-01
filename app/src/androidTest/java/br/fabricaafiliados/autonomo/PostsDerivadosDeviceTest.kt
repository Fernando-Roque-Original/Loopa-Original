package br.fabricaafiliados.autonomo

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Banco, fotos e preferências isolados; nenhum post, upload ou geração real. */
class PostsDerivadosDeviceTest {
    private fun isolado(bloco: suspend (Context, FabricaDb) -> Unit) = runBlocking {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val pasta = File(base.cacheDir, "teste-derivados-${System.nanoTime()}").apply { mkdirs() }
        val nomes = mutableSetOf<String>()
        val c = object : ContextWrapper(base) {
            override fun getFilesDir() = pasta
            override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences("${pasta.name}-$name".also(nomes::add), mode)
        }
        val db = Room.inMemoryDatabaseBuilder(c, FabricaDb::class.java).build()
        try { bloco(c, db) } finally { db.close(); pasta.deleteRecursively(); nomes.forEach(base::deleteSharedPreferences) }
    }
    private suspend fun fonte(c: Context, db: FabricaDb): PostagemAgendada {
        val item = db.receber("https://shopee.com.br/product/76001/1", aguardarInicio = true)
        db.dao().produto(item.produtoId)!!.let { db.dao().atualizarProduto(it.copy(lojaId = "76001", itemId = "1")) }
        val foto = File(FotosBase.pasta(c, item.id), "base-0.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val fotos = FotosBase.Conjunto(listOf(foto.path), listOf(foto.path)).toJson()
        val atual = item.copy(estado = Estado.PRONTO.name, videoUri = "content://media/external/video/media/77",
            videoSha256 = "a".repeat(64), roteiro = "Roteiro do produto", legenda = "Produto #casa #achados", fotosBase = fotos)
        val pronto = atual.copy(validacaoLocal = LiberacaoLocal.registrar(atual, "local", true, true, true))
        db.dao().atualizarPostagem(pronto)
        return pronto
    }
    @Test fun localPodeEntrarSemOlharMasSoSeValidadoEAutorizadoNoLote() = isolado { c, db ->
        val fonte = fonte(c, db)
        assertTrue(PostagemEmMassa.candidatos(db, ConfigPostagemMassa()).isEmpty())
        val cfg = ConfigPostagemMassa(dispensarConferenciaLocal = true)
        assertEquals(listOf(fonte.id), PostagemEmMassa.candidatos(db, cfg).map { it.id })
        PostagemEmMassa.reservar(db, listOf(fonte.id), 100, 10, cfg)
        assertTrue(db.dao().postagem(fonte.id)!!.aprovacaoLocalAutomatica)
        assertEquals(10L, db.dao().postagem(fonte.id)!!.aprovadaEm)
        db.dao().liberarLote(100, 20)
        val solto = db.dao().postagem(fonte.id)!!
        assertEquals(Estado.PRONTO.name, solto.estado); assertNull(solto.aprovadaEm)
        assertTrue(db.dao().aprovados().isEmpty())
    }
    @Test fun postsDoMesmoProdutoTemHistoricosEFotosIndependentes() = isolado { c, db ->
        val fonte = fonte(c, db)
        val copia = PostsDerivados.copiar(c, db, fonte, rotulo = "Outra publicação", candidatoId = "versao-local", aprovar = true)
        assertNotEquals(fonte.id, copia.id); assertEquals(fonte.produtoId, copia.produtoId)
        assertEquals(fonte.id, db.dao().postagemDoProduto(fonte.produtoId)!!.id)
        assertTrue(LiberacaoLocal.confere(copia))
        assertTrue(copia.somenteLote)
        assertTrue(db.dao().paraConferir().first().none { it.id == fonte.id })
        assertTrue(db.dao().agenda(0).none { it.id == copia.id })
        assertEquals(listOf(copia.id), PostagemEmMassa.candidatos(db, ConfigPostagemMassa(dispensarConferenciaLocal = true)).map { it.id })
        assertTrue(db.dao().aprovados().isEmpty())
        assertEquals(0, db.dao().duplicados(requireNotNull(fonte.videoSha256), fonte.id))
        FotosBase.limpar(c, fonte.id)
        assertTrue(FotosBase.Conjunto.de(copia.fotosBase).usadas.all(FotosBase::existe))
        assertEquals(1, db.dao().outrasReferenciasVideo(requireNotNull(fonte.videoUri), fonte.id))
        db.dao().removerDaFila(copia.id, 10)
        assertEquals(0, db.dao().liberarParProduto(fonte.produtoId))
        assertEquals("76001", db.dao().produto(fonte.produtoId)!!.lojaId)
    }
    @Test fun intervaloDoMesmoVideoEhRespeitadoSemReescreverPrimeiroPost() = isolado { c, db ->
        val a = fonte(c, db)
        db.dao().aprovar(a.id, 1)
        val b = PostsDerivados.copiar(c, db, a, rotulo = "Repetição 2", aprovar = true)
        PostagemEmMassa.reservar(db, listOf(a.id, b.id), 100, 10)
        val cfg = ConfigPostagemMassa(repeticoes = 2, intervaloRepeticaoSeg = 600)
        fun salvar(s: SessaoPostagemMassa) { c.getSharedPreferences("postagem_em_massa", 0).edit().putString("sessao", s.json()).commit() }
        salvar(SessaoPostagemMassa(100, listOf(a.id, b.id), cfg, proximaEm = 0))
        var envios = 0
        suspend fun passo(agora: Long) = PostagemEmMassa.passo(c, db, agora,
            publicar = { id, quando, lote -> envios++; assertEquals(1, db.dao().iniciarPublicacaoLote(id, lote, quando)); Publicacao.Resultado.EXECUTADA },
            agendarProximo = {}, online = { true }, modoAtivo = { true }, ocupado = { false })
        passo(1000)
        db.dao().registrarPublicacao(a.id, true, "Primeiro post", 3000)
        passo(200_000)
        assertEquals(1, envios)
        assertEquals(603_000L, PostagemEmMassa.sessao(c)!!.proximaEm)
        passo(602_999); assertEquals(1, envios)
        passo(603_000); assertEquals(2, envios)
        assertEquals(Estado.PUBLICADO.name, db.dao().postagem(a.id)!!.estado)
        assertEquals(Estado.EXECUTANDO.name, db.dao().postagem(b.id)!!.estado)
    }
    @Test fun alteracaoDepoisDaLiberacaoAutomaticaPausaLote() = isolado { c, db ->
        val a = fonte(c, db)
        val cfg = ConfigPostagemMassa(dispensarConferenciaLocal = true)
        PostagemEmMassa.reservar(db, listOf(a.id), 100, 1, cfg)
        db.dao().atualizarVideoEscolhido(a.id, "content://alterado", "b".repeat(64), "Alterado", 2)
        val s = SessaoPostagemMassa(100, listOf(a.id), cfg)
        c.getSharedPreferences("postagem_em_massa", 0).edit().putString("sessao", s.json()).commit()
        PostagemEmMassa.passo(c, db, 1000, publicar = { _, _, _ -> error("Não pode publicar após alteração") },
            agendarProximo = {}, online = { true }, modoAtivo = { true }, ocupado = { false })
        assertEquals("PAUSADA", PostagemEmMassa.sessao(c)!!.estado)
    }
    @Test fun repeticoesSaoCriadasUmaVezComReservaAtomicaEPadraoSemDuplicacao() = isolado { c, db ->
        val fonte = fonte(c, db)
        val cfg = ConfigPostagemMassa(dispensarConferenciaLocal = true, repeticoes = 3, intervaloRepeticaoSeg = 7200)
        val sessao = PostagemEmMassa.prepararSessao(c, db, listOf(fonte.id), cfg, 100)
        assertEquals(3, sessao.ids.size); assertEquals(3, sessao.ids.distinct().size)
        for (id in sessao.ids) {
            val post = db.dao().postagem(id)!!
            assertEquals(fonte.produtoId, post.produtoId)
            assertEquals(sessao.id, post.lotePublicacaoId)
            assertTrue(post.aprovacaoLocalAutomatica)
            assertTrue(LiberacaoLocal.confere(post))
        }
        assertEquals(3, db.dao().todasPostagens().size)
        assertEquals(cfg, PostagemEmMassa.sessao(c)!!.config)
        db.dao().liberarLote(sessao.id, 200)
        assertEquals(sessao.ids.toSet(), PostagemEmMassa.candidatos(db, cfg).map { it.id }.toSet())
    }
    @Test fun falhaEmUmaVersaoDesfazTodasAsCopiasEReservas() = isolado { c, db ->
        val fonte = fonte(c, db)
        val pid = db.dao().inserirProduto(Produto(origem = "https://shopee.com.br/product/76002/2"))
        val erro = db.dao().inserirPostagem(PostagemAgendada(produtoId = pid, estado = Estado.ERRO.name))
        try {
            PostagemEmMassa.prepararSessao(c, db, listOf(fonte.id, erro),
                ConfigPostagemMassa(dispensarConferenciaLocal = true, repeticoes = 2), 100)
            fail("O lote inteiro deveria ser recusado")
        } catch (_: IllegalStateException) { }
        assertEquals(2, db.dao().todasPostagens().size)
        assertNull(db.dao().postagem(fonte.id)!!.lotePublicacaoId)
        assertEquals(Estado.PRONTO.name, db.dao().postagem(fonte.id)!!.estado)
        assertNull(PostagemEmMassa.sessao(c))
    }

}
