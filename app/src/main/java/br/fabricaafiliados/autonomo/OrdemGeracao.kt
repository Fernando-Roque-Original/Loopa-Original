package br.fabricaafiliados.autonomo

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.CancellationException

internal object OrdemGeracao {
    val motores = listOf("gemini", "flow", "local")
    fun nome(motor: String) = when (motor) { "gemini" -> "Gemini"; "flow" -> "Flow"; else -> "Montagem local" }
    fun normalizar(ordem: List<String>, preferido: String = "gemini"): List<String> =
        (ordem.filter { it in motores }.ifEmpty { listOf(preferido).filter { it in motores } } + motores).distinct()

    fun motivoIndisponivel(c: Context, motor: String): String? {
        if (motor == "local") return null
        if (motor == "gemini") {
            CotaGemini.resumoEspera(c)?.let { return "$it." }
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
                if (alternar(svc, dao, pacote, e.message ?: "indisponível") == null) {
                    val mensagem = e.message ?: "Gerador indisponível."
                    FlowAutoStore.iniciar(svc, pacote)
                    FlowAutoStore.alterar(svc, id, pacote.versao) { it.copy(ultimoErro = mensagem) }
                    dao.mudarEstado(id, Estado.AGUARDANDO_FLOW.name, Estado.AGUARDANDO_FLOW.name,
                        mensagem, System.currentTimeMillis())
                    throw e
                }
            }
        }
    }
    internal suspend fun alternar(c: Context, dao: FabricaDao, pacote: PacoteFlow, motivo: String): PacoteFlow? {
        val id = pacote.id
        val sessao = FlowAutoStore.obter(c, id)
        val proximo = pacote.ordem.dropWhile { it != pacote.motor }.drop(1).firstOrNull()
        if (proximo == null || (sessao != null && sessao.versaoPacote != pacote.versao) || sessao?.cancelada == true || (sessao != null && !podeAlternar(sessao.cenas))) return null
        val item = requireNotNull(dao.postagem(id))
        if (item.estado != Estado.AGUARDANDO_FLOW.name) return null
        val historico = pacote.indisponiveis + "${nome(pacote.motor)}: $motivo"
        val produto = dao.produto(item.produtoId)
        FlowRepositorio.arquivarTentativa(c, pacote)
        val novo = FlowRepositorio.preparar(c, id, produto?.titulo.orEmpty(),
            ConteudoUgc(item.roteiro.orEmpty(), item.legenda.orEmpty(), pacote.visual.ifBlank { "Hands demonstrating the referenced product." }, pacote.direcaoVoz.ifBlank { "Voz PT-BR, tom ágil, comercial e persuasivo" }),
            proximo, pacote.ordem, historico)
        FlowAutoStore.iniciar(c, novo)
        dao.mudarEstado(id, Estado.AGUARDANDO_FLOW.name, Estado.AGUARDANDO_FLOW.name,
            "${nome(pacote.motor)} indisponível. Verificando ${nome(proximo)}.", System.currentTimeMillis())
        FabricaLog.i("Geracao", "Postagem $id: ${historico.last()}; próximo: $proximo")
        return novo
    }

}

internal object RecusaGeracao {
    fun confirmada(texto: String): Boolean = listOf(
        "atingiu seu limite", "atingiu o limite", "limite de geração de vídeos foi atingido",
        "limite de geração de vídeo", "limite de criação de vídeos", "limite de criação de vídeo",
        "limite diário atingido", "limite diario atingido", "cota de geração de vídeos",
        "não posso gerar vídeos", "não consigo gerar vídeos", "não posso criar vídeos",
        "não consigo criar vídeos", "não é possível gerar mais vídeos", "não está disponível para sua conta",
        "you've reached your", "you have reached your", "video generation limit",
        "reached the limit", "daily limit", "can't generate videos", "cannot generate videos",
        "can't generate more videos", "cannot generate more videos",
        "créditos insuficientes", "sem créditos", "créditos acabaram", "acabaram seus créditos",
        "out of credits", "insufficient credits", "no credits left"
    ).any { texto.contains(it, ignoreCase = true) }
}
