package br.fabricaafiliados.autonomo

import android.content.Context
import kotlinx.coroutines.CancellationException
import java.text.Normalizer
import java.util.Locale

internal enum class ComplexidadeVisual {
    BAIXA,
    MEDIA,
    ALTA;

    companion object {
        fun deTexto(valor: String?): ComplexidadeVisual = when (valor?.trim()?.uppercase(Locale.ROOT)) {
            "ALTA", "HIGH" -> ALTA
            "BAIXA", "LOW" -> BAIXA
            else -> MEDIA
        }
    }
}

internal data class ParecerComplexidadeVisual(
    val nivel: ComplexidadeVisual,
    val motivo: String = "",
)

internal object OrdemGeracao {
    const val MOTOR_STORYBOARD = "storyboard"
    const val MOTOR_LOCAL_GEMINI = "local_gemini"
    val motores = listOf("gemini", "flow", MOTOR_LOCAL_GEMINI, "local")
    fun usaGemini(motor: String): Boolean = motor == "gemini" || motor == MOTOR_LOCAL_GEMINI
    fun nome(motor: String) = when (motor) {
        MOTOR_STORYBOARD -> "Storyboard"
        "gemini" -> "Gemini"
        "flow" -> "Flow"
        MOTOR_LOCAL_GEMINI -> "Local + voz Gemini"
        "importado" -> "Vídeo importado"
        else -> "Montagem local"
    }
    fun normalizar(ordem: List<String>, preferido: String = "gemini", desativados: Set<String> = emptySet()): List<String> {
        val habilitados = motores.filter { it !in desativados }.ifEmpty { listOf("local") }
        return (ordem.filter { it in habilitados }.ifEmpty { listOf(preferido).filter { it in habilitados } } + habilitados).distinct()
    }

    /**
     * Quando o produto tem complexidade visual ALTA (kits com muitas peças, eletrônicos
     * cheios de botões/visores, tabelas ou estampas textuais densas) e o operador não
     * travou um método específico, pula Flow/Gemini e vai direto para montagem local
     * (preferindo local_gemini e depois local).
     */
    fun aplicarPreferenciaComplexidade(
        ordemBase: List<String>,
        metodoEspecifico: String?,
        complexidade: ComplexidadeVisual,
        autoLocalComplexos: Boolean,
        desativados: Set<String> = emptySet(),
    ): List<String> {
        if (!autoLocalComplexos || metodoEspecifico != null || complexidade != ComplexidadeVisual.ALTA) {
            return ordemBase
        }
        val locaisAtivos = listOf(MOTOR_LOCAL_GEMINI, "local").filter { it !in desativados }
        if (locaisAtivos.isEmpty()) return ordemBase
        return locaisAtivos
    }

    fun motivoIndisponivel(c: Context, motor: String): String? {
        if (!FlowRepositorio.ativo(c, motor)) return "${nome(motor)} está desativado nas configurações."
        if (motor == "local") return null
        if (motor == MOTOR_STORYBOARD) return if (Conectividade.online(c)) null else "Sem conexão para o Storyboard."
        if (usaGemini(motor)) {
            if (ContasGemini.disponivel(c) == null) {
                CotaGemini.resumoEspera(c)?.let { return "$it." }
                if (ContasGemini.configuradas(c).isNotEmpty()) return "Todas as contas Gemini estão aguardando renovação da cota."
            }
        }
        val pacote = if (usaGemini(motor)) "com.google.android.apps.bard" else FlowRepositorio.PACOTE_GOOGLE
        if (c.packageManager.getLaunchIntentForPackage(pacote) == null) return "${nome(motor)} não está instalado ou está desativado."
        if (!Conectividade.online(c)) return "Sem conexão com a internet para ${nome(motor)}."
        return null
    }

    /** Nunca troca durante envio incerto, geração ativa ou download em andamento. */
    fun podeAlternar(cenas: List<CenaFlowAuto>): Boolean = cenas.isNotEmpty() && cenas.any { it.fase != FaseCenaFlow.CONCLUIDA } && cenas.all {
        it.fase in setOf(FaseCenaFlow.PREPARAR, FaseCenaFlow.FALHOU_CONFIRMADO, FaseCenaFlow.CONCLUIDA)
    }

    suspend fun executar(svc: ShopeeAutoPosterService, id: Long) {
        while (true) {
            val pacote = requireNotNull(FlowRepositorio.carregar(svc, id))
            val dao = FabricaDb.obter(svc).dao()
            check(dao.postagem(id)?.let { ModoFarmacao.podeProduzir(svc, it) } == true) { "Produção pausada pela Farmação. Retome a sessão ou libere o item no painel." }
            check(dao.producaoAtual()?.id == id) { "Outro vídeo está sendo produzido. Aguarde a sequência da fila." }
            check(dao.postagem(id)?.estado == Estado.AGUARDANDO_FLOW.name) { "A postagem saiu da geração." }
            val item = requireNotNull(dao.postagem(id))
            val titulo = dao.produto(item.produtoId)?.titulo
            val erroTexto = runCatching {
                LinguagemProduto.exigirNatural(item.roteiro.orEmpty(), titulo)
                LinguagemProduto.exigirNatural(item.legenda.orEmpty(), titulo)
            }.exceptionOrNull()
            if (erroTexto != null) {
                dao.mudarEstado(id, Estado.AGUARDANDO_FLOW.name, Estado.ERRO.name,
                    "${erroTexto.message} Refaça a preparação para gerar um novo roteiro.", System.currentTimeMillis())
                return
            }
            try {
                val motivo = motivoIndisponivel(svc, pacote.motor)
                check(motivo == null) { motivo.orEmpty() }
                if (pacote.storyboard != null) StoryboardAutomatico.executar(svc, id)
                else when (pacote.motor) {
                    MOTOR_STORYBOARD -> StoryboardAutomatico.executar(svc, id)
                    "gemini", MOTOR_LOCAL_GEMINI -> GeminiAutomatico.executar(svc, id)
                    "local" -> FlowRepositorio.montar(svc, id)
                    else -> FlowAutomatico.executar(svc, id)
                }
                return
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                val pacoteAtual = FlowRepositorio.carregar(svc, id) ?: pacote
                if (alternar(svc, dao, pacoteAtual, e.message ?: "indisponível") == null) {
                    val mensagem = e.message ?: "Gerador indisponível."
                    FlowAutoStore.iniciar(svc, pacoteAtual)
                    FlowAutoStore.alterar(svc, id, pacoteAtual.versao) { it.copy(ultimoErro = mensagem) }
                    // Move para ERRO (preservando pacote.json e sessao-auto.json em disco)
                    // para nunca travar os demais itens pendentes da fila de produção.
                    dao.mudarEstado(
                        id,
                        Estado.AGUARDANDO_FLOW.name,
                        Estado.ERRO.name,
                        mensagem.take(220),
                        System.currentTimeMillis(),
                    )
                    throw e
                }
            }
        }
    }

    internal suspend fun alternar(c: Context, dao: FabricaDao, pacote: PacoteFlow, motivo: String): PacoteFlow? {
        if (pacote.motor == MOTOR_STORYBOARD) return null // A combinação escolhida permanece fixa, inclusive após falha.
        val id = pacote.id
        val desat = FlowRepositorio.desativados(c)
        val especifico = dao.postagem(id)?.metodoGeracao
        if (especifico != null && especifico !in desat) return null
        val sessao = FlowAutoStore.obter(c, id)
        val ordem = normalizar(pacote.ordem, pacote.motor, desat)
        val proximo = when {
            pacote.correcoesVisuais.isNotEmpty() && pacote.motor != "local" && "local" !in desat -> "local"
            pacote.motor !in ordem -> ordem.firstOrNull()
            else -> ordem.dropWhile { it != pacote.motor }.drop(1).firstOrNull()
        }
        val motorDesativado = pacote.motor in desat
        if (proximo == null || (sessao != null && sessao.versaoPacote != pacote.versao) || sessao?.cancelada == true || (!motorDesativado && sessao != null && !podeAlternar(sessao.cenas))) return null
        val item = requireNotNull(dao.postagem(id))
        if (item.estado != Estado.AGUARDANDO_FLOW.name) return null
        if (especifico != null && especifico in desat) dao.definirMetodoGeracao(id, null)
        val historico = pacote.indisponiveis + "${nome(pacote.motor)}: $motivo"
        val produto = dao.produto(item.produtoId)
        FlowRepositorio.arquivarTentativa(c, pacote)
        val qtdCenasFlow = ReferenciasGemini.selecionar(FotosBase.Conjunto.de(item.fotosBase)).size.coerceIn(2, 3)
        val novo = FlowRepositorio.preparar(
            c,
            id,
            produto?.titulo.orEmpty(),
            ConteudoUgc(item.roteiro.orEmpty(), item.legenda.orEmpty(), pacote.visual.ifBlank { "Hands demonstrating the referenced product." }, pacote.direcaoVoz.ifBlank { "Voz PT-BR, tom ágil, comercial e persuasivo" }),
            proximo,
            ordem,
            historico,
            correcoesVisuais = pacote.correcoesVisuais,
            quantidadeCenasFlow = qtdCenasFlow,
            nivelCriatividade = pacote.nivelCriatividade, roupaComModelo = pacote.roupaComModelo,
        )
        FlowAutoStore.iniciar(c, novo)
        dao.mudarEstado(id, Estado.AGUARDANDO_FLOW.name, Estado.AGUARDANDO_FLOW.name,
            "${nome(pacote.motor)} indisponível. Verificando ${nome(proximo)}.", System.currentTimeMillis())
        FabricaLog.i("Geracao", "Postagem $id: ${historico.last()}; próximo: $proximo")
        return novo
    }

    /**
     * Alinha uma postagem em AGUARDANDO_FLOW com a ordem atual configurada no painel
     * (ou com um motor explicitamente escolhido pelo operador).
     *
     * Evita que itens ja enfileirados continuem presos no Gemini ou num motor
     * recem-desativado depois que o operador alterou as preferencias.
     */
    internal suspend fun sincronizarComPreferencia(
        c: Context,
        dao: FabricaDao,
        id: Long,
        forcarMotor: String? = null,
        permitirComErro: Boolean = false,
    ): PacoteFlow? {
        val item = dao.postagem(id) ?: return null
        if (item.estado != Estado.AGUARDANDO_FLOW.name) return null
        val pacote = FlowRepositorio.carregar(c, id) ?: return null
        if (pacote.motor == MOTOR_STORYBOARD && forcarMotor == null) return pacote
        val motorAtualDesativado = !FlowRepositorio.ativo(c, pacote.motor)
        val especificoDesativado = item.metodoGeracao != null && !FlowRepositorio.ativo(c, item.metodoGeracao)
        if (item.metodoGeracao != null && !especificoDesativado && forcarMotor == null) return pacote
        if (pacote.correcoesVisuais.isNotEmpty() && !motorAtualDesativado && forcarMotor == null) return pacote
        val sessao = runCatching { FlowAutoStore.obter(c, id) }.getOrNull()
        if (sessao?.cancelada == true) return null

        val ordemBase = if (forcarMotor != null) {
            require(forcarMotor in motores || forcarMotor == MOTOR_STORYBOARD)
            listOf(forcarMotor)
        } else {
            FlowRepositorio.ordem(c)
        }
        val motorAlvo = forcarMotor ?: ordemBase.firstOrNull { motivoIndisponivel(c, it) == null } ?: ordemBase.first()
        if (pacote.motor == motorAlvo && pacote.ordem == ordemBase) return pacote

        val podeTrocar = motorAtualDesativado ||
            sessao == null ||
            sessao.versaoPacote != pacote.versao ||
            podeAlternar(sessao.cenas) ||
            (permitirComErro && (sessao.ultimoErro != null || sessao.proximaCena?.ultimoErro != null))
        if (!podeTrocar) return null

        if (forcarMotor != null) check(dao.definirMetodoGeracao(id, forcarMotor) == 1)
        else if (especificoDesativado) dao.definirMetodoGeracao(id, null)

        val produto = dao.produto(item.produtoId)
        val indisponiveis = if (forcarMotor != null) emptyList()
            else ordemBase.takeWhile { it != motorAlvo }.mapNotNull { m -> motivoIndisponivel(c, m)?.let { "${nome(m)}: $it" } }
        FlowRepositorio.arquivarTentativa(c, pacote)
        val qtdCenasFlow = ReferenciasGemini.selecionar(FotosBase.Conjunto.de(item.fotosBase)).size.coerceIn(2, 3)
        val novo = FlowRepositorio.preparar(
            c,
            id,
            produto?.titulo.orEmpty(),
            ConteudoUgc(
                item.roteiro.orEmpty(),
                item.legenda.orEmpty(),
                pacote.visual.ifBlank { "Hands demonstrating the referenced product." },
                pacote.direcaoVoz.ifBlank { "Voz PT-BR, tom ágil, comercial e persuasivo" },
            ),
            motorAlvo,
            ordemBase,
            indisponiveis,
            quantidadeCenasFlow = qtdCenasFlow,
            nivelCriatividade = pacote.nivelCriatividade, roupaComModelo = pacote.roupaComModelo,
        )
        FlowAutoStore.iniciar(c, novo)
        dao.mudarEstado(
            id,
            Estado.AGUARDANDO_FLOW.name,
            Estado.AGUARDANDO_FLOW.name,
            "Gerador definido para ${nome(motorAlvo)} (${ordemBase.joinToString(" → ", transform = ::nome)}).",
            System.currentTimeMillis(),
        )
        FabricaLog.i("Geracao", "Postagem $id sincronizada de ${pacote.motor} para $motorAlvo (ordem=$ordemBase).")
        return novo
    }

    internal suspend fun prepararNovaImagemStoryboard(c: Context, id: Long): PacoteFlow {
        val dao = FabricaDb.obter(c).dao()
        val item = requireNotNull(dao.postagem(id))
        check(item.estado == Estado.ERRO.name && item.aprovadaEm == null && item.horario == null)
        check(ShopeeAutoPosterService.instancia?.flowEmExecucao(id) != true) { "Aguarde a operação atual terminar." }
        check(dao.producoesAtivas() == 0) { "Outra produção está em andamento." }
        return FlowRepositorio.renovarImagemStoryboard(c, requireNotNull(FlowRepositorio.carregar(c, id)))
    }

    internal suspend fun trocarVideoStoryboard(c: Context, id: Long, video: GeradorStoryboard): PacoteFlow {
        val dao = FabricaDb.obter(c).dao()
        val item = requireNotNull(dao.postagem(id))
        val anterior = requireNotNull(FlowRepositorio.carregar(c, id))
        val plano = requireNotNull(anterior.storyboard)
        require(plano.video != video) { "Este gerador já está selecionado para o vídeo." }
        check(item.estado in setOf(Estado.ERRO.name, Estado.AGUARDANDO_FLOW.name))
        check(ShopeeAutoPosterService.instancia?.flowEmExecucao(id) != true) { "Aguarde a operação atual terminar." }
        check(dao.producaoAtual()?.id.let { it == null || it == id }) { "Outra produção está em andamento." }
        val sessao = FlowAutoStore.obter(c, id)
        check(sessao == null || (sessao.versaoPacote == anterior.versao && !sessao.cancelada && podeAlternar(sessao.cenas))) {
            "Existe envio de vídeo sem conclusão confirmada. Confira o resultado antes de trocar o gerador."
        }
        StoryboardStore.imagemPronta(c, anterior)
        FlowRepositorio.arquivarTentativa(c, anterior)
        val novo = FlowRepositorio.preparar(c, id, dao.produto(item.produtoId)?.titulo.orEmpty(),
            ConteudoUgc(item.roteiro.orEmpty(), item.legenda.orEmpty(), anterior.visual, anterior.direcaoVoz),
            MOTOR_STORYBOARD, listOf(MOTOR_STORYBOARD), planoStoryboard = plano.copy(video = video),
            nivelCriatividade = anterior.nivelCriatividade, roupaComModelo = anterior.roupaComModelo)
        StoryboardStore.reaproveitar(c, anterior, novo)
        FlowAutoStore.iniciar(c, novo)
        check(dao.mudarEstado(id, item.estado, Estado.AGUARDANDO_FLOW.name,
            "Imagem do Storyboard preservada. Vídeo definido para ${video.titulo}; pronto para retomar.", System.currentTimeMillis()) == 1)
        return novo
    }

    internal suspend fun sincronizarPendentesComPreferencia(c: Context) {
        val cfgNoturno = ModoNoturno.config(c)
        if (cfgNoturno.metodo != "padrao" && !FlowRepositorio.ativo(c, cfgNoturno.metodo)) {
            runCatching { ModoNoturno.salvar(c, cfgNoturno.copy(metodo = "padrao")) }
        }
        val dao = FabricaDb.obter(c).dao()
        val pendentes = dao.geracoesFlowPendentes()
        for (item in pendentes) {
            val pacoteAtual = FlowRepositorio.carregar(c, item.id)
            val motorDesativado = pacoteAtual != null && !FlowRepositorio.ativo(c, pacoteAtual.motor)
            if (ShopeeAutoPosterService.instancia?.flowEmExecucao(item.id) == true) {
                if (motorDesativado) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
                        ShopeeAutoPosterService.instancia?.cancelarFlow(item.id)
                    }
                } else {
                    continue
                }
            }
            runCatching { sincronizarComPreferencia(c, dao, item.id, permitirComErro = true) }
                .onFailure { FabricaLog.w("Geracao", "Postagem ${item.id} preservada ao trocar ordem: ${it.message}") }
        }
    }
}

internal object RecusaGeracao {
    private val PADROES_COTA = listOf(
        "atingiu seu limite", "atingiu o limite", "voce atingiu o limite", "voce atingiu seu limite",
        "limite de geracao de video", "limite de criacao de video", "limite de videos",
        "limite diario atingido", "limite diario de", "limite atingido",
        "cota de geracao de video", "cota diaria", "cota atingida",
        "nao e possivel gerar mais video", "nao e possivel criar mais video",
        "nao esta disponivel para sua conta", "voce ja gerou o maximo", "maximo de videos",
        "you've reached your", "you have reached your", "reached your limit", "reached the limit",
        "video generation limit", "daily limit", "generation limit", "quota exceeded", "quota reached",
        "limit resets", "as soon as your limit", "check your usage",
        "seu limite for redefinido", "assim que seu limite", "redefinicao do limite", "verifique seu uso",
        "can't generate more video", "cannot generate more video", "not available for your account",
        "creditos do google flow acabaram", "creditos insuficientes", "sem creditos", "creditos acabaram", "acabaram seus creditos",
        "out of credits", "insufficient credits", "no credits left",
        "tente novamente em ", "tente novamente as ", "tente novamente apos ", "tente novamente amanha",
        "tente novamente mais tarde", "disponivel novamente em ", "disponivel novamente as ",
        "try again in ", "try again at ", "try again after ", "try again tomorrow", "try again later",
    )

    private val PADROES_COTA_REGEX = listOf(
        // “A geração vai usar 0 créditos” é custo grátis, não saldo esgotado.
        Regex("""\b0\s+creditos?(?:\s+de ia)?\s+(?:restantes|disponiveis)\b"""),
        Regex("""\b0\s+(?:ai\s+)?credits?\s+(?:left|remaining|available)\b"""),
        Regex("""\bsaldo(?:\s+de)?(?:\s+creditos?)?\s*[:=]?\s*0\b"""),
        Regex("""\b(?:faca|fazer)\s+upgrade\b[^\n]{0,80}\b(?:para continuar|para gerar|para criar|mais creditos|continuar gerando)\b"""),
        Regex("""\bupgrade\b[^\n]{0,80}\b(?:to continue|to generate|to create|for more credits)\b"""),
    )

    private val PADROES_RECUSA = listOf(
        "nao posso gerar video", "nao consigo gerar video", "nao posso criar video", "nao consigo criar video",
        "nao posso gerar esse video", "nao consigo gerar esse video", "nao posso criar esse video", "nao consigo criar esse video",
        "nao posso gerar um video", "nao consigo gerar um video", "nao posso criar um video", "nao consigo criar um video",
        "nao consegui gerar", "nao consegui criar", "nao foi possivel gerar", "nao foi possivel criar",
        "nao e possivel gerar video", "nao e possivel criar video", "nao gera videos", "nao cria videos",
        "nao pode gerar video", "nao pode criar video", "nao tenho capacidade de gerar", "nao tenho a capacidade de gerar",
        "nao tenho capacidade de criar", "nao tenho a capacidade de criar",
        "geracao de video indisponivel", "geracao de videos indisponivel",
        "criacao de video indisponivel", "criacao de videos indisponivel",
        "nao esta disponivel no momento", "recurso indisponivel",
        "sou um modelo de linguagem", "como modelo de linguagem", "as a language model", "i am a text-based",
        "can't generate video", "cannot generate video", "can't create video", "cannot create video",
        "unable to generate video", "unable to create video", "unable to generate", "unable to create",
        "couldn't generate", "could not generate", "couldn't create", "could not create",
        "not available right now", "video generation is unavailable", "video generation isn't available",
        "algo deu errado", "something went wrong", "ocorreu um erro ao gerar", "falha na geracao",
    )

    internal fun normalizar(texto: String): String =
        Normalizer.normalize(texto, Normalizer.Form.NFD)
            .replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
            .replace('\u2019', '\'')
            .replace('\u2018', '\'')
            .replace(Regex("""\s+"""), " ")
            .lowercase(Locale.ROOT)

    fun ehLimiteCota(texto: String): Boolean {
        if (texto.isBlank()) return false
        val norm = normalizar(texto)
        return PADROES_COTA.any { norm.contains(it) } || PADROES_COTA_REGEX.any { it.containsMatchIn(norm) }
    }

    fun confirmada(texto: String): Boolean {
        if (texto.isBlank()) return false
        if (ehLimiteCota(texto)) return true
        val norm = normalizar(texto)
        return PADROES_RECUSA.any { norm.contains(it) }
    }
}
