package br.fabricaafiliados.celular;

import android.os.Handler;
import android.os.Looper;

/** Aviso simples "algo mudou" para a tela principal se atualizar (sempre na thread principal). */
final class Eventos {
    private Eventos() {}

    private static final Handler PRINCIPAL = new Handler(Looper.getMainLooper());
    private static volatile Runnable ouvinte;

    static void definirOuvinte(Runnable r) {
        ouvinte = r;
    }

    static void notificar() {
        PRINCIPAL.post(() -> {
            Runnable r = ouvinte;
            if (r != null) {
                try {
                    r.run();
                } catch (RuntimeException ignored) {
                }
            }
        });
    }
}
