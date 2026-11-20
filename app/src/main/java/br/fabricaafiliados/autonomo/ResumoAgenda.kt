package br.fabricaafiliados.autonomo

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/**
 * Resumo permanente da agenda, visivel na gaveta e na tela de bloqueio.
 *
 * Mostra quantos videos estao planejados hoje e nos proximos dias, mais o
 * proximo horario. A atualizacao acontece em tres frentes, porque nenhuma
 * sozinha cobre o ciclo real:
 *
 * 1. Imediata, quando o estado da fila muda (aprovacao, producao, publicacao).
 * 2. Periodica, pelo WorkManager, para a virada do dia e ajustes de fuso.
 * 3. Sob demanda, quando o operador abre o painel.
 *
 * `setOngoing(true)` mantem a notificacao fixa. Ela nao aparece na tela de
 * bloqueio por acidente: o canal declara `VISIBILITY_PUBLIC`, que o Android 13
 * respeita, e o modo de bloqueio do proprio usuario ainda pode ocultar tudo.
 */
internal object ResumoAgenda {

    const val CH_RESUMO = "fabrica_resumo"

    /**
     * Id da notificacao permanente do resumo.
     *
     * Era 8300, que e exatamente o primeiro id do intervalo do
     * [ProducaoWorker] (`8300 + id % 900`, faixa 8300..9199). Com a postagem de
     * id multiplo de 900 em producao, o resumo e a notificacao de progresso
     * disputavam o mesmo id: um substituia o outro na gaveta. O resumo saiu da
     * faixa dos workers.
     */
    const val ID_NOTIFICACAO = 8100

    private const val TRABALHO = "resumo-agenda"

    private val DIA = DateTimeFormatter.ofPattern("dd/MM")
    private val HORA = DateTimeFormatter.ofPattern("HH:mm")

    fun canais(c: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val n = c.getSystemService(NotificationManager::class.java)
        n.createNotificationChannel(NotificationChannel(CH_RESUMO, "Resumo da agenda",
            NotificationManager.IMPORTANCE_LOW).apply {
            description = "Quantidade de vídeos planejados por dia."
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            setShowBadge(false)
        })
    }

    /** Le a fila e redesenha a notificacao. Seguro para chamar a qualquer momento. */
    suspend fun atualizar(c: Context) {
        canais(c)
        val dao = FabricaDb.obter(c).dao()
        val cfg = dao.config()
        val gerenciador = c.getSystemService(NotificationManager::class.java)

        // Sem setup concluido nao ha o que resumir; some com a notificacao.
        if (cfg?.setupCompleto != true) {
            gerenciador.cancel(ID_NOTIFICACAO)
            return
        }

        val fuso = runCatching { ZoneId.of(cfg.fuso) }.getOrDefault(ZoneId.systemDefault())
        val agora = Instant.now()
        val hoje = agora.atZone(fuso).toLocalDate()

        val contagens = (0L..6L).map { d ->
            val dia = hoje.plusDays(d)
            val inicio = dia.atStartOfDay(fuso).toInstant().toEpochMilli()
            val fim = dia.plusDays(1).atStartOfDay(fuso).toInstant().toEpochMilli()
            dia to dao.planejadosNoIntervalo(inicio, fim)
        }
        val restantesHoje = run {
            val inicio = hoje.atStartOfDay(fuso).toInstant().toEpochMilli()
            val fim = hoje.plusDays(1).atStartOfDay(fuso).toInstant().toEpochMilli()
            dao.pendentesNoIntervalo(inicio, fim, System.currentTimeMillis())
        }
        val proximo = dao.proximo()?.horario
        val aConferir = dao.contarParaConferir()
        val semHorario = dao.contarAprovadosSemHorario()

        val porDia = contagens.filter { it.second > 0 }
        val titulo = if (contagens.first().second == 0)
            "Nenhum vídeo planejado para hoje" else {
            val n = contagens.first().second
            "$n ${if (n == 1) "vídeo planejado" else "vídeos planejados"} hoje"
        }
        val linhas = buildList {
            if (porDia.isEmpty()) {
                add("Nada na agenda ainda. Aprove vídeos na conferência para distribuir os horários.")
            } else {
                add("Hoje (${hoje.format(DIA)}): ${contagens.first().second} · restantes $restantesHoje")
                val seguintes = porDia.drop(1)
                if (seguintes.isNotEmpty()) {
                    add(seguintes.joinToString(" · ") { (dia, n) -> "${dia.format(DIA)}: $n" })
                }
            }
            proximo?.let {
                add("Próximo: ${Instant.ofEpochMilli(it).atZone(fuso).format(DIA)} às " +
                    "${Instant.ofEpochMilli(it).atZone(fuso).format(HORA)}")
            }
            if (aConferir > 0) add("$aConferir aguardando sua conferência")
            if (semHorario > 0) add("$semHorario aprovado(s) sem horário livre")
        }

        val abrir = PendingIntent.getActivity(c, 2, Intent(c, PainelActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(c, CH_RESUMO)
            .setContentTitle(titulo)
            .setContentText(linhas.joinToString(" · "))
            .setStyle(NotificationCompat.BigTextStyle().bigText(linhas.joinToString("\n")))
            .setSmallIcon(android.R.drawable.ic_menu_agenda)
            .setContentIntent(abrir)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .build()
        gerenciador.notify(ID_NOTIFICACAO, n)
    }

    /** Reagenda a atualizacao periodica. Idempotente. */
    fun agendarPeriodica(c: Context) {
        val pedido = PeriodicWorkRequestBuilder<ResumoWorker>(30, TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().build())
            .build()
        WorkManager.getInstance(c).enqueueUniquePeriodicWork(TRABALHO,
            ExistingPeriodicWorkPolicy.UPDATE, pedido)
    }

    /** Atualizacao imediata, fora do ciclo periodico. */
    fun atualizarLogo(c: Context) {
        WorkManager.getInstance(c).enqueueUniqueWork("resumo-agora", ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<ResumoWorker>()
                .setConstraints(Constraints.Builder().build()).build())
    }

    fun cancelar(c: Context) {
        WorkManager.getInstance(c).cancelUniqueWork(TRABALHO)
        c.getSystemService(NotificationManager::class.java).cancel(ID_NOTIFICACAO)
    }
}

class ResumoWorker(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result {
        val c = applicationContext
        val bloqueado = c.getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked ||
            !c.getSystemService(android.os.PowerManager::class.java).isInteractive
        if (!bloqueado && FilaLocal.retomarAguardandoDesbloqueio(c) > 0) {
            FilaLocal.atualizarAlarme(c)
        }
        ResumoAgenda.atualizar(applicationContext)
        return Result.success()
    }
}
