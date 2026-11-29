package br.fabricaafiliados.autonomo

import org.json.JSONArray
import org.json.JSONObject

internal enum class TipoFarmacao(val rotulo: String, val termos: List<String>) {
    PETS("Pets", listOf("pet", "gato", "cachorro", "comedouro", "coleira")),
    INFANTIL("Infantil", listOf("bebe", "infantil", "brinquedo", "crianca")),
    BELEZA("Beleza e cuidados", listOf("maquiagem", "batom", "cabelo", "secador", "perfume", "unha", "sabonete")),
    MODA("Moda e calçados", listOf("vestido", "camiseta", "calca", "cropped", "short", "tenis", "sapato", "sandalia", "bolsa", "mochila")),
    LIMPEZA("Limpeza", listOf("limpeza", "mop", "aspirador", "sabao", "percarbonato", "escova", "tira manchas")),
    ORGANIZACAO("Organização", listOf("organizador", "cabide", "prateleira", "gaveta", "caixa organizadora")),
    COZINHA("Cozinha", listOf("panela", "copo", "garrafa", "caneca", "xicara", "taca", "frigideira", "forma", "faca", "talher", "pote", "marmita", "cafeteira", "air fryer", "triturador", "cozinha")),
    TECNOLOGIA("Tecnologia", listOf("fone", "microfone", "relogio", "carregador", "camera", "caixa de som", "teclado", "mouse", "celular", "usb")),
    FERRAMENTAS("Ferramentas", listOf("ferramenta", "furadeira", "parafusadeira", "alicate", "chave", "serra")),
    ESPORTES("Esportes e lazer", listOf("esporte", "academia", "fitness", "bicicleta", "halter", "pesca", "camping")),
    CASA("Casa e decoração", listOf("toalha", "lencol", "cama", "tapete", "luminaria", "lampada", "led", "cortina", "ventilador", "umidificador", "decoracao")),
    OUTROS("Outros", emptyList());

    companion object {
        private val padroes by lazy {
            entries.associateWith { tipo -> tipo.termos.map { termo ->
                val palavras = termo.split(' ').joinToString("[\\s-]+") { palavra ->
                    when (palavra) {
                        "infantil" -> "(?:infantil|infantis)"
                        "som" -> "(?:som|sons)"
                        else -> Regex.escape(palavra) + if (palavra.length > 2 && !palavra.endsWith('s')) "(?:s|es)?" else ""
                    }
                }
                Regex("(?<![\\p{L}\\p{N}])$palavras(?![\\p{L}\\p{N}])")
            } }
        }
        fun de(produto: Produto): TipoFarmacao {
            val titulo = InteligenciaOfertasShopee.normalizar(produto.titulo)
            return entries.firstOrNull { tipo -> padroes.getValue(tipo).any { it.containsMatchIn(titulo) } } ?: OUTROS
        }
    }
}

internal data class ConfigFarmacao(
    val gerarVideos: Boolean = false,
    val bateriaMin: Int? = 60,
    val duracaoMin: Int? = 30,
    val maxProdutos: Int? = 10,
    val porTipo: Map<String, Int> = emptyMap(),
    val palavraChave: String = "",
    val metodo: String = "padrao",
) {
    fun validar() {
        require(bateriaMin == null || bateriaMin in 5..95) { "Bateria mínima: de 5% a 95%." }
        require(duracaoMin == null || duracaoMin in 1..1440) { "Duração: de 1 a 1.440 minutos." }
        require(maxProdutos == null || maxProdutos in 1..10000) { "Quantidade: de 1 a 10.000 produtos." }
        require(porTipo.all { (tipo, qtd) -> TipoFarmacao.entries.any { it.name == tipo } && qtd in 1..1000 }) { "Confira as quantidades por tipo (1 a 1.000)." }
        require(bateriaMin != null || duracaoMin != null || maxProdutos != null || porTipo.isNotEmpty()) { "Escolha pelo menos um limite para a sessão." }
        require(palavraChave.length <= 100) { "Busca específica: até 100 caracteres." }
        MetodoGeracao.especifico(metodo)
    }
    fun aceita(tipo: TipoFarmacao, contagem: Map<String, Int>): Boolean = porTipo.isEmpty() ||
        (contagem[tipo.name] ?: 0) < (porTipo[tipo.name] ?: 0)
    fun quantidadeAtingida(contagem: Map<String, Int>): Boolean =
        (maxProdutos != null && contagem.values.sum() >= maxProdutos) ||
            (porTipo.isNotEmpty() && porTipo.all { (tipo, max) -> (contagem[tipo] ?: 0) >= max })
    fun limiteDeExecucao(bateria: Int?, decorridoMs: Long): String? = when {
        bateriaMin != null && bateria == null -> "Leitura da bateria indisponível; sessão pausada."
        bateriaMin != null && bateria != null && bateria <= bateriaMin -> "Limite de bateria atingido ($bateria% ≤ $bateriaMin%)."
        duracaoMin != null && decorridoMs >= duracaoMin * 60_000L -> "Tempo de trabalho atingido ($duracaoMin min)."
        else -> null
    }
    fun json(): String = JSONObject().put("gerarVideos", gerarVideos).put("bateriaMin", bateriaMin)
        .put("duracaoMin", duracaoMin).put("maxProdutos", maxProdutos).put("porTipo", JSONObject(porTipo))
        .put("palavraChave", palavraChave).put("metodo", metodo).toString()
    companion object {
        fun de(json: String): ConfigFarmacao {
            val j = JSONObject(json); val tipos = j.optJSONObject("porTipo") ?: JSONObject()
            return ConfigFarmacao(j.optBoolean("gerarVideos"),
                if (j.has("bateriaMin") && !j.isNull("bateriaMin")) j.getInt("bateriaMin") else null,
                if (j.has("duracaoMin") && !j.isNull("duracaoMin")) j.getInt("duracaoMin") else null,
                if (j.has("maxProdutos") && !j.isNull("maxProdutos")) j.getInt("maxProdutos") else null,
                tipos.keys().asSequence().associateWith { tipos.getInt(it) }, j.optString("palavraChave"), j.optString("metodo", "padrao"))
                .also { it.validar() }
        }
    }
}

internal data class CandidatoFarmacao(val produto: Produto, val tipo: TipoFarmacao, val score: Double, val motivo: String)

internal object RankingFarmacao {
    fun ordenar(produtos: List<Produto>, cfg: ConfigFarmacao, contagem: Map<String, Int>,
        subcategoriasRecentes: Map<String, Int> = emptyMap()): List<CandidatoFarmacao> =
        produtos.distinctBy { ImportacaoLojaShopee.chaveProduto(it) }.mapNotNull { p ->
            val tipo = TipoFarmacao.de(p)
            val relevancia = FiltroRelevanciaProduto.avaliar(p)
            val pontuacao = InteligenciaOfertasShopee.pontuarProduto(p, subcategoriasRecentes)
            val temFoto = runCatching {
                ShopeeGraphql.strings(JSONArray(p.imagens)).any(ShopeeGraphql::imagemValida)
            }.getOrDefault(false)
            if (!cfg.aceita(tipo, contagem) || !pontuacao.elegivel || !relevancia.podeGarimpar ||
                p.nota?.let { it.isFinite() && it in 4.7..5.0 } != true || (p.vendas ?: 0) < 20 ||
                (p.comissaoPct ?: 0.0) <= 0.0 ||
                listOfNotNull(p.precoMin, p.precoMax, p.comissaoPct, p.comissaoValor).any { !it.isFinite() || it < 0 } ||
                !temFoto) return@mapNotNull null
            val variacaoPreco = if ((p.precoMin ?: 0.0) > 0.0) ((p.precoMax ?: p.precoMin!!) - p.precoMin!!) / p.precoMin else 0.0
            val penalidadeVisual = relevancia.alertas.size * 12.0 + (if (relevancia.quantidade != null) 6.0 else 0.0) +
                variacaoPreco.coerceIn(0.0, 2.0) * 10.0
            val diversidade = (contagem[tipo.name] ?: 0).coerceAtMost(5) * 3.0
            val score = (pontuacao.score - penalidadeVisual - diversidade).coerceAtLeast(0.0)
            CandidatoFarmacao(p, tipo, score,
                "Nota ${p.nota} · ${p.vendas} vendas · comissão ${"%.1f".format(java.util.Locale.ROOT, p.comissaoPct!! * 100)}% · " +
                    if (penalidadeVisual == 0.0) "visual simples" else "complexidade visual considerada")
        }.sortedWith(compareByDescending<CandidatoFarmacao> { it.score }.thenBy { it.produto.itemId })
}

/** Consulta somente o catálogo oficial; uma falha de API nunca abre a interface como fallback. */
internal object CatalogoFarmacao {
    /** O pool pode esperar vários minutos por um vídeo: não o trate como oferta atual. */
    fun revalidar(api: CatalogoShopee, candidato: CandidatoFarmacao, cfg: ConfigFarmacao,
        contagem: Map<String, Int>, piso: Double, agora: Long,
        subcategoriasRecentes: Map<String, Int> = emptyMap(), verificar: () -> Unit): CandidatoFarmacao? {
        verificar()
        val p = candidato.produto
        val loja = requireNotNull(p.lojaId)
        val item = requireNotNull(p.itemId)
        val ofertas = api.ofertas(itemId = item, shopId = loja, limit = 1, fresco = true)
        verificar()
        val oferta = ofertas.firstOrNull { it.shopId == loja && it.itemId == item }
        if (GuardaOfertaShopee.avaliar(oferta, agora, piso) != null) return null
        return RankingFarmacao.ordenar(listOf(requireNotNull(oferta).aplicar(p, agora)), cfg, contagem,
            subcategoriasRecentes).firstOrNull()
    }

    fun buscar(api: CatalogoShopee, cfg: ConfigFarmacao, contagem: Map<String, Int>, conhecidos: Set<String>,
        pagina: Int, piso: Double, agora: Long, verificar: () -> Unit): List<CandidatoFarmacao> {
        val tipos = TipoFarmacao.entries.filter { cfg.porTipo.isNotEmpty() && cfg.aceita(it, contagem) }
        val termos = if (cfg.palavraChave.isNotBlank()) listOf(cfg.palavraChave)
            else if (tipos.isNotEmpty()) tipos.map { it.termos.firstOrNull() }.distinct() else listOf(null)
        val pool = linkedMapOf<String, Produto>()
        for (termo in termos) {
            for (ordem in listOf(ShopeeGraphql.SORT_MAIOR_COMISSAO, ShopeeGraphql.SORT_MAIS_VENDIDOS)) {
                verificar()
                val ofertas = api.ofertas(keyword = termo, page = pagina, limit = 50, sortType = ordem, fresco = true)
                for (o in ofertas) {
                    val chave = "${o.shopId}:${o.itemId}"
                    if (chave in conhecidos || GuardaOfertaShopee.avaliar(o, agora, piso) != null) continue
                    pool.putIfAbsent(chave, o.aplicar(Produto(origem = "https://shopee.com.br/product/${o.shopId}/${o.itemId}"), agora))
                }
            }
        }
        verificar()
        return RankingFarmacao.ordenar(pool.values.toList(), cfg, contagem)
    }
}
