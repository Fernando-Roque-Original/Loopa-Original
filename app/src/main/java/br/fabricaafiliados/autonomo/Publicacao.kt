package br.fabricaafiliados.autonomo

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

/**
 * Fronteira de publicacao.
 *
 * O que este modulo pode afirmar e o que nao pode:
 *
 * - Executar a macro comprova que os TOQUES foram reproduzidos. Nao comprova que
 *   a Shopee publicou. A plataforma nao devolve recibo, URL ou identificador
 *   observavel para o app.
 * - Por isso [Resultado.PUBLICADO] carrega um campo `observado`. Quando o
 *   operador nao pede confirmacao manual, a execucao bem-sucedida e tratada como
 *   publicacao, por decisao explicita dele. O app registra `observado = false`
 *   nesse caso, para que a contagem continue auditavel.
 *
 * A homologacao de publicacao desassistida continua exigindo autorizacao da
 * plataforma, associacao por par loja/item e confirmacao externa.
 */
internal object Publicacao {
    /** Quanto adiar um item agendado enquanto houver preparação manual pendente na Conferência. */
    const val ADIAMENTO_PREPARACAO_MANUAL_MS = 15L * 60_000L

    enum class Resultado {
        /** Macro reproduzida; registrado conforme a preferencia do operador. */
        EXECUTADA,

        /** Nao havia macro configurada, acessibilidade inativa ou tela bloqueada. */
        SEM_MACRO,

        /** Sem conexao com a internet no momento da publicacao. */
        SEM_INTERNET,

        /** A macro comecou e falhou. A postagem fica pendente de nova tentativa. */
        FALHOU,
    }

    /**
     * Reserva a postagem para execucao e dispara a macro.
     *
     * A reserva e compare-and-set para impedir dois disparos concorrentes.
     * PRONTO so pode entrar mediante aprovacao explicita na conferencia;
     * os chamados da agenda continuam exigindo o estado previamente aprovado.
     */
    suspend fun executar(
        c: Context,
        postagemId: Long,
        agora: Long,
        aprovarNaConferencia: Boolean = false,
        banco: FabricaDb = FabricaDb.obter(c),
        semPublicar: Boolean = false,
        loteId: Long? = null,
        temInternet: () -> Boolean = { Conectividade.online(c) },
    ): Resultado {
        val db = banco
        val dao = db.dao()
        val item = dao.postagem(postagemId) ?: return Resultado.FALHOU
        val cfg = dao.config() ?: return Resultado.FALHOU
        val ordemDireta = aprovarNaConferencia || loteId != null
        if (item.lotePublicacaoId != loteId) return Resultado.FALHOU
        if (loteId != null && (item.estado !in setOf(Estado.APROVADO.name, Estado.AGENDADO.name) ||
            item.aprovadaEm == null || item.videoUri.isNullOrBlank())) return Resultado.FALHOU

        val lote = loteId?.let { alvo -> PostagemEmMassa.sessao(c)?.takeIf { it.id == alvo && it.ativa } }
        val localSemConferencia = lote?.let { LiberacaoLocal.semConferencia(it.config, item) } == true
        if (item.aprovacaoLocalAutomatica && !localSemConferencia) return Resultado.FALHOU

        if (!aprovarNaConferencia && dao.preparacoesManuaisPendentes() > 0) {
            // Antes saía calado: o item seguia AGENDADO com horário vencido e o
            // alarme era remarcado para daqui a 2s, em loop, sem nunca publicar.
            // Agora adia este item e explica ao operador o que destrava a agenda.
            val motivo = "Agenda pausada: há vídeo na Conferência marcado como \"Preparado sem clicar em Publicar\". " +
                "Publique ou cancele esse vídeo para a agenda voltar a postar sozinha."
            if (item.estado == Estado.AGENDADO.name) {
                dao.moverHorario(postagemId, agora + ADIAMENTO_PREPARACAO_MANUAL_MS, agora)
            }
            FabricaLog.w("Publicacao", "Postagem $postagemId adiada: $motivo")
            FilaLocal.notificar(c, motivo)
            return Resultado.FALHOU
        }
        val fuso = java.time.ZoneId.of(cfg.fuso)
        val dia = java.time.Instant.ofEpochMilli(agora).atZone(fuso).toLocalDate()
        val inicio = dia.atStartOfDay(fuso).toInstant().toEpochMilli()
        val fim = dia.plusDays(1).atStartOfDay(fuso).toInstant().toEpochMilli()
        val limiteDiario = Configuracoes.limiteDiario(c)
        // O limite diario vale somente para a agenda automatica. "Publicar
        // Imediatamente" (aprovarNaConferencia) e ordem explicita do operador:
        // executa mesmo com o limite atingido.
        if (!ordemDireta && dao.publicadosNoIntervalo(inicio, fim) >= limiteDiario) {
            if (item.estado == Estado.AGENDADO.name &&
                dao.mudarEstado(postagemId, Estado.AGENDADO.name, Estado.APROVADO.name,
                    "Limite diário de $limiteDiario atingido; publicação reagendada.", agora) == 1) {
                dao.limparHorario(postagemId, agora)
                FilaLocal.distribuir(c, banco = db, agora = agora)
            }
            FilaLocal.notificar(c, "Limite diário de $limiteDiario publicações atingido.")
            return Resultado.FALHOU
        }
        // Sem internet: nunca acorda a tela nem abre a Shopee offline. Na agenda
        // automatica, recalcula o planejamento do restante do dia e agenda retomada.
        if (!temInternet()) {
            if (!ordemDireta) {
                val proximo = FilaLocal.replanejarPorFaltaDeInternet(c, agora, banco = db)
                val avisoRede = if (proximo != null) {
                    val fmt = java.time.format.DateTimeFormatter.ofPattern("dd/MM HH:mm")
                    val horarioTxt = java.time.Instant.ofEpochMilli(proximo).atZone(fuso).format(fmt)
                    "Sem internet na hora de postar. Planejamento do dia ajustado (próximo: $horarioTxt)."
                } else {
                    "Sem internet na hora de postar. A publicação será retomada quando a conexão voltar."
                }
                FabricaLog.w("Publicacao", avisoRede)
                FilaLocal.notificar(c, avisoRede)
            }
            return Resultado.SEM_INTERNET
        }
        val produto = dao.produto(item.produtoId) ?: return Resultado.FALHOU
        if (!GuardaPublicacaoShopee.conferir(c, db, item, produto)) return Resultado.FALHOU
        val macroId = Configuracoes.macroDePublicacao(c) ?: return Resultado.SEM_MACRO

        val servico = ShopeeAutoPosterService.instancia ?: return Resultado.SEM_MACRO
        val reservaTela = servico.reservarTelaPublicacao() ?: return Resultado.FALHOU
        try {
            val tela = servico.prepararTelaPublicacao(reservaTela)
            if (!tela.pronta) {
                dao.mudarEstado(postagemId, item.estado, Estado.AGUARDA_DESBLOQUEIO.name,
                    tela.motivo, System.currentTimeMillis())
                FilaLocal.notificar(c, tela.motivo)
                return Resultado.FALHOU
            }
            if (!ordemDireta && dao.config()?.agendaLigada != true) return Resultado.FALHOU
            val reservado = if (loteId != null) dao.iniciarPublicacaoLote(postagemId, loteId, agora) == 1
                else reservar(dao, postagemId, agora, aprovarNaConferencia)
            if (!reservado) return Resultado.FALHOU

            // Publicacao imediata aprovada na conferencia precisa sair da grade.
            // reservar() cai no ramo APROVADO/AGENDADO quando o item ja tinha
            // horario; sem esta limpeza a linha continuava contando em
            // horariosOcupados() e planejadosNoIntervalo(), gastando duas vezes o
            // mesmo horario do dia.
            if (ordemDireta) {
                dao.limparHorario(postagemId, agora)
            }

            val prepararSomente = semPublicar || (!localSemConferencia && Configuracoes.pararAntesPublicar(c))
            val manual = (!localSemConferencia && item.confirmacaoManual) || prepararSomente
            try {
                GaleriaHelper.garantirAlvoIsoladoParaPublicacao(c, item.videoUri, db)
            } catch (e: IllegalStateException) {
                devolver(dao, postagemId, e.message ?: "Falha ao isolar o vídeo.", agora)
                return Resultado.FALHOU
            } catch (e: IllegalArgumentException) {
                devolver(dao, postagemId, e.message ?: "Vídeo inválido.", agora)
                return Resultado.FALHOU
            }
            val aceitou = withContext(Dispatchers.Main.immediate) {
                servico.executarMacro(macroId, variaveisDe(item, produto) + ("SEM_PUBLICAR" to prepararSomente.toString()), reservaTela = reservaTela) { desfecho ->
                    // O callback chega na thread principal; o banco roda em IO.
                    CoroutineScope(Dispatchers.IO).launch {
                        resolver(c, postagemId, desfecho.isSuccess, desfecho.getOrDefault(false), manual,
                            motivoFalha = desfecho.exceptionOrNull()?.message, banco = db, semPublicar = prepararSomente,
                            interrompida = desfecho.exceptionOrNull() is kotlinx.coroutines.CancellationException,
                            falhaShopee = desfecho.exceptionOrNull() as? FalhaMacroShopee, emMassa = loteId != null)
                    }
                }
            }
            if (!aceitou) {
                GaleriaHelper.restaurarTodos(c)
                devolver(dao, postagemId, "Já existe uma macro em execução.", agora)
                return Resultado.FALHOU
            }
            return Resultado.EXECUTADA
        } finally {
            withContext(NonCancellable) { servico.liberarTelaPublicacao(reservaTela) }
        }
    }

    /**
     * Falha antes de a macro sair: o item volta para conferencia sem aprovacao
     * previa e sem horario, para nao entrar na grade como se ja tivesse sido
     * aprovado pelo operador.
     */
    private suspend fun devolver(dao: FabricaDao, id: Long, motivo: String?, agora: Long) {
        val voltou = dao.devolverParaConferencia(id, motivo, agora)
        if (voltou != 1) {
            FabricaLog.w("Publicacao", "Postagem $id nao voltou para conferencia: $motivo")
        }
    }

    /** Somente a confirmação da conferência pode liberar um PRONTO. Não agenda entre aprovação e reserva. */
    internal suspend fun reservar(dao: FabricaDao, id: Long, agora: Long, aprovarNaConferencia: Boolean = false): Boolean {
        if (aprovarNaConferencia && dao.aprovarEIniciarPublicacao(id, agora) == 1) return true
        val estados = if (aprovarNaConferencia) {
            listOf(Estado.APROVADO, Estado.AGENDADO, Estado.AGUARDA_DESBLOQUEIO, Estado.CONFERIR_PUBLICACAO)
        } else {
            listOf(Estado.APROVADO, Estado.AGENDADO, Estado.CONFERIR_PUBLICACAO)
        }
        return estados.any { estado ->
            dao.mudarEstado(id, estado.name, Estado.EXECUTANDO.name, "Executando a macro de publicação.", agora) == 1
        }
    }

    /**
     * Fecha o desfecho da execucao.
     *
     * Com confirmacao manual, o operador decide se foi publicado. Sem ela, a
     * execucao bem-sucedida e tratada como publicada.
     */
    internal suspend fun resolver(c: Context, postagemId: Long, sucesso: Boolean, observado: Boolean, manual: Boolean,
                                  motivoFalha: String? = null, banco: FabricaDb = FabricaDb.obter(c), semPublicar: Boolean = false,
                                  interrompida: Boolean = false, falhaShopee: FalhaMacroShopee? = null, emMassa: Boolean = false) {
        GaleriaHelper.restaurarTodos(c)
        val dao = banco.dao()
        val agora = System.currentTimeMillis()
        try {
            if (!sucesso) {
                if (emMassa) {
                    if (interrompida || falhaShopee?.envioIniciado == true) {
                        dao.mudarEstado(postagemId, Estado.EXECUTANDO.name, Estado.CONFERIR_PUBLICACAO.name,
                            "Postagem em massa interrompida. Confira na Shopee antes de repetir. ${motivoFalha.orEmpty()}", agora)
                    } else dao.devolverParaConferencia(postagemId, "Falha no lote: ${motivoFalha.orEmpty()}", agora)
                    FilaLocal.atualizarAlarme(c)
                    ResumoAgenda.atualizar(c)
                    return
                }
                if (interrompida) {
                    dao.mudarEstado(postagemId, Estado.EXECUTANDO.name, Estado.CONFERIR_PUBLICACAO.name,
                        "Execução interrompida. Confira na Shopee antes de repetir a publicação.", agora)
                    ResumoAgenda.atualizar(c)
                    return
                }
                if (falhaShopee != null) {
                    encerrarFallback(dao, postagemId, falhaShopee, agora)
                    FilaLocal.distribuir(c, banco = banco, agora = agora)
                    return
                }
                val motivo = motivoFalha?.let { "A macro falhou: $it" } ?: "A macro falhou. A postagem continua pendente."
                if (semPublicar) {
                    dao.devolverParaConferencia(postagemId, motivo, agora)
                    ResumoAgenda.atualizar(c)
                    return
                }
                val ehProdutoIndisponivel = motivoFalha?.contains("produto_exato_nao_encontrado", ignoreCase = true) == true
                val backoffMs = if (ehProdutoIndisponivel) {
                    Configuracoes.QUARENTENA_PRODUTO_INDISPONIVEL_MS
                } else {
                    Configuracoes.BACKOFF_REVISAO_PUBLICACAO_MS
                }
                val falhas = Configuracoes.registrarFalhaPublicacaoShopee(
                    c,
                    postagemId,
                    agora,
                    backoffMs,
                    quarentenaImediata = ehProdutoIndisponivel,
                )
                if (ehProdutoIndisponivel || falhas >= 2) {
                    val msgQuarentena = if (ehProdutoIndisponivel) {
                        "Produto indisponível ou sem comissão na Shopee (quarentena automática 12h)."
                    } else {
                        "Falhou $falhas vezes seguidas na Shopee; aguardando revisão manual. $motivo"
                    }
                    dao.marcarConferirPublicacao(postagemId, false, msgQuarentena, agora)
                    FilaLocal.notificar(c, msgQuarentena)
                    FilaLocal.atualizarAlarme(c)
                    ResumoAgenda.atualizar(c)
                    return
                }
                dao.mudarEstado(postagemId, Estado.EXECUTANDO.name, Estado.APROVADO.name, motivo, agora)
                dao.limparHorario(postagemId, agora)
                if (!Conectividade.online(c)) {
                    FilaLocal.replanejarPorFaltaDeInternet(
                        c, agora, banco = banco,
                        motivo = "Internet caiu durante a publicação; planejamento diário recalculado."
                    )
                } else if (dao.config()?.agendaLigada == true) {
                    FilaLocal.distribuir(c, banco = banco, agora = agora)
                } else {
                    FilaLocal.atualizarAlarme(c)
                    ResumoAgenda.atualizar(c)
                }
                return
            }
            if (manual || semPublicar) {
                dao.mudarEstado(postagemId, Estado.EXECUTANDO.name, Estado.CONFERIR_PUBLICACAO.name,
                    if (semPublicar) "Preparado sem clicar em Publicar. Revise ou escolha o produto na Shopee e publique manualmente."
                    else if (observado) "Rascunho confirmado pela Shopee."
                    else "Macro executada. Confirme se o vídeo foi publicado.", agora)
            } else {
                Configuracoes.limparFalhasPublicacaoShopee(c, postagemId)
                val fechou = dao.registrarPublicacao(postagemId, observado,
                    if (observado) "Confirmado via notificação da Shopee."
                    else "Macro executada com sucesso.", agora)
                // Sem esta checagem o caminho automatico podia deixar a postagem em
                // EXECUTANDO para sempre: o item sumia da agenda, nao contava no
                // limite diario e o botao da lixeira ficava desabilitado, sem log
                // nem aviso na tela. Se a linha nao fechou, o item saiu do estado
                // reservado durante a execucao; devolve para conferencia humana.
                if (fechou != 1) {
                    FabricaLog.w("Publicacao",
                        "Postagem $postagemId nao fechou como PUBLICADO; devolvida para conferencia.")
                    dao.marcarConferirPublicacao(postagemId, observado,
                        "A macro terminou, mas a postagem mudou de estado durante a execução. Confirme na Shopee.", agora)
                }
            }
            FilaLocal.atualizarAlarme(c)
            ResumoAgenda.atualizar(c)
        } finally {
            if (emMassa) withContext(NonCancellable) {
                dao.postagem(postagemId)?.lotePublicacaoId?.let { lote ->
                    if (PostagemEmMassa.encerrado(c, lote)) dao.liberarLote(lote, System.currentTimeMillis())
                }
            }
        }
    }

    /** Retira apenas o item que falhou da agenda; os demais continuam aprovados. */
    internal suspend fun encerrarFallback(dao: FabricaDao, id: Long, falha: FalhaMacroShopee, agora: Long) {
        val motivo = if (falha.envioIniciado) {
            "Envio já iniciado; confira na Shopee antes de repetir. ${falha.message.orEmpty()}"
        } else {
            "Falhou nas duas tentativas; produto pulado na agenda. ${falha.message.orEmpty()}"
        }
        if (falha.envioIniciado) {
            dao.mudarEstado(id, Estado.EXECUTANDO.name, Estado.CONFERIR_PUBLICACAO.name, motivo, agora)
            dao.limparHorario(id, agora)
        } else {
            dao.devolverParaConferencia(id, motivo, agora)
        }
    }

    /** Variaveis que a macro pode usar nos passos de digitacao. */
    internal fun variaveisDe(item: PostagemAgendada, produto: Produto?): Map<String, String> {
        val titulo = produto?.titulo.orEmpty()
        val busca = ExtratorShopee.nomeCurto(titulo)
        val leg = item.legenda.orEmpty()
        val rot = item.roteiro.orEmpty()
        val vid = item.videoUri.orEmpty()
        val fotos = FotosBase.Conjunto.de(item.fotosBase).let { c ->
            val aprovadas = (c.usadas + c.aprovadas).filter(FotosBase::existe).distinct()
            val capa = aprovadas.firstOrNull()?.let { java.io.File(java.io.File(it).parentFile, "capa-catalogo") }
                ?.takeIf { it.isFile }?.absolutePath
            (listOfNotNull(capa) + aprovadas).distinct()
        }.joinToString("|")
        return mapOf(
            "LEGENDA" to leg, "legenda" to leg,
            "PRODUTO" to titulo, "produto" to titulo,
            "LINK_PRODUTO" to (produto?.urlCanonica ?: produto?.origem).orEmpty(),
            "BUSCA" to busca, "busca" to busca,
            "ROTEIRO" to rot, "roteiro" to rot,
            "VIDEO" to vid, "video" to vid,
            "FOTOS_BASE" to fotos, "fotos_base" to fotos,
            "LOJA_ID" to produto?.lojaId.orEmpty(), "ITEM_ID" to produto?.itemId.orEmpty(),
            "NOME_LOJA" to produto?.nomeLoja.orEmpty(),
        )
    }
}
