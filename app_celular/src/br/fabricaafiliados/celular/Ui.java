package br.fabricaafiliados.celular;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/** Ajudantes para montar a interface em código (sem XML de layout). */
final class Ui {
    private Ui() {}

    static final int COR_FUNDO = 0xFFF3F4F6;
    static final int COR_CARTAO = 0xFFFFFFFF;
    static final int COR_PRIMARIA = 0xFFEE4D2D;
    static final int COR_TEXTO = 0xFF1F2937;
    static final int COR_SUAVE = 0xFF6B7280;
    static final int COR_OK = 0xFF15803D;
    static final int COR_ALERTA = 0xFFB45309;
    static final int COR_ERRO = 0xFFB91C1C;

    static int dp(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    static TextView texto(Context c, String s, float sp, int cor, boolean negrito) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(sp);
        t.setTextColor(cor);
        if (negrito) t.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, 4);
        t.setLayoutParams(lp);
        return t;
    }

    static Button botao(Context c, String s, View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(s);
        b.setAllCaps(false);
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, 4);
        b.setLayoutParams(lp);
        return b;
    }

    static Button botaoPrimario(Context c, String s, View.OnClickListener l) {
        Button b = botao(c, s, l);
        b.setBackgroundTintList(ColorStateList.valueOf(COR_PRIMARIA));
        b.setTextColor(0xFFFFFFFF);
        return b;
    }

    static Button botaoPequeno(Context c, String s, View.OnClickListener l) {
        Button b = new Button(c);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(12);
        b.setOnClickListener(l);
        b.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        return b;
    }

    /** Cria um "cartão" branco com título e o adiciona ao pai. */
    static LinearLayout cartao(Context c, LinearLayout pai, String titulo) {
        LinearLayout card = new LinearLayout(c);
        card.setOrientation(LinearLayout.VERTICAL);
        int p = dp(c, 14);
        card.setPadding(p, p, p, p);
        GradientDrawable fundo = new GradientDrawable();
        fundo.setColor(COR_CARTAO);
        fundo.setCornerRadius(dp(c, 12));
        fundo.setStroke(dp(c, 1), 0xFFE5E7EB);
        card.setBackground(fundo);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(c, 12);
        card.setLayoutParams(lp);
        card.addView(texto(c, titulo, 17, COR_TEXTO, true));
        pai.addView(card);
        return card;
    }

    /** Respeita barras do sistema (Android 15+ força o modo de tela cheia "edge-to-edge"). */
    @SuppressWarnings("deprecation")
    static void aplicarInsets(View v) {
        final int l0 = v.getPaddingLeft(), t0 = v.getPaddingTop(), r0 = v.getPaddingRight(), b0 = v.getPaddingBottom();
        v.setOnApplyWindowInsetsListener((view, ins) -> {
            int l, t, r, b;
            if (Build.VERSION.SDK_INT >= 30) {
                Insets i = ins.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                l = i.left;
                t = i.top;
                r = i.right;
                b = i.bottom;
            } else {
                l = ins.getSystemWindowInsetLeft();
                t = ins.getSystemWindowInsetTop();
                r = ins.getSystemWindowInsetRight();
                b = ins.getSystemWindowInsetBottom();
            }
            view.setPadding(l0 + l, t0 + t, r0 + r, b0 + b);
            return ins;
        });
        v.requestApplyInsets();
    }
}
