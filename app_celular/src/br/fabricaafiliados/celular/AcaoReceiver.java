package br.fabricaafiliados.celular;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Botões das notificações: "Parar gravação" e "Parar postagem". */
public class AcaoReceiver extends BroadcastReceiver {
    static final String PARAR_GRAVACAO = "br.fabricaafiliados.celular.PARAR_GRAVACAO";
    static final String PARAR_POSTAGEM = "br.fabricaafiliados.celular.PARAR_POSTAGEM";

    @Override
    public void onReceive(Context context, Intent intent) {
        String a = intent == null ? null : intent.getAction();
        FabricaAccessibilityService s = FabricaAccessibilityService.instancia;
        if (PARAR_GRAVACAO.equals(a)) {
            if (s != null) s.pararGravacao();
            else Notificacoes.cancelar(context, Notificacoes.ID_GRAVANDO);
        } else if (PARAR_POSTAGEM.equals(a)) {
            if (s != null) s.pararPostagem();
            else Notificacoes.cancelar(context, Notificacoes.ID_POSTANDO);
        }
    }
}
