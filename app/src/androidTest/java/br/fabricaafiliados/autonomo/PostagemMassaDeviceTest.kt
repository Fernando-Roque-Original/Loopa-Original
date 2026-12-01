package br.fabricaafiliados.autonomo

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Executa o coordenador real com Room em memória, relógio e macro simulados. Nunca publica. */
class PostagemMassaDeviceTest {
    private fun db(c: Context) = Room.inMemoryDatabaseBuilder(c, FabricaDb::class.java).build()
    private fun isolado(bloco: suspend (Context) -> Unit) = runBlocking {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val nomes = mutableSetOf<String>(); val prefixo = "teste-massa-${System.nanoTime()}-"
        val c = object : ContextWrapper(base) {
            override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences((prefixo + name).also(nomes::add), mode)
        }
        try { bloco(c) } finally { nomes.forEach(base::deleteSharedPreferences) }
    }
    private suspend fun item(db: FabricaDb, n: Int, aprovado: Boolean = true): Long {
        val pid = db.dao().inserirProduto(Produto(origem = "https://shopee.com.br/product/74001/$n"))
        return db.dao().inserirPostagem(PostagemAgendada(produtoId = pid, estado = if (aprovado) Estado.APROVADO.name else Estado.PRONTO.name,
            videoUri = "content://teste/$n", aprovadaEm = if (aprovado) 1 else null))
    }
    private fun salvar(c: Context, s: SessaoPostagemMassa) {
        assertTrue(c.getSharedPreferences("postagem_em_massa", 0).edit().putString("sessao", s.json()).commit())
    }
    @Test fun reservaAtomicaNaoAprovaProntosENemDisputaComAgenda() = isolado { c ->
        val db = db(c)
        try {
            val a = item(db, 1); val pronto = item(db, 2, false)
            try { PostagemEmMassa.reservar(db, listOf(a, pronto), 100, 10); fail() } catch (_: IllegalStateException) { }
            assertNull(db.dao().postagem(a)!!.lotePublicacaoId)
            PostagemEmMassa.reservar(db, listOf(a), 100, 10)
            assertTrue(db.dao().aprovados().isEmpty())
            assertTrue(db.dao().candidatosLote().isEmpty())
            assertEquals(0, db.dao().agendar(a, 1000, 20))
            assertEquals(0, db.dao().iniciarPublicacaoLote(a, 999, 20))
            assertEquals(1, db.dao().iniciarPublicacaoLote(a, 100, 20))
            assertEquals(0, db.dao().iniciarPublicacaoLote(a, 100, 21))
            assertEquals(0, db.dao().liberarLote(100, 30)) // macro atual preservada
            assertEquals(Estado.PRONTO.name, db.dao().postagem(pronto)!!.estado)
        } finally { db.close() }
    }
    @Test fun intervaloContaConclusaoEReinicioNaoRepeteEnvio() = isolado { c ->
        val db = db(c)
        try {
            val a = item(db, 1); val b = item(db, 2)
            PostagemEmMassa.reservar(db, listOf(a, b), 100, 1)
            salvar(c, SessaoPostagemMassa(100, listOf(a, b), ConfigPostagemMassa(), proximaEm = 1000))
            var envios = 0; val atrasos = mutableListOf<Long>()
            suspend fun passo(agora: Long) = PostagemEmMassa.passo(c, db, agora,
                publicar = { id, quando, lote -> envios++; assertEquals(1, db.dao().iniciarPublicacaoLote(id, lote, quando)); Publicacao.Resultado.EXECUTADA },
                agendarProximo = { atrasos += it }, online = { true }, modoAtivo = { true }, ocupado = { false })
            passo(1000); assertEquals(1, envios)
            passo(2000); assertEquals(1, envios)
            db.dao().registrarPublicacao(a, true, "Teste", 3000)
            passo(3000)
            val s = PostagemEmMassa.sessao(c)!!
            assertEquals(1, s.indice)
            assertTrue(s.proximaEm in 93_000L..153_000L)
            passo(s.proximaEm - 1); assertEquals(1, envios)
            passo(s.proximaEm); assertEquals(2, envios)
            passo(s.proximaEm + 1000); assertEquals(2, envios)
            db.dao().mudarEstado(b, Estado.EXECUTANDO.name, Estado.CONFERIR_PUBLICACAO.name, "Confira", s.proximaEm + 2000)
            passo(s.proximaEm + 3000)
            assertEquals("PAUSADA", PostagemEmMassa.sessao(c)!!.estado)
            passo(s.proximaEm + 4000); assertEquals(2, envios)
        } finally { db.close() }
    }
    @Test fun intencaoSemReciboPausaEmVezDeRepetirEOfflineNaoArmaEnvio() = isolado { c ->
        val db = db(c)
        try {
            val a = item(db, 1)
            PostagemEmMassa.reservar(db, listOf(a), 100, 1)
            val s = SessaoPostagemMassa(100, listOf(a), ConfigPostagemMassa(), proximaEm = 0)
            salvar(c, s)
            PostagemEmMassa.passo(c, db, 1000, publicar = { _, _, _ -> error("Não pode publicar offline") },
                agendarProximo = {}, online = { false }, modoAtivo = { true }, ocupado = { false })
            assertNull(PostagemEmMassa.sessao(c)!!.atualId)
            assertEquals("PAUSADA", PostagemEmMassa.sessao(c)!!.estado)
            salvar(c, s.copy(atualId = a))
            PostagemEmMassa.passo(c, db, 2000, publicar = { _, _, _ -> error("Não pode repetir envio incerto") },
                agendarProximo = {}, online = { true }, modoAtivo = { true }, ocupado = { false })
            assertEquals("PAUSADA", PostagemEmMassa.sessao(c)!!.estado)
            assertEquals(Estado.APROVADO.name, db.dao().postagem(a)!!.estado)
        } finally { db.close() }
    }
}
