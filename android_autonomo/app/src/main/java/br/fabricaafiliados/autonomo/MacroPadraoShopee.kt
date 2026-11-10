package br.fabricaafiliados.autonomo

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Macro oficial da Shopee importada da calibração real da versão de PC
 * (saida/calibracao_shopee.json) calibrada para 1080x2340.
 *
 * Cada passo conta com seletor de acessibilidade (ID ou Texto) com
 * fallback automático para as coordenadas exatas calibradas (X, Y).
 */
object MacroPadraoShopee {
    const val NOME_MACRO_PADRAO = "Publicação Shopee Vídeo (Calibração PC)"
    const val PACOTE_SHOPEE = "com.shopee.br"

    fun obterPassos(): List<PassoMacro> = listOf(
        PassoMacro(
            tipo = TipoPasso.CLICK_COORD.name,
            seletor = "",
            texto = "Aba Live e Vídeo",
            x = 0.5019f,
            y = 0.9708f,
            duracaoMs = 85,
            esperaMs = 8000
        ),
        PassoMacro(
            tipo = TipoPasso.CLICK_COORD.name,
            seletor = "",
            texto = "Criar vídeo (+)",
            x = 0.9413f,
            y = 0.0662f,
            duracaoMs = 85,
            esperaMs = 6000
        ),
        PassoMacro(
            tipo = TipoPasso.CLICK_NODE_ID.name,
            seletor = "com.shopee.br:id/ll_gallery_entrance",
            texto = "Biblioteca",
            x = 0.7994f,
            y = 0.8024f,
            duracaoMs = 85,
            esperaMs = 4000
        ),
        PassoMacro(
            tipo = TipoPasso.CLICK_NODE_ID.name,
            // Na Shopee 3.85.37 o texto virou titulo nao clicavel e quem abre a
            // lista de albuns e o container pai. Clicar em tv_pick_title nao faz
            // nada e a macro ficava presa na galeria.
            seletor = "com.shopee.br:id/lyt_pick_title",
            texto = "Abrir seletor de álbuns",
            x = 0.4825f,
            y = 0.0662f,
            duracaoMs = 85,
            esperaMs = 3500
        ),
        PassoMacro(
            tipo = TipoPasso.CLICK_NODE_TEXT.name,
            seletor = "FabricaAfiliados",
            texto = "Selecionar álbum FabricaAfiliados",
            x = 0.5041f,
            y = 0.7035f,
            duracaoMs = 85,
            esperaMs = 3500
        ),
        PassoMacro(
            tipo = TipoPasso.CLICK_NODE_ID.name,
            seletor = "com.shopee.br:id/ll_check",
            texto = "Selecionar primeiro vídeo do álbum",
            x = 0.2058f,
            y = 0.1186f,
            duracaoMs = 85,
            esperaMs = 2500
        ),
        PassoMacro(
            tipo = TipoPasso.CLICK_COORD.name,
            seletor = "",
            texto = "Confirmar vídeo selecionado",
            x = 0.8433f,
            y = 0.8691f,
            duracaoMs = 85,
            esperaMs = 4000
        ),
        PassoMacro(
            tipo = TipoPasso.CLICK_NODE_ID.name,
            seletor = "com.shopee.br:id/tv_pick_top_next",
            texto = "Próximo na galeria",
            x = 0.8441f,
            y = 0.9508f,
            duracaoMs = 85,
            esperaMs = 6000
        ),
        PassoMacro(
            tipo = TipoPasso.CLICK_NODE_ID.name,
            seletor = "com.shopee.br:id/tv_compress",
            texto = "Próximo no editor (Comprimir)",
            x = 0.8557f,
            y = 0.9274f,
            duracaoMs = 85,
            esperaMs = 8000
        ),
        PassoMacro(
            tipo = TipoPasso.TYPE_TEXT.name,
            seletor = "com.shopee.br:id/et_caption",
            texto = "{LEGENDA}",
            x = 0.6596f,
            y = 0.1660f,
            duracaoMs = 85,
            esperaMs = 1000
        ),
        PassoMacro(
            tipo = TipoPasso.CLICK_NODE_ID.name,
            seletor = "com.shopee.br:id/et_caption",
            texto = "Abrir edição da legenda",
            x = 0.6575f,
            y = 0.1705f,
            duracaoMs = 85,
            esperaMs = 3000
        ),
        PassoMacro(
            tipo = TipoPasso.CLICK_NODE_TEXT.name,
            seletor = "OK",
            texto = "Confirmar legenda (OK)",
            x = 0.9277f,
            y = 0.0590f,
            duracaoMs = 85,
            esperaMs = 3000
        ),
        PassoMacro(
            tipo = TipoPasso.CLICK_NODE_ID.name,
            seletor = "com.shopee.br:id/ll_add_product_symbol",
            texto = "Abrir seletor de produtos",
            x = 0.5022f,
            y = 0.3161f,
            duracaoMs = 85,
            esperaMs = 6000
        ),
        PassoMacro(
            tipo = TipoPasso.CLICK_NODE_TEXT.name,
            seletor = "Todos",
            texto = "Aba Todos",
            x = 0.6769f,
            y = 0.1768f,
            duracaoMs = 85,
            esperaMs = 3000
        ),
        PassoMacro(
            tipo = TipoPasso.TYPE_TEXT.name,
            seletor = "Pesquisar",
            texto = "{BUSCA}",
            x = 0.5195f,
            y = 0.1147f,
            duracaoMs = 85,
            esperaMs = 3500
        ),
        PassoMacro(
            tipo = TipoPasso.CLICK_NODE_TEXT.name,
            seletor = "Adicionar",
            texto = "Adicionar o produto aprovado",
            x = 0.8499f,
            y = 0.3458f,
            duracaoMs = 85,
            esperaMs = 5000
        ),
        PassoMacro(
            tipo = TipoPasso.CLICK_NODE_TEXT.name,
            seletor = "Feito",
            texto = "Confirmar produto (Feito)",
            x = 0.4981f,
            y = 0.9642f,
            duracaoMs = 85,
            esperaMs = 5000
        ),
        PassoMacro(
            tipo = TipoPasso.CLICK_NODE_ID.name,
            seletor = "com.shopee.br:id/ai_generated_toggle",
            texto = "Rótulo de conteúdo gerado por IA",
            x = 0.9082f,
            y = 0.6946f,
            duracaoMs = 85,
            esperaMs = 2500
        ),
        PassoMacro(
            tipo = TipoPasso.CLICK_NODE_ID.name,
            seletor = "com.shopee.br:id/btn_post",
            texto = "Publicar vídeo (Postar)",
            x = 0.6033f,
            y = 0.9575f,
            duracaoMs = 85,
            esperaMs = 3000
        ),
        /*
         * A tela final de publicacao (PublishVideoActivity) tem o proprio
         * btn_post, e ele NAO responde a ACTION_CLICK: e um
         * HollowOutRobotoTextView. O passo anterior acha o no e clica nele,
         * mas o toque e engolido em silencio, sem erro no log, e o video
         * nunca sai.
         *
         * Por isso este passo e CLICK_COORD (gesto) em vez de CLICK_NODE_ID.
         * A coordenada saiu do pixel laranja do botao medido na tela:
         * x 256-700, y 2176-2294 -> centro (478, 2235).
         *
         * Cuidado: o dumpsys mostra o btn_post como "256,22-1036,156", mas
         * isso e relativo ao rodape ll_post (0,1949-1080,2137). A posicao
         * absoluta e y~2038, que NAO e onde o botao e desenhado.
         */
        PassoMacro(
            tipo = TipoPasso.CLICK_COORD.name,
            seletor = "com.shopee.br:id/btn_post",
            texto = "Confirmar publicação na tela final (por coordenada)",
            x = 0.4426f,
            y = 0.9551f,
            duracaoMs = 85,
            esperaMs = 9000
        )
    )

    /**
     * Garante que a Macro Padrão exista no banco de dados e esteja selecionada.
     */
    suspend fun garantirMacroPadrao(c: Context, forcarRecriar: Boolean = false): Long = withContext(Dispatchers.IO) {
        val db = FabricaDb.obter(c)
        val dao = db.dao()
        val existente = dao.macroPorNome(NOME_MACRO_PADRAO)
        val passosAtuais = obterPassos()

        val id = if (existente == null) {
            val macro = Macro(
                nome = NOME_MACRO_PADRAO,
                pacote = PACOTE_SHOPEE,
                atualizadoEm = System.currentTimeMillis()
            )
            db.salvarMacro(macro, passosAtuais)
        } else {
            val passosDb = dao.passos(existente.id)
            val precisaAtualizar = forcarRecriar || passosDb.isEmpty() ||
                passosDb.lastOrNull()?.seletor != passosAtuais.last().seletor
            if (precisaAtualizar) {
                db.salvarMacro(existente.copy(atualizadoEm = System.currentTimeMillis()), passosAtuais)
            }
            existente.id
        }

        // Se nenhuma macro estiver configurada para publicação, ativa esta imediatamente
        if (Configuracoes.macroDePublicacao(c) == null || forcarRecriar) {
            Configuracoes.definirMacroDePublicacao(c, id)
        }

        id
    }
}
