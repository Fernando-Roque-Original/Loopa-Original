package br.fabricaafiliados.autonomo

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*

/** Uma sessão explícita, em primeiro plano, com monitor independente dos limites. */
class FarmacaoService : Service() {
    private val escopo = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var trabalho: Job? = null
    private var monitor: Job? = null
    private var energia: PowerManager.WakeLock? = null
    private var sessaoId: Long = 0
    private val poolLock = Any()
    private val poolAtual = mutableListOf<CandidatoFarmacao>()

    internal fun tamanhoPoolAtual(): Int = synchronized(poolLock) { poolAtual.size }

    internal suspend fun drenarListaSeparadaParaPreparo(s: SessaoFarmacao): Int {
        val snapshot = synchronized(poolLock) {
            if (poolAtual.isEmpty()) emptyList()
            else poolAtual.toList().also { poolAtual.clear() }
        }
        if (snapshot.isEmpty()) return 0
        val db = FabricaDb.obter(this)
        val salvos = db.salvarSeparadosFarmacaoParaPreparo(
            sessao = s.id,
            candidatos = snapshot,
            cfg = s.config,
            agora = System.currentTimeMillis(),
            modoNoturno = s.fimNoturno != null,
        )
        FabricaLog.i("Farmacao", "Lista separada transferida para fila de preparo: $salvos produto(s) de ${snapshot.size} candidato(s).")
        return salvos
    }

    override fun onCreate() {
        super.onCreate()
        instancia = this
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CANAL, "Farmação", NotificationManager.IMPORTANCE_LOW))
        startForeground(CODIGO, notificacao("Preparando sessão…"))
        energia = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "$packageName:farmacao")
            .apply { acquire(60 * 60_000L) }
    }
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action in setOf(PAUSAR, ENCERRAR)) {
            escopo.launch {
                ModoFarmacao.suspender(this@FarmacaoService, if (intent?.action == PAUSAR) "PAUSADA" else "ENCERRADA",
                    if (intent?.action == PAUSAR) "Pausada pelo operador. Produtos e pedidos em andamento preservados." else "Sessão encerrada pelo operador. Produtos preservados nas filas das lojas.")
                trabalho?.cancelAndJoin()
                stopSelf()
            }
            return START_NOT_STICKY
        }
        if (trabalho?.isActive == true) return START_NOT_STICKY
        val s = ModoFarmacao.sessao(this)
        if (s?.ativa != true) { stopSelf(); return START_NOT_STICKY }
        sessaoId = s.id
        synchronized(poolLock) { poolAtual.clear() }
        trabalho = escopo.launch {
            try { executar() }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                ModoFarmacao.suspender(this@FarmacaoService, "PAUSADA", e.message ?: "Falha na sessão. Revise e retome quando desejar.")
            } finally {
                withContext(NonCancellable) {
                    if (ModoFarmacao.sessao(this@FarmacaoService)?.takeIf { it.id == sessaoId }?.ativa == true)
                        ModoFarmacao.suspender(this@FarmacaoService, "PAUSADA", "Sessão interrompida; produtos e pedidos preservados.")
                }
                stopSelf()
            }
        }
        monitor = escopo.launch {
            while (isActive && ModoFarmacao.ativa(this@FarmacaoService)) {
                delay(1_000)
                val atual = ModoFarmacao.sessao(this@FarmacaoService) ?: break
                if (atual.id != sessaoId) break
                val motivo = ModoFarmacao.limiteNoturno(this@FarmacaoService, atual) ?: atual.config.limiteDeExecucao(ModoFarmacao.bateria(this@FarmacaoService), atual.decorrido())
                if (motivo != null) {
                    ModoFarmacao.suspender(this@FarmacaoService, "LIMITE", motivo)
                    trabalho?.cancelAndJoin()
                    break
                }
                if (energia?.isHeld == false) energia?.acquire(60 * 60_000L)
            }
            if (trabalho?.isActive != true) stopSelf()
        }
        return START_NOT_STICKY
    }

    private suspend fun executar() {
        val c = this@FarmacaoService
        val db = FabricaDb.obter(c); val dao = db.dao()
        var vazias = 0; var falhas = 0
        while (currentCoroutineContext().isActive) {
            val s = ModoFarmacao.sessao(c)?.takeIf { it.id == sessaoId && it.ativa } ?: return
            ModoFarmacao.verificar(c, sessaoId)
            val itens = dao.itensFarmacao(sessaoId)
            val contagem = itens.groupingBy { it.farmacaoTipo.orEmpty() }.eachCount()
            if (s.config.gerarVideos && itens.any { it.farmacaoPausada }) {
                if (!ModoFarmacao.liberarSessao(c, sessaoId)) { informar("Aguardando a produção atual para retomar esta sessão…"); delay(3_000); continue }
            }
            val emProducao = dao.itensFarmacao(sessaoId).any {
                !it.farmacaoPausada && it.estado in setOf(Estado.PENDENTE.name, Estado.PREPARANDO.name,
                    Estado.AGUARDANDO_FLOW.name, Estado.MONTANDO_FLOW.name, Estado.IMPORTANDO_VIDEO.name)
            }
            if (s.config.gerarVideos && emProducao) {
                informar("Produzindo o vídeo selecionado. ${itens.size} produto(s) separados nesta sessão.")
                FilaLocal.avancar(c)
                delay(3_000); continue
            }
            if (s.config.quantidadeAtingida(contagem)) {
                ModoFarmacao.suspender(c, "CONCLUIDA", "Quantidade escolhida atingida. Confira os produtos e vídeos nas filas das lojas e de postagem.")
                return
            }
            try {
                val escolhido: CandidatoFarmacao?
                if (s.fonteApi) {
                    val precisaBuscar = synchronized(poolLock) { poolAtual.none { s.config.aceita(it.tipo, contagem) } }
                    if (precisaBuscar) {
                        synchronized(poolLock) { poolAtual.clear() }
                        informar("Consultando comissão, demanda e complexidade visual · página ${s.pagina}…")
                        val conhecidos = dao.todosProdutos().mapNotNull { p -> LinkShopee.identidade(p)?.let { "${it.first}:${it.second}" } }.toSet()
                        val encontrados = CatalogoFarmacao.buscar(requireNotNull(ConfigShopeeApi.cliente(c)), s.config, contagem,
                            conhecidos, s.pagina, ConfigShopeeApi.piso(c), System.currentTimeMillis()) { ModoFarmacao.verificar(c, sessaoId) }
                        synchronized(poolLock) { poolAtual.addAll(encontrados) }
                        ModoFarmacao.atualizar(c, sessaoId, "Catálogo classificado: ${encontrados.size} candidatos elegíveis.", s.pagina + 1)
                        PopupFarmacaoOverlay.atualizar(c)
                        if (encontrados.isEmpty()) {
                            vazias++
                            if (vazias >= 3) {
                                ModoFarmacao.suspender(c, "CONCLUIDA", "Três páginas sem novos produtos elegíveis. Sessão concluída com ${itens.size} produto(s); confira as quantidades por tipo.")
                                return
                            }
                            delay(3_000); continue
                        }
                    }
                    val subcategorias = dao.produtosFarmacao(sessaoId)
                        .groupingBy { InteligenciaOfertasShopee.subcategoria(it.titulo) }.eachCount()
                    val produtosPool = synchronized(poolLock) { poolAtual.map { it.produto } }
                    val candidato = RankingFarmacao.ordenar(produtosPool, s.config, contagem, subcategorias).firstOrNull()
                    escolhido = candidato?.let {
                        informar("Confirmando se o produto continua elegível antes de colocá-lo na fila…")
                        CatalogoFarmacao.revalidar(requireNotNull(ConfigShopeeApi.cliente(c)), it, s.config, contagem,
                            ConfigShopeeApi.piso(c), System.currentTimeMillis(), subcategorias) { ModoFarmacao.verificar(c, sessaoId) }
                    }
                    // Falha de rede mantém o candidato para retry; oferta recusada sai do pool.
                    if (candidato != null) synchronized(poolLock) {
                        poolAtual.removeAll {
                            it.produto.lojaId == candidato.produto.lojaId && it.produto.itemId == candidato.produto.itemId
                        }
                    }
                    falhas = 0
                    if (candidato != null && escolhido == null) {
                        informar("Oferta mudou ou deixou de cumprir os filtros. Buscando outro candidato…")
                    }
                } else {
                    if (dao.producoesAtivas() > 0 || dao.proximaProducao() != null) {
                        informar("Aguardando a produção atual para buscar pela interface da Shopee…"); delay(3_000); continue
                    }
                    val svc = ShopeeAutoPosterService.instancia
                    if (svc == null || !svc.prontoParaMacros()) error("Acessibilidade indisponível. Reative o Modo Trabalho e retome a sessão.")
                    if (svc.estaOcupado()) { informar("Aguardando o celular ficar livre para buscar na Shopee…"); delay(3_000); continue }
                    informar("Buscando nas listas de Tendências e Mais Vendidos da Shopee…")
                    val encontrado = svc.buscarFarmacao(sessaoId, { ModoFarmacao.verificar(c, sessaoId) }) {
                        s.config.aceita(TipoFarmacao.de(it), contagem) &&
                            (s.config.palavraChave.isBlank() || InteligenciaOfertasShopee.normalizar(it.titulo)
                                .contains(InteligenciaOfertasShopee.normalizar(s.config.palavraChave)))
                    }
                    escolhido = encontrado?.produto?.let { produto ->
                        CandidatoFarmacao(produto, TipoFarmacao.de(produto), InteligenciaOfertasShopee.pontuarProduto(produto).score,
                            "Selecionado em Tendências/Mais Vendidos pela interface da Shopee.")
                    }
                    if (escolhido == null && ++vazias >= 3) {
                        ModoFarmacao.suspender(c, "CONCLUIDA", "Três buscas sem novos produtos dos tipos escolhidos. Sessão concluída com os produtos encontrados.")
                        return
                    }
                }
                if (escolhido == null) { delay(3_000); continue }
                ModoFarmacao.verificar(c, sessaoId)
                val item = db.receberFarmacao(sessaoId, escolhido, s.config, System.currentTimeMillis(), modoNoturno = s.fimNoturno != null) { ModoFarmacao.verificar(c, sessaoId) }
                if (item != null) {
                    vazias = 0; falhas = 0
                    informar("${escolhido.tipo.rotulo}: produto #${item.id} separado · ${escolhido.score.toInt()} pontos.")
                    if (s.config.gerarVideos) FilaLocal.avancar(c)
                }
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                val atual = ModoFarmacao.sessao(c)
                atual?.config?.limiteDeExecucao(ModoFarmacao.bateria(c), atual.decorrido())?.let { motivo ->
                    ModoFarmacao.suspender(c, "LIMITE", motivo); return
                }
                if (++falhas >= 3 || (e is ErroShopeeApi && !e.transitorio)) throw e
                informar("Busca indisponível (${e.message?.take(120)}). Nova tentativa em 15 segundos ($falhas/3).")
                delay(15_000)
            }
            delay(1_000)
        }
    }
    private suspend fun informar(texto: String) {
        ModoFarmacao.atualizar(this, sessaoId, texto)
        atualizarNotificacao(texto)
        PopupFarmacaoOverlay.atualizar(this)
    }
    internal fun atualizarNotificacao(texto: String) { getSystemService(NotificationManager::class.java).notify(CODIGO, notificacao(texto)) }
    private fun notificacao(texto: String): android.app.Notification {
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val abrir = PendingIntent.getActivity(this, CODIGO, Intent(this, FarmacaoActivity::class.java), flags)
        fun acao(qual: String, codigo: Int) = PendingIntent.getService(this, codigo, Intent(this, FarmacaoService::class.java).setAction(qual), flags)
        return NotificationCompat.Builder(this, CANAL).setSmallIcon(android.R.drawable.ic_menu_search)
            .setContentTitle("Farmação").setContentText(texto).setStyle(NotificationCompat.BigTextStyle().bigText(texto))
            .setOnlyAlertOnce(true).setOngoing(ModoFarmacao.ativa(this)).setContentIntent(abrir)
            .addAction(0, "Pausar", acao(PAUSAR, CODIGO + 1)).addAction(0, "Encerrar", acao(ENCERRAR, CODIGO + 2)).build()
    }
    override fun onDestroy() {
        monitor?.cancel(); trabalho?.cancel(); escopo.cancel()
        energia?.let { if (it.isHeld) it.release() }; energia = null
        synchronized(poolLock) { poolAtual.clear() }
        if (instancia === this) instancia = null
        PopupFarmacaoOverlay.atualizar(this)
        super.onDestroy()
    }
    companion object {
        private const val CANAL = "fabrica_farmacao"
        private const val CODIGO = 8180
        const val PAUSAR = "br.fabricaafiliados.autonomo.FARMACAO_PAUSAR"
        const val ENCERRAR = "br.fabricaafiliados.autonomo.FARMACAO_ENCERRAR"
        @Volatile internal var instancia: FarmacaoService? = null
            private set
    }
}
