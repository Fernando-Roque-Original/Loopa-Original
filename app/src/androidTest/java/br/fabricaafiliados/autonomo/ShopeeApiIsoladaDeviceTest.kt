package br.fabricaafiliados.autonomo

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Não instala/configura conta, não usa credenciais reais nem chama a rede/Shopee. */
class ShopeeApiIsoladaDeviceTest {
    private class Isolado(base: Context) : ContextWrapper(base) {
        private val prefixo = "teste_api_" + System.nanoTime() + "_"
        private val nomes = mutableSetOf<String>()
        override fun getApplicationContext(): Context = this
        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
            val nome = prefixo + name; nomes += nome
            return baseContext.getSharedPreferences(nome, mode)
        }
        fun limpar() { nomes.forEach { baseContext.deleteSharedPreferences(it) } }
    }
    @Test fun instalacaoNovaComecaSemApiESemCredenciaisERecusaAtivacao() {
        val c = Isolado(InstrumentationRegistry.getInstrumentation().targetContext)
        try {
            assertEquals(ModoShopee.SEM_API, ConfigShopeeApi.modo(c))
            assertFalse(ConfigShopeeApi.ativa(c)); assertNull(ConfigShopeeApi.validadaEm(c))
            assertEquals("", ConfigShopeeApi.appId(c))
            assertNull(ConfigShopeeApi.cliente(c))
            assertThrows(IllegalArgumentException::class.java) { ConfigShopeeApi.definirModo(c, ModoShopee.COM_API) }
            assertFalse(ConfigShopeeApi.ativa(c))
            ConfigShopeeApi.definirPiso(c,.03); assertEquals(.03,ConfigShopeeApi.piso(c),.00001)
        } finally { c.limpar() }
    }
    @Test fun guardaRetiraSomenteItemInvalidoSemConsumirHorarioEProduzNoturnoSemAprovar() = runBlocking {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(c,FabricaDb::class.java).build()
        try {
            val a = db.receber("https://shopee.com.br/product/1/2")
            val b = db.receber("https://shopee.com.br/product/1/3")
            db.openHelper.writableDatabase.execSQL("UPDATE PostagemAgendada SET estado='AGENDADO',horario=1000,aprovadaEm=1 WHERE id=?",arrayOf(a.id))
            db.openHelper.writableDatabase.execSQL("UPDATE PostagemAgendada SET estado='AGENDADO',horario=2000,aprovadaEm=1 WHERE id=?",arrayOf(b.id))
            assertEquals(1,db.dao().devolverPorOferta(a.id,"AGENDADO","Oferta vencida",20))
            val atual = db.dao().postagem(a.id)!!
            assertEquals("PRONTO",atual.estado); assertNull(atual.horario); assertNull(atual.aprovadaEm)
            assertEquals("AGENDADO",db.dao().postagem(b.id)!!.estado)
            assertEquals(0,db.dao().publicadosNoIntervalo(0,100000))
            assertEquals(1,db.dao().horariosOcupados(0,100000).size)
            assertEquals(0,db.dao().devolverPorOferta(a.id,"AGENDADO","Corrida",21))
            db.dao().reservarCiclo(CicloNoturno(5000))
            val item = db.receberNoturno(5000,Produto(origem="https://shopee.com.br/product/4/5",
                urlCanonica="https://shopee.com.br/product/4/5",lojaId="4",itemId="5",titulo="Suporte de mesa",
                descricao="Material: aço"),"local","api_feed",10)!!
            assertEquals("PENDENTE",item.estado); assertTrue(item.modoNoturno)
            assertNull(item.aprovadaEm); assertNull(item.horario); assertNull(item.publicadaEm)
            db.dao().salvarConversoes(listOf(ConversaoShopee("c","5","o","Suporte",2.0,2.0,"PENDING",50,100)))
            db.dao().salvarConversoes(listOf(ConversaoShopee("c","5","o","Suporte",2.0,2.0,"COMPLETED",50,200)))
            assertEquals(1,db.dao().conversoes(0,100).size)
            assertEquals("COMPLETED",db.dao().conversoes(0,100).single().conversionStatus)
        } finally { db.close() }
    }
}
