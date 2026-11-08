package br.fabricaafiliados.celular;

import android.content.Context;
import android.content.pm.PackageManager;

/** Redes onde o app posta: Shopee e TikTok (cada uma com seus pacotes Android). */
final class Plataforma {
    private Plataforma() {}

    static final String SHOPEE = "shopee";
    static final String TIKTOK = "tiktok";
    static final String[] TODAS = {SHOPEE, TIKTOK};

    static final String PACOTE_SHOPEE = "com.shopee.br";
    static final String PACOTE_TIKTOK = "com.zhiliaoapp.musically";
    static final String PACOTE_TIKTOK_ALT = "com.ss.android.ugc.trill";

    static String[] pacotes(String plataforma) {
        if (TIKTOK.equals(plataforma)) return new String[]{PACOTE_TIKTOK, PACOTE_TIKTOK_ALT};
        return new String[]{PACOTE_SHOPEE};
    }

    static String nome(String plataforma) {
        return TIKTOK.equals(plataforma) ? "TikTok" : "Shopee";
    }

    /** "na Shopee" / "no TikTok". */
    static String naRede(String plataforma) {
        return TIKTOK.equals(plataforma) ? "no TikTok" : "na Shopee";
    }

    /** "da Shopee" / "do TikTok". */
    static String daRede(String plataforma) {
        return TIKTOK.equals(plataforma) ? "do TikTok" : "da Shopee";
    }

    static boolean pertence(String plataforma, CharSequence pacote) {
        if (pacote == null) return false;
        for (String p : pacotes(plataforma)) if (p.contentEquals(pacote)) return true;
        return false;
    }

    /** Pacote de qualquer uma das redes conhecidas? (filtro de privacidade do serviço) */
    static boolean conhecido(CharSequence pacote) {
        for (String pl : TODAS) if (pertence(pl, pacote)) return true;
        return false;
    }

    static String daPacote(CharSequence pacote) {
        for (String pl : TODAS) if (pertence(pl, pacote)) return pl;
        return null;
    }

    /** Pacote instalado desta rede (prefere o informado, se instalado). null se nenhum. */
    static String pacoteInstalado(Context c, String plataforma, String preferido) {
        PackageManager pm = c.getPackageManager();
        if (preferido != null && !preferido.isEmpty() && pertence(plataforma, preferido)
                && pm.getLaunchIntentForPackage(preferido) != null) return preferido;
        for (String p : pacotes(plataforma)) if (pm.getLaunchIntentForPackage(p) != null) return p;
        return null;
    }

    static String normalizar(String plataforma) {
        return TIKTOK.equals(plataforma) ? TIKTOK : SHOPEE;
    }
}
