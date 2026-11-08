package br.fabricaafiliados.celular;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Tela principal: conexão com a Central, fila de vídeos e controles da postagem na Shopee e no TikTok. */
public class MainActivity extends Activity {
    static final String EXTRA_ACAO = "acao";
    static final String EXTRA_ID = "id";
    static final String EXTRA_PLATAFORMA = "plataforma";
    static final String ACAO_POSTAR = "postar";

    private final ExecutorService exec = Executors.newCachedThreadPool();

    private TextView tvMsg, tvConexao, tvSync, tvAcess, tvMacro, tvHoje;
    private LinearLayout listaFila;
    private Switch swAuto, swTiktok;
    private EditText edMax;
    private Button btProcurar, btSync;
    private boolean preenchendo;
    private TextView tvPasso1, tvPasso2, tvPasso3, tvAjudaConexao;
    private LinearLayout cartaoFilaApp;
    private Button btPasso1, btPasso2;
    private LinearLayout avancado;
    private Button btAvancado;
    private volatile boolean sincronizando;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Notificacoes.criarCanais(this);
        construirTela();
        pedirPermissoes();
        if (Prefs.pareado(this)) SyncJobService.agendar(this);
        tratarIntent(getIntent());
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        tratarIntent(intent);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Eventos.definirOuvinte(this::atualizar);
        atualizar();
        if (Prefs.pareado(this) && System.currentTimeMillis() - Prefs.syncQuando(this) > 60_000)
            sincronizar(false);
    }

    @Override
    protected void onPause() {
        Eventos.definirOuvinte(null);
        super.onPause();
    }

    private void tratarIntent(Intent i) {
        if (i == null || !ACAO_POSTAR.equals(i.getStringExtra(EXTRA_ACAO))) return;
        String id = i.getStringExtra(EXTRA_ID);
        String pl = Plataforma.normalizar(i.getStringExtra(EXTRA_PLATAFORMA));
        i.removeExtra(EXTRA_ACAO);
        VideoFila v = id == null ? null : VideoFila.porId(this, id);
        if (v != null) msg(PostagemControle.postarVideo(this, v, pl, false), Ui.COR_TEXTO);
        else msg(PostagemControle.postarProximo(this, pl), Ui.COR_TEXTO);
    }

    // ------------------------------------------------------------------ tela

    private void construirTela() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.COR_FUNDO);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);
        LinearLayout raiz = new LinearLayout(this);
        raiz.setOrientation(LinearLayout.VERTICAL);
        int p = Ui.dp(this, 16);
        raiz.setPadding(p, p, p, p * 2);
        scroll.addView(raiz);

        raiz.addView(Ui.texto(this, "Fábrica Celular", 26, Ui.COR_PRIMARIA, true));
        raiz.addView(Ui.texto(this, "Recebe os vídeos aprovados da Central no PC e posta na Shopee e no TikTok.", 14, Ui.COR_SUAVE, false));
        tvMsg = Ui.texto(this, "", 14, Ui.COR_TEXTO, false);
        raiz.addView(tvMsg);

        // ---------- Comece aqui: 3 passos, cada um com UM botão ----------
        LinearLayout c0 = Ui.cartao(this, raiz, "Comece aqui (só na 1ª vez)");
        tvPasso1 = Ui.texto(this, "", 15, Ui.COR_TEXTO, true);
        c0.addView(tvPasso1);
        tvAjudaConexao = Ui.texto(this, "", 13, Ui.COR_SUAVE, false);
        c0.addView(tvAjudaConexao);
        btPasso1 = Ui.botao(this, "Parear a fila do app", v -> procurar());
        c0.addView(btPasso1);
        tvPasso2 = Ui.texto(this, "", 15, Ui.COR_TEXTO, true);
        c0.addView(tvPasso2);
        c0.addView(Ui.texto(this, "Permite que o app toque nos botões da Shopee e do TikTok por você. Em Acessibilidade → Apps instalados → Fábrica Celular → Ligar.", 13, Ui.COR_SUAVE, false));
        btPasso2 = Ui.botao(this, "Ligar permissão", v -> abrirAcessibilidade());
        c0.addView(btPasso2);
        tvPasso3 = Ui.texto(this, "", 15, Ui.COR_TEXTO, true);
        c0.addView(tvPasso3);
        c0.addView(Ui.texto(this, "O caminho da postagem vem pronto da Central. Se a Shopee mudar as telas, use “Aprender” nas opções avançadas.", 13, Ui.COR_SUAVE, false));

        // ---------- Dia a dia: um botão faz tudo ----------
        LinearLayout cDia = Ui.cartao(this, raiz, "Fila sincronizada pelo app");
        cartaoFilaApp = cDia;
        cDia.addView(Ui.texto(this, "Busca os vídeos aprovados no PC, pega seus links de afiliado na Shopee e salva TODOS os vídeos novos como RASCUNHO na Shopee (com produto e rótulo de IA) e no TikTok (com rótulo de IA), um de cada vez. Deixe o celular desbloqueado e não mexa nele enquanto trabalha.", 13, Ui.COR_SUAVE, false));
        cDia.addView(Ui.botaoPrimario(this, "▶ Fazer tudo agora", v -> fazerTudo()));
        cDia.addView(Ui.botao(this, "Postar o próximo no TikTok", v -> postarProximo(Plataforma.TIKTOK)));
        cDia.addView(Ui.texto(this, "Depois é só conferir e tocar em Postar:\nShopee → Live e Vídeo → + → Rascunhos\nTikTok → Perfil → Rascunhos", 13, Ui.COR_SUAVE, false));

        btAvancado = Ui.botaoPequeno(this, "⚙ Opções avançadas", v -> {
            boolean mostrar = avancado.getVisibility() != View.VISIBLE;
            avancado.setVisibility(mostrar ? View.VISIBLE : View.GONE);
            btAvancado.setText(mostrar ? "⚙ Esconder opções avançadas" : "⚙ Opções avançadas");
        });
        raiz.addView(btAvancado);
        avancado = new LinearLayout(this);
        avancado.setOrientation(LinearLayout.VERTICAL);
        avancado.setVisibility(View.GONE);
        LinearLayout raizFila = raiz;
        raiz.addView(avancado);
        raiz = avancado;

        // Conexão
        LinearLayout c1 = Ui.cartao(this, raiz, "Sincronização da fila do app");
        tvConexao = Ui.texto(this, "", 14, Ui.COR_TEXTO, false);
        tvSync = Ui.texto(this, "", 13, Ui.COR_SUAVE, false);
        c1.addView(tvConexao);
        c1.addView(tvSync);
        btProcurar = Ui.botaoPrimario(this, "Procurar Central", v -> procurar());
        c1.addView(btProcurar);
        c1.addView(Ui.botao(this, "Digitar endereço da Central", v -> digitarEndereco()));
        btSync = Ui.botao(this, "Sincronizar agora", v -> sincronizar(true));
        c1.addView(btSync);

        // Shopee
        LinearLayout c2 = Ui.cartao(this, raiz, "Postagem na Shopee e no TikTok");
        tvAcess = Ui.texto(this, "", 14, Ui.COR_TEXTO, false);
        tvMacro = Ui.texto(this, "", 14, Ui.COR_TEXTO, false);
        c2.addView(tvAcess);
        c2.addView(tvMacro);
        c2.addView(Ui.botao(this, "Ativar acessibilidade", v -> abrirAcessibilidade()));
        c2.addView(Ui.botao(this, "Aprender Shopee", v -> aprender(Plataforma.SHOPEE)));
        c2.addView(Ui.botao(this, "Aprender TikTok", v -> aprender(Plataforma.TIKTOK)));
        LinearLayout linhaPassos = new LinearLayout(this);
        linhaPassos.setOrientation(LinearLayout.HORIZONTAL);
        linhaPassos.addView(Ui.botaoPequeno(this, "Ver passos Shopee", v -> verPassos(Plataforma.SHOPEE)));
        linhaPassos.addView(Ui.botaoPequeno(this, "Ver passos TikTok", v -> verPassos(Plataforma.TIKTOK)));
        c2.addView(linhaPassos);
        c2.addView(Ui.botao(this, "Pegar links de afiliado (Shopee)", v -> {
            msg("Pegando os links de afiliado na Shopee… não mexa no celular.", Ui.COR_TEXTO);
            exec.execute(() -> {
                String r = LinkAfiliado.processarPedidos(getApplicationContext(), 5);
                runOnUiThread(() -> msg(r, Ui.COR_TEXTO));
            });
        }));
        c2.addView(Ui.botao(this, "Só postar o próximo na Shopee", v -> postarProximo(Plataforma.SHOPEE)));

        swAuto = new Switch(this);
        swAuto.setText("Postagem automática");
        swAuto.setTextSize(15);
        swAuto.setTextColor(Ui.COR_TEXTO);
        LinearLayout.LayoutParams lpSw = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpSw.topMargin = Ui.dp(this, 12);
        swAuto.setLayoutParams(lpSw);
        swAuto.setOnCheckedChangeListener((b, marcado) -> {
            if (preenchendo) return;
            Prefs.definirAuto(this, marcado);
            if (marcado) {
                msg("Postagem automática ligada: depois de cada sincronização, cada vídeo novo é postado primeiro na Shopee e depois no TikTok, "
                        + "um de cada vez (no máximo " + Prefs.maxDia(this) + " por dia em cada rede), só com a tela desbloqueada.", Ui.COR_TEXTO);
                exec.execute(() -> PostagemControle.aposSincronizar(getApplicationContext()));
            } else {
                msg("Postagem automática desligada.", Ui.COR_TEXTO);
            }
            atualizar();
        });
        c2.addView(swAuto);
        swTiktok = new Switch(this);
        swTiktok.setText("Postar no TikTok também");
        swTiktok.setTextSize(15);
        swTiktok.setTextColor(Ui.COR_TEXTO);
        LinearLayout.LayoutParams lpTk = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lpTk.topMargin = Ui.dp(this, 8);
        swTiktok.setLayoutParams(lpTk);
        swTiktok.setOnCheckedChangeListener((b, marcado) -> {
            if (preenchendo) return;
            Prefs.definirTiktokAtivo(this, marcado);
            msg(marcado ? "A postagem automática também vai postar no TikTok." : "A postagem automática não vai postar no TikTok.", Ui.COR_TEXTO);
            atualizar();
        });
        c2.addView(swTiktok);
        c2.addView(Ui.texto(this, "Estas chaves valem para a postagem automática. O botão “Fazer tudo agora” sempre salva rascunho na Shopee e no TikTok. A macro só repete o que você gravou (se gravou “Salvar rascunho”, salva rascunhos).", 12, Ui.COR_SUAVE, false));

        LinearLayout linhaMax = new LinearLayout(this);
        linhaMax.setOrientation(LinearLayout.HORIZONTAL);
        linhaMax.setGravity(Gravity.CENTER_VERTICAL);
        TextView rotMax = Ui.texto(this, "Máximo por dia (por rede)", 15, Ui.COR_TEXTO, false);
        rotMax.setLayoutParams(new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        edMax = new EditText(this);
        edMax.setInputType(InputType.TYPE_CLASS_NUMBER);
        edMax.setFilters(new InputFilter[]{new InputFilter.LengthFilter(3)});
        edMax.setMinEms(3);
        edMax.setGravity(Gravity.CENTER);
        edMax.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override
            public void afterTextChanged(Editable s) {
                if (preenchendo) return;
                try {
                    Prefs.definirMaxDia(MainActivity.this, Integer.parseInt(s.toString().trim()));
                    atualizarHoje();
                } catch (NumberFormatException ignored) {
                }
            }
        });
        linhaMax.addView(rotMax);
        linhaMax.addView(edMax);
        c2.addView(linhaMax);
        tvHoje = Ui.texto(this, "", 13, Ui.COR_SUAVE, false);
        c2.addView(tvHoje);

        // Fila
        LinearLayout c3 = Ui.cartao(this, raizFila, "Fila de vídeos aprovados");
        listaFila = new LinearLayout(this);
        listaFila.setOrientation(LinearLayout.VERTICAL);
        c3.addView(listaFila);

        Ui.aplicarInsets(scroll);
        setContentView(scroll);
    }

    private void msg(String s, int cor) {
        tvMsg.setText(s == null ? "" : s);
        tvMsg.setTextColor(cor);
    }

    private void atualizar() {
        preenchendo = true;
        try {
            boolean par = Prefs.pareado(this);
            String base = Prefs.baseUrl(this);
            if (par) {
                String nome = Prefs.nomePc(this);
                tvConexao.setText("● Pareado com " + (nome.isEmpty() ? "a Central" : "“" + nome + "”") + "\n" + CentralApi.descreverConexao(this));
                tvConexao.setTextColor(Ui.COR_OK);
            } else if (!base.isEmpty()) {
                tvConexao.setText("● Não pareado. Último endereço usado: " + base + "\nToque em “Procurar Central” ou digite o endereço para parear.");
                tvConexao.setTextColor(Ui.COR_ALERTA);
            } else {
                tvConexao.setText("● Não pareado. Abra a Central no PC e toque em “Procurar Central”.");
                tvConexao.setTextColor(Ui.COR_ALERTA);
            }
            long q = Prefs.syncQuando(this);
            String sm = Prefs.syncMsg(this);
            if (Sincronizador.rodando()) tvSync.setText("Sincronizando…");
            else if (q > 0)
                tvSync.setText("Última sincronização: " + new SimpleDateFormat("dd/MM HH:mm", Locale.getDefault()).format(new Date(q)) + "\n" + sm);
            else tvSync.setText("Ainda não sincronizou.");

            String via = base.contains("://100.") ? " (Tailscale)" : (base.contains("127.0.0.1") ? " (cabo USB)" : " (mesma rede)");
            String transporteAdb = FabricaAccessibilityService.transporteCentral();
            boolean adb = !transporteAdb.isEmpty();
            tvPasso1.setText(adb ? "✅ 1. Conectado ao PC via " + transporteAdb + " (ADB)"
                    : par ? "✅ 1. Conectado ao PC" + via : "⬜ 1. Aguardando a Central no PC");
            tvPasso1.setTextColor(adb || par ? Ui.COR_OK : Ui.COR_ALERTA);
            tvAjudaConexao.setText(adb ? "A agenda de rascunhos da Shopee é controlada na Central do PC."
                    : "Para a agenda da Shopee, abra a Central no PC e toque em “Checar conexão do Android”. A fila do app tem pareamento próprio.");
            btPasso1.setVisibility(adb || par ? View.GONE : View.VISIBLE);
            cartaoFilaApp.setVisibility(adb && !par ? View.GONE : View.VISIBLE);
            boolean acess = FabricaAccessibilityService.instancia != null;
            tvPasso2.setText(acess ? "✅ 2. Permissão de toque ligada" : "⬜ 2. Ligar a permissão de toque (acessibilidade)");
            tvPasso2.setTextColor(acess ? Ui.COR_OK : Ui.COR_ALERTA);
            btPasso2.setVisibility(acess ? View.GONE : View.VISIBLE);
            Macro ms = Macro.carregar(this, Plataforma.SHOPEE);
            boolean temMacro = ms != null && !ms.vazia();
            tvPasso3.setText(adb ? "3. Agende um rascunho na Central"
                    : temMacro ? "✅ 3. Caminho da Shopee pronto" : "⬜ 3. Caminho da Shopee: conecte e toque em Fazer tudo (ele vem da Central)");
            tvPasso3.setTextColor(adb || temMacro ? Ui.COR_OK : Ui.COR_ALERTA);

            FabricaAccessibilityService s = FabricaAccessibilityService.instancia;
            if (s != null) {
                String extra = s.gravando() ? " — gravando agora" : s.postando() ? " — postando agora" : "";
                tvAcess.setText("● Acessibilidade ativa" + extra);
                tvAcess.setTextColor(Ui.COR_OK);
            } else if (PostagemControle.acessibilidadeMarcadaNasConfiguracoes(this)) {
                tvAcess.setText("● Acessibilidade marcada, mas o serviço não está rodando. Desligue e ligue de novo nas configurações.");
                tvAcess.setTextColor(Ui.COR_ALERTA);
            } else {
                tvAcess.setText("● Acessibilidade desativada (necessária para postar na Shopee e no TikTok)");
                tvAcess.setTextColor(Ui.COR_ERRO);
            }

            StringBuilder sbm = new StringBuilder();
            boolean todas = true;
            for (String pl : Plataforma.TODAS) {
                Macro m = Macro.carregar(this, pl);
                if (sbm.length() > 0) sbm.append('\n');
                sbm.append("● ").append(Plataforma.nome(pl)).append(": ");
                if (Plataforma.pacoteInstalado(this, pl, m == null ? null : m.pacote) == null) sbm.append("app não instalado; ");
                if (m == null || m.vazia()) {
                    sbm.append("nenhuma postagem gravada (use “Aprender ").append(Plataforma.nome(pl)).append("”)");
                    if (PostagemControle.redeAtiva(this, pl)) todas = false;
                } else {
                    sbm.append("macro com ").append(m.passos.size()).append(" passos (termina em ")
                            .append("publicado".equals(m.resultado) ? "Publicar" : "rascunho").append(")");
                }
            }
            tvMacro.setText(sbm.toString());
            tvMacro.setTextColor(todas ? Ui.COR_OK : Ui.COR_ALERTA);

            swAuto.setChecked(Prefs.auto(this));
            swTiktok.setChecked(Prefs.tiktokAtivo(this));
            if (!edMax.hasFocus()) edMax.setText(String.valueOf(Prefs.maxDia(this)));
            atualizarHoje();
            montarFila();
        } finally {
            preenchendo = false;
        }
    }

    private void atualizarHoje() {
        tvHoje.setText("Postados hoje: Shopee " + Prefs.postadosHoje(this, Plataforma.SHOPEE)
                + ", TikTok " + Prefs.postadosHoje(this, Plataforma.TIKTOK)
                + " (limite da postagem automática: " + Prefs.maxDia(this) + " por rede)");
    }

    private void montarFila() {
        listaFila.removeAllViews();
        List<VideoFila> lista = VideoFila.doCache(this);
        if (lista.isEmpty()) {
            listaFila.addView(Ui.texto(this, Prefs.pareado(this)
                    ? "Nenhum vídeo aprovado na fila ainda."
                    : "Pareie com a Central para ver a fila.", 14, Ui.COR_SUAVE, false));
            return;
        }
        for (VideoFila v : lista) {
            LinearLayout linha = new LinearLayout(this);
            linha.setOrientation(LinearLayout.VERTICAL);
            int p = Ui.dp(this, 8);
            linha.setPadding(0, p, 0, p);
            linha.setClickable(true);
            linha.setBackgroundResource(android.R.drawable.list_selector_background);
            linha.addView(Ui.texto(this, v.produto.isEmpty() ? v.id : v.produto, 15, Ui.COR_TEXTO, true));
            JSONObject l = Prefs.local(this, v.id);
            for (String pl : Plataforma.TODAS) {
                String sp = v.statusEm(pl);
                String st = Plataforma.nome(pl) + ": " + (sp.isEmpty() ? (v.pendente(pl) ? "Pendente" : "—") : VideoFila.rotuloStatus(sp));
                if (Prefs.marcaLocal(this, v.id, "postado", pl)) st += " · postado por este celular";
                if (Plataforma.TIKTOK.equals(pl) && !Prefs.tiktokAtivo(this)) st += " · (TikTok desligado)";
                int cor = "erro".equals(sp) ? Ui.COR_ERRO
                        : ("rascunho".equals(sp) || "publicado".equals(sp)) ? Ui.COR_OK : Ui.COR_SUAVE;
                linha.addView(Ui.texto(this, st, 13, cor, false));
            }
            if (l.has("uri")) linha.addView(Ui.texto(this, "Vídeo no celular", 12, Ui.COR_SUAVE, false));
            linha.setOnClickListener(x -> detalhesVideo(v));
            listaFila.addView(linha);
        }
    }

    private void detalhesVideo(VideoFila v) {
        String texto = "Shopee: " + rotuloRede(v, Plataforma.SHOPEE) + "\nTikTok: " + rotuloRede(v, Plataforma.TIKTOK)
                + (v.busca.isEmpty() ? "" : "\nBusca do produto: " + v.busca)
                + (v.link.isEmpty() ? "" : "\nLink: " + v.link)
                + "\n\nLegenda:\n" + v.legenda;
        new AlertDialog.Builder(this)
                .setTitle(v.produto.isEmpty() ? v.id : v.produto)
                .setMessage(texto)
                .setPositiveButton("Postar na Shopee", (d, w) -> postarEste(v, Plataforma.SHOPEE))
                .setNegativeButton("Postar no TikTok", (d, w) -> postarEste(v, Plataforma.TIKTOK))
                .setNeutralButton("Copiar legenda", (d, w) -> {
                    ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Legenda", v.legenda));
                    msg("Legenda copiada.", Ui.COR_TEXTO);
                })
                .show();
    }

    private static String rotuloRede(VideoFila v, String pl) {
        String s = v.statusEm(pl);
        if (!s.isEmpty()) return VideoFila.rotuloStatus(s);
        return v.pendente(pl) ? "Pendente" : "—";
    }

    private void postarEste(VideoFila v, String pl) {
        if (!PostagemControle.baixadoNoCelular(this, v)) {
            msg("Este vídeo ainda não está no celular. Toque em “Sincronizar agora” primeiro.", Ui.COR_ALERTA);
            return;
        }
        msg(PostagemControle.postarVideo(this, v, pl, false), Ui.COR_TEXTO);
    }

    private void verPassos(String pl) {
        startActivity(new Intent(this, MacroActivity.class).putExtra(MacroActivity.EXTRA_PLATAFORMA, pl));
    }

    // ------------------------------------------------------------------ permissões

    private void pedirPermissoes() {
        List<String> faltam = new ArrayList<>();
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            faltam.add(Manifest.permission.POST_NOTIFICATIONS);
        if (Build.VERSION.SDK_INT < 29
                && checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) != PackageManager.PERMISSION_GRANTED)
            faltam.add(Manifest.permission.WRITE_EXTERNAL_STORAGE);
        if (!faltam.isEmpty()) requestPermissions(faltam.toArray(new String[0]), 1);
    }

    // ------------------------------------------------------------------ Central

    private void procurar() {
        btProcurar.setEnabled(false);
        msg("Procurando a Central na rede Wi‑Fi…", Ui.COR_TEXTO);
        exec.execute(() -> {
            List<Descoberta.Central> achadas = Descoberta.procurar((feitos, total) ->
                    runOnUiThread(() -> msg("Procurando a Central na rede… " + feitos + " de " + total + " endereços", Ui.COR_TEXTO)));
            runOnUiThread(() -> {
                if (isFinishing()) return;
                btProcurar.setEnabled(true);
                if (achadas.isEmpty()) {
                    msg("Nenhuma Central encontrada. Confira se o PC e o celular estão no mesmo Wi‑Fi e se a Central está aberta. Você também pode digitar o endereço.", Ui.COR_ERRO);
                } else if (achadas.size() == 1) {
                    Descoberta.Central c = achadas.get(0);
                    msg("Central encontrada: " + c.nome + " (" + c.base + ")", Ui.COR_OK);
                    pedirCodigo(c.base, c.nome);
                } else {
                    String[] nomes = new String[achadas.size()];
                    for (int i = 0; i < nomes.length; i++) nomes[i] = achadas.get(i).nome + " — " + achadas.get(i).base;
                    new AlertDialog.Builder(this)
                            .setTitle("Escolha a Central")
                            .setItems(nomes, (d, w) -> pedirCodigo(achadas.get(w).base, achadas.get(w).nome))
                            .setNegativeButton("Cancelar", null)
                            .show();
                }
            });
        });
    }

    private void digitarEndereco() {
        EditText ed = new EditText(this);
        ed.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        String atual = Prefs.baseUrl(this);
        ed.setText(atual.isEmpty() ? "192.168." : atual);
        ed.setSelection(ed.getText().length());
        ed.setHint("ex.: 192.168.0.10 ou http://10.0.2.2:8765");
        new AlertDialog.Builder(this)
                .setTitle("Endereço da Central")
                .setMessage("Digite o IP do PC (a porta 8765 é colocada sozinha). No emulador Android use 10.0.2.2.")
                .setView(comMargem(ed))
                .setPositiveButton("Conectar", (d, w) -> {
                    String base = CentralApi.normalizar(ed.getText().toString());
                    if (base.isEmpty()) {
                        msg("Endereço inválido.", Ui.COR_ERRO);
                        return;
                    }
                    msg("Testando " + base + "…", Ui.COR_TEXTO);
                    exec.execute(() -> {
                        JSONObject j = CentralApi.ping(base, 3000);
                        runOnUiThread(() -> {
                            if (isFinishing()) return;
                            if (j == null) {
                                msg("Não encontrei a Central em " + base + ". Verifique o endereço, o Wi‑Fi e se a Central está aberta no PC.", Ui.COR_ERRO);
                            } else {
                                String nome = j.optString("nome", base);
                                msg("Central encontrada: " + nome, Ui.COR_OK);
                                pedirCodigo(base, nome);
                            }
                        });
                    });
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private LinearLayout comMargem(android.view.View v) {
        LinearLayout l = new LinearLayout(this);
        int p = Ui.dp(this, 20);
        l.setPadding(p, Ui.dp(this, 8), p, 0);
        l.addView(v, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        return l;
    }

    private void pedirCodigo(String base, String nome) {
        EditText ed = new EditText(this);
        ed.setInputType(InputType.TYPE_CLASS_NUMBER);
        ed.setFilters(new InputFilter[]{new InputFilter.LengthFilter(6)});
        ed.setHint("000000");
        ed.setGravity(Gravity.CENTER);
        ed.setTextSize(24);
        new AlertDialog.Builder(this)
                .setTitle("Parear com " + nome)
                .setMessage("Digite o código de 6 dígitos que aparece na Central, no PC.")
                .setView(comMargem(ed))
                .setPositiveButton("Parear", (d, w) -> {
                    String codigo = ed.getText().toString().trim();
                    if (codigo.length() != 6) {
                        msg("O código precisa ter 6 dígitos.", Ui.COR_ERRO);
                        pedirCodigo(base, nome);
                        return;
                    }
                    parear(base, nome, codigo);
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    private void parear(String base, String nome, String codigo) {
        msg("Pareando…", Ui.COR_TEXTO);
        final String aparelho = (Build.MANUFACTURER + " " + Build.MODEL).trim();
        exec.execute(() -> {
            String erro = null;
            String nomePc = nome;
            try {
                JSONObject j = CentralApi.parear(base, codigo, aparelho);
                nomePc = j.optString("nome", nome);
                Prefs.salvarPareamento(getApplicationContext(), base, j.optString("token"), nomePc);
                SyncJobService.agendar(getApplicationContext());
            } catch (IOException e) {
                erro = CentralApi.mensagemAmigavel(e);
            }
            final String fErro = erro, fNome = nomePc;
            runOnUiThread(() -> {
                if (isFinishing()) return;
                if (fErro != null) {
                    msg("Não foi possível parear: " + fErro, Ui.COR_ERRO);
                } else {
                    msg("Pareado com “" + fNome + "”! Buscando a fila…", Ui.COR_OK);
                    atualizar();
                    sincronizar(true);
                }
            });
        });
    }

    private void sincronizar(boolean manual) {
        if (!Prefs.pareado(this)) {
            if (manual) msg("Pareie com a Central primeiro (“Procurar Central”).", Ui.COR_ALERTA);
            return;
        }
        if (sincronizando) return;
        sincronizando = true;
        btSync.setEnabled(false);
        if (manual) msg("Sincronizando com a Central…", Ui.COR_TEXTO);
        exec.execute(() -> {
            String r = Sincronizador.sincronizar(getApplicationContext(), true);
            runOnUiThread(() -> {
                sincronizando = false;
                btSync.setEnabled(true);
                if (manual) msg(r, Ui.COR_TEXTO);
                atualizar();
            });
        });
    }

    // ------------------------------------------------------------------ Shopee

    private void abrirAcessibilidade() {
        try {
            startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            msg("Em Acessibilidade, abra “Fábrica Celular” (às vezes dentro de “Apps instalados”) e ative. "
                    + "Se aparecer “configuração restrita”: Configurações → Apps → Fábrica Celular → ⋮ → “Permitir configurações restritas”.", Ui.COR_TEXTO);
        } catch (ActivityNotFoundException e) {
            msg("Não consegui abrir as configurações de acessibilidade.", Ui.COR_ERRO);
        }
    }

    private void aprender(final String pl) {
        final String rede = Plataforma.nome(pl);
        FabricaAccessibilityService s = FabricaAccessibilityService.instancia;
        if (s == null) {
            new AlertDialog.Builder(this)
                    .setTitle("Acessibilidade desativada")
                    .setMessage("Para aprender a postagem, ative o serviço “Fábrica Celular” em Acessibilidade.\n\n"
                            + "Se o Android disser que é uma “configuração restrita”, abra Configurações → Apps → Fábrica Celular → ⋮ (menu) → "
                            + "“Permitir configurações restritas” e tente de novo.")
                    .setPositiveButton("Abrir configurações", (d, w) -> abrirAcessibilidade())
                    .setNegativeButton("Agora não", null)
                    .show();
            return;
        }
        String pacote = Plataforma.pacoteInstalado(this, pl, null);
        if (pacote == null) {
            msg("O app " + Plataforma.daRede(pl) + " não está instalado neste celular ("
                    + String.join(" ou ", Plataforma.pacotes(pl)) + ").", Ui.COR_ERRO);
            return;
        }
        final VideoFila ref = PostagemControle.videoReferencia(this, pl);
        String busca = ref != null && !ref.busca.isEmpty() ? "“" + ref.busca + "”" : "o nome do produto";
        StringBuilder sb = new StringBuilder();
        sb.append("Vou abrir o app ").append(Plataforma.daRede(pl)).append(" (").append(pacote)
                .append(") e gravar os seus toques — somente dentro desse app.\n\n")
                .append("Faça uma postagem completa, com calma:\n");
        if (Plataforma.TIKTOK.equals(pl)) {
            sb.append("1. Toque em + (criar) → Carregar / Galeria\n")
                    .append("2. Escolha o vídeo MAIS RECENTE (o primeiro) → Avançar\n")
                    .append("3. No campo de descrição, cole a legenda (ela já estará copiada)\n")
                    .append("4. Se quiser, adicione o link/produto (pesquise por ").append(busca).append(")\n")
                    .append("5. IMPORTANTE: em “Mais opções” / “Configurações avançadas”, ligue “Conteúdo gerado por IA” — "
                            + "só assim isso será repetido nas próximas postagens\n")
                    .append("6. Toque em “Rascunhos” / “Salvar rascunho” (recomendado) ou em “Publicar”\n\n");
        } else {
            sb.append("1. Eu → Shopee Vídeo → +\n")
                    .append("2. Escolha o vídeo MAIS RECENTE da galeria (o primeiro)\n")
                    .append("3. No campo da legenda, cole a legenda (ela já estará copiada)\n")
                    .append("4. Adicione o produto: pesquise por ").append(busca).append(" e selecione\n")
                    .append("5. Toque em “Salvar rascunho” (recomendado) ou Publicar\n\n");
        }
        sb.append("No final, toque no botão vermelho “Parar gravação” ou na notificação.");
        if (ref == null)
            sb.append("\n\nAtenção: não há vídeo da fila no celular. A gravação funciona, mas você terá de marcar a legenda e a busca manualmente depois.");
        else sb.append("\n\nVídeo de referência: ").append(ref.produto);
        new AlertDialog.Builder(this)
                .setTitle("Aprender " + rede)
                .setMessage(sb.toString())
                .setPositiveButton("Começar", (d, w) -> {
                    msg("Preparando…", Ui.COR_TEXTO);
                    exec.execute(() -> {
                        if (ref != null && PostagemControle.baixadoNoCelular(this, ref)) {
                            try {
                                Galeria.Item it = Galeria.tornarMaisRecente(getApplicationContext(), ref.id);
                                Prefs.atualizarLocal(getApplicationContext(), ref.id, "uri", it.uri.toString());
                            } catch (IOException ignored) {
                            }
                        }
                        runOnUiThread(() -> {
                            FabricaAccessibilityService s2 = FabricaAccessibilityService.instancia;
                            if (s2 == null) {
                                msg("O serviço de acessibilidade foi desligado.", Ui.COR_ERRO);
                                return;
                            }
                            msg(s2.iniciarGravacao(ref, pl), Ui.COR_TEXTO);
                        });
                    });
                })
                .setNegativeButton("Cancelar", null)
                .show();
    }

    /** Um botão: sincroniza, pega links de afiliado que faltam e salva o próximo rascunho na Shopee. */
    private void fazerTudo() {
        if (!Prefs.pareado(this)) {
            msg("Primeiro conecte ao PC (passo 1).", Ui.COR_ALERTA);
            return;
        }
        if (FabricaAccessibilityService.instancia == null) {
            msg("Primeiro ligue a permissão de toque (passo 2).", Ui.COR_ALERTA);
            return;
        }
        msg("1/3 · Buscando vídeos aprovados no PC…", Ui.COR_TEXTO);
        exec.execute(() -> {
            android.content.Context c = getApplicationContext();
            String r1 = Sincronizador.sincronizar(c, false);
            runOnUiThread(() -> msg("1/3 · " + r1 + "\n2/3 · Pegando seus links de afiliado na Shopee…", Ui.COR_TEXTO));
            String r2 = LinkAfiliado.processarPedidos(c, 12);
            if (!r2.startsWith("Nenhum")) Sincronizador.sincronizar(c, false); // fila com os links novos
            runOnUiThread(() -> {
                String r3 = PostagemControle.postarTudo(this);
                msg("2/3 · " + r2 + "\n3/3 · " + r3, Ui.COR_TEXTO);
                atualizar();
            });
        });
    }

    private void postarProximo(String pl) {
        msg(PostagemControle.postarProximo(this, pl), Ui.COR_TEXTO);
    }
}