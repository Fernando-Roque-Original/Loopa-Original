package br.fabricaafiliados.celular;

import android.accessibilityservice.AccessibilityService;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;

import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Serviço de acessibilidade. Privacidade: só processa eventos dos apps da Shopee e do TikTok
 * (com.shopee.br, com.zhiliaoapp.musically, com.ss.android.ugc.trill), e só enquanto estiver
 * GRAVANDO (botões "Aprender"); a gravação aceita apenas o app da rede escolhida.
 * A repetição (postagem) só age em janelas do app da rede da macro.
 */
public class FabricaAccessibilityService extends AccessibilityService {
    static final String PACOTE_SHOPEE = Plataforma.PACOTE_SHOPEE;

    static volatile FabricaAccessibilityService instancia;

    private final Handler principal = new Handler(Looper.getMainLooper());
    private volatile MacroRecorder gravador;
    private volatile MacroPlayer player;
    private Thread threadPostagem;
    private Button overlay;
    private UsbShopee usb;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instancia = this;
        registrarFotoPeloCabo();
        if (usb == null) usb = new UsbShopee(this);
        Eventos.notificar();
    }

    static String transporteCentral() {
        FabricaAccessibilityService s = instancia;
        return s == null || s.usb == null ? "" : s.usb.transporte();
    }

    static final String ACAO_FOTO_TELA = "br.fabricaafiliados.celular.FOTO_TELA";
    private android.content.BroadcastReceiver receptorFoto;

    /** Diagnóstico pelo cabo USB: "adb shell am broadcast -a br.fabricaafiliados.celular.FOTO_TELA"
     *  salva a árvore da tela atual (só Shopee/TikTok). Exige a permissão DUMP, que só o adb/sistema tem. */
    private void registrarFotoPeloCabo() {
        if (receptorFoto != null) return;
        receptorFoto = new android.content.BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                try {
                    AccessibilityNodeInfo raiz = getRootInActiveWindow();
                    if (raiz != null && Plataforma.conhecido(raiz.getPackageName()))
                        Diagnostico.salvarTela(FabricaAccessibilityService.this, raiz, "cabo", true);
                } catch (RuntimeException ignored) {
                }
            }
        };
        android.content.IntentFilter f = new android.content.IntentFilter(ACAO_FOTO_TELA);
        try {
            if (android.os.Build.VERSION.SDK_INT >= 33)
                registerReceiver(receptorFoto, f, "android.permission.DUMP", null, Context.RECEIVER_EXPORTED);
            else
                registerReceiver(receptorFoto, f, "android.permission.DUMP", null);
        } catch (RuntimeException e) {
            receptorFoto = null;
        }
    }

    @Override
    public boolean onUnbind(Intent intent) {
        encerrarTudo();
        return super.onUnbind(intent);
    }

    @Override
    public void onDestroy() {
        encerrarTudo();
        super.onDestroy();
    }

    private void encerrarTudo() {
        if (instancia == this) instancia = null;
        gravador = null;
        pararPostagem();
        if (usb != null) {
            usb.fechar();
            usb = null;
        }
        if (receptorFoto != null) {
            try {
                unregisterReceiver(receptorFoto);
            } catch (RuntimeException ignored) {
            }
            receptorFoto = null;
        }
        removerOverlay();
        Notificacoes.cancelar(this, Notificacoes.ID_GRAVANDO);
        MacroPlayer p = player;
        if (p != null) p.cancelar();
        Eventos.notificar();
    }

    @Override
    public void onInterrupt() {
        // nada a fazer
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        if (usb != null) usb.aoEvento(event);
        CharSequence pkg = event.getPackageName();
        // Privacidade: ignora tudo que não for Shopee/TikTok (o próprio app também não precisa ser observado).
        if (!Plataforma.conhecido(pkg)) return;
        MacroRecorder g = gravador;
        if (g == null) return; // não está gravando: não faz nada com o evento
        if (!Plataforma.pertence(g.plataforma(), pkg)) return; // grava só o app da rede escolhida
        int[] t = tamanhoTela();
        int tipo = event.getEventType();
        if (tipo == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED || tipo == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED) {
            // guarda os botões da tela enquanto existem (o toque pode trocar a tela antes do evento chegar)
            try {
                AccessibilityNodeInfo raiz = getRootInActiveWindow();
                g.fotografar(raiz, t[0], t[1], tipo == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED);
                if (raiz != null && Plataforma.pertence(g.plataforma(), raiz.getPackageName()))
                    Diagnostico.salvarTela(this, raiz, "aprender", false);
            } catch (RuntimeException ignored) {
            }
        }
        if (g.aoEvento(event, t[0], t[1])) {
            int n = g.quantidade();
            atualizarTextoOverlay(n);
            Notificacoes.gravando(this, g.plataforma(), n);
        }
    }

    // ------------------------------------------------------------------ utilidades

    @SuppressWarnings("deprecation")
    int[] tamanhoTela() {
        DisplayMetrics dm = new DisplayMetrics();
        WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        if (wm != null) wm.getDefaultDisplay().getRealMetrics(dm);
        else dm = getResources().getDisplayMetrics();
        return new int[]{dm.widthPixels, dm.heightPixels};
    }

    /** Abre o app (Shopee/TikTok) sempre na tela inicial, igual na gravação. Só aceita pacotes conhecidos. */
    boolean abrirApp(String pacote) {
        if (!Plataforma.conhecido(pacote)) return false;
        Intent i = getPackageManager().getLaunchIntentForPackage(pacote);
        if (i == null) return false;
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        try {
            startActivity(i);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Abre o app da rede pelo "Compartilhar" com o ARQUIVO exato do vídeo (o app abre já com ele). */
    boolean compartilharVideo(String pacote, String uri) {
        if (!Plataforma.conhecido(pacote) || uri == null || !uri.startsWith("content://")) return false;
        Intent i = new Intent(Intent.ACTION_SEND).setType("video/mp4").setPackage(pacote)
                .putExtra(Intent.EXTRA_STREAM, android.net.Uri.parse(uri));
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            startActivity(i);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Abre um endereço (ex.: página do produto) direto no app da rede. Só pacotes conhecidos. */
    boolean abrirUrl(String pacote, String url) {
        if (!Plataforma.conhecido(pacote) || url == null || !url.startsWith("https://")) return false;
        Intent i = new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)).setPackage(pacote);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        try {
            startActivity(i);
            return true;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** Copia texto para a área de transferência (executa na thread principal e espera). */
    void copiarTexto(String rotulo, String texto) {
        Runnable r = () -> {
            try {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText(rotulo, texto == null ? "" : texto));
            } catch (RuntimeException ignored) {
            }
        };
        if (Looper.myLooper() == Looper.getMainLooper()) {
            r.run();
            return;
        }
        CountDownLatch l = new CountDownLatch(1);
        principal.post(() -> {
            try {
                r.run();
            } finally {
                l.countDown();
            }
        });
        try {
            l.await(3, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // ------------------------------------------------------------------ gravação

    boolean gravando() {
        return gravador != null;
    }

    String plataformaGravando() {
        MacroRecorder g = gravador;
        return g == null ? null : g.plataforma();
    }

    boolean postando() {
        Thread t = threadPostagem;
        return t != null && t.isAlive();
    }

    /** Deve ser chamado na thread principal. */
    String iniciarGravacao(VideoFila referencia, String plataforma) {
        plataforma = Plataforma.normalizar(plataforma);
        if (postando()) return "Espere a postagem atual terminar antes de gravar.";
        if (gravador != null) return "A gravação já está em andamento.";
        String pacote = Plataforma.pacoteInstalado(this, plataforma, null);
        if (pacote == null) return "O app " + Plataforma.daRede(plataforma) + " não está instalado neste celular.";
        gravador = new MacroRecorder(referencia, plataforma);
        Diagnostico.limparTelas(this);
        if (referencia != null && !referencia.legenda.isEmpty()) copiarTexto("Legenda", referencia.legendaPara(plataforma));
        mostrarOverlay();
        Notificacoes.gravando(this, plataforma, 0);
        if (!abrirApp(pacote)) {
            gravador = null;
            removerOverlay();
            Notificacoes.cancelar(this, Notificacoes.ID_GRAVANDO);
            return "Não consegui abrir o app " + Plataforma.daRede(plataforma) + ".";
        }
        Eventos.notificar();
        return "Gravando… faça a postagem " + Plataforma.naRede(plataforma) + " e toque em “Parar gravação” no final.";
    }

    /** Encerra a gravação, salva a macro e abre a lista de passos. */
    void pararGravacao() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            principal.post(this::pararGravacao);
            return;
        }
        MacroRecorder g = gravador;
        gravador = null;
        removerOverlay();
        Notificacoes.cancelar(this, Notificacoes.ID_GRAVANDO);
        if (g == null) return;
        Macro m = g.finalizar();
        String aviso;
        if (m.vazia()) {
            aviso = "Nenhum passo foi gravado " + Plataforma.naRede(m.plataforma) + ". A macro anterior foi mantida.";
        } else {
            try {
                m.salvar(this);
                Diagnostico.salvarMacro(this, m);
                aviso = "Macro " + Plataforma.daRede(m.plataforma) + " salva com " + m.passos.size() + " passos.";
            } catch (IOException e) {
                aviso = "Não consegui salvar a macro: " + e.getMessage();
            }
        }
        Intent i = new Intent(this, MacroActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP)
                .putExtra(MacroActivity.EXTRA_AVISO, aviso)
                .putExtra(MacroActivity.EXTRA_PLATAFORMA, m.plataforma);
        try {
            startActivity(i);
        } catch (RuntimeException e) {
            Notificacoes.aviso(this, "Gravação encerrada", aviso);
        }
        Eventos.notificar();
    }

    private void mostrarOverlay() {
        if (overlay != null) return;
        WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        if (wm == null) return;
        Button b = new Button(this);
        b.setText("■ Parar gravação");
        b.setAllCaps(false);
        b.setTextColor(0xFFFFFFFF);
        b.setTextSize(13);
        GradientDrawable fundo = new GradientDrawable();
        fundo.setColor(0xE6C62828);
        fundo.setCornerRadius(40f);
        b.setBackground(fundo);
        int pad = Math.round(10 * getResources().getDisplayMetrics().density);
        b.setPadding(pad * 2, pad, pad * 2, pad);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.START;
        lp.x = 0;
        lp.y = tamanhoTela()[1] * 2 / 5;
        b.setOnTouchListener(new View.OnTouchListener() {
            float toqueX, toqueY;
            int inicioX, inicioY;
            boolean moveu;

            @Override
            public boolean onTouch(View v, MotionEvent ev) {
                switch (ev.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        toqueX = ev.getRawX();
                        toqueY = ev.getRawY();
                        inicioX = lp.x;
                        inicioY = lp.y;
                        moveu = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = ev.getRawX() - toqueX, dy = ev.getRawY() - toqueY;
                        if (Math.abs(dx) > 15 || Math.abs(dy) > 15) moveu = true;
                        if (moveu) {
                            lp.x = Math.max(0, inicioX + (int) dx);
                            lp.y = Math.max(0, inicioY + (int) dy);
                            try {
                                wm.updateViewLayout(v, lp);
                            } catch (RuntimeException ignored) {
                            }
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!moveu) pararGravacao();
                        return true;
                    default:
                        return false;
                }
            }
        });
        try {
            wm.addView(b, lp);
            overlay = b;
        } catch (RuntimeException e) {
            overlay = null; // sem botão flutuante; a notificação continua servindo para parar
        }
    }

    private void atualizarTextoOverlay(int passos) {
        Button b = overlay;
        if (b != null) b.setText("■ Parar gravação (" + passos + ")");
    }

    private void removerOverlay() {
        Button b = overlay;
        overlay = null;
        if (b == null) return;
        try {
            WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
            if (wm != null) wm.removeView(b);
        } catch (RuntimeException ignored) {
        }
    }

    // ------------------------------------------------------------------ postagem (repetição)

    synchronized String iniciarPostagem(final VideoFila v, final Macro m, final boolean automatico) {
        if (gravador != null) return "Termine a gravação antes de postar.";
        if (postando()) return "Já existe uma postagem em andamento.";
        if (m == null || m.vazia()) return "Grave a postagem primeiro em “Aprender”.";
        Thread t = new Thread(() -> executarPostagem(v, m, automatico), "fabrica-postagem");
        threadPostagem = t;
        t.start();
        Eventos.notificar();
        return "Postando “" + v.produto + "” " + Plataforma.naRede(m.plataforma) + "…";
    }

    synchronized boolean iniciarUsb(Runnable tarefa) {
        if (instancia != this || gravando() || postando() || !PostagemControle.telaLiberada(this)) return false;
        threadPostagem = new Thread(tarefa, "fabrica-shopee-usb");
        threadPostagem.start();
        return true;
    }

    MacroPlayer.Resultado executarUsb(Macro m, java.util.Map<String, String> vars, MacroPlayer.Progresso progresso) {
        if (instancia != this || Thread.currentThread().isInterrupted())
            return new MacroPlayer.Resultado(false, 0, "Serviço de acessibilidade interrompido.");
        MacroPlayer p = new MacroPlayer(this, m, vars, progresso, true);
        player = p;
        try {
            return p.executar();
        } finally {
            player = null;
        }
    }

    void pararPostagem() {
        MacroPlayer p = player;
        if (p != null) p.cancelar();
        Thread t = threadPostagem;
        if (t != null) t.interrupt();
    }

    private void executarPostagem(VideoFila v, Macro m, boolean automatico) {
        Context c = getApplicationContext();
        String pl = m.plataforma;
        String rede = Plataforma.nome(pl);
        PostagemControle.reportar(c, v.id, pl, "postando", "Celular iniciou a postagem " + Plataforma.naRede(pl));
        Notificacoes.postando(c, rede, "Preparando o vídeo “" + v.produto + "”…");
        String uriVideo;
        try {
            Galeria.Item it = Galeria.localizar(c, v.id);
            if (it == null || (v.tamanho > 0 && it.tamanho != v.tamanho)) {
                if (it != null) Galeria.apagar(c, it);
                it = Galeria.baixar(c, v);
            }
            it = Galeria.tornarMaisRecente(c, v.id);
            Prefs.atualizarLocal(c, v.id, "uri", it.uri.toString());
            Prefs.atualizarLocal(c, v.id, "tamanho", it.tamanho);
            uriVideo = it.uri.toString();
        } catch (IOException e) {
            terminar(v, m, automatico, new MacroPlayer.Resultado(false, 0,
                    "Não consegui preparar o vídeo: " + CentralApi.mensagemAmigavel(e)));
            return;
        }
        copiarTexto("Legenda", v.legendaPara(pl));
        java.util.Map<String, String> vars = v.variaveis(pl);
        vars.put("{VIDEO_URI}", uriVideo); // o arquivo EXATO deste vídeo (TikTok abre por ele)
        MacroPlayer p = new MacroPlayer(this, m, vars, (numero, total, passo) -> {
            String txt = "Passo " + numero + " de " + total + ": " + passo.descricao();
            Notificacoes.postando(c, rede, "“" + v.produto + "”\n" + txt);
            PostagemControle.reportar(c, v.id, pl, "postando", txt);
        });
        player = p;
        // Shopee escolhe pela galeria: no álbum FabricaAfiliados fica visível SÓ o vídeo da vez.
        if (!m.compartilharVideo) Galeria.ocultarOutros(c, v.id);
        MacroPlayer.Resultado r;
        try {
            r = p.executar();
        } finally {
            player = null;
            Galeria.mostrarTodos(c);
        }
        terminar(v, m, automatico, r);
    }

    private void terminar(VideoFila v, Macro m, boolean automatico, MacroPlayer.Resultado r) {
        Context c = getApplicationContext();
        String pl = m.plataforma;
        String rede = Plataforma.nome(pl);
        Notificacoes.cancelar(c, Notificacoes.ID_POSTANDO);
        if (r.ok) {
            String etapa = "publicado".equals(m.resultado) ? "publicado" : "rascunho";
            String detalhe = "publicado".equals(etapa) ? "Publicado " + Plataforma.naRede(pl) + " pelo celular" : "Rascunho salvo " + Plataforma.naRede(pl) + " pelo celular";
            Notificacoes.aviso(c, "Postagem concluída (" + rede + ")", "“" + v.produto + "”: " + detalhe + ".");
            PostagemControle.reportar(c, v.id, pl, etapa, detalhe);
        } else {
            String detalhe = r.passo > 0 ? "Parei no passo " + r.passo + ": " + r.mensagem : r.mensagem;
            Notificacoes.erro(c, rede, "“" + v.produto + "” — " + detalhe);
            PostagemControle.reportar(c, v.id, pl, "erro", detalhe);
        }
        PostagemControle.aoTerminar(c, v, pl, r.ok, automatico);
        Eventos.notificar();
    }
}
