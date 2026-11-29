package br.fabricaafiliados.autonomo

internal enum class GrupoFila(
    val titulo: String,
    val abertoPorPadrao: Boolean,
) {
    EM_ANDAMENTO("🎬 Em produção / executando", abertoPorPadrao = true),
    ATENCAO("⚠️ Conferência e atenção", abertoPorPadrao = true),
    EM_ESPERA("⏸️ Em espera (aguardando começar)", abertoPorPadrao = false),
    AGENDADOS("📅 Agendados e aprovados", abertoPorPadrao = false),
    PUBLICADOS("✅ Publicados", abertoPorPadrao = false),
    DESCARTADOS("🗑️ Descartados", abertoPorPadrao = false),
}

internal data class SecaoFila(
    val grupo: GrupoFila,
    val itens: List<PostagemAgendada>,
    val chave: String = grupo.name,
    val titulo: String = grupo.titulo,
    val filaProducao: Boolean = false,
    val lojaId: String? = null,
    val abertoPorPadrao: Boolean = grupo.abertoPorPadrao,
)

internal object AgrupamentoFila {
    private val estadosProducao = setOf(
        Estado.AGUARDANDO_INICIO.name, Estado.PENDENTE.name, Estado.PREPARANDO.name,
        Estado.AGUARDANDO_FLOW.name, Estado.MONTANDO_FLOW.name, Estado.IMPORTANDO_VIDEO.name,
    )

    fun emProducao(item: PostagemAgendada): Boolean =
        item.estado in estadosProducao || (item.videoUri.isNullOrBlank() &&
            !(item.estado in setOf(Estado.PUBLICADO.name, Estado.DESCARTADO.name) && !item.videoSha256.isNullOrBlank()))

    /** Usa a identidade da loja já persistida, inclusive para importações anteriores. */
    fun agruparPainel(itens: List<PostagemAgendada>, produtos: Map<Long, Produto>): List<SecaoFila> {
        val (producao, postagem) = itens.filter { it.estado != Estado.CANCELADO.name }.partition(::emProducao)
        val lojas = producao.groupBy { produtos[it.produtoId]?.lojaId?.trim()?.takeIf(String::isNotEmpty) }
            .map { (lojaId, fila) ->
                val nome = fila.asSequence().mapNotNull { produtos[it.produtoId]?.nomeLoja }
                    .firstOrNull { it.isNotBlank() } ?: lojaId?.let { "Loja $it" } ?: "Produtos avulsos"
                SecaoFila(
                    grupo = GrupoFila.EM_ANDAMENTO,
                    itens = fila.sortedWith(compareBy<PostagemAgendada> {
                        when (it.estado) {
                            Estado.PREPARANDO.name, Estado.AGUARDANDO_FLOW.name,
                            Estado.MONTANDO_FLOW.name, Estado.IMPORTANDO_VIDEO.name -> 0
                            Estado.PENDENTE.name -> 1
                            Estado.AGUARDANDO_INICIO.name -> 2
                            else -> 3
                        }
                    }.thenBy { it.id }),
                    chave = "loja:${lojaId ?: "avulsos"}",
                    titulo = "🏪 $nome",
                    filaProducao = true,
                    lojaId = lojaId,
                    abertoPorPadrao = false,
                )
            }.sortedBy { secao -> secao.itens.minOf { it.id } }
        return lojas + agrupar(postagem).map {
            if (it.grupo == GrupoFila.EM_ANDAMENTO) it.copy(titulo = "📤 Postando agora") else it
        }
    }

    fun grupoDe(estado: String): GrupoFila = when (estado) {
        Estado.EXECUTANDO.name,
        Estado.PREPARANDO.name,
        Estado.AGUARDANDO_FLOW.name,
        Estado.MONTANDO_FLOW.name,
        Estado.IMPORTANDO_VIDEO.name,
        Estado.PENDENTE.name,
        -> GrupoFila.EM_ANDAMENTO

        Estado.PRONTO.name,
        Estado.CONFERIR_PUBLICACAO.name,
        Estado.AGUARDA_DESBLOQUEIO.name,
        Estado.ERRO.name,
        -> GrupoFila.ATENCAO

        Estado.AGUARDANDO_INICIO.name -> GrupoFila.EM_ESPERA

        Estado.AGENDADO.name,
        Estado.APROVADO.name,
        -> GrupoFila.AGENDADOS

        Estado.PUBLICADO.name -> GrupoFila.PUBLICADOS

        else -> GrupoFila.DESCARTADOS
    }

    fun agrupar(itens: List<PostagemAgendada>): List<SecaoFila> {
        if (itens.isEmpty()) return emptyList()
        val mapa = itens.groupBy { grupoDe(it.estado) }
        return GrupoFila.entries.mapNotNull { grupo ->
            val lista = mapa[grupo]?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val ordenada = when (grupo) {
                GrupoFila.AGENDADOS -> lista.sortedWith(
                    compareBy<PostagemAgendada> { it.horario ?: Long.MAX_VALUE }.thenBy { it.id }
                )
                GrupoFila.EM_ESPERA -> lista.sortedBy { it.id }
                GrupoFila.PUBLICADOS -> lista.sortedByDescending { it.publicadaEm ?: it.atualizadoEm }
                else -> lista
            }
            SecaoFila(grupo, ordenada)
        }
    }
}
