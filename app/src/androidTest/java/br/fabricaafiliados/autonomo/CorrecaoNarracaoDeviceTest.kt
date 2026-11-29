package br.fabricaafiliados.autonomo

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Opt-in: troca somente a fala de um vídeo pronto; não gera imagens/vídeos nem publica. */
class CorrecaoNarracaoDeviceTest {
    @Test fun trocaTextoEVideoJuntosERecusaResultadoDeVersaoDiferente() = runBlocking {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val db = androidx.room.Room.inMemoryDatabaseBuilder(c, FabricaDb::class.java).build()
        try {
            val item = db.receber("https://shopee.com.br/product/100/200")
            db.openHelper.writableDatabase.execSQL("UPDATE PostagemAgendada SET estado='IMPORTANDO_VIDEO',videoUri='content://antigo',roteiro='original',aprovadaEm=1,horario=2 WHERE id=?", arrayOf(item.id))
            val dao = db.dao()
            assertEquals(0, dao.salvarNarracaoCorrigida(item.id, "content://outro", "original", "content://novo", "sha", "corrigido", "nova legenda", "ok", 3))
            assertEquals(0, dao.salvarNarracaoCorrigida(item.id, "content://antigo", "texto diferente", "content://novo", "sha", "corrigido", "nova legenda", "ok", 3))
            assertEquals("original", dao.postagem(item.id)!!.roteiro)
            assertEquals(1, dao.salvarNarracaoCorrigida(item.id, "content://antigo", "original", "content://novo", "sha", "corrigido", "nova legenda", "ok", 3))
            val salvo = dao.postagem(item.id)!!
            assertEquals("corrigido", salvo.roteiro); assertEquals("content://novo", salvo.videoUri)
            assertEquals(Estado.PRONTO.name, salvo.estado); assertNull(salvo.aprovadaEm); assertNull(salvo.horario)
        } finally { db.close() }
    }

    @Test fun corrigeFalaDePerfumePreservandoOsClipes() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("corrigirNarracao") == "autorizada")
        val id = requireNotNull(args.getString("postagemCorrecao")).toLong()
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val dao = FabricaDb.obter(c).dao()
        val antes = requireNotNull(dao.postagem(id))
        val p = requireNotNull(FlowRepositorio.carregar(c, id))
        assertEquals("Perfume", LinguagemProduto.nomeComum(dao.produto(antes.produtoId)?.titulo))
        val hashes = p.prompts.indices.map { VideoRenderEngine(c).hash(FlowRepositorio.clipe(c, id, it)) }
        val cenas = listOf(CenaNarracao("Esse perfume completa seu momento de se arrumar.", "curioso"),
            CenaNarracao("Frasco facetado, tampa dourada e borrifador para aplicar a fragrância.", "precisao"),
            CenaNarracao("Clica no carrinho.", "conclusao"))
        val roteiro = cenas.joinToString(" ") { it.texto }
        val conteudo = ConteudoUgc(roteiro, "Perfume em frasco facetado com tampa dourada. #perfume #beleza", p.visual,
            "Voz PT-BR clara, próxima e comercial.", cenas)
        CorrecaoNarracao.iniciar(c, id, conteudo)
        withTimeout(5 * 60_000L) {
            while (dao.postagem(id)?.estado == Estado.IMPORTANDO_VIDEO.name) delay(1000)
        }
        val depois = requireNotNull(dao.postagem(id))
        assertEquals(depois.detalhe, roteiro, depois.roteiro)
        assertEquals(Estado.PRONTO.name, depois.estado)
        assertNotEquals(antes.videoUri, depois.videoUri)
        assertEquals(antes.fotosBase, depois.fotosBase)
        assertEquals(hashes, p.prompts.indices.map { VideoRenderEngine(c).hash(FlowRepositorio.clipe(c, id, it)) })
        assertNull(depois.aprovadaEm); assertNull(depois.horario); assertNull(depois.publicadaEm)
        println("CORRECAO_NARRACAO_OK id=$id produto=Perfume clipesOriginaisPreservados=true roteiroCorrigido=true semNovaGeracao=true uri=${depois.videoUri}")
    }
}
