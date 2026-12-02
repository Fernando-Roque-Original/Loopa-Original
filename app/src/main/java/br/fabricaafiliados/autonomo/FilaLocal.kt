package br.fabricaafiliados.autonomo

import android.app.AlarmManager
import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.room.withTransaction
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.concurrent.TimeUnit

internal object FilaLocal {
    const val CH_CANAL = "fabrica_fila"
    const val CH_EXEC = "fabrica_producao"
    private const val COD_AGENDA = 8100
    const val ACAO_ALARME = "br.fabricaafiliados.autonomo.AGENDA"
    internal const val MAX_TENTATIVAS_PREPARACAO = 4

    suspend fun remover(c: Context, id: Long): Boolean = withContext(Dispatchers.IO) {
        // Marque primeiro: um worker atrasado não pode salvar nem reagendar um item removido.
        val dao = FabricaDb.obter(c).dao()
        if (dao.removerDaFila(id, System.currentTimeMillis()) != 1) return@withContext false
        dao.postagem(id)?.produtoId?.let { dao.liberarParProduto(it) }
        runCatching { FlowAutoStore.cancelar(c, id) }.onFailure { FabricaLog.w("FlowAuto", "Cancelamento da sessão $id: ${it.message}") }
        withContext(Dispatchers.Main.immediate) { ShopeeAutoPosterService.instancia?.cancelarFlow(id) }
        WorkManager.getInstance(c).cancelUniqueWork("producao-$id").result.get()
        WorkManager.getInstance(c).cancelUniqueWork("montagem-flow-$id").result.get()
        WorkManager.getInstance(c).cancelUniqueWork("importar-video-$id").result.get()
        WorkManager.getInstance(c).cancelUniqueWork("remontar-voz-$id").result.get()
        // As fotos de base vivem em filesDir/videos/<id> e so o operador apaga;
        // sem isso a lixeira deixava as imagens do anuncio ocupando espaco
        // indefinidamente (o descarte na conferencia ja limpava, a lixeira nao).
        runCatching { FotosBase.limpar(c, id) }
            .onFailure { FabricaLog.w("FilaLocal", "Falha ao limpar as fotos da postagem $id: ${it.message}") }
        NarracaoRepositorio.limpar(c, id)
        atualizarAlarme(c)
        ResumoAgenda.atualizar(c)
        avancar(c)
        true
    }

    suspend fun preparar(c: Context, id: Long, substituir: Boolean = false) = withContext(Dispatchers.IO) {
        ModoTrabalho.motivoBloqueio(c)?.let { notificar(c, it); return@withContext }
        val db = FabricaDb.obter(c)
        autorizarSelecionadas(db, listOf(id))
        retomarFlowParadoSeNecessario(c, db, listOf(id))
        avancar(c, substituir)
    }

    /**
     * Cancela a fila de produção inteira: os itens voltam para "em espera"
     * (nada é apagado) e os trabalhos em segundo plano são cancelados.
     */
    suspend fun cancelarFila(c: Context): Int = withContext(Dispatchers.IO) {
        if (ModoFarmacao.ativa(c)) ModoFarmacao.suspender(c, "PAUSADA", "Fila interrompida pelo operador. A sessão de Farmação foi pausada.")
        val dao = FabricaDb.obter(c).dao()
        val ids = dao.idsNaFilaDeProducao()
        // Marca primeiro: um worker atrasado não pode continuar um item cancelado.
        val total = dao.cancelarFilaDeProducao(System.currentTimeMillis())
        val wm = WorkManager.getInstance(c)
        for (id in ids) {
            runCatching { FlowAutoStore.cancelar(c, id) }
            listOf("producao-$id", "montagem-flow-$id", "importar-video-$id", "remontar-voz-$id")
                .forEach { runCatching { wm.cancelUniqueWork(it).result.get() } }
        }
        ResumoAgenda.atualizar(c)
        FabricaLog.i("FilaLocal", "Fila cancelada pelo operador: $total item(ns) voltaram para espera.")
        total
    }

    internal fun podeIniciarNaFila(item: PostagemAgendada): Boolean {
        if (item.estado == Estado.AGUARDANDO_INICIO.name) return true
        if (!item.videoUri.isNullOrBlank()) return false
        if (item.estado == Estado.ERRO.name) return true
        val emEtapa = item.estado in setOf(
            Estado.PENDENTE.name, Estado.PREPARANDO.name,
            Estado.AGUARDANDO_FLOW.name, Estado.MONTANDO_FLOW.name, Estado.IMPORTANDO_VIDEO.name,
        )
        return emEtapa && (item.farmacaoPausada || (item.farmacaoSessao != null && !item.farmacaoManual))
    }

    suspend fun comecarTodos(c: Context): Int = withContext(Dispatchers.IO) {
        ModoTrabalho.motivoBloqueio(c)?.let { notificar(c, it); return@withContext 0 }
        val db = FabricaDb.obter(c)
        val ids = db.dao().todasPostagens().filter(::podeIniciarNaFila).map { it.id }
        val total = autorizarSelecionadas(db, ids)
        retomarFlowParadoSeNecessario(c, db, ids)
        avancar(c)
        total
    }

    suspend fun comecarLoja(c: Context, lojaId: String?): Int = withContext(Dispatchers.IO) {
        ModoTrabalho.motivoBloqueio(c)?.let { notificar(c, it); return@withContext 0 }
        val db = FabricaDb.obter(c)
        val produtos = db.dao().todosProdutos().associateBy { it.id }
        val ids = db.dao().todasPostagens()
            .filter { item ->
                val lojaItem = produtos[item.produtoId]?.lojaId?.trim()?.takeIf { it.isNotEmpty() }
                lojaItem == lojaId && podeIniciarNaFila(item)
            }
            .map { it.id }
        val total = autorizarSelecionadas(db, ids)
        retomarFlowParadoSeNecessario(c, db, ids)
        avancar(c)
        total
    }

    private suspend fun retomarFlowParadoSeNecessario(c: Context, db: FabricaDb, ids: List<Long>) {
        val atual = db.dao().producaoAtual() ?: return
        if (atual.id in ids && atual.estado == Estado.AGUARDANDO_FLOW.name &&
            ShopeeAutoPosterService.instancia?.flowEmExecucao(atual.id) != true) {
            val pacote = FlowRepositorio.carregar(c, atual.id) ?: return
            val sessao = runCatching { FlowAutoStore.obter(c, atual.id) }.getOrNull()
                ?.takeIf { it.versaoPacote == pacote.versao }
            if (sessao?.cancelada != true) {
                runCatching { FlowAutoStore.retomar(c, pacote) }
            }
        }
    }

    /** Snapshot dos itens selecionados: links recebidos depois não entram no lote. */
    suspend fun comecarSelecionadas(c: Context, ids: List<Long>): Int = withContext(Dispatchers.IO) {
        ModoTrabalho.motivoBloqueio(c)?.let { notificar(c, it); return@withContext 0 }
        val db = FabricaDb.obter(c)
        val total = autorizarSelecionadas(db, ids)
        retomarFlowParadoSeNecessario(c, db, ids)
        avancar(c)
        total
    }

    // Toda ação pública Começar também retoma falhas/pausas elegíveis. O modo
    // restrito a novos itens fica explícito apenas para usos internos/testes.
    internal suspend fun autorizarSelecionadas(db: FabricaDb, ids: List<Long>, retomar: Boolean = true): Int = db.withTransaction {
        val dao = db.dao()
        val agora = System.currentTimeMillis()
        // A ordem da lista é a ordem de produção; seleções novas entram depois das anteriores.
        ids.distinct().withIndex().sumOf { (posicao, id) ->
            val iniciou = dao.autorizarInicio(id, agora)
            val alterou = if (iniciou > 0 || !retomar) iniciou
            else {
                val retomada = dao.enfileirarRetomada(id, agora)
                // Uma etapa já ativa segue de onde parou e fica independente da Farmação.
                if (retomada > 0) retomada else dao.autorizarProducaoManual(id, agora)
            }
            if (alterou > 0) dao.definirOrdemFila(id, agora * 1000 + posicao)
            alterou
        }
    }

    /** Reserva em transação: a preparação seguinte espera geração, análise e montagem. */
    internal suspend fun reservarProxima(db: FabricaDb, priorizarComissao: Boolean = false): Long? = db.withTransaction {
        val dao = db.dao()
        if (dao.producoesAtivas() > 0) return@withTransaction null
        val item = (if (priorizarComissao) dao.proximaProducaoPorComissao() else dao.proximaProducao())
            ?: return@withTransaction null
        if (dao.mudarEstado(item.id, Estado.PENDENTE.name, Estado.PREPARANDO.name,
                "Preparação iniciada.", System.currentTimeMillis()) == 1) item.id else null
    }

    suspend fun avancar(c: Context, substituir: Boolean = false) {
        if (!ModoTrabalho.ativo(c)) return
        ModoFarmacao.recuperarInterrompida(c)
        val db = FabricaDb.obter(c)
        val agora = System.currentTimeMillis()
        val reservada = reservarProxima(db, priorizarComissao = Configuracoes.priorizarFilaPorComissao(c))
        if (reservada != null) {
            val item = db.dao().postagem(reservada) ?: return
            if (!ModoFarmacao.podeProduzir(c, item)) {
                db.dao().mudarEstado(reservada, Estado.PREPARANDO.name, Estado.PENDENTE.name,
                    "Aguardando sessão da Farmação ou autorização manual.", agora)
                return
            }
            enfileirarPreparacao(c, reservada, substituir)
            return
        }
        val atual = db.dao().producaoAtual() ?: return
        if (!ModoFarmacao.podeProduzir(c, atual)) return
        val id = atual.id
        when (atual.estado) {
            Estado.PREPARANDO.name -> {
                // Uma versão anterior pode ter deixado o worker em backoff térmico.
                // Reinicia sem carregar a contagem de retries dessa pausa removida.
                val pausaTermicaAntiga = atual.detalhe == "Aguardando o aparelho esfriar para continuar a preparação."
                var forcarSubstituir = substituir || pausaTermicaAntiga
                if (pausaTermicaAntiga) {
                    db.dao().detalhar(id, Estado.PREPARANDO.name, "Retomando preparação do vídeo…", agora)
                }
                var presoEmPreparando = false
                if (!forcarSubstituir) {
                    val trabalhos = runCatching {
                        withContext(Dispatchers.IO) {
                            WorkManager.getInstance(c).getWorkInfosForUniqueWork("producao-$id").get()
                        }
                    }.getOrNull()
                    if (trabalhos != null) {
                        val ativos = trabalhos.filter { !it.state.isFinished }
                        val emExecucao = ativos.any { it.state == WorkInfo.State.RUNNING }
                        if (emExecucao) return
                        when {
                            // Item ficou em PREPARANDO sem nenhum worker vivo (órfão após crash/cancelamento).
                            ativos.isEmpty() -> {
                                FabricaLog.w("FilaLocal", "Postagem $id presa em PREPARANDO sem worker ativo; reenfileirando.")
                                forcarSubstituir = true
                            }
                            // Worker preso em loop de retries (ex: OOM/sistema matando) — libera a fila em vez de travar por horas.
                            ativos.any { it.runAttemptCount >= MAX_TENTATIVAS_PREPARACAO } -> {
                                val tentativas = ativos.maxOf { it.runAttemptCount }
                                FabricaLog.w("FilaLocal", "Postagem $id atingiu $tentativas tentativas sem concluir; liberando fila.")
                                runCatching {
                                    withContext(Dispatchers.IO) {
                                        WorkManager.getInstance(c).cancelUniqueWork("producao-$id").result.get()
                                    }
                                }
                                db.dao().mudarEstado(
                                    id,
                                    Estado.PREPARANDO.name,
                                    Estado.ERRO.name,
                                    "Preparação interrompida repetidamente ($tentativas tentativas). Toque para tentar novamente.",
                                    agora,
                                )
                                val proxima = reservarProxima(db)
                                if (proxima != null) enfileirarPreparacao(c, proxima, substituir = false)
                                return
                            }
                            // Worker enfileirado mas parado em backoff por >25s: substitui imediatamente sem exigir bateria alta.
                            (agora - atual.atualizadoEm) >= 25_000L -> {
                                presoEmPreparando = true
                            }
                        }
                    }
                }
                // KEEP recupera a janela entre reserva no Room e gravação no WorkManager;
                // REPLACE destrava itens órfãos ou presos em backoff do WorkManager.
                enfileirarPreparacao(c, id, forcarSubstituir, presoEmPreparando = presoEmPreparando)
            }

            Estado.MONTANDO_FLOW.name -> {
                val trabalhos = runCatching {
                    withContext(Dispatchers.IO) {
                        WorkManager.getInstance(c).getWorkInfosForUniqueWork("montagem-flow-$id").get()
                    }
                }.getOrNull() ?: return
                val ativos = trabalhos.filter { !it.state.isFinished }
                if (ativos.any { it.state == WorkInfo.State.RUNNING }) return
                if (ativos.isNotEmpty()) {
                    if ((agora - atual.atualizadoEm) >= 120_000L) {
                        val pacote = FlowRepositorio.carregar(c, id)
                        if (pacote != null && (pacote.motor == "local" || FlowRepositorio.completos(c, id))) {
                            FabricaLog.w("FilaLocal", "Postagem $id presa em MONTANDO_FLOW (backoff longo); reenfileirando montagem.")
                            db.dao().detalhar(id, Estado.MONTANDO_FLOW.name, "Retomando montagem do vídeo…", agora)
                            FlowRepositorio.montar(c, id)
                        }
                    }
                    return
                }
                if (trabalhos.any { it.state == WorkInfo.State.FAILED }) {
                    FabricaLog.w("FilaLocal", "Postagem $id ficou em MONTANDO_FLOW após falha do worker; movendo para ERRO para destravar a fila.")
                    db.dao().mudarEstado(
                        id,
                        Estado.MONTANDO_FLOW.name,
                        Estado.ERRO.name,
                        "A montagem falhou e foi movida para atenção para não travar a fila.",
                        agora,
                    )
                    reservarProxima(db)?.let { enfileirarPreparacao(c, it) }
                    return
                }
                val pacote = FlowRepositorio.carregar(c, id)
                if (pacote != null && (pacote.motor == "local" || FlowRepositorio.completos(c, id))) {
                    FabricaLog.w("FilaLocal", "Postagem $id órfã em MONTANDO_FLOW sem worker ativo; reenfileirando montagem.")
                    db.dao().detalhar(id, Estado.MONTANDO_FLOW.name, "Retomando montagem do vídeo…", agora)
                    FlowRepositorio.montar(c, id)
                } else {
                    FabricaLog.w("FilaLocal", "Postagem $id em MONTANDO_FLOW sem clipes disponíveis; movendo para ERRO.")
                    db.dao().mudarEstado(
                        id,
                        Estado.MONTANDO_FLOW.name,
                        Estado.ERRO.name,
                        "Clipes indisponíveis para montagem; item movido para atenção.",
                        agora,
                    )
                    reservarProxima(db)?.let { enfileirarPreparacao(c, it) }
                }
            }

            Estado.AGUARDANDO_FLOW.name -> {
                if (ShopeeAutoPosterService.instancia?.flowEmExecucao(id) == true) return
                val pacote = FlowRepositorio.carregar(c, id)
                if (pacote == null) {
                    FabricaLog.w("FilaLocal", "Postagem $id em AGUARDANDO_FLOW sem pacote.json; movendo para ERRO.")
                    db.dao().mudarEstado(
                        id,
                        Estado.AGUARDANDO_FLOW.name,
                        Estado.ERRO.name,
                        "Pacote de geração ausente; item movido para atenção.",
                        agora,
                    )
                    reservarProxima(db)?.let { enfileirarPreparacao(c, it) }
                    return
                }
                // Só vale a sessão do pacote atual. Antes, ao tocar em Começar de novo depois de um
                // "Cancelar fila", o pacote novo herdava a sessão cancelada da tentativa anterior e o
                // item voltava para a espera logo em seguida, parecendo cancelar sozinho.
                val sessao = runCatching { FlowAutoStore.obter(c, id) }.getOrNull()
                    ?.takeIf { it.versaoPacote == pacote.versao }
                if (sessao?.cancelada == true) {
                    FabricaLog.w("FilaLocal", "Postagem $id em AGUARDANDO_FLOW com sessão cancelada; devolvendo para espera.")
                    db.dao().mudarEstado(
                        id,
                        Estado.AGUARDANDO_FLOW.name,
                        Estado.AGUARDANDO_INICIO.name,
                        "Sessão cancelada. Toque em Começar para produzir.",
                        agora,
                    )
                    reservarProxima(db)?.let { enfileirarPreparacao(c, it) }
                    return
                }
                val erroSessao = sessao?.ultimoErro ?: sessao?.proximaCena?.ultimoErro
                if (erroSessao != null && (agora - atual.atualizadoEm) >= 15_000L) {
                    FabricaLog.w("FilaLocal", "Postagem $id presa em AGUARDANDO_FLOW com erro ('$erroSessao'); movendo para ERRO para destravar a fila.")
                    db.dao().mudarEstado(
                        id,
                        Estado.AGUARDANDO_FLOW.name,
                        Estado.ERRO.name,
                        erroSessao.take(220),
                        agora,
                    )
                    reservarProxima(db)?.let { enfileirarPreparacao(c, it) }
                    return
                }
                if (erroSessao == null && (sessao?.concluida == true || pacote.motor == "local")) {
                    val trabalhos = runCatching {
                        withContext(Dispatchers.IO) {
                            WorkManager.getInstance(c).getWorkInfosForUniqueWork("montagem-flow-$id").get()
                        }
                    }.getOrNull() ?: return
                    val ativos = trabalhos.filter { !it.state.isFinished }
                    if (ativos.any { it.state == WorkInfo.State.RUNNING }) return
                    if (ativos.isNotEmpty() && (agora - atual.atualizadoEm) < 120_000L) return
                    if (ativos.isEmpty() && trabalhos.any { it.state == WorkInfo.State.FAILED }) {
                        FabricaLog.w("FilaLocal", "Postagem $id em AGUARDANDO_FLOW com montagem FAILED; movendo para ERRO para destravar a fila.")
                        db.dao().mudarEstado(
                            id,
                            Estado.AGUARDANDO_FLOW.name,
                            Estado.ERRO.name,
                            "Montagem falhou anteriormente; toque para tentar montar novamente.",
                            agora,
                        )
                        reservarProxima(db)?.let { enfileirarPreparacao(c, it) }
                        return
                    }
                    if (pacote.motor == "local" || FlowRepositorio.completos(c, id)) {
                        FabricaLog.i("FilaLocal", "Postagem $id pronta para montagem em segundo plano; enfileirando MontagemFlowWorker.")
                        db.dao().detalhar(id, Estado.AGUARDANDO_FLOW.name, "Iniciando montagem final do vídeo…", agora)
                        FlowRepositorio.montar(c, id)
                    }
                }
            }
        }
    }

    internal fun enfileirarPreparacao(
        c: Context,
        id: Long,
        substituir: Boolean = false,
        presoEmPreparando: Boolean = false,
    ) {
        val workName = "producao-$id"
        val wm = WorkManager.getInstance(c)
        val emExecucaoAgora = runCatching {
            wm.getWorkInfosForUniqueWork(workName).get().any { it.state == WorkInfo.State.RUNNING }
        }.getOrDefault(false)
        if (emExecucaoAgora && !substituir) return
        val req = OneTimeWorkRequestBuilder<ProducaoWorker>()
            .setInputData(Data.Builder().putLong("id", id).build())
            .setBackoffCriteria(BackoffPolicy.LINEAR, 15L, TimeUnit.SECONDS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(!substituir && !presoEmPreparando).build())
            .build()
        val politica = if (substituir || presoEmPreparando) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
        if (presoEmPreparando) {
            FabricaLog.w("FilaLocal", "Destravando item #$id preso em PREPARANDO via WorkManager REPLACE.")
        }
        wm.enqueueUniqueWork(workName, politica, req)
    }

    /**
     * Devolve para a grade os itens que pararam esperando o desbloqueio.
     *
     * O alarme move a postagem para AGUARDA_DESBLOQUEIO quando a tela esta
     * bloqueada, mas `proximo()` so enxerga `AGENDADO`: sem esta retomada o
     * horario passava e a postagem ficava presa para sempre, sem aviso na tela.
     * Chamada quando o aparelho esta desbloqueado e antes de avaliar o alarme.
     */
    suspend fun retomarAguardandoDesbloqueio(c: Context): Int {
        val dao = FabricaDb.obter(c).dao()
        val devolvidos = retomarAguardandoDesbloqueio(dao)
        if (devolvidos > 0) notificar(c, "$devolvidos vídeo(s) retomados após o desbloqueio.")
        return devolvidos
    }

    /**
     * Nucleo da retomada, sem [Context], para poder ser verificado contra um
     * banco isolado. A versao anterior lia `FabricaDb.obter` internamente, o que
     * tornava o caminho impossivel de testar sem mexer no banco real.
     */
    internal suspend fun retomarAguardandoDesbloqueio(dao: FabricaDao): Int {
        val presos = dao.aguardandoDesbloqueio()
        if (presos.isEmpty()) return 0
        val agora = System.currentTimeMillis()
        var devolvidos = 0
        for (item in presos) {
            // Mantem o horario original; se ele ja passou, o alarme mais abaixo
            // executa imediatamente pela condicao (item.horario ?: MAX) <= agora.
            if (dao.retomarAguardaDesbloqueio(item.id, null, agora) == 1) {
                devolvidos++
                FabricaLog.i("FilaLocal", "Postagem ${item.id} retomada da espera de desbloqueio.")
            }
        }
        return devolvidos
    }

    private fun seedAgenda(c: Context): Long {
        val preferencias = c.getSharedPreferences("agenda", Context.MODE_PRIVATE)
        return if (preferencias.contains("seed")) preferencias.getLong("seed", 0L)
        else java.security.SecureRandom().nextLong().also {
            check(preferencias.edit().putLong("seed", it).commit())
        }
    }

    suspend fun distribuir(
        c: Context,
        banco: FabricaDb = FabricaDb.obter(c),
        agora: Long = System.currentTimeMillis(),
    ) {
        val db = banco
        val limiteDiario = Configuracoes.limiteDiario(c)
        db.withTransaction {
            val dao = db.dao()
            val cfg = dao.config() ?: return@withTransaction
            if (!cfg.setupCompleto || !cfg.agendaLigada) return@withTransaction
            val fuso = ZoneId.of(cfg.fuso)
            val dia = Instant.ofEpochMilli(agora).atZone(fuso).toLocalDate()
            val seed = seedAgenda(c)
            // Somente o que o operador aprovou na conferencia entra na grade.
            // PRONTO permanece aguardando conferencia e nao consome horario.
            val inicioHoje = dia.atStartOfDay(fuso).toInstant().toEpochMilli()
            val fimHoje = dia.plusDays(1).atStartOfDay(fuso).toInstant().toEpochMilli()
            var restanteHoje = (limiteDiario - dao.publicadosNoIntervalo(inicioHoje, fimHoje) -
                dao.planejadosNoIntervalo(inicioHoje, fimHoje))
                .coerceAtLeast(0)
            if (restanteHoje == 0) FabricaLog.i("FilaLocal",
                "Limite diário de $limiteDiario já alcançado na agenda de hoje.")

            val prontos = ArrayDeque(dao.aprovados())
            for (d in 0L..30L) {
                if (prontos.isEmpty()) break
                val data = dia.plusDays(d)
                val inicio = data.atStartOfDay(fuso).toInstant().toEpochMilli()
                val fim = data.plusDays(1).atStartOfDay(fuso).toInstant().toEpochMilli()
                val ocupados = dao.horariosOcupados(inicio, fim).toSet()
                for (horario in Agenda.horarios(data, fuso, seed, limiteDiario)) {
                    if (prontos.isEmpty()) break
                    // O limite diario vale para hoje; dias futuros usam a grade cheia.
                    if (d == 0L && restanteHoje <= 0) break
                    if (horario > agora && horario !in ocupados) {
                        if (dao.agendar(prontos.removeFirst().id, horario, agora) == 1 && d == 0L) restanteHoje--
                    }
                }
            }
        }
        atualizarAlarme(c)
        ResumoAgenda.atualizar(c)
    }

    /**
     * Reagenda todas as postagens futuras quando o operador altera a quantidade
     * de postagens por dia, aplicando imediatamente a nova grade de horários.
     */
    suspend fun reagendarAgenda(
        c: Context,
        motivo: String? = null,
        banco: FabricaDb = FabricaDb.obter(c),
        agora: Long = System.currentTimeMillis(),
    ) {
        banco.dao().liberarAgendadosParaRedistribuir(motivo, agora)
        distribuir(c, banco = banco, agora = agora)
    }

    /**
     * Quando falta internet no horário agendado (ou durante a publicação), evita
     * abrir a Shopee offline e recalcula o planejamento do restante do dia na
     * janela livre até o fim do expediente, movendo o excedente para amanhã.
     */
    suspend fun replanejarPorFaltaDeInternet(
        c: Context,
        agora: Long = System.currentTimeMillis(),
        banco: FabricaDb = FabricaDb.obter(c),
        motivo: String = "Sem internet no horário agendado; planejamento diário recalculado.",
    ): Long? {
        val limiteDiario = Configuracoes.limiteDiario(c)
        var replanejado = false
        banco.withTransaction {
            val dao = banco.dao()
            val cfg = dao.config() ?: return@withTransaction
            if (!cfg.setupCompleto || !cfg.agendaLigada) return@withTransaction
            val fuso = ZoneId.of(cfg.fuso)
            val dia = Instant.ofEpochMilli(agora).atZone(fuso).toLocalDate()
            val seed = seedAgenda(c)
            val inicioHoje = dia.atStartOfDay(fuso).toInstant().toEpochMilli()
            val fimHoje = dia.plusDays(1).atStartOfDay(fuso).toInstant().toEpochMilli()

            dao.liberarAgendadosAte(fimHoje, motivo, agora)

            var restanteHoje = (limiteDiario - dao.publicadosNoIntervalo(inicioHoje, fimHoje) -
                dao.planejadosNoIntervalo(inicioHoje, fimHoje))
                .coerceAtLeast(0)
            val prontos = ArrayDeque(dao.aprovados())
            if (prontos.isNotEmpty() && restanteHoje > 0) {
                val ocupadosHoje = dao.horariosOcupados(inicioHoje, fimHoje).toSet()
                val slotsHoje = Agenda.horariosRestantes(
                    agora = agora,
                    dia = dia,
                    fuso = fuso,
                    quantidade = minOf(prontos.size, restanteHoje),
                )
                for (horario in slotsHoje) {
                    if (prontos.isEmpty() || restanteHoje <= 0) break
                    if (horario > agora && horario !in ocupadosHoje) {
                        if (dao.agendar(prontos.removeFirst().id, horario, agora) == 1) {
                            restanteHoje--
                            replanejado = true
                        }
                    }
                }
            }
            for (d in 1L..30L) {
                if (prontos.isEmpty()) break
                val data = dia.plusDays(d)
                val inicio = data.atStartOfDay(fuso).toInstant().toEpochMilli()
                val fim = data.plusDays(1).atStartOfDay(fuso).toInstant().toEpochMilli()
                val ocupados = dao.horariosOcupados(inicio, fim).toSet()
                for (horario in Agenda.horarios(data, fuso, seed, limiteDiario)) {
                    if (prontos.isEmpty()) break
                    if (horario > agora && horario !in ocupados) {
                        if (dao.agendar(prontos.removeFirst().id, horario, agora) == 1) {
                            replanejado = true
                        }
                    }
                }
            }
        }
        atualizarAlarme(c)
        ResumoAgenda.atualizar(c)
        if (replanejado) agendarRetomadaComInternet(c)
        return banco.dao().proximo()?.horario
    }

    fun agendarRetomadaComInternet(c: Context) {
        val req = OneTimeWorkRequestBuilder<RetomarRedeWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(c).enqueueUniqueWork("retomar-agenda-rede", ExistingWorkPolicy.REPLACE, req)
    }

    suspend fun atualizarAlarme(c: Context) {
        val am = c.getSystemService(AlarmManager::class.java)
        val pendente = PendingIntent.getBroadcast(c, COD_AGENDA,
            Intent(c, AgendaReceiver::class.java).setAction(ACAO_ALARME),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val dao = FabricaDb.obter(c).dao()
        val cfg = dao.config()
        if (cfg?.setupCompleto != true || !cfg.agendaLigada) { am.cancel(pendente); return }
        val quando = dao.proximo()?.horario ?: run { am.cancel(pendente); return }
        if (Build.VERSION.SDK_INT >= 31 && !am.canScheduleExactAlarms()) {
            notificar(c, "Permita alarmes exatos para retomar a agenda.")
            return
        }
        try {
            am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, maxOf(quando, System.currentTimeMillis() + 2_000), pendente)
        } catch (_: SecurityException) {
            notificar(c, "Permita alarmes exatos para retomar a agenda.")
        }
    }

    fun canais(c: Context) {
        val n = c.getSystemService(NotificationManager::class.java)
        n.createNotificationChannel(NotificationChannel(CH_CANAL, "Agenda Shopee", NotificationManager.IMPORTANCE_HIGH))
        n.createNotificationChannel(NotificationChannel(CH_EXEC, "Produção de vídeos", NotificationManager.IMPORTANCE_LOW))
    }

    fun notificar(c: Context, texto: String) {
        canais(c)
        val abrir = PendingIntent.getActivity(c, 1, Intent(c, PainelActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(c, CH_CANAL).setContentTitle("Fábrica Shopee")
            .setContentText(texto).setStyle(NotificationCompat.BigTextStyle().bigText(texto))
            .setContentIntent(abrir).setAutoCancel(true).setSmallIcon(android.R.drawable.ic_dialog_info).build()
        c.getSystemService(NotificationManager::class.java).notify(8200, n)
    }
}

/**
 * Retoma os itens presos em AGUARDA_DESBLOQUEIO assim que o operador desbloqueia.
 *
 * Depender so do proximo alarme nao basta: se o item preso era o unico da grade,
 * `proximo()` fica nulo, o alarme e cancelado e nao existe mais nenhum disparo
 * para reavaliar a fila. Registrado dinamicamente pelo servico de acessibilidade;
 * o trabalho periodico tambem tenta a recuperacao quando o servico nao esta ativo.
 */
class DesbloqueioReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_USER_PRESENT) return
        val c = context.applicationContext
        val pendente = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (FilaLocal.retomarAguardandoDesbloqueio(c) > 0) {
                    FilaLocal.atualizarAlarme(c)
                    ResumoAgenda.atualizar(c)
                }
            } catch (e: Exception) {
                FabricaLog.w("FilaLocal", "Falha ao retomar itens apos o desbloqueio: ${e.message}")
            } finally {
                pendente.finish()
            }
        }
    }
}

class AgendaReceiver : BroadcastReceiver() {
    internal suspend fun processarAlarme(
        c: Context,
        dao: FabricaDao,
        publicar: suspend (Long, Long) -> Unit = { id, agora -> Publicacao.executar(c, id, agora); Unit },
    ) {
        val bloqueadoAgora = c.getSystemService(KeyguardManager::class.java).isKeyguardLocked ||
            !c.getSystemService(PowerManager::class.java).isInteractive
        // Desbloqueado: devolve primeiro os itens que ficaram presos
        // esperando o desbloqueio, senao eles nunca voltam para a grade.
        if (!bloqueadoAgora) {
            val devolvidos = FilaLocal.retomarAguardandoDesbloqueio(dao)
            if (devolvidos > 0) FilaLocal.notificar(c, "$devolvidos vídeo(s) retomados após o desbloqueio.")
        }
        val item = dao.proximo()
        val cfg = dao.config()
        val agora = System.currentTimeMillis()
        if (cfg?.setupCompleto == true && cfg.agendaLigada && item != null && (item.horario ?: Long.MAX_VALUE) <= agora) {
            val macroConfigurada = Configuracoes.macroDePublicacao(c) != null
            val temMacro = macroConfigurada && ShopeeAutoPosterService.instancia != null
            // Antes o item caía calado para conferência manual; agora o operador sabe o porquê.
            if (macroConfigurada && !temMacro) GuardiaoServico.avisarAcessibilidadeDesligada(c)
            when {
                // A publicação reserva a tela e tenta acordá-la antes de exigir ação manual.
                temMacro -> publicar(item.id, agora)
                bloqueadoAgora -> {
                    val motivo = "Desbloqueie o Android para abrir o vídeo agendado."
                    if (dao.mudarEstado(item.id, Estado.AGENDADO.name, Estado.AGUARDA_DESBLOQUEIO.name,
                            motivo, agora) == 1) FilaLocal.notificar(c, motivo)
                }
                else -> {
                    val motivo = "Vídeo agendado pronto para conferir e vincular ao anúncio na Shopee."
                    if (dao.mudarEstado(item.id, Estado.AGENDADO.name, Estado.CONFERIR_PUBLICACAO.name,
                            motivo, agora) == 1) FilaLocal.notificar(c, motivo)
                }
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        val c = context.applicationContext
        val pendente = goAsync()
        val energia = c.getSystemService(PowerManager::class.java).newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK, "${c.packageName}:despertar-agenda")
        energia.acquire(10_000L)
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dao = FabricaDb.obter(c).dao()
                if (intent.action == FilaLocal.ACAO_ALARME) {
                    processarAlarme(c, dao)
                } else {
                    // Reinicio: recupera execucoes interrompidas, devolve os videos
                    // que ficaram ocultos no album e reenfileira a preparacao.
                    withContext(Dispatchers.IO) { runCatching { GaleriaHelper.restaurarTodos(c) } }
                    dao.recuperarExecucoesInterrompidas("Confira na Shopee antes de repetir uma execução interrompida.")
                    PostagemEmMassa.garantirAgendado(c)
                    // Itens presos esperando desbloqueio (o aparelho reiniciou
                    // bloqueado) voltam para a grade antes de reavaliar o alarme.
                    FilaLocal.retomarAguardandoDesbloqueio(c)
                    FilaLocal.avancar(c)
                    // Um reinicio apaga a notificacao; o resumo precisa voltar.
                    ResumoAgenda.agendarPeriodica(c)
                }
                FilaLocal.atualizarAlarme(c)
                ResumoAgenda.atualizar(c)
            } finally {
                if (energia.isHeld) energia.release()
                pendente.finish()
            }
        }
    }
}

class ProducaoWorker(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result = PRODUCAO.withLock { produzir() }

    private suspend fun produzir(): Result = withContext(Dispatchers.IO) {
        val c = applicationContext
        val db = FabricaDb.obter(c)
        val dao = db.dao()
        val id = inputData.getLong("id", 0)
        val item = dao.postagem(id) ?: return@withContext Result.success()
        if (!ModoFarmacao.podeProduzir(c, item)) return@withContext Result.success()
        if (runAttemptCount >= FilaLocal.MAX_TENTATIVAS_PREPARACAO) {
            val msg = "Preparação interrompida repetidamente (${runAttemptCount + 1}ª tentativa). Toque para tentar novamente."
            FabricaLog.w("ProducaoWorker", "Postagem $id: $msg")
            dao.mudarEstado(id, Estado.PREPARANDO.name, Estado.ERRO.name, msg, System.currentTimeMillis())
            FilaLocal.avancar(c)
            return@withContext Result.failure()
        }
        ModoTrabalho.motivoBloqueio(c)?.let { motivo ->
            dao.mudarEstado(id, Estado.PREPARANDO.name, Estado.PENDENTE.name, motivo, System.currentTimeMillis())
            return@withContext Result.success()
        }
        val cfg = dao.config()
        val faltando = Permissoes.faltam(c, cfg)
        if (cfg?.setupCompleto != true || faltando.isNotEmpty()) {
            val motivo = if (cfg?.setupCompleto != true) "Configuração inicial pendente."
                else "Aguardando permissões: ${faltando.joinToString(", ")}."
            FabricaLog.w("ProducaoWorker", "Postagem $id adiada (tentativa ${runAttemptCount + 1}): $motivo")
            dao.detalhar(id, Estado.PREPARANDO.name, motivo, System.currentTimeMillis())
            return@withContext Result.retry()
        }
        // O Android controla a proteção térmica. Não adia a produção por um
        // status térmico que pode permanecer elevado mesmo com o aparelho frio.
        // Evita rodar Kokoro + FFmpeg simultaneamente com a macro da Shopee (evita OOM no aparelho).
        if (ShopeeAutoPosterService.instancia?.estaOcupado() == true) {
            dao.detalhar(id, Estado.PREPARANDO.name, "Aguardando fim da automação em andamento na Shopee…", System.currentTimeMillis())
            FabricaLog.i("ProducaoWorker", "Postagem $id aguardando serviço de automação ficar livre.")
            var esperou = 0
            while (ShopeeAutoPosterService.instancia?.estaOcupado() == true && esperou < 90) {
                delay(3_000)
                esperou += 3
            }
            if (ShopeeAutoPosterService.instancia?.estaOcupado() == true) {
                FabricaLog.w("ProducaoWorker", "Postagem $id adiada: automação ainda em andamento após ${esperou}s.")
                return@withContext Result.retry()
            }
        }
        val inicio = db.withTransaction {
            val ativa = dao.producaoAtual()
            if (ativa != null && ativa.id != id) -1 else dao.iniciarPreparacao(id, System.currentTimeMillis())
        }
        if (inicio < 0) {
            FabricaLog.i("ProducaoWorker", "Postagem $id aguardando outra produção ativa terminar.")
            return@withContext Result.retry()
        }
        if (inicio == 0) return@withContext Result.success()

        val pasta = File(c.cacheDir, "producao-$id").apply { mkdirs() }
        var uri: Uri? = null
        var salvo = false
        try {
            FilaLocal.canais(c)
            val n = NotificationCompat.Builder(c, FilaLocal.CH_EXEC).setContentTitle("Preparando vídeo para a Shopee")
                .setOngoing(true).setOnlyAlertOnce(true).setSmallIcon(android.R.drawable.ic_menu_slideshow).build()
            setForeground(ForegroundInfo(8300 + (id % 900).toInt(), n, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC))
            if (item.retomarPacote) {
                val pacote = FlowRepositorio.carregar(c, id)
                val sessaoAnterior = pacote?.let { p ->
                    runCatching { FlowAutoStore.obter(c, id) }.getOrNull()?.takeIf { it.versaoPacote == p.versao }
                }
                val temPacote = pacote != null && sessaoAnterior?.cancelada != true &&
                    !item.roteiro.isNullOrBlank() && !item.fotosBase.isNullOrBlank()
                if (temPacote) {
                    FlowAutoStore.retomar(c, requireNotNull(pacote))
                    check(dao.consumirRetomada(id, Estado.AGUARDANDO_FLOW.name, System.currentTimeMillis()) == 1)
                    salvo = true
                    return@withContext Result.success()
                }
                check(dao.consumirRetomada(id, Estado.PREPARANDO.name, System.currentTimeMillis()) == 1)
            }
            dao.detalhar(id, Estado.PREPARANDO.name, "Extraindo dados do anúncio…", System.currentTimeMillis())
            val anterior = requireNotNull(dao.produto(item.produtoId))
            val inicioExtracao = System.currentTimeMillis()
            val produto = ExtracaoProdutoShopee.extrair(c, anterior).also { extraido ->
                if (!db.registrarProdutoExtraido(id, extraido, System.currentTimeMillis())) {
                    FilaLocal.notificar(c, "Anúncio já cadastrado; produção duplicada interrompida.")
                    return@withContext Result.success()
                }
            }
            FabricaLog.sessaoAtual.registrarEtapa("extracao_shopee", System.currentTimeMillis() - inicioExtracao, true, produto.titulo.orEmpty().take(50))

            if (ConfigShopeeApi.ativa(c)) {
                val avisoComissao = ValidadorComissaoEntrada.avaliarAntesDeProduzir(
                    produto = produto,
                    pisoMinimo = ConfigShopeeApi.piso(c),
                    agoraMs = System.currentTimeMillis(),
                )
                if (avisoComissao?.bloquear == true) {
                    val msg = "⚠️ ${avisoComissao.motivo}"
                    FabricaLog.w("ProducaoWorker", "Postagem #$id bloqueada antes da produção: $msg")
                    dao.mudarEstado(id, Estado.PREPARANDO.name, Estado.ERRO.name, msg.take(220), System.currentTimeMillis())
                    FilaLocal.notificar(c, "Item #$id pausado antes de gerar vídeo: ${avisoComissao.motivo}")
                    return@withContext Result.success()
                }
            }

            if (item.modoNoturno) check(FiltroRelevanciaProduto.avaliar(produto).podeGarimpar) { "Produto de risco bloqueado no garimpo." }
            dao.detalhar(id, Estado.PREPARANDO.name, "Avaliando fotos do anúncio com IA…", System.currentTimeMillis())
            val inicioIa = System.currentTimeMillis()
            val ia = ClienteIa.deConfiguracao(c, cfg)
            val baseAnterior = FotosBase.Conjunto.de(item.fotosBase)
            val existentes = baseAnterior.aprovadas.filter(FotosBase::existe)
            val caminhos = if (existentes.isNotEmpty()) existentes else {
                val imagemBytes = JSONArray(produto.imagens)
                val baixadas = mutableListOf<Pair<ByteArray, String>>()
                for (i in 0 until minOf(6, imagemBytes.length())) {
                    runCatching {
                        baixadas += ExtratorShopee.baixarImagem(imagemBytes.getString(i))
                    }
                }
                check(baixadas.isNotEmpty()) { "O anúncio não trouxe imagens utilizáveis para a demonstração UGC." }
                val tituloProd = requireNotNull(produto.titulo)
                // Tenta selecionar até 3 fotos da MESMA variante em 1 única chamada multimodal.
                val selecionadasUnica = if (baixadas.size >= 2) {
                    ColagemFotosIa.montarGradeNumerada(baixadas)?.let { grade ->
                        ia.selecionarFotosMesmaVariante(grade, baixadas.size, tituloProd, maximo = 3)
                    }
                } else null

                val aprovadas = if (selecionadasUnica != null && selecionadasUnica.indicesOrdenados.isNotEmpty()) {
                    FabricaLog.i(
                        "ProducaoWorker",
                        "Postagem $id: seleção em grade única escolheu ${selecionadasUnica.indicesOrdenados.map { it + 1 }} " +
                            "(variante='${selecionadasUnica.variante}', motivo='${selecionadasUnica.motivo}')"
                    )
                    selecionadasUnica.indicesOrdenados.map { baixadas[it] }.toMutableList()
                } else {
                    // Fallback seguro foto por foto caso a seleção em grade falhe ou só haja 1 foto.
                    val avaliadas = mutableListOf<Pair<Pair<ByteArray, String>, Int>>()
                    for (par in baixadas.take(4)) {
                        runCatching {
                            val parecer = ia.avaliarImagem(par.first, par.second, tituloProd)
                            if (parecer.aprovada) avaliadas += par to parecer.adequacao
                        }
                    }
                    avaliadas.sortedByDescending { it.second }.map { it.first }.toMutableList()
                }
                check(aprovadas.isNotEmpty()) { "O anúncio não trouxe imagens utilizáveis para a demonstração UGC." }
                FotosBase.salvar(c, id, aprovadas)
            }
            val usadas = (baseAnterior.usadas.filter { it in caminhos } + caminhos).distinct().take(3)
            val fotos = usadas.map(::File).onEach { check(it.isFile) }

            dao.detalhar(id, Estado.PREPARANDO.name, "Criando roteiro e legenda com IA…", System.currentTimeMillis())
            val especificacoes = EspecificacoesProduto.extrair(produto.descricao).ifBlank {
                fotos.take(3).map { foto ->
                    val mime = when (foto.extension) { "png" -> "image/png"; "webp" -> "image/webp"; else -> "image/jpeg" }
                    ia.lerEspecificacoes(foto.readBytes(), mime)
                }.filter(String::isNotBlank).joinToString("\n")
            }
            val colagemAprovadas = runCatching { ColagemFotosIa.montarColagemAprovadas(fotos) }.getOrNull()
            val padroesRoi = runCatching {
                AprendizadoRoiIa.resumoParaRoteiro(AprendizadoRoiIa.carregarPadroes(dao))
            }.getOrNull()
            val conteudo = ia.criar(
                produto = produto.copy(descricao = especificacoes),
                colagemFotos = colagemAprovadas,
                padroesVencedoresRoi = padroesRoi,
                progresso = { mensagem ->
                    check(dao.detalhar(id, Estado.PREPARANDO.name, mensagem, System.currentTimeMillis()) == 1) {
                        "A postagem saiu da preparação durante a correção do conteúdo."
                    }
                },
            )
            NarracaoRepositorio.salvar(c, id, conteudo.roteiro, conteudo.cenas)
            FabricaLog.sessaoAtual.registrarEtapa("gerar_conteudo_ia", System.currentTimeMillis() - inicioIa, true, "legenda=${conteudo.legenda.length} chars")


            val inicioVideo = System.currentTimeMillis()
            val desativados = FlowRepositorio.desativados(c)
            val ordemInicial = DirecaoComercial.ordem(produto.titulo.orEmpty(), item.metodoGeracao, Configuracoes.storyboardRoupas(c),
                if (item.metodoGeracao == null && PlanoStoryboard.padrao(c)) listOf(OrdemGeracao.MOTOR_STORYBOARD)
                else MetodoGeracao.ordem(item.metodoGeracao, FlowRepositorio.ordem(c), desativados))
            val autoLocalComplexos = Configuracoes.autoLocalProdutosComplexos(c)
            val parecerComplexidade = if (
                item.metodoGeracao == null &&
                autoLocalComplexos &&
                ordemInicial.firstOrNull() in setOf("flow", "gemini")
            ) {
                dao.detalhar(id, Estado.PREPARANDO.name, "Analisando complexidade visual do produto…", System.currentTimeMillis())
                val fotoCapa = fotos.first()
                val mimeCapa = when (fotoCapa.extension.lowercase()) {
                    "png" -> "image/png"
                    "webp" -> "image/webp"
                    else -> "image/jpeg"
                }
                ia.classificarComplexidadeVisual(fotoCapa.readBytes(), mimeCapa, produto.titulo.orEmpty())
            } else null

            val ordem = if (parecerComplexidade != null) {
                OrdemGeracao.aplicarPreferenciaComplexidade(
                    ordemBase = ordemInicial,
                    metodoEspecifico = item.metodoGeracao,
                    complexidade = parecerComplexidade.nivel,
                    autoLocalComplexos = autoLocalComplexos,
                    desativados = desativados,
                )
            } else ordemInicial

            if (parecerComplexidade != null) {
                FabricaLog.i(
                    "Geracao",
                    "Postagem $id: complexidade_visual=${parecerComplexidade.nivel} (${parecerComplexidade.motivo}); ordem $ordemInicial -> $ordem"
                )
            }

            val indisponiveis = ordem.takeWhile { OrdemGeracao.motivoIndisponivel(c, it) != null }
                .mapNotNull { OrdemGeracao.motivoIndisponivel(c, it) }
            val motor = ordem.firstOrNull { OrdemGeracao.motivoIndisponivel(c, it) == null }
                ?: error("${MetodoGeracao.nome(item.metodoGeracao)} indisponível. ${indisponiveis.joinToString(" ")}")
            FabricaLog.i("Geracao", "Postagem $id: ordem=$ordem; selecionado=$motor; indisponíveis=$indisponiveis")
            if (motor != "local") {
                FlowRepositorio.preparar(
                    c, id, produto.titulo.orEmpty(), conteudo, motor, ordem, indisponiveis,
                    quantidadeCenasFlow = usadas.size.coerceIn(2, 3),
                )
                val fotosJson = FotosBase.Conjunto(aprovadas = caminhos, usadas = usadas).toJson()
                check(dao.aguardarFlow(id, conteudo.roteiro, conteudo.legenda, fotosJson, System.currentTimeMillis()) == 1) {
                    "A postagem foi removida durante a preparação do Flow."
                }
                salvo = true
                val mensagem = "Preparação concluída. Verificando ${OrdemGeracao.nome(motor)}."
                if (item.modoNoturno) ModoNoturno.status(c, mensagem) else FilaLocal.notificar(c, mensagem)
                return@withContext Result.success()
            }
            dao.detalhar(id, Estado.PREPARANDO.name, "Renderizando vídeo local…", System.currentTimeMillis())
            val render = VideoRenderEngine(c)
            val video = render.renderizar(fotos, conteudo.roteiro, pasta, conteudo.cenas)
            val sha = render.hash(video)
            val fotosJson = FotosBase.Conjunto(aprovadas = caminhos, usadas = usadas).toJson()
            runCatching {
                CandidatosVideo.registrar(c, id, "local", video, sha, aprovadoIa = null, motivoIa = null, selecionado = true)
            }.onFailure { FabricaLog.w("CandidatosVideo", "Falha ao salvar cópia local da postagem $id: ${it.message}") }
            db.withTransaction {
                check(dao.duplicados(sha, id) == 0) { "Este vídeo já está na fila." }
                val exportado = render.exportar(video, "FAB-$id.mp4")
                uri = exportado
                val validacaoLocal = LiberacaoLocal.registrar(
                    item.copy(videoUri = exportado.toString(), videoSha256 = sha, roteiro = conteudo.roteiro,
                        legenda = conteudo.legenda, fotosBase = fotosJson),
                    motor = "local", fotosDoProduto = fotos.all { it.path in caminhos },
                    roteiroValidado = runCatching { RegrasUgc.validarGerado(conteudo, produto.titulo) }.isSuccess,
                    vozOffline = true,
                )
                check(dao.salvarVideo(id, exportado.toString(), sha, conteudo.roteiro, conteudo.legenda,
                    fotosJson, System.currentTimeMillis(), validacaoLocal) == 1) { "A postagem foi alterada durante a preparação." }
            }
            salvo = true
            FabricaLog.sessaoAtual.registrarEtapa("producao_video", System.currentTimeMillis() - inicioVideo, true, "uri=$uri")
            ConclusaoVideo.notificar(c, id, "local", noturno = item.modoNoturno)
            withContext(Dispatchers.Main.immediate) { ShopeeAutoPosterService.instancia?.mostrarConferenciaPronta(id) }
            FilaLocal.distribuir(c)
            Result.success()
        } catch (e: ProdutoIndisponivelShopeeException) {
            FabricaLog.w("Producao", "Postagem #$id cancelada antes de gerar vídeo: ${e.message}")
            dao.mudarEstado(
                id,
                Estado.PREPARANDO.name,
                Estado.CANCELADO.name,
                (e.message ?: "Produto indisponível/esgotado na Shopee.").take(220),
                System.currentTimeMillis(),
            )
            FilaLocal.notificar(c, "Item #$id pulado antes de gerar vídeo (produto esgotado/indisponível na Shopee).")
            Result.success()
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            FabricaLog.sessaoAtual.registrarFalha("producao_timeout", "Postagem $id excedeu tempo limite.")
            dao.mudarEstado(id, Estado.PREPARANDO.name, Estado.ERRO.name, "A produção excedeu o tempo limite.",
                System.currentTimeMillis())
            Result.failure()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            FabricaLog.sessaoAtual.registrarFalha("producao_erro", "Postagem $id: ${e.message}")
            if (!salvo) dao.mudarEstado(id, Estado.PREPARANDO.name, Estado.ERRO.name,
                (e.message ?: "Falha na produção.").take(220), System.currentTimeMillis())
            Result.failure()
        } finally {
            if (!salvo) uri?.let { c.contentResolver.delete(it, null, null) }
            pasta.deleteRecursively()
            FilaLocal.avancar(c)
        }
    }
    private companion object { val PRODUCAO = Mutex() }
}

/**
 * Executa assim que a internet voltar depois de uma falha/adiamento por falta
 * de conexão na hora de postar: garante distribuição, alarme exato e resumo.
 */
class RetomarRedeWorker(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val c = applicationContext
        if (!Conectividade.online(c)) return@withContext Result.retry()
        val dao = FabricaDb.obter(c).dao()
        FilaLocal.distribuir(c)
        val proximo = dao.proximo()
        if (proximo != null && (proximo.horario ?: Long.MAX_VALUE) <= System.currentTimeMillis()) {
            AgendaReceiver().processarAlarme(c, dao)
        }
        FilaLocal.atualizarAlarme(c)
        ResumoAgenda.atualizar(c)
        Result.success()
    }
}
