package br.fabricaafiliados.celular;

import android.content.Context;

import org.json.JSONObject;

import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/** Busca a fila na Central e baixa os vídeos novos para a galeria. Bloqueante: rodar fora da thread principal. */
final class Sincronizador {
    private Sincronizador() {}

    private static final AtomicBoolean RODANDO = new AtomicBoolean(false);

    static boolean rodando() {
        return RODANDO.get();
    }

    /** Nunca lança exceção; devolve um resumo em português. */
    static String sincronizar(Context ctx, boolean podePostar) {
        Context c = ctx.getApplicationContext();
        if (!Prefs.pareado(c)) return "O celular ainda não está pareado com a Central.";
        if (!RODANDO.compareAndSet(false, true)) return "Já existe uma sincronização em andamento.";
        String resumo;
        try {
            resumo = executar(c);
        } catch (Throwable t) {
            resumo = "Erro inesperado na sincronização: " + t;
        } finally {
            RODANDO.set(false);
            Notificacoes.cancelar(c, Notificacoes.ID_BAIXANDO);
        }
        Prefs.registrarSync(c, resumo);
        Eventos.notificar();
        if (podePostar) {
            try {
                PostagemControle.aposSincronizar(c);
            } catch (Throwable ignored) {
            }
        }
        return resumo;
    }

    private static String executar(Context c) {
        Galeria.mostrarTodos(c); // se uma postagem foi interrompida, devolve os vídeos escondidos
        JSONObject fila;
        try {
            fila = CentralApi.fila(c);
        } catch (IOException e) {
            return CentralApi.mensagemAmigavel(e);
        }
        Prefs.definirFilaJson(c, fila.toString());
        Prefs.aplicarSugestaoCentral(c, fila);
        Prefs.aplicarConexao(c, fila.optJSONObject("conexao")); // mesma rede / Tailscale (escolha da Central)
        Eventos.notificar();

        List<VideoFila> vids = VideoFila.daFila(fila.toString());
        List<VideoFila> aBaixar = new ArrayList<>();
        int jaNoCelular = 0;
        for (VideoFila v : vids) {
            // A Central reabriu o vídeo (status pendente/baixado): tira a marca local de "já postado".
            // Uma postagem de verdade sempre deixa "postando"/"rascunho"/"publicado" na Central.
            for (String pl : Plataforma.TODAS) {
                String st = v.statusEm(pl);
                if (v.pendente(pl) && ("pendente".equals(st) || "baixado".equals(st))
                        && Prefs.marcaLocal(c, v.id, "postado", pl)) {
                    Prefs.definirMarcaLocal(c, v.id, "postado", pl, false);
                    Prefs.definirMarcaLocal(c, v.id, "tentado", pl, false);
                }
            }
            if (!v.pendenteEmAlguma()) continue; // já postado em todas as redes
            Galeria.Item it = Galeria.localizar(c, v.id);
            if (it != null && (v.tamanho <= 0 || it.tamanho == v.tamanho)) {
                Prefs.atualizarLocal(c, v.id, "uri", it.uri.toString());
                Prefs.atualizarLocal(c, v.id, "tamanho", it.tamanho);
                jaNoCelular++;
                for (String pl : Plataforma.TODAS)
                    if (v.pendente(pl) && "pendente".equals(v.statusEm(pl)))
                        PostagemControle.reportar(c, v.id, pl, "baixado", "Vídeo já estava na galeria do celular");
                continue;
            }
            if (it != null) Galeria.apagar(c, it); // tamanho diferente: vídeo foi refeito no PC
            Prefs.atualizarLocal(c, v.id, "uri", null);
            aBaixar.add(v);
        }

        int ok = 0;
        String ultimoErro = null;
        for (int i = 0; i < aBaixar.size(); i++) {
            VideoFila v = aBaixar.get(i);
            Notificacoes.baixando(c, "Vídeo " + (i + 1) + " de " + aBaixar.size() + ": " + v.produto);
            try {
                Galeria.Item it = Galeria.baixar(c, v);
                Prefs.atualizarLocal(c, v.id, "uri", it.uri.toString());
                Prefs.atualizarLocal(c, v.id, "tamanho", it.tamanho);
                for (String pl : Plataforma.TODAS) {
                    Prefs.definirMarcaLocal(c, v.id, "postado", pl, false);
                    Prefs.definirMarcaLocal(c, v.id, "tentado", pl, false);
                }
                ok++;
                for (String pl : Plataforma.TODAS) {
                    String st = v.statusEm(pl);
                    if (!v.pendente(pl) || !("pendente".equals(st) || "erro".equals(st))) continue;
                    try {
                        CentralApi.status(c, v.id, pl, "baixado", "Vídeo salvo na galeria do celular");
                        Prefs.atualizarStatusCache(c, v.id, pl, "baixado");
                    } catch (CentralApi.NaoAutorizado e) {
                        throw e;
                    } catch (IOException ignored) {
                    }
                }
                Eventos.notificar();
            } catch (CentralApi.NaoAutorizado e) {
                return e.getMessage();
            } catch (IOException e) {
                ultimoErro = v.produto + ": " + CentralApi.mensagemAmigavel(e);
            }
        }
        if (ok > 0) Notificacoes.novosVideos(c, ok);

        String hora = new SimpleDateFormat("HH:mm", Locale.getDefault()).format(new Date());
        StringBuilder sb = new StringBuilder();
        sb.append("Sincronizado às ").append(hora).append(": ").append(vids.size())
                .append(vids.size() == 1 ? " vídeo na fila" : " vídeos na fila");
        if (ok > 0) sb.append(", ").append(ok).append(ok == 1 ? " baixado agora" : " baixados agora");
        if (jaNoCelular > 0) sb.append(", ").append(jaNoCelular).append(" já no celular");
        sb.append('.');
        if (ultimoErro != null) sb.append("\nFalha ao baixar ").append(ultimoErro);
        String macros = importarMacros(c);
        if (!macros.isEmpty()) sb.append('\n').append(macros);
        return sb.toString();
    }

    /** Se a Central tiver uma macro mais nova (feita/corrigida no PC), troca a do celular. */
    private static String importarMacros(Context c) {
        JSONObject todas;
        try {
            todas = CentralApi.macros(c);
        } catch (IOException | RuntimeException e) {
            return ""; // Central antiga sem a rota: ignora
        }
        if (todas == null) return "";
        StringBuilder sb = new StringBuilder();
        for (String pl : Plataforma.TODAS) {
            JSONObject o = todas.optJSONObject(pl);
            if (o == null) continue;
            Macro nova = Macro.deJson(o);
            nova.plataforma = pl;
            if (nova.vazia()) continue;
            Macro atual = Macro.carregar(c, pl);
            if (atual != null && atual.criadaEm >= nova.criadaEm) continue;
            try {
                nova.salvar(c);
                Diagnostico.salvarMacro(c, nova);
                sb.append("Macro ").append(Plataforma.daRede(pl)).append(" atualizada pela Central (")
                        .append(nova.passos.size()).append(" passos). ");
            } catch (IOException ignored) {
            }
        }
        return sb.toString().trim();
    }
}
