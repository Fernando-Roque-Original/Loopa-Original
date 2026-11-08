package br.fabricaafiliados.falsa;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.util.Log;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;

/**
 * APP FALSO (Shopee/TikTok de TESTE) — usa o pacote da rede social SOMENTE para testar, no emulador,
 * a gravação/repetição da Fábrica Celular. Uma Activity que troca de "tela".
 */
public class MainActivity extends Activity {
    private static final String TAG = "ShopeeFalsa";
    private static final int TELA_INICIO = 0, TELA_EU = 1, TELA_VIDEO = 2, TELA_GALERIA = 3, TELA_EDITOR = 4, TELA_BUSCA = 5;
    private static final int REQ_PERM = 7;

    private final ArrayDeque<Integer> pilha = new ArrayDeque<>();
    private int telaAtual = TELA_INICIO;

    // Estado do rascunho em edição
    private String videoSelecionado = "";
    private String legenda = "";
    private String produto = "";

    private LinearLayout conteudo;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Color.WHITE);
        scroll.setFillViewport(true);
        conteudo = new LinearLayout(this);
        conteudo.setOrientation(LinearLayout.VERTICAL);
        int p = dp(20);
        conteudo.setPadding(p, p, p, p);
        scroll.addView(conteudo);
        aplicarInsets(scroll);
        setContentView(scroll);
        mostrar(TELA_INICIO, false);
    }

    // ------------------------------------------------------------------ navegação

    private void ir(int tela) {
        mostrar(tela, true);
    }

    private void mostrar(int tela, boolean empilhar) {
        if (empilhar) pilha.push(telaAtual);
        telaAtual = tela;
        // Como nos apps reais (fragments/activities), a troca de tela acontece no próximo quadro:
        // assim o botão tocado ainda existe quando o Android envia o evento de clique.
        conteudo.post(() -> {
            if (telaAtual != tela) return;
            conteudo.removeAllViews();
            switch (tela) {
                case TELA_EU: telaEu(); break;
                case TELA_VIDEO: telaVideo(); break;
                case TELA_GALERIA: telaGaleria(); break;
                case TELA_EDITOR: telaEditor(); break;
                case TELA_BUSCA: telaBusca(); break;
                default: telaInicio(); break;
            }
        });
    }

    private void voltarParaInicio() {
        pilha.clear();
        videoSelecionado = "";
        legenda = "";
        produto = "";
        mostrar(TELA_INICIO, false);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onBackPressed() {
        if (telaAtual == TELA_EDITOR) guardarLegenda();
        if (pilha.isEmpty()) {
            super.onBackPressed();
        } else {
            mostrar(pilha.pop(), false);
        }
    }

    // ------------------------------------------------------------------ telas

    private void telaInicio() {
        conteudo.addView(titulo(getString(R.string.app_name)));
        conteudo.addView(texto("App falso para testar a Fábrica Celular no emulador. Não é a Shopee de verdade."));
        View espaco = new View(this);
        conteudo.addView(espaco, new LinearLayout.LayoutParams(1, dp(260)));
        LinearLayout barra = new LinearLayout(this);
        barra.setOrientation(LinearLayout.HORIZONTAL);
        Button inicio = botao("Início", R.id.btn_inicio, v -> mostrar(TELA_INICIO, false));
        Button eu = botao("Eu", R.id.btn_eu, v -> ir(TELA_EU));
        barra.addView(inicio, new LinearLayout.LayoutParams(0, dp(72), 1f));
        barra.addView(eu, new LinearLayout.LayoutParams(0, dp(72), 1f));
        conteudo.addView(barra);
    }

    private void telaEu() {
        conteudo.addView(titulo("Eu"));
        conteudo.addView(texto("Minha conta (teste)"));
        conteudo.addView(botao("Shopee Vídeo", R.id.btn_shopee_video, v -> ir(TELA_VIDEO)));
    }

    private void telaVideo() {
        conteudo.addView(titulo("Shopee Vídeo"));
        conteudo.addView(texto("Seus vídeos aparecem aqui."));
        Button criar = botao("+", R.id.btn_criar, v -> ir(TELA_GALERIA));
        criar.setContentDescription("Criar vídeo");
        criar.setTextSize(TypedValue.COMPLEX_UNIT_SP, 34);
        conteudo.addView(criar);
    }

    private boolean temPermissaoVideo() {
        String perm = Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_VIDEO : Manifest.permission.READ_EXTERNAL_STORAGE;
        return checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED;
    }

    private void telaGaleria() {
        conteudo.addView(titulo("Escolha um vídeo"));
        if (!temPermissaoVideo()) {
            conteudo.addView(texto("Permita o acesso aos vídeos para ver a galeria."));
            String perm = Build.VERSION.SDK_INT >= 33 ? Manifest.permission.READ_MEDIA_VIDEO : Manifest.permission.READ_EXTERNAL_STORAGE;
            requestPermissions(new String[]{perm}, REQ_PERM);
            return;
        }
        String[] proj = {MediaStore.MediaColumns._ID, MediaStore.MediaColumns.DISPLAY_NAME};
        int n = 0;
        try (Cursor c = getContentResolver().query(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, proj, null, null,
                MediaStore.MediaColumns.DATE_ADDED + " DESC")) {
            while (c != null && c.moveToNext() && n < 6) {
                final String nome = c.getString(1) == null ? ("video_" + c.getLong(0)) : c.getString(1);
                TextView linha = new TextView(this);
                linha.setId(R.id.item_video);
                linha.setText("▶  " + nome);
                linha.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
                linha.setTextColor(Color.BLACK);
                linha.setGravity(Gravity.CENTER_VERTICAL);
                linha.setPadding(dp(16), 0, dp(16), 0);
                linha.setBackgroundColor(n % 2 == 0 ? 0xFFFFE9E3 : 0xFFF5F5F5);
                linha.setClickable(true);
                linha.setFocusable(true);
                linha.setOnClickListener(v -> {
                    videoSelecionado = nome;
                    legenda = "";
                    produto = "";
                    ir(TELA_EDITOR);
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(88));
                lp.topMargin = dp(8);
                conteudo.addView(linha, lp);
                n++;
            }
        } catch (RuntimeException e) {
            conteudo.addView(texto("Erro ao ler a galeria: " + e.getMessage()));
            return;
        }
        if (n == 0) conteudo.addView(texto("Nenhum vídeo encontrado na galeria."));
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_PERM && telaAtual == TELA_GALERIA) mostrar(TELA_GALERIA, false);
    }

    private EditText editLegenda;

    private void guardarLegenda() {
        if (editLegenda != null) legenda = editLegenda.getText().toString();
    }

    private void telaEditor() {
        conteudo.addView(titulo("Novo vídeo"));
        TextView tv = texto("Vídeo: " + videoSelecionado);
        tv.setId(R.id.txt_video);
        conteudo.addView(tv);

        editLegenda = new EditText(this);
        editLegenda.setId(R.id.edit_legenda);
        editLegenda.setHint("Escreva uma legenda");
        editLegenda.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        editLegenda.setMinLines(3);
        editLegenda.setGravity(Gravity.TOP | Gravity.START);
        editLegenda.setText(legenda);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        conteudo.addView(editLegenda, lp);

        conteudo.addView(botao("Adicionar produto", R.id.btn_add_produto, v -> {
            guardarLegenda();
            ir(TELA_BUSCA);
        }));
        TextView tp = texto(produto.isEmpty() ? "Nenhum produto" : "Produto: " + produto);
        tp.setId(R.id.txt_produto);
        conteudo.addView(tp);

        conteudo.addView(botao("Salvar rascunho", R.id.btn_rascunho, v -> finalizar("rascunho")));
        conteudo.addView(botao("Publicar", R.id.btn_publicar, v -> finalizar("publicar")));
    }

    private void telaBusca() {
        conteudo.addView(titulo("Adicionar produto"));
        final EditText busca = new EditText(this);
        busca.setId(R.id.edit_busca);
        busca.setHint("Buscar produto");
        busca.setSingleLine(true);
        busca.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        conteudo.addView(busca, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(64)));
        final LinearLayout resultados = new LinearLayout(this);
        resultados.setOrientation(LinearLayout.VERTICAL);
        conteudo.addView(botao("Buscar", R.id.btn_buscar, v -> {
            resultados.removeAllViews();
            String q = busca.getText().toString().trim();
            for (int i = 1; i <= 3; i++) {
                final String nome = q + " - opção " + i;
                TextView linha = new TextView(this);
                linha.setId(R.id.item_produto);
                linha.setText(nome);
                linha.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
                linha.setTextColor(Color.BLACK);
                linha.setGravity(Gravity.CENTER_VERTICAL);
                linha.setPadding(dp(16), 0, dp(16), 0);
                linha.setBackgroundColor(i % 2 == 1 ? 0xFFFFE9E3 : 0xFFF5F5F5);
                linha.setClickable(true);
                linha.setFocusable(true);
                linha.setOnClickListener(x -> {
                    produto = nome;
                    // volta ao editor (tira a busca da pilha)
                    if (!pilha.isEmpty()) pilha.pop();
                    mostrar(TELA_EDITOR, false);
                });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(80));
                lp.topMargin = dp(8);
                resultados.addView(linha, lp);
            }
        }));
        conteudo.addView(resultados);
    }

    private void finalizar(String acao) {
        guardarLegenda();
        JSONObject o = new JSONObject();
        try {
            o.put("acao", acao);
            o.put("video", videoSelecionado);
            o.put("legenda", legenda);
            o.put("produto", produto);
            o.put("ts", System.currentTimeMillis());
        } catch (JSONException ignored) {
        }
        String linha = o.toString();
        Log.i(TAG, linha);
        try (OutputStream os = new FileOutputStream(new File(getFilesDir(), "acoes.jsonl"), true)) {
            os.write((linha + "\n").getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            Log.e(TAG, "Falha ao gravar acoes.jsonl", e);
        }
        Toast.makeText(this, "rascunho".equals(acao) ? "Rascunho salvo" : "Vídeo publicado", Toast.LENGTH_SHORT).show();
        voltarParaInicio();
    }

    // ------------------------------------------------------------------ ajudantes

    private int dp(float v) {
        return Math.round(v * getResources().getDisplayMetrics().density);
    }

    private TextView titulo(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 28);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextColor(0xFFEE4D2D);
        return t;
    }

    private TextView texto(String s) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        t.setTextColor(0xFF333333);
        t.setPadding(0, dp(8), 0, dp(8));
        return t;
    }

    private Button botao(String s, int id, View.OnClickListener l) {
        Button b = new Button(this);
        b.setId(id);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        b.setMinHeight(dp(64));
        b.setOnClickListener(l);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        b.setLayoutParams(lp);
        return b;
    }

    @SuppressWarnings("deprecation")
    private static void aplicarInsets(View v) {
        v.setOnApplyWindowInsetsListener((view, ins) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                Insets i = ins.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                view.setPadding(i.left, i.top, i.right, i.bottom);
            } else {
                view.setPadding(ins.getSystemWindowInsetLeft(), ins.getSystemWindowInsetTop(),
                        ins.getSystemWindowInsetRight(), ins.getSystemWindowInsetBottom());
            }
            return ins;
        });
    }
}
