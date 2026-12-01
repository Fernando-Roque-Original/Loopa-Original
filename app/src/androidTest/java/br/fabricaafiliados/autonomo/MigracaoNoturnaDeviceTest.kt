package br.fabricaafiliados.autonomo

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/** Arquivo exclusivo com o schema público v2; não lê nem altera a fila real. */
class MigracaoNoturnaDeviceTest {
    @Test fun migraVersaoDoisAteDezPreservandoProdutoEPostagem() = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation(); val c = inst.targetContext
        val nome = "teste-migracao-noite-${System.nanoTime()}.db"
        val arquivo = c.getDatabasePath(nome).apply { parentFile!!.mkdirs() }
        val schema = JSONObject(inst.context.assets.open("schema-v2.json").bufferedReader().use { it.readText() }).getJSONObject("database")
        SQLiteDatabase.openOrCreateDatabase(arquivo, null).use { sqlite ->
            val entidades = schema.getJSONArray("entities")
            for (i in 0 until entidades.length()) {
                val e = entidades.getJSONObject(i); val tabela = e.getString("tableName")
                sqlite.execSQL(e.getString("createSql").replace("\${TABLE_NAME}", tabela))
                val indices = e.getJSONArray("indices")
                for (j in 0 until indices.length()) sqlite.execSQL(indices.getJSONObject(j).getString("createSql").replace("\${TABLE_NAME}", tabela))
            }
            val setup = schema.getJSONArray("setupQueries")
            for (i in 0 until setup.length()) sqlite.execSQL(setup.getString(i))
            sqlite.execSQL("INSERT INTO Produto(id,origem,imagens,recebidoEm) VALUES(1,'https://shopee.com.br/product/1/2','[]',1)")
            sqlite.execSQL("INSERT INTO PostagemAgendada(id,produtoId,estado,tentativa,atualizadoEm,confirmacaoManual) VALUES(1,1,'PRONTO',1,1,0)")
            sqlite.version = 2
        }
        val db = Room.databaseBuilder(c, FabricaDb::class.java, nome)
            .addMigrations(FabricaDb.MIGRACAO_1_2, FabricaDb.MIGRACAO_2_3, FabricaDb.MIGRACAO_3_4, FabricaDb.MIGRACAO_4_5, FabricaDb.MIGRACAO_5_6, FabricaDb.MIGRACAO_6_7, FabricaDb.MIGRACAO_7_8, FabricaDb.MIGRACAO_8_9, FabricaDb.MIGRACAO_9_10).build()
        try {
            assertEquals("https://shopee.com.br/product/1/2", db.dao().produto(1)!!.origem)
            val item = db.dao().postagem(1)!!
            assertEquals(Estado.PRONTO.name, item.estado); assertFalse(item.modoNoturno); assertNull(item.metodoGeracao)
            assertEquals(1000L, db.dao().reservarCiclo(CicloNoturno(1000)))
            assertNull(db.dao().produto(1)!!.descricao)
            assertNull(db.dao().produto(1)!!.comissaoPct)
            val p = db.dao().produto(1)!!
            db.dao().atualizarProduto(p.copy(descricao = "Material: aço", precoMin = 25.0))
            assertEquals("Material: aço", db.dao().produto(1)!!.descricao)
            db.dao().salvarConversoes(listOf(ConversaoShopee("c","2","o","Produto",1.0,1.0,"PENDING",10,20)))
            assertEquals(1, db.dao().conversoes(0,100).size)
            assertEquals(10, db.openHelper.readableDatabase.version)
            assertNull(item.farmacaoSessao); assertNull(item.farmacaoTipo); assertFalse(item.farmacaoPausada); assertFalse(item.farmacaoManual); assertFalse(item.retomarPacote); assertNull(item.lotePublicacaoId); assertNull(item.validacaoLocal); assertFalse(item.aprovacaoLocalAutomatica)
        } finally { db.close(); c.deleteDatabase(nome) }
    }
}
