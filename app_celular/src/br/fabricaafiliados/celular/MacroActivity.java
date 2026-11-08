package br.fabricaafiliados.celular;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Lista os passos gravados: permite excluir passos e marcar variáveis ({LEGENDA}, {BUSCA}). */
public class MacroActivity extends Activity {
    static final String EXTRA_AVISO = "aviso";
    static final String EXTRA_PLATAFORMA = "plataforma";

    private Macro macro;
    private String plataforma = Plataforma.SHOPEE;
    private TextView tvTitulo, tvAviso, tvInfo;
    private Button btResultado;
    private LinearLayout lista;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.COR_FUNDO);
        scroll.setClipToPadding(false);
        LinearLayout raiz = new LinearLayout(this);
        raiz.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 16);
        raiz.setPadding(p, p, p, p * 2);
        scroll.addView(raiz);

        tvTitulo = Ui.texto(this, "Passos gravados", 24, Ui.COR_PRIMARIA, true);
        raiz.addView(tvTitulo);
        tvAviso = Ui.texto(this, "", 14, Ui.COR_OK, true);
        raiz.addView(tvAviso);
        tvInfo = Ui.texto(this, "", 13, Ui.COR_SUAVE, false);
        raiz.addView(tvInfo);
        raiz.addView(Ui.texto(this, "Variáveis: {LEGENDA} = legenda do vídeo, {BUSCA} = termo de busca do produto. "
                + "Na repetição elas são trocadas pelos dados de cada vídeo. Exclua passos errados (toques sem querer).", 13, Ui.COR_SUAVE, false));
        btResultado = Ui.botao(this, "", v -> alternarResultado());
        raiz.addView(btResultado);

        lista = new LinearLayout(this);
        lista.setOrientation(LinearLayout.VERTICAL);
        raiz.addView(lista);

        raiz.addView(Ui.botao(this, "Apagar macro inteira", v -> confirmarApagarTudo()));
        raiz.addView(Ui.botaoPrimario(this, "Voltar", v -> finish()));

        Ui.aplicarInsets(scroll);
        setContentView(scroll);
        tratarIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        tratarIntent(intent);
    }

    private void tratarIntent(Intent i) {
        String aviso = i == null ? null : i.getStringExtra(EXTRA_AVISO);
        tvAviso.setText(aviso == null ? "" : aviso);
        String pl = i == null ? null : i.getStringExtra(EXTRA_PLATAFORMA);
        plataforma = Plataforma.normalizar(pl);
        tvTitulo.setText("Passos gravados – " + Plataforma.nome(plataforma));
        macro = Macro.carregar(this, plataforma);
        montar();
    }

    @Override
    protected void onResume() {
        super.onResume();
        macro = Macro.carregar(this, plataforma);
        montar();
    }

    private void salvar() {
        if (macro == null) return;
        try {
            macro.salvar(this);
        } catch (IOException e) {
            tvAviso.setText("Não consegui salvar: " + e.getMessage());
            tvAviso.setTextColor(Ui.COR_ERRO);
        }
        Eventos.notificar();
    }

    private void montar() {
        lista.removeAllViews();
        if (macro == null || macro.vazia()) {
            tvInfo.setText("Nenhuma postagem " + Plataforma.daRede(plataforma) + " gravada ainda. Volte e toque em “Aprender " + Plataforma.nome(plataforma) + "”.");
            btResultado.setVisibility(android.view.View.GONE);
            return;
        }
        btResultado.setVisibility(android.view.View.VISIBLE);
        String quando = macro.criadaEm > 0
                ? new SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()).format(new Date(macro.criadaEm)) : "?";
        tvInfo.setText(macro.passos.size() + " passos · gravada em " + quando
                + (macro.pacote.isEmpty() ? "" : " · app: " + macro.pacote)
                + (macro.referencia.isEmpty() ? "" : " · vídeo de referência: " + macro.referencia));
        btResultado.setText("Ao terminar, avisar a Central como: "
                + ("publicado".equals(macro.resultado) ? "PUBLICADO" : "RASCUNHO") + " (toque para trocar)");

        for (int i = 0; i < macro.passos.size(); i++) {
            final int idx = i;
            final Macro.Passo p = macro.passos.get(i);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            int pad = Ui.dp(this, 10);
            card.setPadding(pad, pad, pad, pad);
            android.graphics.drawable.GradientDrawable fundo = new android.graphics.drawable.GradientDrawable();
            fundo.setColor(Ui.COR_CARTAO);
            fundo.setCornerRadius(Ui.dp(this, 10));
            fundo.setStroke(Ui.dp(this, 1), p.temVariavel() ? Ui.COR_PRIMARIA : 0xFFE5E7EB);
            card.setBackground(fundo);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.topMargin = Ui.dp(this, 8);
            card.setLayoutParams(lp);

            card.addView(Ui.texto(this, (i + 1) + ". " + p.descricao(), 15, Ui.COR_TEXTO, true));
            StringBuilder det = new StringBuilder();
            if (!p.viewId.isEmpty()) det.append("id: ").append(p.viewId).append('\n');
            String cl = p.classe;
            int k = cl.lastIndexOf('.');
            if (k >= 0) cl = cl.substring(k + 1);
            det.append("tipo: ").append(cl.isEmpty() ? "?" : cl)
                    .append(" · posição: ").append((p.esq + p.dir) / 2).append(", ").append((p.topo + p.base) / 2);
            if (p.indice >= 0) det.append(" · índice ").append(p.indice);
            card.addView(Ui.texto(this, det.toString(), 11, Ui.COR_SUAVE, false));

            LinearLayout l1 = new LinearLayout(this);
            l1.setOrientation(LinearLayout.HORIZONTAL);
            l1.addView(Ui.botaoPequeno(this, "Excluir", v -> confirmarExcluir(idx)));
            l1.addView(Ui.botaoPequeno(this, "Usar {LEGENDA}", v -> marcar(p, Macro.VAR_LEGENDA)));
            card.addView(l1);
            LinearLayout l2 = new LinearLayout(this);
            l2.setOrientation(LinearLayout.HORIZONTAL);
            l2.addView(Ui.botaoPequeno(this, "Usar {BUSCA}", v -> marcar(p, Macro.VAR_BUSCA)));
            Button orig = Ui.botaoPequeno(this, "Texto gravado", v -> desmarcar(p));
            orig.setEnabled(p.temVariavel());
            l2.addView(orig);
            card.addView(l2);
            lista.addView(card);
        }
    }

    private void marcar(Macro.Passo p, String var) {
        if (Macro.TIPO_TEXTO.equals(p.tipo)) {
            p.valor = var;
        } else if (!p.textoOriginal.isEmpty() || p.textoInternoOriginal.isEmpty()) {
            p.texto = var;
        } else {
            p.textoInterno = var;
        }
        salvar();
        montar();
    }

    private void desmarcar(Macro.Passo p) {
        p.valor = p.valorOriginal;
        p.texto = p.textoOriginal;
        p.textoInterno = p.textoInternoOriginal;
        salvar();
        montar();
    }

    private void confirmarExcluir(int idx) {
        if (macro == null || idx >= macro.passos.size()) return;
        new AlertDialog.Builder(this)
                .setTitle("Excluir passo " + (idx + 1) + "?")
                .setMessage(macro.passos.get(idx).descricao())
                .setPositiveButton("Excluir", (d, w) -> {
                    if (idx < macro.passos.size()) macro.passos.remove(idx);
                    salvar();
                    montar();
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void alternarResultado() {
        if (macro == null) return;
        macro.resultado = "publicado".equals(macro.resultado) ? "rascunho" : "publicado";
        salvar();
        montar();
    }

    private void confirmarApagarTudo() {
        new AlertDialog.Builder(this)
                .setTitle("Apagar a macro?")
                .setMessage("Você vai precisar gravar a postagem " + Plataforma.daRede(plataforma) + " de novo em “Aprender " + Plataforma.nome(plataforma) + "”.")
                .setPositiveButton("Apagar", (d, w) -> {
                    Macro.apagar(this, plataforma);
                    macro = null;
                    Eventos.notificar();
                    montar();
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }
}
