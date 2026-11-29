package br.fabricaafiliados.autonomo

import android.content.Context

/**
 * Preferencias operacionais que nao pertencem ao banco.
 *
 * A macro de publicacao e a escolha de confirmacao ficam aqui porque sao
 * configuracoes de aparelho, nao dados de fila.
 */
internal object Configuracoes {
    private const val ARQUIVO = "operacao"
    private const val CHAVE_MACRO = "macroPublicacao"
    private const val CHAVE_CONFIRMAR = "confirmacaoManual"
    private const val CHAVE_LIMITE_DIARIO = "limiteDiario"

    private fun prefs(c: Context) = c.getSharedPreferences(ARQUIVO, Context.MODE_PRIVATE)

    fun tipoCapaVideo(c: Context): TipoCapaVideo {
        val p = prefs(c)
        return TipoCapaVideo.resolver(p.getString("tipoCapaVideo", null),
            if (p.contains("capaOfertasAbsurdas")) p.getBoolean("capaOfertasAbsurdas", false) else null)
    }
    fun definirTipoCapaVideo(c: Context, tipo: TipoCapaVideo) {
        check(prefs(c).edit().putString("tipoCapaVideo", tipo.name).commit())
    }
    fun capaOfertasAbsurdas(c: Context) = tipoCapaVideo(c) == TipoCapaVideo.OFERTAS_ABSURDAS
    fun definirCapaOfertasAbsurdas(c: Context, ativa: Boolean) {
        definirTipoCapaVideo(c, if (ativa) TipoCapaVideo.OFERTAS_ABSURDAS else TipoCapaVideo.SEM_CAPA)
    }
    fun fotoIdentificacao(c: Context) = FotoIdentificacao.de(prefs(c).getString("fotoIdentificacao", null))
    fun definirFotoIdentificacao(c: Context, modo: FotoIdentificacao) { check(prefs(c).edit().putString("fotoIdentificacao", modo.name).commit()) }
    fun storyboardRoupas(c: Context) = prefs(c).getBoolean("storyboardRoupas", true)
    fun definirStoryboardRoupas(c: Context, ativo: Boolean) { check(prefs(c).edit().putBoolean("storyboardRoupas", ativo).commit()) }
    fun legendasFalaVideo(c: Context) = prefs(c).getBoolean("legendasFalaVideo", false)
    fun definirLegendasFalaVideo(c: Context, ativa: Boolean) { check(prefs(c).edit().putBoolean("legendasFalaVideo", ativa).commit()) }

    /** Quantidade máxima de postagens automáticas por dia na agenda (1..30, padrão 15). */
    fun limiteDiario(c: Context): Int =
        prefs(c).getInt(CHAVE_LIMITE_DIARIO, Agenda.LIMITE_DIARIO)
            .coerceIn(Agenda.MIN_DIARIO, Agenda.MAX_DIARIO)

    fun definirLimiteDiario(c: Context, quantidade: Int) {
        require(quantidade in Agenda.MIN_DIARIO..Agenda.MAX_DIARIO) {
            "A quantidade diária deve ficar entre ${Agenda.MIN_DIARIO} e ${Agenda.MAX_DIARIO}."
        }
        check(prefs(c).edit().putInt(CHAVE_LIMITE_DIARIO, quantidade).commit())
    }

    /** Id da macro que publica na Shopee. Nulo significa publicacao desassistida desligada. */
    fun macroDePublicacao(c: Context): Long? =
        prefs(c).getLong(CHAVE_MACRO, 0L).takeIf { it > 0L }

    fun definirMacroDePublicacao(c: Context, id: Long?) {
        check(prefs(c).edit().putLong(CHAVE_MACRO, id ?: 0L).commit())
    }

    /**
     * Quando falso (padrao), a macro bem-sucedida e tratada como publicada.
     * Quando verdadeiro, o operador confirma o desfecho antes de fechar a postagem.
     */
    fun confirmacaoManual(c: Context): Boolean = prefs(c).getBoolean(CHAVE_CONFIRMAR, false)

    /** Mantém o comportamento anterior até o operador desativar a navegação final. */
    fun rolarVideoAposPostar(c: Context): Boolean = prefs(c).getBoolean("rolarVideoAposPostar", true)
    fun definirRolarVideoAposPostar(c: Context, ativa: Boolean) {
        check(prefs(c).edit().putBoolean("rolarVideoAposPostar", ativa).commit())
    }

    fun pararAntesPublicar(c: Context): Boolean = prefs(c).getBoolean("pararAntesPublicar", false)
    fun definirPararAntesPublicar(c: Context, ativa: Boolean) {
        check(prefs(c).edit().putBoolean("pararAntesPublicar", ativa).commit())
    }

    fun definirConfirmacaoManual(c: Context, ativa: Boolean) {
        check(prefs(c).edit().putBoolean(CHAVE_CONFIRMAR, ativa).commit())
    }

    /** Pula Flow/Gemini automaticamente quando a IA classifica o produto como visualmente complexo (ALTA). */
    fun autoLocalProdutosComplexos(c: Context): Boolean =
        prefs(c).getBoolean("autoLocalProdutosComplexos", true)

    fun definirAutoLocalProdutosComplexos(c: Context, ativa: Boolean) {
        check(prefs(c).edit().putBoolean("autoLocalProdutosComplexos", ativa).commit())
    }

    /** Ativa legendas sincronizadas palavra-por-palavra via Groq Whisper no modo local_gemini (padrão: desligado / sem legenda). */
    fun legendasWhisperLocalGemini(c: Context): Boolean =
        prefs(c).getBoolean("legendasWhisperLocalGemini", false)

    fun definirLegendasWhisperLocalGemini(c: Context, ativa: Boolean) {
        check(prefs(c).edit().putBoolean("legendasWhisperLocalGemini", ativa).commit())
    }

    /** Modo do Google Flow: true = Comercial Cinematográfico (1 imagem Storyboard 2×3 -> 3 trechos de vídeo); false = Clássico (2–3 cenas separadas). */
    fun flowComercialStoryboard(c: Context): Boolean =
        prefs(c).getBoolean("flowComercialStoryboard", true)

    fun definirFlowComercialStoryboard(c: Context, ativo: Boolean) {
        check(prefs(c).edit().putBoolean("flowComercialStoryboard", ativo).commit())
    }

    /** Quanto os prompts de vídeo podem ousar em câmera, enquadramento e cenário (padrão: Fiel). */
    fun nivelCriatividade(c: Context): NivelCriatividade =
        NivelCriatividade.deNome(prefs(c).getString("nivelCriatividade", null))

    fun definirNivelCriatividade(c: Context, nivel: NivelCriatividade) {
        check(prefs(c).edit().putString("nivelCriatividade", nivel.name).commit())
    }

    /** Quando ligado, o próximo item produzido na fila é o de maior comissão estimada (R$) em vez de ordem de chegada. */
    fun priorizarFilaPorComissao(c: Context): Boolean =
        prefs(c).getBoolean("priorizarFilaPorComissao", false)

    fun definirPriorizarFilaPorComissao(c: Context, ativa: Boolean) {
        check(prefs(c).edit().putBoolean("priorizarFilaPorComissao", ativa).commit())
    }

    const val BACKOFF_REVISAO_PUBLICACAO_MS = 30L * 60 * 1000L
    const val QUARENTENA_PRODUTO_INDISPONIVEL_MS = 12L * 60 * 60 * 1000L

    fun falhasPublicacaoShopee(c: Context, postId: Long): Int =
        prefs(c).getInt("falhas_pub_$postId", 0)

    fun backoffPublicacaoAte(c: Context, postId: Long): Long =
        prefs(c).getLong("backoff_pub_ate_$postId", 0L)

    fun registrarFalhaPublicacaoShopee(
        c: Context,
        postId: Long,
        agoraMs: Long = System.currentTimeMillis(),
        backoffMs: Long = BACKOFF_REVISAO_PUBLICACAO_MS,
        quarentenaImediata: Boolean = false,
    ): Int {
        val p = prefs(c)
        val novas = p.getInt("falhas_pub_$postId", 0) + 1
        val editor = p.edit().putInt("falhas_pub_$postId", novas)
        if (quarentenaImediata || novas >= 2) {
            editor.putLong("backoff_pub_ate_$postId", agoraMs + backoffMs)
        }
        check(editor.commit())
        return novas
    }

    fun limparFalhasPublicacaoShopee(c: Context, postId: Long) {
        check(
            prefs(c).edit()
                .remove("falhas_pub_$postId")
                .remove("backoff_pub_ate_$postId")
                .commit()
        )
    }
}
