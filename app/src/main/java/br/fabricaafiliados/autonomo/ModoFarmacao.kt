package br.fabricaafiliados.autonomo

import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.room.withTransaction
import androidx.work.WorkManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

internal data class SessaoFarmacao(
    val id: Long, val config: ConfigFarmacao, val estado: String, val fonteApi: Boolean,
    val iniciadoEm: Long, val acumuladoMs: Long = 0, val rodandoDesde: Long = 0,
    val pagina: Int = 1, val mensagem: String = "",
    val fimNoturno: Long? = null,
) {
    val ativa get() = estado == "ATIVA"
    fun decorrido(agora: Long = SystemClock.elapsedRealtime()): Long = acumuladoMs +
        if (ativa && rodandoDesde > 0) (agora - rodandoDesde).coerceAtLeast(0) else 0
    fun json(): String = JSONObject().put("id", id).put("config", JSONObject(config.json()))
        .put("estado", estado).put("fonteApi", fonteApi).put("iniciadoEm", iniciadoEm)
        .put("acumuladoMs", acumuladoMs).put("rodandoDesde", rodandoDesde).put("pagina", pagina)
        .put("mensagem", mensagem).put("fimNoturno", fimNoturno).toString()
    companion object {
        fun de(texto: String): SessaoFarmacao = JSONObject(texto).let {
            SessaoFarmacao(it.getLong("id"), ConfigFarmacao.de(it.getJSONObject("config").toString()),
                it.getString("estado"), it.getBoolean("fonteApi"), it.getLong("iniciadoEm"),
                it.optLong("acumuladoMs"), it.optLong("rodandoDesde"), it.optInt("pagina", 1), it.optString("mensagem"),
                if (it.has("fimNoturno") && !it.isNull("fimNoturno")) it.getLong("fimNoturno") else null)
        }
    }
}

internal object ModoFarmacao {
    private val controle = Mutex()
    private fun prefs(c: Context) = c.getSharedPreferences("modo_farmacao", Context.MODE_PRIVATE)
    fun sessao(c: Context): SessaoFarmacao? = prefs(c).getString("sessao", null)?.let { SessaoFarmacao.de(it) }
    fun configuracao(c: Context): ConfigFarmacao = prefs(c).getString("config", null)?.let(ConfigFarmacao::de) ?: ConfigFarmacao()
    fun ativa(c: Context) = sessao(c)?.ativa == true
    private fun salvar(c: Context, s: SessaoFarmacao) {
        check(prefs(c).edit().putString("sessao", s.json()).putString("config", s.config.json()).commit()) { "Não foi possível salvar a sessão de Farmação." }
    }
    fun bateria(c: Context): Int? = c.getSystemService(BatteryManager::class.java)
        .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY).takeIf { it in 0..100 }

    suspend fun iniciar(c: Context, cfg: ConfigFarmacao, retomar: Boolean = false, fimNoturno: Long? = null) = controle.withLock {
        cfg.validar()
        check(!ativa(c)) { "Uma sessão de Farmação já está em andamento." }
        val api = if (retomar) requireNotNull(sessao(c)).fonteApi else ConfigShopeeApi.ativa(c)
        if (api) check(ConfigShopeeApi.ativa(c)) { "Reative a conexão com a API Shopee para retomar esta sessão." }
        if (!api || cfg.gerarVideos) check(ModoTrabalho.ativo(c)) { ModoTrabalho.motivoBloqueio(c).orEmpty() }
        cfg.limiteDeExecucao(bateria(c), 0)?.let { error(it) }
        val anterior = sessao(c)
        val s = if (retomar) {
            check(anterior != null && anterior.estado !in setOf("CONCLUIDA", "ENCERRADA")) { "Esta sessão foi encerrada. Inicie uma nova sessão." }
            anterior.copy(config = cfg, estado = "ATIVA", rodandoDesde = SystemClock.elapsedRealtime(), mensagem = "Retomando sessão…")
        } else SessaoFarmacao(System.currentTimeMillis(), cfg, "ATIVA", api, System.currentTimeMillis(),
            rodandoDesde = SystemClock.elapsedRealtime(), mensagem = "Preparando a busca…", fimNoturno = fimNoturno)
        cfg.limiteDeExecucao(bateria(c), s.acumuladoMs)?.let { error("$it Aumente a duração para retomar ou inicie uma nova sessão.") }
        limiteNoturno(c, s)?.let { error(it) }
        salvar(c, s)
        try {
            ContextCompat.startForegroundService(c, Intent(c, FarmacaoService::class.java))
            if (fimNoturno == null) PopupFarmacaoOverlay.mostrar(c)
            PopupFarmacaoOverlay.atualizar(c)
        } catch (e: Exception) {
            salvar(c, s.copy(estado = "PAUSADA", rodandoDesde = 0, mensagem = "Abra o app para iniciar a sessão."))
            PopupFarmacaoOverlay.atualizar(c)
            throw e
        }
    }

    suspend fun atualizar(c: Context, id: Long, mensagem: String, pagina: Int? = null) = controle.withLock {
        val s = sessao(c) ?: return@withLock
        if (s.id == id && s.ativa) salvar(c, s.copy(mensagem = mensagem, pagina = pagina ?: s.pagina))
    }

    /**
     * Suspende a sessão ativa e envia os produtos já separados na lista da Farmação
     * (pool restante + pendentes ainda não iniciados) para a fila de espera prontos
     * para o operador preparar depois. Retorna quantos produtos foram liberados/salvos.
     */
    suspend fun suspender(c: Context, estado: String, motivo: String): Int = withContext(NonCancellable) { controle.withLock {
        val s = sessao(c) ?: return@withLock 0
        if (!s.ativa) return@withLock 0
        val agora = System.currentTimeMillis()
        // Persiste o fim antes de cancelar: buscas atrasadas não podem inserir produtos.
        salvar(c, s.copy(estado = estado, acumuladoMs = s.decorrido(), rodandoDesde = 0, mensagem = motivo))
        val salvosDoPool = runCatching {
            FarmacaoService.instancia?.drenarListaSeparadaParaPreparo(s) ?: 0
        }.getOrDefault(0)
        val dao = FabricaDb.obter(c).dao()
        // Itens que ainda nem começaram a gerar vão para AGUARDANDO_INICIO liberados para preparo manual;
        // itens já no meio da produção (PREPARANDO/AGUARDANDO_FLOW/MONTANDO_FLOW) preservam seu pedido/clipes.
        val liberadosDaFila = dao.liberarPendentesFarmacaoParaEspera(s.id, agora)
        dao.pausarFarmacao(s.id, agora)
        val ids = dao.itensFarmacao(s.id).filter { it.farmacaoPausada }.map { it.id }
        val wm = WorkManager.getInstance(c)
        for (id in ids) {
            for (nome in listOf("producao-$id", "montagem-flow-$id", "importar-video-$id", "remontar-voz-$id"))
                withContext(Dispatchers.IO) { wm.cancelUniqueWork(nome).result.get() }
        }
        withContext(Dispatchers.Main.immediate) {
            val svc = ShopeeAutoPosterService.instancia
            svc?.cancelarBuscaFarmacao()
            for (id in ids) svc?.cancelarFlow(id)
        }
        val totalPreparo = salvosDoPool + liberadosDaFila
        val resumoFinal = if (totalPreparo > 0) {
            "$motivo ($totalPreparo produto(s) separado(s) enviado(s) para preparar na fila.)"
        } else motivo
        salvar(c, s.copy(estado = estado, acumuladoMs = s.decorrido(), rodandoDesde = 0, mensagem = resumoFinal))
        FarmacaoService.instancia?.atualizarNotificacao(resumoFinal)
        PopupFarmacaoOverlay.atualizar(c)
        totalPreparo
    } }

    fun podeProduzir(c: Context, item: PostagemAgendada): Boolean {
        if (item.farmacaoPausada) return false
        if (item.farmacaoSessao == null || item.farmacaoManual || item.estado == Estado.AGUARDANDO_INICIO.name) return true
        val s = sessao(c) ?: return false
        return limiteNoturno(c, s) == null && s.id == item.farmacaoSessao && s.ativa && s.config.gerarVideos && FarmacaoService.instancia != null &&
            s.config.limiteDeExecucao(bateria(c), s.decorrido()) == null
    }

    /** Retomada só libera a produção anterior quando o executor estiver livre. */
    suspend fun liberarSessao(c: Context, id: Long): Boolean = FabricaDb.obter(c).withTransaction {
        val dao = FabricaDb.obter(c).dao()
        if (dao.producoesAtivas() > 0) return@withTransaction false
        val s = sessao(c)
        if (s?.id != id || !s.ativa) return@withTransaction false
        dao.retomarFarmacao(id, System.currentTimeMillis())
        true
    }

    suspend fun liberarItem(c: Context, id: Long): Boolean = withContext(Dispatchers.IO) {
        check(ModoTrabalho.ativo(c)) { ModoTrabalho.motivoBloqueio(c).orEmpty() }
        val db = FabricaDb.obter(c)
        val liberado = db.withTransaction {
            val item = db.dao().postagem(id) ?: return@withTransaction false
            if (item.farmacaoSessao == sessao(c)?.takeIf { it.ativa }?.id) return@withTransaction false
            if (db.dao().producoesAtivas() > 0) return@withTransaction false
            db.dao().liberarItemFarmacao(id, System.currentTimeMillis()) == 1
        }
        if (liberado) FilaLocal.avancar(c)
        liberado
    }

    fun verificar(c: Context, id: Long) {
        val s = sessao(c)
        check(s?.id == id && s.ativa) { "Sessão de Farmação interrompida." }
        limiteNoturno(c, s)?.let { error(it) }
        s.config.limiteDeExecucao(bateria(c), s.decorrido())?.let { error(it) }
        if (s.fonteApi) check(ConfigShopeeApi.ativa(c)) { "A API Shopee foi desligada. Sessão preservada." }
    }

    fun limiteNoturno(c: Context, s: SessaoFarmacao, agora: Long = System.currentTimeMillis()): String? {
        val fim = s.fimNoturno ?: return null
        val cfg = ModoNoturno.config(c)
        return if (!cfg.ativo || !cfg.usarFarmacao || agora >= fim) "Janela da Farmação noturna encerrada. Produtos e pedidos preservados." else null
    }

    suspend fun recuperarInterrompida(c: Context) {
        if (ativa(c) && FarmacaoService.instancia == null) {
            withContext(NonCancellable) { suspender(c, "PAUSADA", "O app foi interrompido. Revise os limites e toque em Retomar sessão.") }
        }
        // Sessões encerradas por versões antigas podiam deixar itens não pausados,
        // que ocupavam o executor embora podeProduzir os recusasse para sempre.
        FabricaDb.obter(c).dao().pausarFarmacaoOrfa(sessao(c)?.takeIf { it.ativa }?.id, System.currentTimeMillis())
    }

    suspend fun resumo(c: Context): String {
        val s = sessao(c) ?: return "Nenhuma sessão iniciada. Escolha a operação e os limites abaixo."
        val itens = FabricaDb.obter(c).dao().itensFarmacao(s.id)
        val prontos = itens.count { !it.videoUri.isNullOrBlank() && !AgrupamentoFila.emProducao(it) }
        val tipos = itens.groupingBy { it.farmacaoTipo }.eachCount().map { (tipo, qtd) ->
            "${TipoFarmacao.entries.firstOrNull { it.name == tipo }?.rotulo ?: "Outros"}: $qtd"
        }.joinToString(" · ")
        return "${s.estado} · ${if (s.fonteApi) "API Shopee" else "Interface da Shopee"}\n" +
            "${itens.size} produtos separados · $prontos vídeos concluídos · ${s.decorrido() / 60_000} min de trabalho\n" +
            s.mensagem + if (tipos.isBlank()) "" else "\n$tipos"
    }
}
