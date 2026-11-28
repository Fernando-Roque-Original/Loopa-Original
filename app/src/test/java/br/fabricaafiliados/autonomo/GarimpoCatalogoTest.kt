package br.fabricaafiliados.autonomo

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

internal fun ofertaTeste(item: String = "200", shop: String = "100"): OfertaShopee =
    ShopeeGraphql.ofertas(JSONObject("""{"productOfferV2":{"nodes":[{"itemId":"$item","shopId":"$shop",
    "productName":"Suporte de mesa dobrável","imageUrl":"https://down-br.img.susercontent.com/file/capa",
    "priceMin":30,"priceMax":30,"commissionRate":0.12,"sellerCommissionRate":0.03,"commission":3.6,
    "sales":200,"ratingStar":4.9,"productCatIds":[10],"periodEndTime":2000000000}]}}""")).single()

internal open class CatalogoTeste : CatalogoShopee {
    var chamadasOferta = 0
    var pagina = PaginaFeed(emptyList(), 0, 60, 0, false, 0)
    var oferta: OfertaShopee? = ofertaTeste()
    override fun ofertas(itemId: String?, shopId: String?, keyword: String?, page: Int, limit: Int, fresco: Boolean, sortType: Int?, listType: Int?, isAMSSeller: Boolean?, isKeySeller: Boolean?, productCatId: Long?): List<OfertaShopee> {
        chamadasOferta++
        return listOfNotNull(oferta)
    }
    override fun feeds(modo: String) = listOf(FeedShopee("f", null, "Shopee Oficial BR", null, 100, "2026-11-25", "FULL"))
    override fun dadosFeed(id: String, offset: Int, limit: Int) = pagina.copy(offset = offset)
    override fun lojas(keyword: String?, page: Int, sortType: Int?, isKeySeller: Boolean?) = emptyList<LojaOfertaShopee>()
    override fun conversoes(inicio: Long, fim: Long, scrollId: String?) = PaginaConversoes(emptyList(), false, null)
    override fun linkCurto(origem: String, subIds: List<String>) = "https://shope.ee/test"
}

class GarimpoCatalogoTest {
    private val agora = 1_800_000_000_000L
    private fun item(id: String = "200") = ItemFeedShopee(id, "Suporte de mesa dobrável",
        "Material: aço inox. Dimensões: 20 cm de altura.", 4.9,
        listOf("https://down-br.img.susercontent.com/file/capa"), "https://shopee.com.br/product/100/$id", listOf("10"), false)

    @Test fun cursorResetaAoMudarDataOuIdESoAvancaPeloNumeroRealDeLinhas() {
        val f = FeedShopee("f", null, "Oficial BR", null, 100, "hoje", "FULL")
        val c = CursorFeed("f", "ontem", 60).alinhar(f)
        assertEquals(0, c.offset)
        assertEquals(30, c.avancar(PaginaFeed(emptyList(),0,60,100,true,30)).offset)
        assertEquals(0, c.avancar(PaginaFeed(emptyList(),0,60,30,false,30)).offset)
        assertThrows(IllegalArgumentException::class.java) { c.avancar(PaginaFeed(emptyList(),60,60,100,true,30)) }
        assertThrows(IllegalArgumentException::class.java) { c.avancar(PaginaFeed(emptyList(),0,60,100,true,0)) }
    }
    @Test fun priorizaFeedOficialMaisRecente() {
        val f = FeedShopee("a",null,"Shopee Brasil",null,1,"2026-11-26","FULL")
        val of = f.copy(id="b",nome="Shopee Oficial BR",data="2026-11-25")
        assertEquals(listOf("c","b","a"), GarimpoCatalogo.ordenarFeeds(listOf(f,of,of.copy(id="c",data="2026-11-26"))).map { it.id })
    }
    @Test fun guardaRejeitaAusenciaVencimentoComissaoEPiso() {
        assertNotNull(GuardaOfertaShopee.avaliar(null, agora, 0.0))
        assertNotNull(GuardaOfertaShopee.avaliar(ofertaTeste().copy(fim = agora/1000), agora, 0.0))
        assertNotNull(GuardaOfertaShopee.avaliar(ofertaTeste().copy(comissao = 0.0), agora, 0.0))
        assertNotNull(GuardaOfertaShopee.avaliar(ofertaTeste().copy(comissao = .01), agora, .02))
        assertNull(GuardaOfertaShopee.avaliar(ofertaTeste(), agora, .05))
        assertNotNull(GuardaOfertaShopee.avaliar(ofertaTeste().copy(inicio=agora/1000+1),agora,0.0))
    }
    @Test fun rankingPrefereVariacaoUnicaComissaoExtraEVendasSemConfiarNaOrdemDaApi() {
        val o = ofertaTeste()
        val score = RankingCatalogo.pontuar(o,agora,0.0,emptySet())!!
        assertTrue(score > RankingCatalogo.pontuar(o.copy(precoMax=90.0,vendas=10000),agora,0.0,emptySet())!!)
        assertTrue(score > RankingCatalogo.pontuar(o.copy(comissaoLoja=0.0),agora,0.0,emptySet())!!)
        assertTrue(RankingCatalogo.pontuar(o,agora,0.0,setOf("10"))!! > score)
        assertTrue(score > RankingCatalogo.pontuar(o.copy(titulo="Kit 6 suportes de mesa"),agora,0.0,emptySet())!!)
        assertNull(RankingCatalogo.pontuar(o.copy(nota=4.6),agora,0.0,emptySet()))
        assertNull(RankingCatalogo.pontuar(o.copy(titulo="Vape"),agora,0.0,emptySet()))
    }
    @Test fun preFiltroNaoGastaOfertaEmConhecidoRiscoOuNotaBaixaEPreservaDescricaoEGaleria() {
        val api = CatalogoTeste()
        val bom = item()
        api.pagina = PaginaFeed(listOf(item("201"), item("202").copy(titulo="Caixa surpresa"),
            item("203").copy(nota=4.0), bom),0,60,100,true,4)
        val cursores = mutableListOf<CursorFeed>()
        val resultado = GarimpoCatalogo.buscar(api,api.feeds(),CursorFeed(),setOf("201"),agora,0.0,persistir=cursores::add)
        assertEquals(3,api.chamadasOferta)
        assertNotNull(resultado)
        assertEquals(bom.descricao,resultado!!.produto.descricao)
        assertEquals(4,cursores.last().offset)
        assertEquals(1,JSONArray(resultado.produto.imagens).length())
    }
    @Test fun extracaoHibridaMantemCapaETituloOficiaisQuandoPaginaBloqueia() {
        val api = CatalogoTeste()
        val e = ExtracaoHibridaShopee(api, { "https://shopee.com.br/product/100/200" }, { error("Bloqueada") }, { agora })
        val p = e.extrair(Produto(origem="https://shope.ee/x"))
        assertEquals("200",p.itemId); assertEquals(api.oferta!!.titulo,p.titulo)
        assertTrue(p.imagens.contains("capa")); assertNull(p.descricao)
    }
    @Test fun erroDeRedeNaoAvancaCursorDoLoteIncompleto() {
        val api = object : CatalogoTeste() {
            override fun ofertas(itemId: String?,shopId: String?,keyword: String?,page:Int,limit:Int,fresco:Boolean, sortType: Int?, listType: Int?, isAMSSeller: Boolean?, isKeySeller: Boolean?, productCatId: Long?):List<OfertaShopee> {
                throw ErroShopeeApi(true,"Timeout")
            }
        }
        api.pagina = PaginaFeed(listOf(item()),0,60,100,true,1)
        val cursores = mutableListOf<CursorFeed>()
        runCatching { GarimpoCatalogo.buscar(api,api.feeds(),CursorFeed(),emptySet(),agora,0.0,persistir=cursores::add) }
        assertTrue(cursores.all { it.offset == 0 })
    }
    @Test fun consultasRapidasNaoAlteramCursorQuandoEncontramProduto() {
        val cursores = mutableListOf<CursorFeed>()
        val api = CatalogoTeste()
        val inicial = CursorFeed("f", "2026-11-25", 120)
        val resultado = GarimpoCatalogo.buscar(api, api.feeds(), inicial, emptySet(), agora, 0.0,
            persistir = cursores::add, complementar = { it.copy(descricao = item().descricao) })
        assertNotNull(resultado)
        assertEquals("api_top_ams", JSONObject(resultado!!.evidencia).getString("fonte"))
        assertTrue(cursores.isEmpty())
        assertEquals(2, api.chamadasOferta)
    }
    @Test fun timeoutNasDuasConsultasRapidasRetomaFeedNoOffsetSalvo() {
        val consultas = mutableListOf<Int?>()
        val api = object : CatalogoTeste() {
            override fun ofertas(itemId: String?, shopId: String?, keyword: String?, page: Int, limit: Int,
                fresco: Boolean, sortType: Int?, listType: Int?, isAMSSeller: Boolean?, isKeySeller: Boolean?, productCatId: Long?): List<OfertaShopee> {
                consultas += sortType
                if (sortType != null) throw ErroShopeeApi(true, "Timeout")
                return listOf(ofertaTeste())
            }
            override fun dadosFeed(id: String, offset: Int, limit: Int): PaginaFeed {
                assertEquals(120, offset)
                return PaginaFeed(listOf(item()), offset, limit, 500, true, 1)
            }
        }
        val cursores = mutableListOf<CursorFeed>()
        val resultado = GarimpoCatalogo.buscar(api, api.feeds(), CursorFeed("f", "2026-11-25", 120),
            emptySet(), agora, 0.0, persistir = cursores::add)
        assertNotNull(resultado)
        assertEquals(listOf(5, 2, null), consultas)
        assertEquals(listOf(120, 121), cursores.map { it.offset })
    }
    @Test fun falhaTransitoriaAoComplementarRapidoNaoAbortaFeed() {
        val api = CatalogoTeste().apply { pagina = PaginaFeed(listOf(item()), 0, 60, 100, true, 1) }
        val resultado = GarimpoCatalogo.buscar(api, api.feeds(), CursorFeed(), emptySet(), agora, 0.0,
            complementar = { throw java.io.IOException("Timeout") })
        assertNotNull(resultado)
        assertEquals("api_feed", JSONObject(resultado!!.evidencia).getString("fonte"))
    }
    @Test fun conhecidosSaoIgnoradosNasConsultasRapidasERecusaDeSchemaPermiteBase() {
        val api = object : CatalogoTeste() {
            override fun ofertas(itemId: String?, shopId: String?, keyword: String?, page: Int, limit: Int,
                fresco: Boolean, sortType: Int?, listType: Int?, isAMSSeller: Boolean?, isKeySeller: Boolean?, productCatId: Long?) =
                consultarShopeeCompativel(
                    { if (sortType != null) throw ErroShopeeApi(true, "Schema", true) else emptyList() },
                    { listOf(ofertaTeste()) })
        }
        val resultado = GarimpoCatalogo.buscar(api, emptyList(), CursorFeed(), setOf("200"), agora, 0.0,
            complementar = { error("Produto conhecido não deve ser complementado") })
        assertNull(resultado)
    }
    @Test fun cancelamentoNaoEEngolidoPelasConsultasRapidas() {
        val api = CatalogoTeste()
        assertThrows(java.util.concurrent.CancellationException::class.java) {
            GarimpoCatalogo.buscar(api, emptyList(), CursorFeed(), emptySet(), agora, 0.0,
                verificar = { throw java.util.concurrent.CancellationException() })
        }
        assertEquals(0, api.chamadasOferta)
    }
    @Test fun conteudoAntigoComPrecoTambemERecusadoAntesDeReservarTela() {
        assertNotNull(ConformidadePublicacao.motivo("Produto por R$ 20","Produto #casa #loja",Produto(origem="x")))
        assertNull(ConformidadePublicacao.motivo("Veja o suporte","Suporte #casa #loja",Produto(origem="x")))
    }
    @Test fun carrinhoRecusaOutroVendedorModeloOuSomenteFotoParecida() {
        val titulo="Suporte de mesa dobrável ajustável"
        assertFalse(VinculoExatoProduto.podeSelecionar("$titulo https://shopee.com.br/product/999/200",titulo,"100","200",true,true))
        assertFalse(VinculoExatoProduto.podeSelecionar("Outro suporte",titulo,"100","200",true,true))
        assertFalse(VinculoExatoProduto.podeSelecionar(titulo,titulo,"100","200",false,true))
        assertTrue(VinculoExatoProduto.podeSelecionar(titulo,titulo,"100","200",true,true))
        assertTrue(VinculoExatoProduto.podeSelecionar("$titulo https://shopee.com.br/product/100/200",titulo,"100","200",false,false))
        assertFalse(VinculoExatoProduto.textoCompativel("Cartão memória 64GB","Cartão memória 128GB"))
    }
}

class CapaCatalogoPublicacaoTest {
    @Test fun capaOficialPriorizaComparacaoSemTrocarFotosUsadasNoVideo() {
        val pasta = java.nio.file.Files.createTempDirectory("capa-catalogo").toFile()
        try {
            val aprovada = java.io.File(pasta,"base-0.jpg").apply { writeText("fixture") }
            val capa = java.io.File(pasta,"capa-catalogo").apply { writeText("fixture-oficial") }
            val base = FotosBase.Conjunto(listOf(aprovada.path),listOf(aprovada.path))
            val item = PostagemAgendada(produtoId=1,fotosBase=base.toJson())
            val vars = Publicacao.variaveisDe(item,Produto(origem="https://shopee.com.br/product/100/200",lojaId="100",itemId="200"))
            assertEquals(capa.path,vars.getValue("FOTOS_BASE").split('|').first())
            assertEquals(listOf(aprovada.path),FotosBase.Conjunto.de(item.fotosBase).usadas)
            assertEquals("100",vars["LOJA_ID"]);assertEquals("200",vars["ITEM_ID"])
        } finally { pasta.deleteRecursively() }
    }
}
