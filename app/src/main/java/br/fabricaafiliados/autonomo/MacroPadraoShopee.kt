package br.fabricaafiliados.autonomo

import android.content.Context
import android.os.Build
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Macro oficial da Shopee (19 passos) baseada em **Boxes Nomeados**.
 *
 * Cada passo referencia um box nomeado em [BOXES_PADRAO] (calibrado a partir
 * de `saida/calibracao_shopee.json` para 1080x2340) com metadados de
 * acessibilidade (resource-id, texto, content-desc, classe), detecção visual
 * por template/cor e fallback automático para coordenadas relativas / OCR.
 */
object MacroPadraoShopee {
    const val NOME_MACRO_PADRAO = "Redmi Note 8"
    internal const val NOME_NOTE8_LEGADO = "redmi note 8"
    const val NOME_MOTO_G54 = "Moto G54"
    const val NOME_POCO_M6_PRO_4G = "Poco M6 Pro 4G"
    const val NOME_REDMI_13C = "Redmi 13C"
    const val NOME_GALAXY_A20 = "Galaxy A20"
    internal const val NOME_LEGADO = "Publicação Shopee Vídeo (Calibração PC)"
    const val PACOTE_SHOPEE = "com.shopee.br"

    /**
     * Catálogo padrão dos boxes nomeados da Shopee Vídeo + box auxiliar
     * do carrinho laranja. Qualquer box calibrado visualmente pelo usuário no
     * [BoxRepositorio] sobrescreve automaticamente o padrão correspondente.
     */
    val BOXES_PADRAO: Map<String, BoxDefinicao> = linkedMapOf(
        "live_video" to BoxDefinicao.deLimitesNorm(
            nome = "live_video",
            // Medido no Redmi Note 8 (1080x2340): o rótulo "Live e Vídeo" fica em
            // (467,2296) com 145x38. O valor anterior (y≈0.94) vinha da calibração
            // de PC e caía acima da barra de abas.
            x1 = 0.4324f, y1 = 0.9812f, x2 = 0.5667f, y2 = 0.9974f,
            textos = listOf("Live e Vídeo"),
            contentDescs = listOf("Live e Vídeo", "tab_bar_button_video_and_live"),
            // O rótulo curto "Vídeo" também aparece no rodapé da galeria e na aba
            // "Vídeo" do seletor de mídia. Exigir id/texto impede o passo de casar
            // fora da tela inicial e clicar no rodapé.
            classes = listOf("android.widget.TextView", "android.widget.FrameLayout", "android.view.ViewGroup"),
            exigirMetadado = true,
        ),
        "criar" to BoxDefinicao.deLimitesNorm(
            nome = "criar",
            x1 = 0.9037f, y1 = 0.0474f, x2 = 0.9648f, y2 = 0.0756f,
            resourceIds = listOf("com.shopee.br:id/iv_create", "com.shopee.br:id/iv_post", "com.shopee.br:id/btn_create"),
            textos = listOf("Criar", "+"),
            // Medido no Redmi Note 8: o botão é um ViewGroup sem id e sem texto,
            // identificado apenas por este content-desc de automação da própria Shopee.
            // Sem ele aqui o box nunca casava e a macro seguia por coordenada cega.
            contentDescs = listOf("Criar", "Criar vídeo", "Postar", "Publicar", "Câmera", "click top right create icon"),
            classes = listOf("android.widget.ImageView", "android.widget.FrameLayout", "android.view.ViewGroup"),
        ),
        "biblioteca" to BoxDefinicao.deLimitesNorm(
            nome = "biblioteca",
            x1 = 0.7391f, y1 = 0.7584f, x2 = 0.8596f, y2 = 0.8465f,
            resourceIds = listOf("com.shopee.br:id/ll_gallery_entrance"),
            textos = listOf("Biblioteca", "Galeria", "Upload"),
            contentDescs = listOf("Biblioteca", "Galeria"),
            classes = listOf("android.widget.LinearLayout", "android.widget.ImageView"),
        ),
        "seletor_album" to BoxDefinicao.deLimitesNorm(
            nome = "seletor_album",
            x1 = 0.4028f, y1 = 0.0342f, x2 = 0.5963f, y2 = 0.1000f,
            // Na Shopee 3.85.37 o texto virou título não clicável; quem abre a lista é o container lyt_pick_title.
            resourceIds = listOf("com.shopee.br:id/lyt_pick_title"),
            textos = listOf("Todos", "Recentes", "Galeria"),
            classes = listOf("android.widget.LinearLayout", "android.view.ViewGroup"),
        ),
        "album_fabrica" to BoxDefinicao.deLimitesNorm(
            nome = "album_fabrica",
            x1 = 0.2343f, y1 = 0.6551f, x2 = 1.0000f, y2 = 0.7073f,
            textos = listOf("FabricaAfiliados"),
            contentDescs = listOf("FabricaAfiliados"),
            // Nome próprio do álbum: ancorar impede casar com "FabricaUSB".
            exigirMetadado = true,
            exigirTextoExato = true,
            classes = listOf("android.widget.TextView", "android.view.ViewGroup"),
        ),
        "selecionar_video" to BoxDefinicao.deLimitesNorm(
            nome = "selecionar_video",
            x1 = 0.1556f, y1 = 0.1543f, x2 = 0.2472f, y2 = 0.1966f,
            resourceIds = listOf("com.shopee.br:id/ll_check"),
            exigirMetadado = true,
            classes = listOf("android.widget.LinearLayout", "android.widget.FrameLayout"),
        ),
        "confirmar_video" to BoxDefinicao.deLimitesNorm(
            nome = "confirmar_video",
            x1 = 0.7118f, y1 = 0.8546f, x2 = 0.9748f, y2 = 0.8835f,
            textos = listOf("Próximo", "Confirmar", "Avançar"),
            contentDescs = listOf("Próximo", "Confirmar"),
            classes = listOf("android.widget.TextView", "android.widget.Button"),
            corAlvoRgb = BoxDetector.COR_LARANJA_SHOPEE,
            exigirMetadado = true,
        ),
        "proximo_galeria" to BoxDefinicao.deLimitesNorm(
            nome = "proximo_galeria",
            x1 = 0.7731f, y1 = 0.9483f, x2 = 0.9694f, y2 = 0.9812f,
            resourceIds = listOf("com.shopee.br:id/tv_pick_top_next", "com.shopee.br:id/tv_pick_next"),
            textos = listOf("Próximo", "Avançar"),
            // Medido no aparelho: a grade de mídia também tem TextViews "check" clicáveis
            // que casavam por classe e roubavam o passo. Exigir id/texto resolve.
            classes = listOf("android.widget.TextView", "android.widget.Button"),
            exigirMetadado = true,
            corAlvoRgb = BoxDetector.COR_LARANJA_SHOPEE,
        ),
        "proximo_editor" to BoxDefinicao.deLimitesNorm(
            nome = "proximo_editor",
            x1 = 0.7546f, y1 = 0.9111f, x2 = 0.9491f, y2 = 0.9440f,
            resourceIds = listOf("com.shopee.br:id/tv_compress"),
            textos = listOf("Próximo", "Avançar"),
            classes = listOf("android.widget.TextView", "android.widget.Button"),
            // Em versões novas da Shopee o editor é pulado e a tela já é a de publicação:
            // o "Postar" fica no mesmo lugar e um clique cego publicava sem legenda/produto.
            exigirMetadado = true,
            pularSeIds = listOf("com.shopee.br:id/et_caption", "com.shopee.br:id/ll_add_product_symbol"),
        ),
        "legenda_campo" to BoxDefinicao.deLimitesNorm(
            nome = "legenda_campo",
            x1 = 0.3259f, y1 = 0.1056f, x2 = 1.0000f, y2 = 0.2171f,
            resourceIds = listOf("com.shopee.br:id/et_caption"),
            textos = listOf("legenda", "descreva", "caption"),
            classes = listOf("android.widget.EditText"),
        ),
        "legenda_editar" to BoxDefinicao.deLimitesNorm(
            nome = "legenda_editar",
            x1 = 0.3309f, y1 = 0.1057f, x2 = 0.9840f, y2 = 0.2352f,
            resourceIds = listOf("com.shopee.br:id/et_caption"),
            classes = listOf("android.widget.EditText"),
        ),
        "legenda_ok" to BoxDefinicao.deLimitesNorm(
            nome = "legenda_ok",
            x1 = 0.8752f, y1 = 0.0446f, x2 = 0.9801f, y2 = 0.0734f,
            textos = listOf("OK", "Concluir", "Salvar", "Pronto"),
            contentDescs = listOf("OK", "Concluir", "Salvar"),
            // "OK" tem 2 letras: sem ancoragem casaria dentro de qualquer palavra.
            exigirMetadado = true,
            exigirTextoExato = true,
            classes = listOf("android.widget.TextView", "android.widget.Button"),
        ),
        "abrir_produtos" to BoxDefinicao.deLimitesNorm(
            nome = "abrir_produtos",
            x1 = 0.3454f, y1 = 0.2962f, x2 = 0.9185f, y2 = 0.3278f,
            resourceIds = listOf("com.shopee.br:id/ll_add_product_symbol"),
            // Sem o termo solto "Produto": ele casava com o título "Adicionar Produto"
            // da tela do seletor e o passo clicava no cabeçalho em vez do campo.
            textos = listOf("Adicionar produto", "Adicionar link", "Toque para adicionar produtos"),
            contentDescs = listOf("Adicionar produto"),
            classes = listOf("android.widget.LinearLayout", "android.view.ViewGroup"),
            // O id é estável (medido no aparelho) e a tela do seletor também tem
            // um "Adicionar Produto" no topo: só ancorar por id/texto evita o engano.
            exigirMetadado = true,
        ),
        "produtos_curtidos" to BoxDefinicao.deLimitesNorm(
            nome = "produtos_curtidos",
            x1 = 0.5750f, y1 = 0.1679f, x2 = 0.6750f, y2 = 0.1868f,
            textos = listOf("Minhas Curtidas", "Curtidos", "Curtidas", "Favoritos", "Meus favoritos", "Produtos curtidos"),
            contentDescs = listOf("Minhas Curtidas", "Curtidos", "Curtidas", "Favoritos", "Meus favoritos", "Produtos curtidos"),
            exigirTextoExato = true,
            classes = listOf("android.widget.TextView"),
            exigirMetadado = true,
        ),
        "pesquisar_produto" to BoxDefinicao.deLimitesNorm(
            nome = "pesquisar_produto",
            x1 = 0.1222f, y1 = 0.1034f, x2 = 0.9343f, y2 = 0.1295f,
            textos = listOf("Pesquisar Produtos", "Pesquisar", "Buscar na Shopee"),
            contentDescs = listOf("Pesquisar", "Buscar na Shopee", "click search icon"),
            classes = listOf("android.widget.EditText"),
            exigirMetadado = true,
        ),
        "adicionar_produto" to BoxDefinicao.deLimitesNorm(
            nome = "adicionar_produto",
            x1 = 0.7274f, y1 = 0.3287f, x2 = 0.9724f, y2 = 0.3628f,
            // "Adicionar" sozinho casa com vários botões da lista. O rótulo real
            // do botão da linha do produto é "Adicionar" + o estado "Adicionado".
            textos = listOf("Adicionar", "Adicionado", "Adicionar produto"),
            contentDescs = listOf("Adicionar"),
            classes = listOf("android.widget.TextView", "android.widget.Button"),
        ),
        "confirmar_produto" to BoxDefinicao.deLimitesNorm(
            nome = "confirmar_produto",
            x1 = 0.0316f, y1 = 0.9346f, x2 = 0.9646f, y2 = 0.9939f,
            textos = listOf("Feito", "Concluir", "Confirmar produto"),
            contentDescs = listOf("Feito", "Concluir"),
            // O rodapé do seletor tem só um botão, mas "Confirmar" aparece em
            // diálogos da Shopee. Ancorar evita aceitar um diálogo sobreposto.
            exigirMetadado = true,
            classes = listOf("android.widget.TextView", "android.widget.Button"),
            corAlvoRgb = BoxDetector.COR_LARANJA_SHOPEE,
        ),
        "rotulo_ia" to BoxDefinicao.deLimitesNorm(
            nome = "rotulo_ia",
            x1 = 0.8435f, y1 = 0.5538f, x2 = 0.9769f, y2 = 0.5940f,
            // Medido por pixel no Redmi Note 8: a Shopee desenha este switch em
            // Canvas e NÃO o expõe na árvore de acessibilidade. O único id
            // parecido (tv_ai_generated_title) é o texto à esquerda, que não é
            // clicável — apontar para ele não ligava o rótulo. Por isso o passo
            // depende da coordenada medida + cor, com toque por gesto direto.
            corAlvoRgb = BoxDetector.COR_LARANJA_SHOPEE,
            usarGestoDireto = true,
            classes = listOf("android.widget.Switch", "android.widget.CheckBox", "android.view.View"),
        ),
        "btn_post" to BoxDefinicao.deLimitesNorm(
            nome = "btn_post",
            x1 = 0.2370f, y1 = 0.9291f, x2 = 0.9593f, y2 = 0.9863f,
            resourceIds = listOf("com.shopee.br:id/btn_post"),
            textos = listOf("Postar", "Publicar"),
            contentDescs = listOf("Postar", "Publicar"),
            classes = emptyList(),
            corAlvoRgb = BoxDetector.COR_LARANJA_SHOPEE,
        ),
        /*
         * A tela final de publicação (PublishVideoActivity) tem o próprio btn_post
         * (HollowOutRobotoTextView) que engole ACTION_CLICK silenciosamente.
         * Por isso `usarGestoDireto = true` com `exigirMetadado = true`: só atua
         * se `btn_post`/"Postar" ainda estiver na tela (se o passo anterior já
         * publicou e voltou ao feed, jamais clica no campo de comentário do feed).
         */
        "btn_post_final" to BoxDefinicao.deLimitesNorm(
            nome = "btn_post_final",
            x1 = 0.2370f, y1 = 0.9299f, x2 = 0.6481f, y2 = 0.9803f,
            resourceIds = listOf("com.shopee.br:id/btn_post"),
            textos = listOf("Postar", "Publicar"),
            contentDescs = listOf("Postar", "Publicar"),
            classes = listOf("HollowOutRobotoTextView"),
            usarGestoDireto = true,
            exigirMetadado = true,
            corAlvoRgb = BoxDetector.COR_LARANJA_SHOPEE,
        ),
        // Box auxiliar usado para validar o vínculo do produto (carrinho laranja) antes de postar
        "carrinho_laranja" to BoxDefinicao.deLimitesNorm(
            nome = "carrinho_laranja",
            x1 = 0.0044f, y1 = 0.2800f, x2 = 1.0000f, y2 = 0.4200f,
            resourceIds = listOf("com.shopee.br:id/ll_add_product_symbol", "com.shopee.br:id/rv_product", "com.shopee.br:id/tv_product_name"),
            textos = listOf("produto", "carrinho"),
            corAlvoRgb = BoxDetector.COR_LARANJA_SHOPEE,
        ),
    )

    private fun passoBox(nomeBox: String, descricao: String, esperaMs: Long, duracaoMs: Long = 85): PassoMacro {
        val box = requireNotNull(BOXES_PADRAO[nomeBox]) { "Box padrão desconhecido: $nomeBox" }
        return PassoMacro(
            tipo = TipoPasso.CLICK_BOX.name,
            seletor = nomeBox,
            texto = descricao,
            x = box.centroX,
            y = box.centroY,
            duracaoMs = duracaoMs,
            esperaMs = esperaMs,
        )
    }

    private fun passoDigitarBox(nomeBox: String, texto: String, esperaMs: Long, duracaoMs: Long = 85): PassoMacro {
        val box = requireNotNull(BOXES_PADRAO[nomeBox]) { "Box padrão desconhecido: $nomeBox" }
        return PassoMacro(
            tipo = TipoPasso.TYPE_TEXT.name,
            seletor = "box:$nomeBox",
            texto = texto,
            x = box.centroX,
            y = box.centroY,
            duracaoMs = duracaoMs,
            esperaMs = esperaMs,
        )
    }

    /**
     * Retorna os 19 passos da macro Shopee usando exclusivamente Boxes Nomeados
     * (com coordenadas relativas de fallback embarcadas em cada passo).
     */
    fun obterPassos(): List<PassoMacro> = listOf(
        passoBox("live_video", "Aba Live e Vídeo", esperaMs = 8000),
        passoBox("criar", "Criar vídeo (+)", esperaMs = 6000),
        passoBox("biblioteca", "Biblioteca", esperaMs = 4000),
        passoBox("seletor_album", "Abrir seletor de álbuns", esperaMs = 3500),
        passoBox("album_fabrica", "Selecionar álbum FabricaAfiliados", esperaMs = 3500),
        passoBox("selecionar_video", "Selecionar primeiro vídeo do álbum", esperaMs = 2500),
        passoBox("confirmar_video", "Confirmar vídeo selecionado", esperaMs = 4000),
        passoBox("proximo_galeria", "Próximo na galeria", esperaMs = 6000),
        passoBox("proximo_editor", "Próximo no editor (Comprimir)", esperaMs = 8000),
        passoDigitarBox("legenda_campo", "{LEGENDA}", esperaMs = 1000),
        passoBox("legenda_editar", "Abrir edição da legenda", esperaMs = 3000),
        passoBox("legenda_ok", "Confirmar legenda (OK)", esperaMs = 3000),
        passoBox("abrir_produtos", "Abrir seletor de produtos", esperaMs = 6000),
        passoBox("produtos_curtidos", "Aba Curtidos / Favoritos", esperaMs = 3000),
        passoBox("adicionar_produto", "Adicionar o primeiro produto curtido", esperaMs = 5000),
        passoBox("confirmar_produto", "Confirmar produto (Feito)", esperaMs = 5000),
        passoBox("rotulo_ia", "Rótulo de conteúdo gerado por IA", esperaMs = 2500),
        passoBox("btn_post", "Publicar vídeo (Postar)", esperaMs = 3000),
        passoBox("btn_post_final", "Confirmar publicação na tela final (Box)", esperaMs = 9000),
    )

    /** Migra a macro existente sem mudar seu ID e cria bases independentes para os celulares suportados. */
    suspend fun garantirMacroPadrao(
        c: Context,
        forcarRecriar: Boolean = false,
        banco: FabricaDb = FabricaDb.obter(c),
        modelo: String = Build.MODEL,
    ): Long = withContext(Dispatchers.IO) {
        banco.withTransaction {
            val dao = banco.dao()
            val existente = dao.macroPorNomeEPacote(NOME_MACRO_PADRAO, PACOTE_SHOPEE)
                ?: dao.macroPorNomeEPacote(NOME_NOTE8_LEGADO, PACOTE_SHOPEE)
                ?: dao.macroPorNomeEPacote(NOME_LEGADO, PACOTE_SHOPEE)
            val passos = obterPassos()
            val id = if (existente == null) {
                banco.salvarMacro(Macro(nome = NOME_MACRO_PADRAO, pacote = PACOTE_SHOPEE), passos)
            } else {
                if (existente.nome != NOME_MACRO_PADRAO) dao.atualizarMacro(existente.copy(nome = NOME_MACRO_PADRAO))
                // Ajustes e passos editados pelo operador não são sobrescritos em cada abertura.
                if (forcarRecriar || c.getSharedPreferences("operacao", Context.MODE_PRIVATE).getInt("versaoMacroShopee", 0) < 4) {
                    banco.salvarMacro(existente.copy(nome = NOME_MACRO_PADRAO, atualizadoEm = System.currentTimeMillis()), passos)
                }
                existente.id
            }
            val selecionada = Configuracoes.macroDePublicacao(c)?.let { dao.macro(it) }
                ?.takeIf { it.pacote == PACOTE_SHOPEE }
            BoxRepositorio.migrarLegado(c, selecionada?.id ?: id)

            val moto = dao.macroPorNomeEPacote(NOME_MOTO_G54, PACOTE_SHOPEE)?.id
                ?: banco.salvarMacro(Macro(nome = NOME_MOTO_G54, pacote = PACOTE_SHOPEE), passos)
            BoxRepositorio.semearDeAssetSeVazio(c, moto, "perfis_macro/moto_g54.json")

            val poco = dao.macroPorNomeEPacote(NOME_POCO_M6_PRO_4G, PACOTE_SHOPEE)?.id
                ?: banco.salvarMacro(Macro(nome = NOME_POCO_M6_PRO_4G, pacote = PACOTE_SHOPEE), passos)
            BoxRepositorio.semearDeAssetSeVazio(c, poco, "perfis_macro/poco_m6_pro_4g.json")

            val redmi13c = dao.macroPorNomeEPacote(NOME_REDMI_13C, PACOTE_SHOPEE)?.id
                ?: banco.salvarMacro(Macro(nome = NOME_REDMI_13C, pacote = PACOTE_SHOPEE), passos)
            BoxRepositorio.semearDeAssetSeVazio(c, redmi13c, "perfis_macro/redmi_13c.json")

            val galaxyA20 = dao.macroPorNomeEPacote(NOME_GALAXY_A20, PACOTE_SHOPEE)?.id
                ?: banco.salvarMacro(Macro(nome = NOME_GALAXY_A20, pacote = PACOTE_SHOPEE), passos)
            BoxRepositorio.semearDeAssetSeVazio(c, galaxyA20, "perfis_macro/galaxy_a20.json")

            if (selecionada == null || forcarRecriar) {
                val inicial = when {
                    forcarRecriar -> id
                    modelo.contains("sm-a205", true) || modelo.contains("a205", true) ||
                        (modelo.contains("galaxy", true) && modelo.contains("a20", true)) -> galaxyA20
                    modelo.contains("moto", true) && modelo.contains("g54", true) -> moto
                    modelo.contains("2312fpca6g", true) || (modelo.contains("poco", true) && modelo.contains("m6", true)) -> poco
                    modelo.contains("23106rn0da", true) || modelo.contains("23100rn82l", true) ||
                        modelo.contains("23108rn04y", true) || modelo.contains("2311drn14i", true) ||
                        (modelo.contains("redmi", true) && modelo.contains("13c", true)) -> redmi13c
                    else -> id
                }
                Configuracoes.definirMacroDePublicacao(c, inicial)
            }
            check(c.getSharedPreferences("operacao", Context.MODE_PRIVATE).edit().putInt("versaoMacroShopee", 4).commit())
            id
        }
    }
}
