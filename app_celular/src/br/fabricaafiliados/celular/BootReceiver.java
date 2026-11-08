package br.fabricaafiliados.celular;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Reagenda a sincronização periódica depois de reiniciar o celular ou atualizar o app. */
public class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        String a = intent == null ? null : intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(a) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) {
            if (Prefs.pareado(context)) SyncJobService.agendar(context);
        }
    }
}
