package br.fabricaafiliados.celular;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.widget.TextView;

/**
 * Tela rápida que só lê a área de transferência (o Android só deixa o app em primeiro plano ler)
 * e entrega o link copiado na Shopee para o {@link LinkAfiliado}. Fecha sozinha.
 */
public class LinkActivity extends Activity {
    private boolean entregue;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        TextView t = new TextView(this);
        t.setText("Lendo o link de afiliado…");
        t.setPadding(48, 48, 48, 48);
        setContentView(t);
    }

    @Override
    public void onWindowFocusChanged(boolean foco) {
        super.onWindowFocusChanged(foco);
        if (!foco || entregue) return;
        entregue = true;
        String texto = "";
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            ClipData cd = cm == null ? null : cm.getPrimaryClip();
            if (cd != null && cd.getItemCount() > 0) {
                CharSequence cs = cd.getItemAt(0).coerceToText(this);
                texto = cs == null ? "" : cs.toString();
            }
        } catch (RuntimeException ignored) {
        }
        LinkAfiliado.entregarClipboard(texto);
        finish();
    }
}
