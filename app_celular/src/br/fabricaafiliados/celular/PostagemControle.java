package br.fabricaafiliados.celular;

import android.app.KeyguardManager;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.provider.Settings;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Decide qual vídeo postar em qual rede, aplica o limite diário e informa a Central. */
final class PostagemControle {
    private PostagemControle() {}

    private static final ExecutorService REDE = Executors.newSingleThreadExecutor();
    private static final ExecutorService TRABALHO = Executors.newSingleThreadExecutor();
    private static final Handler PRINCIPAL = new Handler(Looper.getMainLooper());

    /** Envia o status para a Central em segundo plano, na ordem. Falhas de rede são ignoradas. */
    static void reportar(Context ctx, String id, String plataforma, String etapa, String detalhe) {
        final Context c = ctx.getApplicationContext();
        final String pl = Plataforma.normalizar(plataforma);
        REDE.execute(() -> {
            try {
                CentralApi.status(c, id, pl, etapa, detalhe);
                Prefs.atualizarStatusCache(c, id, pl, etapa);
                Eventos.notificar();
            } catch (IOException | RuntimeException ignored) {
            }
        });
    }

    static boolean acessibilidadeAtiva() {
        return FabricaAccessibilityService.instancia != null;
    }

    static boolean acessibilidadeMarcadaNasConfiguracoes(Context c) {
        try {
            String s = Settings.Secure.getString(c.getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
            return s != null && s.contains(c.getPackageName() + "/");
        } catch (RuntimeException e) {
            return false;
        }
    }

    static boolean baixadoNoCelular(Context c, VideoFila v) {
        return Prefs.local(c, v.id).has("uri");
    }

    /** A rede está habilitada para postar? A chave do TikTok vale para a postagem automática;
     *  "Fazer tudo agora" (lote) sempre salva nas duas redes, como o botão promete. */
    static boolean redeAtiva(Context c, String plataforma) {
        return lote || !Plataforma.TIKTOK.equals(plataforma) || Prefs.tiktokAtivo(c);
    }

    /** Este vídeo pode ser postado nesta rede? */
    static boolean elegivel(Context c, VideoFila v, String pl, boolean automatico) {
        if (!baixadoNoCelular(c, v) || !v.pendente(pl)) return false;
        if (Prefs.marcaLocal(c, v.id, "postado", pl)) return false;
        if (!automatico) return true;
        if (Prefs.marcaLocal(c, v.id, "tentado", pl)) return false;
        if (lote) return true; // no lote, "erro"/"postando" antigos da Central não bloqueiam (tentado já impede loop)
        String st = v.statusEm(pl);
        return !"erro".equals(st) && !"postando".equals(st);
    }

    /** Próximo vídeo a postar nesta rede (manual): "baixado" primeiro, depois qualquer pendente no celular. */
    static VideoFila escolherProximo(Context c, String pl) {
        List<VideoFila> lista = VideoFila.doCache(c);
        for (VideoFila v : lista)
            if (elegivel(c, v, pl, false) && "baixado".equals(v.statusEm(pl))) return v;
        for (VideoFila v : lista)
            if (elegivel(c, v, pl, false)) return v;
        return null;
    }

    /** Vídeo usado como referência na gravação (para detectar {LEGENDA} e {BUSCA}). */
    static VideoFila videoReferencia(Context c, String pl) {
        VideoFila v = escolherProximo(c, pl);
        if (v != null) return v;
        List<VideoFila> lista = VideoFila.doCache(c);
        for (VideoFila x : lista) if (baixadoNoCelular(c, x)) return x;
        return lista.isEmpty() ? null : lista.get(0);
    }

    static boolean telaLiberada(Context c) {
        PowerManager pm = (PowerManager) c.getSystemService(Context.POWER_SERVICE);
        KeyguardManager km = (KeyguardManager) c.getSystemService(Context.KEYGUARD_SERVICE);
        boolean ligada = pm == null || pm.isInteractive();
        boolean travada = km != null && km.isKeyguardLocked();
        return ligada && !travada;
    }

    /** Postagem manual do próximo vídeo na rede. Devolve mensagem para mostrar. */
    static String postarProximo(Context c, String pl) {
        pl = Plataforma.normalizar(pl);
        VideoFila v = escolherProximo(c, pl);
        if (v == null)
            return "Nenhum vídeo baixado aguardando postagem " + Plataforma.naRede(pl) + ". Toque em “Sincronizar agora”.";
        return postarVideo(c, v, pl, false);
    }

    static String postarVideo(Context c, VideoFila v, String pl, boolean automatico) {
        pl = Plataforma.normalizar(pl);
        FabricaAccessibilityService s = FabricaAccessibilityService.instancia;
        if (s == null) return "Ative a acessibilidade da Fábrica Celular primeiro (botão “Ativar acessibilidade”).";
        if (Plataforma.pacoteInstalado(c, pl, null) == null)
            return "O app " + Plataforma.daRede(pl) + " não está instalado neste celular.";
        Macro m = Macro.carregar(c, pl);
        if (m == null || m.vazia())
            return "Grave a postagem " + Plataforma.daRede(pl) + " primeiro em “Aprender " + Plataforma.nome(pl) + "”.";
        Notificacoes.cancelar(c, Notificacoes.ID_TOQUE);
        return s.iniciarPostagem(v, m, automatico);
    }

    /** "Fazer tudo agora": salva TODOS os vídeos da fila (Shopee e TikTok), um depois do outro. */
    static volatile boolean lote;

    static String postarTudo(Context ctx) {
        Context c = ctx.getApplicationContext();
        lote = true; // vale também para elegivel(): o lote dá mais uma chance aos que falharam
        // Tocar em "Fazer tudo" de novo = mais uma chance para o que falhou antes (uma vez por lote).
        for (VideoFila v : VideoFila.doCache(c))
            for (String pl : Plataforma.TODAS)
                if (Prefs.marcaLocal(c, v.id, "tentado", pl)) Prefs.definirMarcaLocal(c, v.id, "tentado", pl, false);
        if (proximaTarefaAuto(c, true) == null) {
            lote = false;
            return "Nenhum vídeo novo para salvar (tudo já foi feito).";
        }
        log("lote iniciado");
        agendarLote(c, 0);
        // Vigia: se em 40 s nada começou (nem está postando), tenta de novo e avisa o motivo.
        PRINCIPAL.postDelayed(() -> {
            FabricaAccessibilityService s = FabricaAccessibilityService.instancia;
            if (lote && (s == null || !s.postando())) {
                log("vigia: nada começou em 40 s, tentando de novo");
                agendarLote(c, 0);
            }
        }, 40000);
        int n = 0;
        for (VideoFila v : VideoFila.doCache(c))
            for (String pl : Plataforma.TODAS) if (redeAtiva(c, pl) && elegivel(c, v, pl, true)) n++;
        return "Salvando " + n + " rascunho(s) na Shopee e no TikTok, um de cada vez. Não mexa no celular até terminar.";
    }

    private static Object[] proximaTarefaAuto(Context c) {
        return proximaTarefaAuto(c, lote);
    }

    /** Próxima tarefa automática: para cada vídeo, Shopee primeiro e depois TikTok.
     *  No lote ("Fazer tudo agora") o limite diário não vale: a macro só salva RASCUNHO. */
    private static Object[] proximaTarefaAuto(Context c, boolean emLote) {
        boolean[] pronta = new boolean[Plataforma.TODAS.length];
        for (int i = 0; i < Plataforma.TODAS.length; i++) {
            String pl = Plataforma.TODAS[i];
            Macro m = Macro.carregar(c, pl);
            pronta[i] = redeAtiva(c, pl)
                    && (emLote || Prefs.postadosHoje(c, pl) < Prefs.maxDia(c))
                    && m != null && !m.vazia()
                    && Plataforma.pacoteInstalado(c, pl, m.pacote) != null;
        }
        for (VideoFila v : VideoFila.doCache(c))
            for (int i = 0; i < Plataforma.TODAS.length; i++) {
                String pl = Plataforma.TODAS[i];
                if (pronta[i] && elegivel(c, v, pl, true)) return new Object[]{v, pl};
            }
        return null;
    }

    static void log(String m) {
        android.util.Log.i("FabricaLote", m);
    }

    /** Roda aposSincronizar na fila de trabalho (depois de "atrasoMs"); nunca engole erro em silêncio. */
    static void agendarLote(Context c, long atrasoMs) {
        Runnable r = () -> TRABALHO.execute(() -> {
            try {
                aposSincronizar(c);
            } catch (Throwable e) {
                log("erro no lote: " + e);
                if (lote) {
                    lote = false;
                    Notificacoes.aviso(c, "Fábrica: o lote parou", "Erro inesperado: " + e + ". Toque em “Fazer tudo agora” de novo.");
                }
            }
        });
        if (atrasoMs <= 0) r.run();
        else PRINCIPAL.postDelayed(r, atrasoMs);
    }

    /** Chamado depois de cada sincronização: posta sozinho se "Postagem automática" estiver ligada. */
    static void aposSincronizar(Context ctx) {
        Context c = ctx.getApplicationContext();
        if (!Prefs.auto(c) && !lote) return;
        Object[] t = proximaTarefaAuto(c);
        log("próxima tarefa: " + (t == null ? "nenhuma" : ((VideoFila) t[0]).id + " / " + t[1]) + " (lote=" + lote + ")");
        if (t == null) {
            if (lote) {
                lote = false;
                Notificacoes.aviso(c, "Fábrica: rascunhos prontos",
                        "Terminei a fila. Confira em Shopee → Live e Vídeo → Rascunhos e no TikTok → Perfil → Rascunhos.");
            }
            return;
        }
        VideoFila v = (VideoFila) t[0];
        String pl = (String) t[1];
        String chave = v.id + "|" + pl;
        FabricaAccessibilityService s = FabricaAccessibilityService.instancia;
        if (s == null) {
            if (!chave.equals(Prefs.ultimoAvisoToque(c))) {
                Prefs.definirUltimoAvisoToque(c, chave);
                Notificacoes.aviso(c, "Postagem automática parada",
                        "Ative a acessibilidade da Fábrica Celular para postar os vídeos novos.");
            }
            return;
        }
        if (s.postando() || s.gravando()) {
            log("ocupado (postando=" + s.postando() + ", gravando=" + s.gravando() + ")");
            // No lote, uma postagem manual em andamento não encadeia a próxima: confere de novo depois.
            if (lote && s.postando()) agendarLote(c, 15000);
            else if (lote) Notificacoes.aviso(c, "Fábrica: lote em espera", "Termine a gravação do “Aprender” e toque em “Fazer tudo agora” de novo.");
            return;
        }
        if (!telaLiberada(c)) {
            log("tela bloqueada");
            if (!chave.equals(Prefs.ultimoAvisoToque(c))) {
                Prefs.definirUltimoAvisoToque(c, chave);
                Notificacoes.toqueParaPostar(c, v, pl);
            }
            return;
        }
        // Shopee: curte o produto antes (uma vez) para ele aparecer em “Minhas Curtidas” na hora de escolher.
        if (Plataforma.SHOPEE.equals(pl) && !v.urlProduto.isEmpty() && !Prefs.marcaLocal(c, v.id, "curtido", pl)) {
            Notificacoes.postando(c, "Shopee", "Curtindo o produto “" + v.produto + "” (para achá-lo certo)…");
            boolean ok = LinkAfiliado.curtir(s, v.urlProduto);
            log("curtir " + v.id + ": " + ok);
            Prefs.definirMarcaLocal(c, v.id, "curtido", pl, true); // mesmo se falhar: a postagem tem o plano B (busca)
        }
        Macro m = Macro.carregar(c, pl);
        String r = m == null ? "sem macro " + pl : s.iniciarPostagem(v, m, true);
        log("iniciar: " + r);
        if (lote && !s.postando()) {
            if (r.startsWith("Já existe")) {
                agendarLote(c, 15000); // outra postagem terminou neste instante: tenta de novo
            } else {
                lote = false;
                Notificacoes.aviso(c, "Fábrica: não consegui começar", r);
            }
        }
    }

    static void aoTerminar(Context ctx, VideoFila v, String pl, boolean ok, boolean automatico) {
        final Context c = ctx.getApplicationContext();
        if (ok) {
            Prefs.definirMarcaLocal(c, v.id, "postado", pl, true);
            Prefs.contarPostagemHoje(c, pl);
        } else if (automatico) {
            Prefs.definirMarcaLocal(c, v.id, "tentado", pl, true); // não tenta de novo sozinho
        }
        log("terminou " + v.id + " / " + pl + " ok=" + ok + " auto=" + automatico);
        // Próxima tarefa (TikTok do mesmo vídeo ou próximo vídeo), uma de cada vez, depois de uma pausa.
        // No lote, até uma postagem manual (botão do TikTok) continua a fila.
        if (automatico || lote) agendarLote(c, 10000);
    }
}
