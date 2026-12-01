package br.fabricaafiliados.autonomo

import android.content.Context
import androidx.room.withTransaction
import androidx.work.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

internal data class SessaoPostagemMassa(
    val id: Long, val ids: List<Long>, val config: ConfigPostagemMassa,
    val indice: Int = 0, val atualId: Long? = null, val proximaEm: Long = 0,
    val estado: String = "ATIVA", val mensagem: String = "Lote iniciado.",
    val atualizadoEm: Long = System.currentTimeMillis(),
) {
    val ativa get() = estado == "ATIVA"
    fun json(): String = JSONObject().put("id", id).put("ids", JSONArray(ids))
        .put("intervalo", config.intervaloSeg).put("variacao", config.variacaoSeg)
        .put("dispensarConferenciaLocal", config.dispensarConferenciaLocal)
        .put("repeticoes", config.repeticoes).put("intervaloRepeticaoSeg", config.intervaloRepeticaoSeg)
        .put("indice", indice).put("atualId", atualId).put("proximaEm", proximaEm)
        .put("estado", estado).put("mensagem", mensagem).put("atualizadoEm", atualizadoEm).toString()
    companion object {
        fun de(texto: String): SessaoPostagemMassa = JSONObject(texto).let { j ->
            val a = j.getJSONArray("ids")
            SessaoPostagemMassa(j.getLong("id"), (0 until a.length()).map(a::getLong),
                ConfigPostagemMassa(j.getInt("intervalo"), j.getInt("variacao"), j.optBoolean("dispensarConferenciaLocal", false), j.optInt("repeticoes", 1), j.optInt("intervaloRepeticaoSeg", 3600)), j.getInt("indice"),
                if (j.isNull("atualId")) null else j.getLong("atualId"), j.getLong("proximaEm"),
                j.getString("estado"), j.optString("mensagem"), j.getLong("atualizadoEm"))
        }
    }
}

internal object PostagemEmMassa {
    private const val TRABALHO = "postagem-em-massa"
    private val controle = Mutex()
    private fun prefs(c: Context) = c.getSharedPreferences("postagem_em_massa", Context.MODE_PRIVATE)
    fun sessao(c: Context) = prefs(c).getString("sessao", null)?.let(SessaoPostagemMassa::de)
    private fun salvar(c: Context, s: SessaoPostagemMassa) {
        check(prefs(c).edit().putString("sessao", s.json()).commit()) { "Não foi possível salvar o lote." }
    }
    internal suspend fun reservar(db: FabricaDb, ids: List<Long>, lote: Long, agora: Long, cfg: ConfigPostagemMassa = ConfigPostagemMassa()) = db.withTransaction {
        require(ids.isNotEmpty() && ids.size == ids.distinct().size) { "Selecione os vídeos do lote." }
        for (id in ids) {
            val item = requireNotNull(db.dao().postagem(id)) { "Vídeo #$id indisponível." }
            val mudou = if (item.estado == Estado.PRONTO.name && LiberacaoLocal.semConferencia(cfg, item))
                db.dao().reservarLocalParaLote(id, lote, agora, requireNotNull(item.validacaoLocal))
            else db.dao().reservarParaLote(id, lote, agora)
            check(mudou == 1) { "O vídeo #$id mudou, precisa de aprovação ou não tem validação local. Atualize a seleção." }
        }
    }
    internal suspend fun candidatos(db: FabricaDb, cfg: ConfigPostagemMassa): List<PostagemAgendada> =
        db.dao().candidatosLote(cfg.dispensarConferenciaLocal).filter {
            it.estado != Estado.PRONTO.name || LiberacaoLocal.semConferencia(cfg, it)
        }

    suspend fun iniciar(c: Context, ids: List<Long>, cfg: ConfigPostagemMassa) = withContext(Dispatchers.IO) { controle.withLock {
        check(ModoTrabalho.ativo(c)) { ModoTrabalho.motivoBloqueio(c).orEmpty() }
        check(sessao(c)?.estado !in setOf("ATIVA", "PAUSADA")) { "Encerre o lote anterior antes de criar outro." }
        val agora = System.currentTimeMillis()
        prepararSessao(c, FabricaDb.obter(c), ids, cfg, agora)
        agendar(c, 10_000)
        FilaLocal.atualizarAlarme(c)
        ResumoAgenda.atualizar(c)
    } }
    internal suspend fun prepararSessao(c: Context, db: FabricaDb, ids: List<Long>, cfg: ConfigPostagemMassa,
                                       agora: Long): SessaoPostagemMassa {
        val criados = mutableListOf<Long>()
        return try {
            db.withTransaction {
                val fontes = ids.distinct().map { requireNotNull(db.dao().postagem(it)) }
                require(fontes.size * cfg.repeticoes <= 500) { "Este lote permite até 500 posts no total." }
                val expandidos = fontes.map { it.id }.toMutableList()
                for (numero in 2..cfg.repeticoes) for (fonte in fontes) {
                    val aprovada = fonte.estado in setOf(Estado.APROVADO.name, Estado.AGENDADO.name) && fonte.aprovadaEm != null
                    check(aprovada || LiberacaoLocal.semConferencia(cfg, fonte)) { "Confira o vídeo #${fonte.id} antes de repetir." }
                    val copia = PostsDerivados.copiar(c, db, fonte,
                        rotulo = "${fonte.rotuloVersao ?: "Vídeo ${fonte.id}"} · repetição $numero/${cfg.repeticoes}", aprovar = aprovada)
                    criados += copia.id; expandidos += copia.id
                }
                val s = SessaoPostagemMassa(maxOf(agora, (sessao(c)?.id ?: 0) + 1), expandidos, cfg, proximaEm = agora + 10_000)
                reservar(db, s.ids, s.id, agora, cfg)
                salvar(c, s)
                s
            }
        } catch (e: Exception) { criados.forEach { FotosBase.limpar(c, it) }; throw e }
    }

    suspend fun pausar(c: Context) = controle.withLock {
        val s = sessao(c) ?: return@withLock
        if (s.ativa) salvar(c, s.copy(estado = "PAUSADA", mensagem = "Lote pausado. A postagem já iniciada pode concluir.", atualizadoEm = System.currentTimeMillis()))
    }
    suspend fun retomar(c: Context) = controle.withLock {
        val s = sessao(c) ?: error("Nenhum lote salvo.")
        check(s.estado == "PAUSADA") { "Este lote não está pausado." }
        var atual = s.atualId
        if (atual != null) {
            val item = FabricaDb.obter(c).dao().postagem(atual)
            if (item?.estado == Estado.APROVADO.name && (item.aprovadaEm ?: 0) > s.atualizadoEm) atual = null
            else check(item?.estado in setOf(Estado.EXECUTANDO.name, Estado.PUBLICADO.name)) {
                "Confira o vídeo atual antes de retomar. Aprove-o novamente ou confirme o resultado na Shopee."
            }
        }
        salvar(c, s.copy(estado = "ATIVA", atualId = atual, mensagem = "Lote retomado.", atualizadoEm = System.currentTimeMillis()))
        agendar(c, 0)
    }
    suspend fun encerrar(c: Context) = controle.withLock {
        val s = sessao(c) ?: return@withLock
        salvar(c, s.copy(estado = "ENCERRADA", mensagem = "Lote encerrado. Vídeos preservados; a postagem já iniciada pode concluir.", atualizadoEm = System.currentTimeMillis()))
        FabricaDb.obter(c).dao().liberarLote(s.id, System.currentTimeMillis())
        FilaLocal.distribuir(c)
    }
    internal fun encerrado(c: Context, id: Long) = sessao(c)?.let { it.id != id || it.estado in setOf("ENCERRADA", "CONCLUIDA") } ?: true
    private fun agendar(c: Context, atraso: Long) {
        val req = OneTimeWorkRequestBuilder<PostagemEmMassaWorker>()
            .setInitialDelay(atraso.coerceAtLeast(0), TimeUnit.MILLISECONDS).build()
        WorkManager.getInstance(c).enqueueUniqueWork(TRABALHO, ExistingWorkPolicy.APPEND_OR_REPLACE, req)
    }
    suspend fun garantirAgendado(c: Context) = withContext(Dispatchers.IO) {
        if (sessao(c)?.ativa != true) return@withContext
        val wm = WorkManager.getInstance(c)
        if (wm.getWorkInfosForUniqueWork(TRABALHO).get().none { !it.state.isFinished }) agendar(c, 0)
    }
    suspend fun passo(
        c: Context,
        banco: FabricaDb = FabricaDb.obter(c),
        agora: Long = System.currentTimeMillis(),
        publicar: suspend (Long, Long, Long) -> Publicacao.Resultado = { id, quando, lote -> Publicacao.executar(c, id, quando, loteId = lote) },
        agendarProximo: (Long) -> Unit = { agendar(c, it) },
        online: () -> Boolean = { Conectividade.online(c) },
        modoAtivo: () -> Boolean = { ModoTrabalho.ativo(c) },
        ocupado: () -> Boolean = { ShopeeAutoPosterService.instancia?.estaOcupado() == true },
    ) = controle.withLock {
        var s = sessao(c)?.takeIf { it.ativa } ?: return@withLock
        val dao = banco.dao()
        fun pausar(motivo: String) { salvar(c, s.copy(estado = "PAUSADA", mensagem = motivo, atualizadoEm = agora)) }
        if (s.atualId != null) {
            val atual = dao.postagem(requireNotNull(s.atualId))
            when (atual?.estado) {
                Estado.PUBLICADO.name -> {
                    val proxima = (atual.publicadaEm ?: agora) + PlanoPostagemMassa.intervaloMs(s.config, s.id, s.indice)
                    s = s.copy(indice = s.indice + 1, atualId = null, proximaEm = proxima,
                        mensagem = "Postagem concluída. Aguardando o intervalo escolhido.", atualizadoEm = agora)
                    salvar(c, s)
                }
                Estado.EXECUTANDO.name -> { agendarProximo(10_000); return@withLock }
                else -> { pausar("Confira o resultado do vídeo #${s.atualId} antes de continuar. Nenhum envio será repetido automaticamente."); return@withLock }
            }
        }
        if (s.indice >= s.ids.size) {
            salvar(c, s.copy(estado = "CONCLUIDA", mensagem = "Lote concluído.", atualizadoEm = agora))
            dao.liberarLote(s.id, agora)
            FilaLocal.atualizarAlarme(c)
            return@withLock
        }
        if (agora < s.proximaEm) { agendarProximo(s.proximaEm - agora); return@withLock }
        val id = s.ids[s.indice]
        val item = dao.postagem(id)
        if (item?.estado in setOf(Estado.CANCELADO.name, Estado.DESCARTADO.name, Estado.PUBLICADO.name)) {
            salvar(c, s.copy(indice = s.indice + 1, mensagem = "Vídeo #$id já finalizado ou removido; seguindo o lote.", atualizadoEm = agora))
            agendarProximo(0); return@withLock
        }
        if (item == null || item.lotePublicacaoId != s.id || item.estado !in setOf(Estado.APROVADO.name, Estado.AGENDADO.name) || item.aprovadaEm == null) {
            pausar("Vídeo #$id precisa de conferência e aprovação. Lote preservado."); return@withLock
        }
        if (item.aprovacaoLocalAutomatica && !LiberacaoLocal.semConferencia(s.config, item)) {
            pausar("A montagem local #$id foi alterada após a validação. Revalide ou confira antes de continuar.")
            return@withLock
        }
        if (s.config.repeticoes > 1) {
            val ultima = item.videoSha256?.let { dao.ultimaPublicacaoVideo(it) }
            val liberadaEm = ultima?.plus(s.config.intervaloRepeticaoSeg * 1000L)
            if (liberadaEm != null && agora < liberadaEm) {
                salvar(c, s.copy(proximaEm = liberadaEm, mensagem = "Aguardando o intervalo escolhido para repetir este vídeo.", atualizadoEm = agora))
                agendarProximo(liberadaEm - agora)
                return@withLock
            }
        }
        if (dao.preparacoesManuaisPendentes() > 0) { pausar("Há uma postagem aguardando revisão manual. Conclua a revisão antes de retomar o lote."); return@withLock }
        if (!online()) { pausar("Sem internet. Retome o lote quando a conexão voltar."); return@withLock }
        if (!modoAtivo()) { pausar(ModoTrabalho.motivoBloqueio(c).orEmpty()); return@withLock }
        if (ocupado()) { agendarProximo(10_000); return@withLock }
        // Intenção persistida antes da macro. Uma queda após este ponto exige observar o resultado.
        s = s.copy(atualId = id, mensagem = "Postando vídeo #$id (${s.indice + 1}/${s.ids.size})…", atualizadoEm = agora)
        salvar(c, s)
        when (publicar(id, agora, s.id)) {
            Publicacao.Resultado.EXECUTADA -> agendarProximo(10_000)
            Publicacao.Resultado.SEM_MACRO, Publicacao.Resultado.SEM_INTERNET -> {
                salvar(c, s.copy(atualId = null, estado = "PAUSADA", mensagem = "Conexão ou acessibilidade indisponível. Retome quando estiver pronto.", atualizadoEm = agora))
            }
            Publicacao.Resultado.FALHOU -> pausar("A postagem #$id não foi concluída. Confira o item antes de retomar o lote.")
        }
    }
}

class PostagemEmMassaWorker(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result {
        return try { PostagemEmMassa.passo(applicationContext); Result.success() }
        catch (e: kotlinx.coroutines.CancellationException) { throw e }
        catch (e: Exception) {
            FabricaLog.w("PostagemEmMassa", "Lote preservado: ${e.message}")
            PostagemEmMassa.pausar(applicationContext)
            Result.failure()
        }
    }
}
