package br.fabricaafiliados.celular;

import android.content.Context;
import android.content.Intent;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * Pega o SEU link de afiliado pelo app da Shopee (enquanto não há API):
 * abre o produto → ícone Compartilhar → "Copiar link" (folha "Compartilhe Links para Ganhar Comissão")
 * → a LinkActivity lê o link copiado → manda para a Central, que confere produto + ID de afiliado.
 */
final class LinkAfiliado {
    private LinkAfiliado() {}

    static final String SHOPEE = "com.shopee.br";

    /** Recebe o texto lido da área de transferência pela LinkActivity. */
    private static volatile CountDownLatch espera;
    private static volatile String lido;

    static void entregarClipboard(String texto) {
        lido = texto;
        CountDownLatch l = espera;
        if (l != null) l.countDown();
    }

    /** Macro fixa (telas da Shopee 3.85): Compartilhar → Copiar link. */
    static Macro macro(String url) {
        Macro m = new Macro();
        m.plataforma = Plataforma.SHOPEE;
        m.pacote = SHOPEE;
        m.abrirUrl = url;
        Macro.Passo share = new Macro.Passo();
        share.viewId = SHOPEE + ":id/buttonActionBarIconItem";
        share.esq = 684; share.topo = 111; share.dir = 804; share.base = 231;
        share.telaL = 1080; share.telaA = 2400;
        share.gesto = true;
        share.esperaMs = 1500;
        m.passos.add(share);
        // confere que é a folha de AFILIADO (se não for, a conta não está no programa de afiliados)
        Macro.Passo conf = new Macro.Passo();
        conf.texto = "Comissão de Afiliados"; // só existe na folha de compartilhar de AFILIADO
        conf.verificar = true;
        m.passos.add(conf);
        Macro.Passo copiar = new Macro.Passo();
        copiar.texto = "Copiar link";
        copiar.esperaMs = 1200;
        m.passos.add(copiar);
        return m;
    }

    /** Busca os pedidos na Central e pega os links um por um. Rodar fora da thread principal. */
    static String processarPedidos(Context ctx, int max) {
        Context c = ctx.getApplicationContext();
        FabricaAccessibilityService svc = FabricaAccessibilityService.instancia;
        if (svc == null) return "Ative a acessibilidade do Fábrica Celular primeiro.";
        if (svc.postando()) return "Espere a postagem atual terminar.";
        JSONArray pedidos;
        try {
            pedidos = CentralApi.pedidosLink(c);
        } catch (IOException e) {
            return CentralApi.mensagemAmigavel(e);
        }
        if (pedidos == null || pedidos.length() == 0) return "Nenhum produto precisando de link de afiliado.";
        List<String> res = new ArrayList<>();
        int ok = 0;
        for (int i = 0; i < pedidos.length() && i < max; i++) {
            JSONObject p = pedidos.optJSONObject(i);
            if (p == null) continue;
            String id = p.optString("id"), url = p.optString("url"), nome = p.optString("produto");
            Notificacoes.postando(c, "Shopee", "Pegando link de afiliado: " + nome);
            String erro = pegarUm(svc, c, url);
            String link = erro == null ? lido : "";
            try {
                JSONObject r = CentralApi.enviarLink(c, id, link == null ? "" : link, erro == null ? "" : erro);
                if (r != null && r.optBoolean("ok")) {
                    ok++;
                    res.add("✔ " + nome);
                } else {
                    res.add("✖ " + nome + ": " + (r == null ? "sem resposta" : r.optString("erro", erro == null ? "" : erro)));
                }
            } catch (IOException e) {
                res.add("✖ " + nome + ": " + CentralApi.mensagemAmigavel(e));
            }
        }
        Notificacoes.cancelar(c, Notificacoes.ID_POSTANDO);
        String resumo = "Links de afiliado: " + ok + " de " + Math.min(max, pedidos.length()) + " salvos na Central.";
        Notificacoes.aviso(c, "Links de afiliado", resumo + "\n" + String.join("\n", res));
        Eventos.notificar();
        return resumo + "\n" + String.join("\n", res);
    }

    /** null = deu certo (o link está em {@link #lido}); senão, a mensagem de erro. */
    private static String pegarUm(FabricaAccessibilityService svc, Context c, String url) {
        lido = null;
        MacroPlayer.Resultado r = new MacroPlayer(svc, macro(url), Collections.emptyMap(), null).executar();
        if (!r.ok) return "Parei no passo " + r.passo + ": " + r.mensagem;
        CountDownLatch l = new CountDownLatch(1);
        espera = l;
        Intent i = new Intent(c, LinkActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION);
        try {
            c.startActivity(i);
            if (!l.await(8, TimeUnit.SECONDS)) return "Não consegui ler o link copiado.";
        } catch (InterruptedException e) {
            return "Cancelado.";
        } catch (RuntimeException e) {
            return "Não consegui abrir a leitura do link: " + e.getMessage();
        } finally {
            espera = null;
        }
        String t = lido == null ? "" : lido.trim();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("https?://\\S+").matcher(t);
        if (!m.find()) return "O que foi copiado não é um link: " + Macro.resumir(t, 60);
        lido = m.group();
        return null;
    }
}
