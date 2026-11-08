package br.fabricaafiliados.celular;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.Icon;

/** Todas as notificações do app. */
final class Notificacoes {
    private Notificacoes() {}

    static final String CANAL_AVISOS = "avisos";
    static final String CANAL_ANDAMENTO = "andamento";

    static final int ID_GRAVANDO = 10;
    static final int ID_POSTANDO = 11;
    static final int ID_AVISO = 12;
    static final int ID_ERRO = 13;
    static final int ID_TOQUE = 14;
    static final int ID_NOVOS = 15;
    static final int ID_PAREAMENTO = 16;
    static final int ID_BAIXANDO = 17;

    private static NotificationManager nm(Context c) {
        return (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
    }

    static void criarCanais(Context c) {
        NotificationManager nm = nm(c);
        if (nm == null) return;
        NotificationChannel avisos = new NotificationChannel(CANAL_AVISOS, "Avisos da Fábrica", NotificationManager.IMPORTANCE_HIGH);
        avisos.setDescription("Vídeos novos, postagens concluídas e erros.");
        nm.createNotificationChannel(avisos);
        NotificationChannel andamento = new NotificationChannel(CANAL_ANDAMENTO, "Andamento", NotificationManager.IMPORTANCE_LOW);
        andamento.setDescription("Gravação da macro, downloads e postagem em andamento.");
        nm.createNotificationChannel(andamento);
    }

    static PendingIntent abrirApp(Context c) {
        Intent i = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(c, 0, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static PendingIntent acao(Context c, String acao, int req) {
        Intent i = new Intent(c, AcaoReceiver.class).setAction(acao);
        return PendingIntent.getBroadcast(c, req, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static Notification.Builder base(Context c, String canal, String titulo, String texto, int icone) {
        criarCanais(c);
        return new Notification.Builder(c, canal)
                .setSmallIcon(icone)
                .setContentTitle(titulo)
                .setContentText(texto)
                .setStyle(new Notification.BigTextStyle().bigText(texto))
                .setContentIntent(abrirApp(c));
    }

    private static void mostrar(Context c, int id, Notification n) {
        try {
            NotificationManager nm = nm(c);
            if (nm != null) nm.notify(id, n);
        } catch (RuntimeException ignored) {
            // sem permissão de notificação: ignora
        }
    }

    static void cancelar(Context c, int id) {
        try {
            NotificationManager nm = nm(c);
            if (nm != null) nm.cancel(id);
        } catch (RuntimeException ignored) {
        }
    }

    static void gravando(Context c, String plataforma, int passos) {
        Notification.Action parar = new Notification.Action.Builder(
                Icon.createWithResource(c, android.R.drawable.ic_media_pause), "Parar gravação",
                acao(c, AcaoReceiver.PARAR_GRAVACAO, 1)).build();
        Notification n = base(c, CANAL_ANDAMENTO, "Gravando a postagem " + Plataforma.naRede(plataforma),
                "Faça a postagem normalmente. Passos gravados: " + passos + ". Quando terminar, toque em “Parar gravação”.",
                android.R.drawable.ic_btn_speak_now)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .addAction(parar)
                .build();
        mostrar(c, ID_GRAVANDO, n);
    }

    static void postando(Context c, String rede, String texto) {
        Notification.Action parar = new Notification.Action.Builder(
                Icon.createWithResource(c, android.R.drawable.ic_menu_close_clear_cancel), "Parar postagem",
                acao(c, AcaoReceiver.PARAR_POSTAGEM, 2)).build();
        Notification n = base(c, CANAL_ANDAMENTO, "Postando (" + rede + ")", texto, android.R.drawable.ic_menu_upload)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .addAction(parar)
                .build();
        mostrar(c, ID_POSTANDO, n);
    }

    static void baixando(Context c, String texto) {
        Notification n = base(c, CANAL_ANDAMENTO, "Baixando vídeos da Central", texto, android.R.drawable.stat_sys_download)
                .setOngoing(true).setOnlyAlertOnce(true).build();
        mostrar(c, ID_BAIXANDO, n);
    }

    static void aviso(Context c, String titulo, String texto) {
        mostrar(c, ID_AVISO, base(c, CANAL_AVISOS, titulo, texto, android.R.drawable.stat_notify_more)
                .setAutoCancel(true).build());
    }

    static void erro(Context c, String rede, String texto) {
        mostrar(c, ID_ERRO, base(c, CANAL_AVISOS, "Postagem interrompida (" + rede + ")", texto, android.R.drawable.stat_notify_error)
                .setAutoCancel(true).build());
    }

    static void novosVideos(Context c, int n) {
        String t = n == 1 ? "1 vídeo novo foi salvo na galeria (Filmes/FabricaAfiliados)."
                : n + " vídeos novos foram salvos na galeria (Filmes/FabricaAfiliados).";
        mostrar(c, ID_NOVOS, base(c, CANAL_AVISOS, "Vídeos novos da Central", t, android.R.drawable.stat_sys_download_done)
                .setAutoCancel(true).build());
    }

    static void pareamentoPerdido(Context c) {
        mostrar(c, ID_PAREAMENTO, base(c, CANAL_AVISOS, "Pareamento perdido",
                "A Central não reconheceu mais este celular. Abra o app e pareie de novo com o código de 6 dígitos.",
                android.R.drawable.stat_notify_error).setAutoCancel(true).build());
    }

    static void toqueParaPostar(Context c, VideoFila v, String plataforma) {
        Intent i = new Intent(c, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(MainActivity.EXTRA_ACAO, MainActivity.ACAO_POSTAR)
                .putExtra(MainActivity.EXTRA_ID, v.id)
                .putExtra(MainActivity.EXTRA_PLATAFORMA, plataforma);
        PendingIntent pi = PendingIntent.getActivity(c, 3, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
        Notification n = base(c, CANAL_AVISOS, "Toque para postar",
                "“" + v.produto + "” está pronto para ir para " + (Plataforma.TIKTOK.equals(plataforma) ? "o TikTok" : "a Shopee") + ". Desbloqueie o celular e toque aqui para postar.",
                android.R.drawable.ic_menu_upload)
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build();
        mostrar(c, ID_TOQUE, n);
    }
}
