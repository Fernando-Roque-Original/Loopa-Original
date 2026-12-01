package br.fabricaafiliados.autonomo

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal object ModoNoturno {
    const val ACAO = "br.fabricaafiliados.autonomo.NOITE"
    const val CANAL = "fabrica_noturno"
    private const val CODIGO = 8170
    private val inicioFarmacao = Mutex()
    fun config(c: Context): AgendaNoturna.Config {
        val p = c.getSharedPreferences("modo_noturno", Context.MODE_PRIVATE)
        return AgendaNoturna.Config(p.getBoolean("ativo", false), p.getInt("inicio", 60), p.getInt("fim", 480), p.getString("metodo", "padrao") ?: "padrao", p.getBoolean("usarFarmacao", false))
    }
    suspend fun salvar(c: Context, cfg: AgendaNoturna.Config) {
        check(c.getSharedPreferences("modo_noturno", Context.MODE_PRIVATE).edit().putBoolean("ativo", cfg.ativo)
            .putInt("inicio", cfg.inicioMin).putInt("fim", cfg.fimMin).putString("metodo", cfg.metodo).putBoolean("usarFarmacao", cfg.usarFarmacao).commit())
        if (!cfg.ativo || cfg.usarFarmacao) androidx.work.WorkManager.getInstance(c).cancelAllWorkByTag("garimpo-shopee-api")
        if (!cfg.ativo || cfg.usarFarmacao) withContext(Dispatchers.Main.immediate) { ShopeeAutoPosterService.instancia?.cancelarBuscaNoturna() }
        val s = ModoFarmacao.sessao(c)
        if (s?.ativa == true && s.fimNoturno != null && (ModoFarmacao.limiteNoturno(c, s) != null ||
            AgendaNoturna.janelaAtual(System.currentTimeMillis(), fuso(c), cfg)?.fim != s.fimNoturno)) {
            ModoFarmacao.suspender(c, "ENCERRADA", "Configuração noturna alterada. Produtos e pedidos preservados.")
            FarmacaoService.instancia?.stopSelf()
        }
        agendar(c)
    }
    fun configFarmacao(c: Context): ConfigFarmacao = c.getSharedPreferences("modo_noturno", Context.MODE_PRIVATE)
        .getString("farmacao", null)?.let(ConfigFarmacao::de) ?: ConfigFarmacao(gerarVideos = true)
    fun salvarFarmacao(c: Context, cfg: ConfigFarmacao) {
        cfg.validar()
        check(c.getSharedPreferences("modo_noturno", Context.MODE_PRIVATE).edit().putString("farmacao", cfg.json()).commit())
    }
    private suspend fun iniciarFarmacao(c: Context, slot: Long) = inicioFarmacao.withLock {
        val janela = AgendaNoturna.janelaAtual(System.currentTimeMillis(), fuso(c), config(c)) ?: return@withLock
        val prefs = c.getSharedPreferences("modo_noturno", Context.MODE_PRIVATE)
        if (prefs.getLong("farmacaoJanela", 0) == janela.inicio) {
            concluir(c, slot, "FARMACAO_JA_INICIADA", "A Farmação desta janela já foi iniciada. Limites e pausas não são reiniciados a cada meia hora.")
            return@withLock
        }
        try {
            check(prefs.edit().putLong("farmacaoJanela", janela.inicio).commit())
            ModoFarmacao.iniciar(c, configFarmacao(c), fimNoturno = janela.fim)
            concluir(c, slot, "FARMACAO_INICIADA", "Farmação noturna iniciada com os limites escolhidos. Acompanha a sessão pela tela Farmação.")
        } catch (e: Exception) {
            if (ModoFarmacao.sessao(c)?.fimNoturno != janela.fim) prefs.edit().remove("farmacaoJanela").commit()
            concluir(c, slot, "ERRO", e.message ?: "Não foi possível iniciar a Farmação noturna.")
        }
    }
    suspend fun fuso(c: Context) = ZoneId.of(FabricaDb.obter(c).dao().config()?.fuso ?: "America/Bahia")
    suspend fun agendar(c: Context) {
        val am = c.getSystemService(AlarmManager::class.java)
        val quando = AgendaNoturna.proximo(System.currentTimeMillis(), fuso(c), config(c))
        val pi = PendingIntent.getBroadcast(c, CODIGO, Intent(c, ModoNoturnoReceiver::class.java).setAction(ACAO)
            .putExtra("slot", quando ?: 0), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        am.cancel(pi)
        if (quando == null) return
        try {
            if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, quando, pi)
            else {
                am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, quando, pi)
                status(c, "Permita alarmes exatos para respeitar os horários do modo noturno.")
            }
        } catch (e: SecurityException) { status(c, "Confira a permissão de alarmes do modo noturno.") }
    }
    suspend fun disparar(c: Context, slot: Long) {
        agendar(c)
        val agora = System.currentTimeMillis()
        if (!AgendaNoturna.vigente(slot, agora, fuso(c), config(c))) return
        val dao = FabricaDb.obter(c).dao()
        if (dao.reservarCiclo(CicloNoturno(slot, evidencia = if (ConfigShopeeApi.ativa(c)) "api_catalogo" else null)) == -1L) return
        val cfg = dao.config()
        if (ModoFarmacao.ativa(c)) {
            concluir(c, slot, "OCUPADO", "Farmação em andamento; horário noturno pulado.")
            return
        }
        val ocupado = dao.producoesAtivas() > 0 || dao.proximaProducao() != null
        if (cfg?.setupCompleto != true || ocupado) {
            concluir(c, slot, if (ocupado) "OCUPADO" else "ERRO", if (ocupado) "Produção anterior em andamento; horário pulado." else "Complete a configuração do aplicativo.")
            return
        }
        if (config(c).usarFarmacao) {
            iniciarFarmacao(c, slot)
            return
        }
        if (ConfigShopeeApi.ativa(c)) {
            GarimpoShopeeApi.enfileirar(c, slot)
            return
        }
        val iniciou = withContext(Dispatchers.Main.immediate) { ShopeeAutoPosterService.instancia?.iniciarBuscaNoturna(slot) == true }
        if (!iniciou) concluir(c, slot, "OCUPADO", "Acessibilidade indisponível ou celular ocupado; horário pulado.")
    }
    suspend fun concluir(c: Context, slot: Long, resultado: String, detalhe: String) {
        if (FabricaDb.obter(c).dao().concluirCiclo(slot, resultado, null, null, detalhe.take(350), System.currentTimeMillis()) == 1) status(c, detalhe)
    }
    suspend fun executar(svc: ShopeeAutoPosterService, slot: Long) {
        val cfg = config(svc)
        val fuso = fuso(svc)
        try {
            if (!AgendaNoturna.vigente(slot, System.currentTimeMillis(), fuso, config(svc))) {
                concluir(svc, slot, "INTERROMPIDO", "Modo desligado ou horário encerrado antes da busca.")
                return
            }
            val tela = DespertarAgenda.preparar(svc)
            if (!tela.pronta) { concluir(svc, slot, "BLOQUEADO", tela.motivo); return }
            withTimeout(6 * 60_000L) {
                val encontrado = GarimpoNoturno.buscar(svc, slot) {
                    check(AgendaNoturna.vigente(slot, System.currentTimeMillis(), fuso, config(svc))) { "Busca encerrada: modo desligado ou janela terminou." }
                }
                if (encontrado == null) concluir(svc, slot, "SEM_PRODUTO", "Nenhum produto novo com sinais suficientes foi encontrado neste horário.")
                else {
                    check(AgendaNoturna.vigente(slot, System.currentTimeMillis(), fuso, config(svc))) { "Busca encerrada antes de iniciar a produção." }
                    val item = FabricaDb.obter(svc).receberNoturno(slot, encontrado.produto, cfg.metodo, encontrado.evidencia, System.currentTimeMillis())
                    if (item == null) concluir(svc, slot, "SEM_PRODUTO", "Produto já recebido; nenhum vídeo duplicado foi criado.")
                    else {
                        status(svc, "Produto selecionado para preparar. O vídeo ficará aguardando sua conferência.")
                        FilaLocal.avancar(svc)
                    }
                }
            }
        } catch (e: TimeoutCancellationException) { concluir(svc, slot, "ERRO", "A busca excedeu seis minutos; nenhum novo pedido será iniciado neste horário.")
        } catch (e: CancellationException) {
            withContext(NonCancellable + Dispatchers.IO) { concluir(svc, slot, "INTERROMPIDO", "Busca noturna interrompida antes da produção.") }
            throw e
        } catch (e: Exception) { concluir(svc, slot, "ERRO", e.message ?: "Falha na busca noturna.") }
    }
    fun canal(c: Context) {
        c.getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CANAL, "Modo noturno — preparação", NotificationManager.IMPORTANCE_LOW))
    }
    fun status(c: Context, texto: String) {
        canal(c)
        val abrir = PendingIntent.getActivity(c, CODIGO, Intent(c, PainelActivity::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        c.getSystemService(NotificationManager::class.java).notify(CODIGO, NotificationCompat.Builder(c, CANAL)
            .setContentTitle("Modo noturno").setContentText(texto).setStyle(NotificationCompat.BigTextStyle().bigText(texto))
            .setOnlyAlertOnce(true).setSmallIcon(android.R.drawable.ic_menu_slideshow).setContentIntent(abrir).setAutoCancel(true).build())
    }
    suspend fun resumo(c: Context): String {
        val cfg = config(c); val fuso = fuso(c)
        val formato = DateTimeFormatter.ofPattern("dd/MM HH:mm")
        val proximo = AgendaNoturna.proximo(System.currentTimeMillis(), fuso, cfg)
        val ultima = FabricaDb.obter(c).dao().ultimoCicloNoturno()
        return listOfNotNull(
            if (cfg.usarFarmacao) "Farmação com limites próprios · uma sessão por janela noturna." else "Busca simples · um produto a cada 30 minutos.",
            if (cfg.ativo) "Próxima busca: ${formato.format(Instant.ofEpochMilli(requireNotNull(proximo)).atZone(fuso))} · ${fuso.id}" else "Desligado — nenhuma busca automática.",
            ultima?.let { "Último horário: ${formato.format(Instant.ofEpochMilli(it.slot).atZone(fuso))} · ${it.resultado}\n${it.detalhe.orEmpty()}" },
            ultima?.postagemId?.let { FabricaDb.obter(c).dao().postagem(it)?.let { p -> "Vídeo #${p.id}: ${p.estado}" } },
        ).joinToString("\n")
    }
}

class ModoNoturnoReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val fim = goAsync(); val c = context.applicationContext
        val energia = c.getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "${c.packageName}:busca-noturna")
        energia.acquire(10_000)
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (intent.action == ModoNoturno.ACAO) ModoNoturno.disparar(c, intent.getLongExtra("slot", 0))
                else ModoNoturno.agendar(c)
            } catch (e: Exception) { FabricaLog.w("ModoNoturno", "Falha ao reagendar busca: ${e.message}") }
            finally { if (energia.isHeld) energia.release(); fim.finish() }
        }
    }
}
