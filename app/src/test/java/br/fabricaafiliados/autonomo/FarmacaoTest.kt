package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class FarmacaoTest {
    private fun produto(id: String = "1", titulo: String = "Panela de inox para cozinha") = Produto(
        origem = "https://shopee.com.br/product/100/$id", lojaId = "100", itemId = id, titulo = titulo,
        imagens = "[\"https://down-br.img.susercontent.com/file/foto\"]", vendas = 500, nota = 4.9,
        comissaoPct = .15, comissaoValor = 7.5, precoMin = 50.0, precoMax = 50.0,
    )
    @Test fun bateriaParaNoValorExatoETempoParaNoInstanteExato() {
        val cfg = ConfigFarmacao(bateriaMin = 60, duracaoMin = 30)
        assertNull(cfg.limiteDeExecucao(61, 30 * 60_000L - 1))
        assertTrue(cfg.limiteDeExecucao(60, 0)!!.contains("bateria"))
        assertTrue(cfg.limiteDeExecucao(20, 0)!!.contains("bateria"))
        assertTrue(cfg.limiteDeExecucao(100, 30 * 60_000L)!!.contains("Tempo"))
        assertNotNull(cfg.limiteDeExecucao(null, 0))
    }
    @Test fun modosDeLimitePodemSerUsadosSeparadamente() {
        assertNull(ConfigFarmacao(bateriaMin = null, duracaoMin = null, maxProdutos = 4).limiteDeExecucao(null, Long.MAX_VALUE))
        assertFalse(ConfigFarmacao(maxProdutos = 4).quantidadeAtingida(mapOf("COZINHA" to 3)))
        assertTrue(ConfigFarmacao(maxProdutos = 4).quantidadeAtingida(mapOf("COZINHA" to 2, "MODA" to 2)))
    }
    @Test fun limitesPorTipoExcluemOutrosTiposEParamAoPreencherTodasAsMetas() {
        val cfg = ConfigFarmacao(maxProdutos = null, porTipo = mapOf("COZINHA" to 2, "MODA" to 1))
        assertTrue(cfg.aceita(TipoFarmacao.COZINHA, emptyMap()))
        assertFalse(cfg.aceita(TipoFarmacao.OUTROS, emptyMap()))
        assertFalse(cfg.aceita(TipoFarmacao.COZINHA, mapOf("COZINHA" to 2)))
        assertFalse(cfg.quantidadeAtingida(mapOf("COZINHA" to 2)))
        assertTrue(cfg.quantidadeAtingida(mapOf("COZINHA" to 2, "MODA" to 1)))
        assertTrue(cfg.copy(maxProdutos = 1).quantidadeAtingida(mapOf("COZINHA" to 1)))
    }
    @Test fun configuracaoPersisteOperacaoLimitesTiposBuscaEMetodo() {
        val cfg = ConfigFarmacao(true, 60, 45, 12, mapOf("COZINHA" to 5, "MODA" to 7), "inox", "gemini")
        assertEquals(cfg, ConfigFarmacao.de(cfg.json()))
        val soQuantidade = cfg.copy(bateriaMin = null, duracaoMin = null)
        assertEquals(soQuantidade, ConfigFarmacao.de(soQuantidade.json()))
    }
    @Test fun configuracaoRecusaValoresInvalidosENenhumLimite() {
        for (cfg in listOf(ConfigFarmacao(bateriaMin = 101), ConfigFarmacao(duracaoMin = 0),
            ConfigFarmacao(maxProdutos = -1), ConfigFarmacao(porTipo = mapOf("TIPO_INVALIDO" to 1)),
            ConfigFarmacao(porTipo = mapOf("MODA" to 0)), ConfigFarmacao(bateriaMin = null, duracaoMin = null, maxProdutos = null))) {
            assertThrows(IllegalArgumentException::class.java) { cfg.validar() }
        }
    }
    @Test fun tempoAtivoPausaENaoContaIntervaloPausado() {
        val ativa = SessaoFarmacao(1, ConfigFarmacao(), "ATIVA", true, 100, acumuladoMs = 5000, rodandoDesde = 10_000)
        assertEquals(8000L, ativa.decorrido(13_000))
        val pausada = ativa.copy(estado = "PAUSADA", acumuladoMs = ativa.decorrido(13_000), rodandoDesde = 0)
        assertEquals(8000L, pausada.decorrido(999_000))
        assertEquals(pausada, SessaoFarmacao.de(pausada.json()))
        assertEquals(9000L, pausada.copy(estado = "ATIVA", rodandoDesde = 999_000).decorrido(1_000_000))
    }
    @Test fun classificaTiposSemMisturarEscovaPetComLimpeza() {
        assertEquals(TipoFarmacao.PETS, TipoFarmacao.de(produto(titulo = "Escova para cachorro pet")))
        assertEquals(TipoFarmacao.COZINHA, TipoFarmacao.de(produto()))
        assertEquals(TipoFarmacao.MODA, TipoFarmacao.de(produto(titulo = "Vestido feminino")))
        assertEquals(TipoFarmacao.TECNOLOGIA, TipoFarmacao.de(produto(titulo = "Mini caixa de som portátil")))
    }
    @Test fun rankingConsideraComissaoEDemandaMasPenalizaComplexidadeVisual() {
        val simples = produto("1")
        val complexo = simples.copy(itemId = "2", origem = "outro", titulo = "Panela de inox várias cores escolha a cor", precoMax = 200.0)
        val baixaComissao = simples.copy(itemId = "3", origem = "baixo", comissaoValor = .1, comissaoPct = .01)
        val lista = RankingFarmacao.ordenar(listOf(complexo, baixaComissao, simples), ConfigFarmacao(), emptyMap())
        assertEquals("1", lista.first().produto.itemId)
        assertTrue(lista.first().score > lista.last().score)
    }
    @Test fun rankingRemoveSemFotoSemDemandaComissaoInvalidaRestritosEQuotaCheia() {
        val p = produto()
        val invalidos = listOf(p.copy(imagens = "[]"), p.copy(nota = 3.0), p.copy(vendas = 0),
            p.copy(comissaoPct = 0.0), p.copy(titulo = "Vape descartável"))
        for (invalido in invalidos) assertTrue(RankingFarmacao.ordenar(listOf(invalido), ConfigFarmacao(), emptyMap()).isEmpty())
        assertTrue(RankingFarmacao.ordenar(listOf(p), ConfigFarmacao(porTipo = mapOf("COZINHA" to 1)), mapOf("COZINHA" to 1)).isEmpty())
    }
    @Test fun catalogoDeduplicaDuasFontesEExcluiConhecidos() {
        val api = CatalogoTeste()
        val resultado = CatalogoFarmacao.buscar(api, ConfigFarmacao(), emptyMap(), emptySet(), 1, 0.0, 1_800_000_000_000L) {}
        assertEquals(1, resultado.size)
        assertEquals(2, api.chamadasOferta)
        assertTrue(CatalogoFarmacao.buscar(api, ConfigFarmacao(), emptyMap(), setOf("100:200"), 1, 0.0, 1_800_000_000_000L) {}.isEmpty())
    }
    @Test fun consultaRespeitaTipoFaltantePaginaEPisoDeComissao() {
        val palavras = mutableListOf<String?>(); val paginas = mutableListOf<Int>()
        val api = object : CatalogoTeste() {
            override fun ofertas(itemId: String?, shopId: String?, keyword: String?, page: Int, limit: Int,
                fresco: Boolean, sortType: Int?, listType: Int?, isAMSSeller: Boolean?, isKeySeller: Boolean?, productCatId: Long?): List<OfertaShopee> {
                palavras += keyword; paginas += page
                return listOf(ofertaTeste().copy(titulo = "Panela de inox para cozinha"))
            }
        }
        val cfg = ConfigFarmacao(porTipo = mapOf("COZINHA" to 2, "MODA" to 1))
        val resultado = CatalogoFarmacao.buscar(api, cfg, mapOf("MODA" to 1), emptySet(), 3, .2, 1_800_000_000_000L) {}
        assertTrue(resultado.isEmpty())
        assertTrue(palavras.all { it == "panela" }); assertEquals(listOf(3, 3), paginas)
    }
    @Test fun interrupcaoOuFalhaDaApiNaoSelecionaProdutoNemMudaParaInterface() {
        val api = CatalogoTeste()
        assertThrows(IllegalStateException::class.java) {
            CatalogoFarmacao.buscar(api, ConfigFarmacao(), emptyMap(), emptySet(), 1, 0.0, 1_800_000_000_000L) { error("Parou") }
        }
        assertEquals(0, api.chamadasOferta)
        val quebrada = object : CatalogoTeste() {
            override fun ofertas(itemId: String?, shopId: String?, keyword: String?, page: Int, limit: Int,
                fresco: Boolean, sortType: Int?, listType: Int?, isAMSSeller: Boolean?, isKeySeller: Boolean?, productCatId: Long?): List<OfertaShopee> = throw ErroShopeeApi(false, "Credencial recusada")
        }
        assertThrows(ErroShopeeApi::class.java) { CatalogoFarmacao.buscar(quebrada, ConfigFarmacao(), emptyMap(), emptySet(), 1, 0.0, 1_800_000_000_000L) {} }
    }
}
