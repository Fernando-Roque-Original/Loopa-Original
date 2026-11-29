package br.fabricaafiliados.autonomo

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat

/**
 * Mantém o serviço de acessibilidade em primeiro plano.
 *
 * Em MIUI/HyperOS o limpador de processos ("ProcessSceneCleaner") mata apps em
 * segundo plano mesmo com a acessibilidade ligada; o serviço morre junto e a
 * macro agendada é interrompida no meio ("Execução interrompida. Confira na
 * Shopee"). Um serviço em primeiro plano com notificação fixa sobe a prioridade
 * do processo e é poupado por esses limpadores.
 */
internal object GuardiaoServico {
    private const val CANAL = "loopa_servico"
    private const val CANAL_ALERTA = "loopa_acessibilidade"
    private const val ID_FIXA = 8110
    private const val ID_ALERTA = 8111

    fun manterVivo(svc: Service) {
        runCatching {
            canais(svc)
            val abrir = PendingIntent.getActivity(svc, 3, Intent(svc, PainelActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val n = NotificationCompat.Builder(svc, CANAL)
                .setContentTitle("Loopa ativa")
                .setContentText("Agenda e publicação automática prontas.")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setOngoing(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(abrir)
                .build()
            if (Build.VERSION.SDK_INT >= 34) {
                svc.startForeground(ID_FIXA, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                svc.startForeground(ID_FIXA, n)
            }
            svc.getSystemService(NotificationManager::class.java).cancel(ID_ALERTA)
            FabricaLog.i("GuardiaoServico", "Serviço de acessibilidade em primeiro plano.")
        }.onFailure { FabricaLog.w("GuardiaoServico", "Não foi possível manter em primeiro plano: ${it.message}") }
    }

    fun liberar(svc: Service) {
        runCatching { svc.stopForeground(Service.STOP_FOREGROUND_REMOVE) }
    }

    /** Avisa, com atalho para as configurações, que a acessibilidade caiu e a agenda não consegue publicar sozinha. */
    fun avisarAcessibilidadeDesligada(c: Context) {
        runCatching {
            canais(c)
            val abrir = PendingIntent.getActivity(c, 4,
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val texto = "A acessibilidade da Loopa está desligada (o sistema encerrou o app), então a agenda não consegue postar sozinha. " +
                "Toque para reativar. Dica: trave a Loopa nos apps recentes e libere a inicialização automática."
            val n: Notification = NotificationCompat.Builder(c, CANAL_ALERTA)
                .setContentTitle("Agenda parada: reative a acessibilidade")
                .setContentText(texto)
                .setStyle(NotificationCompat.BigTextStyle().bigText(texto))
                .setSmallIcon(android.R.drawable.stat_notify_error)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .setContentIntent(abrir)
                .build()
            c.getSystemService(NotificationManager::class.java).notify(ID_ALERTA, n)
            FabricaLog.w("GuardiaoServico", "Agenda sem acessibilidade: operador avisado.")
        }
    }

    private fun canais(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CANAL) == null) {
            nm.createNotificationChannel(NotificationChannel(CANAL, "Loopa em execução", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Mantém a Loopa ativa para a agenda publicar sozinha."
                setShowBadge(false)
            })
        }
        if (nm.getNotificationChannel(CANAL_ALERTA) == null) {
            nm.createNotificationChannel(NotificationChannel(CANAL_ALERTA, "Acessibilidade desligada", NotificationManager.IMPORTANCE_HIGH))
        }
    }
}
