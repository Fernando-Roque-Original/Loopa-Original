package br.fabricaafiliados.autonomo

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Preferências próprias e Room em memória. Não agenda alarme nem inicia serviços ou buscas. */
class FarmacaoNoturnaDeviceTest {
    private fun isolado(bloco: suspend (Context) -> Unit) = runBlocking {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val nomes = mutableSetOf<String>(); val prefixo = "teste-noite-${System.nanoTime()}-"
        val c = object : ContextWrapper(base) {
            override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences((prefixo + name).also(nomes::add), mode)
        }
        try { bloco(c) } finally { nomes.forEach(base::deleteSharedPreferences) }
    }
    @Test fun configuracaoNoturnaEhIndependenteDaFarmacaoManual() = isolado { c ->
        assertFalse(ModoNoturno.config(c).usarFarmacao)
        val manual = ConfigFarmacao(maxProdutos = 3, palavraChave = "panela")
        c.getSharedPreferences("modo_farmacao", 0).edit().putString("config", manual.json()).commit()
        val noturna = ConfigFarmacao(true, 40, 120, 20, mapOf("CASA" to 5, "COZINHA" to 15), "organizador", "local")
        ModoNoturno.salvarFarmacao(c, noturna)
        assertEquals(noturna, ModoNoturno.configFarmacao(c))
        assertEquals(manual, ModoFarmacao.configuracao(c))
        assertNull(ModoFarmacao.sessao(c))
        assertFalse(ModoNoturno.config(c).ativo)
    }
    @Test fun fimDaJanelaOuDesligarModoInterrompeSomenteSessaoNoturna() = isolado { c ->
        val p = c.getSharedPreferences("modo_noturno", 0)
        p.edit().putBoolean("ativo", true).putBoolean("usarFarmacao", true).commit()
        val s = SessaoFarmacao(1, ConfigFarmacao(), "ATIVA", true, 1, fimNoturno = 5000)
        assertNull(ModoFarmacao.limiteNoturno(c, s, 4999))
        assertNotNull(ModoFarmacao.limiteNoturno(c, s, 5000))
        p.edit().putBoolean("usarFarmacao", false).commit()
        assertNotNull(ModoFarmacao.limiteNoturno(c, s, 1000))
        assertNull(ModoFarmacao.limiteNoturno(c, s.copy(fimNoturno = null), 6000))
    }
    @Test fun produtosNoturnosMantemModoDeBuscaEConferenciaHumana() = isolado { c ->
        val db = Room.inMemoryDatabaseBuilder(c, FabricaDb::class.java).build()
        try {
            val candidato = CandidatoFarmacao(Produto(origem = "https://shopee.com.br/product/75001/1", lojaId = "75001", itemId = "1"), TipoFarmacao.CASA, 80.0, "Teste")
            val separado = db.receberFarmacao(100, candidato, ConfigFarmacao(), 1, modoNoturno = true)!!
            assertTrue(separado.modoNoturno)
            assertEquals(Estado.AGUARDANDO_INICIO.name, separado.estado)
            assertNull(separado.aprovadaEm); assertNull(separado.horario)
            val produzido = db.receberFarmacao(100, candidato.copy(produto = candidato.produto.copy(origem = "https://shopee.com.br/product/75001/2", itemId = "2")),
                ConfigFarmacao(gerarVideos = true), 2, modoNoturno = true)!!
            assertTrue(produzido.modoNoturno)
            assertEquals(Estado.PENDENTE.name, produzido.estado)
            assertNull(produzido.aprovadaEm)
        } finally { db.close() }
    }
}
