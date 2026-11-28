package br.fabricaafiliados.autonomo

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Usa bancos exclusivos; não agenda produção nem altera a fila/contas do operador. */
class PacoteCincoDeviceTest {
    @Test fun prioridadePorValorRespeitaEsperaEmpateEReservaUnica() = runBlocking {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(c, FabricaDb::class.java).build()
        try {
            val a = db.receber("https://shopee.com.br/product/100/1", aguardarInicio = false)
            val b = db.receber("https://shopee.com.br/product/100/2", aguardarInicio = false)
            val espera = db.receber("https://shopee.com.br/product/100/3", aguardarInicio = true)
            val empate = db.receber("https://shopee.com.br/product/100/4", aguardarInicio = false)
            val dao = db.dao()
            for ((post, valor) in listOf(b to 5.0, espera to 100.0, empate to 5.0)) {
                dao.atualizarProduto(dao.produto(post.produtoId)!!.copy(comissaoValor = valor))
            }
            assertEquals(a.id, dao.proximaProducao()!!.id)
            assertEquals(b.id, dao.proximaProducaoPorComissao()!!.id)
            assertEquals(b.id, FilaLocal.reservarProxima(db, priorizarComissao = true))
            assertNull(FilaLocal.reservarProxima(db, priorizarComissao = true))
            assertEquals(Estado.AGUARDANDO_INICIO.name, dao.postagem(espera.id)!!.estado)
            dao.mudarEstado(b.id, Estado.PREPARANDO.name, Estado.ERRO.name, "fixture", 1)
            assertEquals(empate.id, FilaLocal.reservarProxima(db, priorizarComissao = true))
        } finally { db.close() }
    }

    @Test fun migracaoCincoParaSeisPreservaConversaoEGravaExtras() = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation()
        val c = inst.targetContext
        val nome = "teste-pacote-cinco-${System.nanoTime()}.db"
        val arquivo = c.getDatabasePath(nome).apply { parentFile!!.mkdirs() }
        val schema = JSONObject(inst.context.assets.open("schema-v5.json").bufferedReader().use { it.readText() }).getJSONObject("database")
        SQLiteDatabase.openOrCreateDatabase(arquivo, null).use { sqlite ->
            val entidades = schema.getJSONArray("entities")
            for (i in 0 until entidades.length()) {
                val e = entidades.getJSONObject(i)
                val tabela = e.getString("tableName")
                sqlite.execSQL(e.getString("createSql").replace("\${TABLE_NAME}", tabela))
                val indices = e.getJSONArray("indices")
                for (j in 0 until indices.length()) sqlite.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", tabela))
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) sqlite.execSQL(setup.getString(i))
            sqlite.execSQL("INSERT INTO ConversaoShopee VALUES('c','200','o','Produto',5,5,'PENDING',100,200)")
            sqlite.version = 5
        }
        val db = Room.databaseBuilder(c, FabricaDb::class.java, nome).addMigrations(FabricaDb.MIGRACAO_5_6).build()
        try {
            val antiga = db.dao().conversoes(0, 200).single()
            assertEquals(5.0, antiga.itemCommission, .001)
            assertNull(antiga.utmContent); assertNull(antiga.qty)
            db.dao().salvarConversoes(listOf(antiga.copy(utmContent = "post_1-m_flow", buyerType = "NEW_BUYER", qty = 2, itemPrice = 30.0)))
            val nova = db.dao().conversoes(0, 200).single()
            assertEquals("post_1-m_flow", nova.utmContent); assertEquals(2, nova.qty)
            assertEquals(30.0, nova.itemPrice!!, .001)
            assertEquals(6, db.openHelper.readableDatabase.version)
        } finally { db.close(); c.deleteDatabase(nome) }
    }
}
