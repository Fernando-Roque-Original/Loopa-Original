package br.fabricaafiliados.autonomo

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.CancellationException
import java.text.Normalizer
import java.util.Locale

internal object OrdemGeracao {
    val motores = listOf("gemini", "flow", "local")
    fun nome(motor: String) = when (motor) { "gemini" -> "Gemini"; "flow" -> "Flow"; "importado" -> "Vídeo importado"; else -> "Montagem local" }
    fun normalizar(ordem: List<String>, preferido: String = "gemini"): List<String> =
        (ordem.filter { it in motores }.ifEmpty { listOf(preferido).filter { it in motores } } + motores).distinct()

    fun motivoIndisponivel(c: Context, motor: String): String? {
        if (motor == "local") return null
        if (motor == "gemini") {
            if (ContasGemini.disponivel(c) == null) {
                CotaGemini.resumoEspera(c)?.let { return "$it." }
                if (ContasGemini.configuradas(c).isNotEmpty()) return "Todas as contas Gemini estão aguardando renovação da cota."
            }
        }
        val pacote = if (motor == "gemini") "com.google.android.apps.bard" else FlowRepositorio.PACOTE_GOOGLE
        if (c.packageManager.getLaunchIntentForPackage(pacote) == null) return "${nome(motor)} não está instalado ou está desativado."
        val rede = c.getSystemService(ConnectivityManager::class.java)
        val capacidades = rede.getNetworkCapabilities(rede.activeNetwork)
        if (capacidades?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) != true) return "Sem conexão com a internet para ${nome(motor)}."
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
            check(dao.producaoAtual()?.id == id) { "Outro vídeo está sendo produzido. Aguarde a sequência da fila." }
            check(dao.postagem(id)?.estado == Estado.AGUARDANDO_FLOW.name) { "A postagem saiu da geração." }
            try {
                val motivo = motivoIndisponivel(svc, pacote.motor)
                check(motivo == null) { motivo.orEmpty() }
                when (pacote.motor) {
                    "gemini" -> GeminiAutomatico.executar(svc, id)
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
                    val sessaoAtual = FlowAutoStore.obter(svc, id)
                    val parar = dao.postagem(id)?.metodoGeracao != null &&
                        (sessaoAtual == null || podeAlternar(sessaoAtual.cenas))
                    dao.mudarEstado(id, Estado.AGUARDANDO_FLOW.name, if (parar) Estado.ERRO.name else Estado.AGUARDANDO_FLOW.name,
                        mensagem, System.currentTimeMillis())
                    throw e
                }
            }
        }
    }

    internal suspend fun alternar(c: Context, dao: FabricaDao, pacote: PacoteFlow, motivo: String): PacoteFlow? {
        val id = pacote.id
        if (dao.postagem(id)?.metodoGeracao != null) return null
        val sessao = FlowAutoStore.obter(c, id)
        val ordem = normalizar(pacote.ordem, pacote.motor)
        val proximo = if (pacote.correcoesVisuais.isNotEmpty() && pacote.motor != "local") "local"
            else ordem.dropWhile { it != pacote.motor }.drop(1).firstOrNull()
        if (proximo == null || (sessao != null && sessao.versaoPacote != pacote.versao) || sessao?.cancelada == true || (sessao != null && !podeAlternar(sessao.cenas))) return null
        val item = requireNotNull(dao.postagem(id))
        if (item.estado != Estado.AGUARDANDO_FLOW.name) return null
        val historico = pacote.indisponiveis + "${nome(pacote.motor)}: $motivo"
        val produto = dao.produto(item.produtoId)
        FlowRepositorio.arquivarTentativa(c, pacote)
        val novo = FlowRepositorio.preparar(c, id, produto?.titulo.orEmpty(),
            ConteudoUgc(item.roteiro.orEmpty(), item.legenda.orEmpty(), pacote.visual.ifBlank { "Hands demonstrating the referenced product." }, pacote.direcaoVoz.ifBlank { "Voz PT-BR, tom ágil, comercial e persuasivo" }),
            proximo, ordem, historico, correcoesVisuais = pacote.correcoesVisuais)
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
     * Evita que itens ja enfileirados continuem presos no Gemini depois que o operador
     * mudou a ordem para Flow ou Montagem local.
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
        if (item.metodoGeracao != null && forcarMotor == null) return pacote
        if (pacote.correcoesVisuais.isNotEmpty() && forcarMotor == null) return pacote
        val sessao = runCatching { FlowAutoStore.obter(c, id) }.getOrNull()
        if (sessao?.cancelada == true) return null

        val ordemBase = if (forcarMotor != null) {
            require(forcarMotor in motores)
            listOf(forcarMotor)
        } else {
            FlowRepositorio.ordem(c)
        }
        val motorAlvo = forcarMotor ?: ordemBase.firstOrNull { motivoIndisponivel(c, it) == null } ?: ordemBase.first()
        if (pacote.motor == motorAlvo && pacote.ordem == ordemBase) return pacote

        val podeTrocar = sessao == null ||
            sessao.versaoPacote != pacote.versao ||
            podeAlternar(sessao.cenas) ||
            (permitirComErro && (sessao.ultimoErro != null || sessao.proximaCena?.ultimoErro != null))
        if (!podeTrocar) return null

        if (forcarMotor != null) check(dao.definirMetodoGeracao(id, forcarMotor) == 1)

        val produto = dao.produto(item.produtoId)
        val indisponiveis = if (forcarMotor != null) emptyList()
            else ordemBase.takeWhile { it != motorAlvo }.mapNotNull { m -> motivoIndisponivel(c, m)?.let { "${nome(m)}: $it" } }
        FlowRepositorio.arquivarTentativa(c, pacote)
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

    internal suspend fun sincronizarPendentesComPreferencia(c: Context) {
        val dao = FabricaDb.obter(c).dao()
        val pendentes = dao.geracoesFlowPendentes()
        for (item in pendentes) {
            if (ShopeeAutoPosterService.instancia?.flowEmExecucao(item.id) == true) continue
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
        "fazer upgrade", "faca upgrade", "upgrade to", "google ai pro", "google ai ultra",
        "you've reached your", "you have reached your", "reached your limit", "reached the limit",
        "video generation limit", "daily limit", "generation limit", "quota exceeded", "quota reached",
        "can't generate more video", "cannot generate more video", "not available for your account",
        "creditos insuficientes", "sem creditos", "creditos acabaram", "acabaram seus creditos",
        "out of credits", "insufficient credits", "no credits left",
        "tente novamente em ", "tente novamente as ", "tente novamente apos ", "tente novamente amanha",
        "tente novamente mais tarde", "disponivel novamente em ", "disponivel novamente as ",
        "try again in ", "try again at ", "try again after ", "try again tomorrow", "try again later",
    )

    private val PADROES_RECUSA = PADROES_COTA + listOf(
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
        return PADROES_COTA.any { norm.contains(it) }
    }

    fun confirmada(texto: String): Boolean {
        if (texto.isBlank()) return false
        val norm = normalizar(texto)
        return PADROES_RECUSA.any { norm.contains(it) }
    }
}
