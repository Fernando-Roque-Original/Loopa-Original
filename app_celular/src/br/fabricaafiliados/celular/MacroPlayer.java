package br.fabricaafiliados.celular;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Path;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Repete a macro gravada no app da rede (Shopee ou TikTok). Roda em uma thread própria (nunca na principal).
 * Só procura e toca em elementos de janelas dos pacotes da rede da macro.
 */
final class MacroPlayer {
    static final long ESPERA_NO_MS = 15000;
    static final long ESPERA_APOS_ROLAR_MS = 5000;
    static final long PAUSA_ENTRE_PASSOS_MS = 1200;
    private static final int LIMITE_NOS = 5000;

    interface Progresso {
        void passo(int numero, int total, Macro.Passo p);
    }

    static final class Resultado {
        final boolean ok;
        final int passo;
        final String mensagem;

        Resultado(boolean ok, int passo, String mensagem) {
            this.ok = ok;
            this.passo = passo;
            this.mensagem = mensagem;
        }
    }

    private static final class Cancelado extends Exception {
    }

    private interface Filtro {
        boolean aceita(AccessibilityNodeInfo n);
    }

    private final FabricaAccessibilityService svc;
    private final Macro macro;
    private final Map<String, String> vars;
    private final Progresso progresso;
    private final boolean usb;
    private volatile boolean cancelado;
    private int telaL, telaA;
    private final Map<String, Rect> zonas = new HashMap<>();
    private final java.util.Set<String> desativados = new java.util.HashSet<>();

    MacroPlayer(FabricaAccessibilityService svc, Macro macro, Map<String, String> vars, Progresso progresso) {
        this(svc, macro, vars, progresso, false);
    }

    MacroPlayer(FabricaAccessibilityService svc, Macro macro, Map<String, String> vars, Progresso progresso, boolean usb) {
        this.svc = svc;
        this.usb = usb;
        this.macro = macro;
        this.vars = vars;
        this.progresso = progresso;
    }

    void cancelar() {
        cancelado = true;
    }

    Resultado executar() {
        try {
            int[] t = svc.tamanhoTela();
            telaL = t[0];
            telaA = t[1];
            String erroCalibracao = carregarZonas();
            if (erroCalibracao != null) return new Resultado(false, 0, erroCalibracao);
            String pacote = Plataforma.pacoteInstalado(svc, macro.plataforma, macro.pacote);
            boolean aberto;
            if (pacote != null && macro.compartilharVideo) {
                String uri = vars.get("{VIDEO_URI}");
                if (uri == null || uri.isEmpty()) return new Resultado(false, 0, "Não sei qual é o arquivo do vídeo para compartilhar.");
                aberto = svc.compartilharVideo(pacote, uri);
            } else {
                aberto = pacote != null && (macro.abrirUrl.isEmpty() ? svc.abrirApp(pacote) : svc.abrirUrl(pacote, macro.abrirUrl));
            }
            if (!aberto)
                return new Resultado(false, 0, "Não consegui abrir o app " + Plataforma.daRede(macro.plataforma) + ". Ele está instalado?");
            if (!esperarApp()) return new Resultado(false, 0, "O app " + Plataforma.daRede(macro.plataforma) + " não apareceu na tela (o celular está desbloqueado?).");
            dormir(2500); // tempo para a tela inicial carregar
            int total = macro.passos.size();
            for (int i = 0; i < total; i++) {
                Macro.Passo p = macro.passos.get(i);
                if (usb && !p.zonaUsb.isEmpty() && desativados.contains(p.zonaUsb)) {
                    continue;
                }
                if (progresso != null) progresso.passo(i + 1, total, p);
                String erro = executarPasso(p);
                if (erro != null) return new Resultado(false, i + 1, erro);
                dormir(PAUSA_ENTRE_PASSOS_MS + p.esperaMs + (usb ? sorteio(80, 450) : 0));
            }
            return new Resultado(true, total, "Macro executada com sucesso.");
        } catch (Cancelado e) {
            return new Resultado(false, 0, "Postagem cancelada por você.");
        } catch (RuntimeException e) {
            return new Resultado(false, 0, "Erro inesperado ao repetir a macro: " + e);
        }
    }

    private String carregarZonas() {
        desativados.clear();
        JSONObject cfg = macro.calibracaoUsb;
        if (cfg != null) {
            JSONArray desat = cfg.optJSONArray("desativados");
            if (desat != null) {
                for (int i = 0; i < desat.length(); i++) {
                    String d = desat.optString(i, "");
                    if (!d.isEmpty()) desativados.add(d);
                }
            }
        }
        JSONObject areas = cfg == null ? null : cfg.optJSONObject("zonas");
        if (!usb || areas == null || areas.length() == 0) return null;
        JSONArray tela = cfg.optJSONArray("tela");
        if (cfg.optInt("mapa") != macro.versaoCalibracao || tela == null
                || tela.optInt(0) != telaL || tela.optInt(1) != telaA)
            return "A calibração não corresponde à tela ou ao mapa desta Shopee. Atualize as zonas na Central.";
        for (Macro.Passo p : macro.passos) {
            if (p.zonaUsb.isEmpty() || !areas.has(p.zonaUsb)) continue;
            JSONArray r = areas.optJSONArray(p.zonaUsb);
            if (r == null || r.length() != 4)
                return "Zona inválida para “" + p.nomeAlvo() + "”.";
            double esq = r.optDouble(0), topo = r.optDouble(1), dir = r.optDouble(2), base = r.optDouble(3);
            if (!(0 <= esq && esq < dir && dir <= 1 && 0 <= topo && topo < base && base <= 1))
                return "Zona inválida para “" + p.nomeAlvo() + "”.";
            zonas.put(p.zonaUsb, new Rect((int) Math.round(telaL * esq), (int) Math.round(telaA * topo),
                    (int) Math.round(telaL * dir), (int) Math.round(telaA * base)));
        }
        return null;
    }

    private static int sorteio(int min, int max) {
        return ThreadLocalRandom.current().nextInt(min, max + 1);
    }

    // ------------------------------------------------------------------ passos

    private String executarPasso(Macro.Passo p) throws Cancelado {
        comecaAtual = p.comeca;
        try {
            return executarPasso0(p);
        } finally {
            comecaAtual = false;
        }
    }

    /** Passo atual aceita texto/desc que só COMEÇA com o gravado. */
    private boolean comecaAtual;

    /** Desliza a tela para cima até achar o alvo (listas que só criam o item quando ele aparece). */
    private void rolarAteAchar(Macro.Passo p) throws Cancelado {
        for (int i = 0; i < p.rolar; i++) {
            dormir(i == 0 ? 1200 : 0);
            if (buscar(p) != null) return;
            int x = telaL > 0 ? telaL / 2 : 540, a = telaA > 0 ? telaA : 2400;
            if (usb) {
                x = (int) (telaL * sorteio(44, 56) / 100.0);
                deslizar(x, a * sorteio(79, 85) / 100, x, a * sorteio(47, 54) / 100, sorteio(360, 580));
                dormir(900 + sorteio(80, 420));
            } else {
                deslizar(x, (int) (a * 0.82), x, (int) (a * 0.50), 450);
                dormir(900);
            }
        }
    }

    /** Chave já ligada? Olha o próprio nó, os filhos e o pai (o Switch costuma ser filho da linha). */
    private static boolean jaLigado(AccessibilityNodeInfo n) {
        if (n == null) return false;
        if (n.isCheckable()) return n.isChecked();
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo f = n.getChild(i);
            if (f != null && f.isCheckable()) return f.isChecked();
            if (f != null) for (int j = 0; j < f.getChildCount(); j++) {
                AccessibilityNodeInfo g = f.getChild(j);
                if (g != null && g.isCheckable()) return g.isChecked();
            }
        }
        AccessibilityNodeInfo pai = n.getParent();
        return pai != null && pai.isCheckable() && pai.isChecked();
    }

    private String executarPasso0(Macro.Passo p) throws Cancelado {
        if (Macro.TIPO_VOLTAR.equals(p.tipo)) {
            // "voltar" com alvo: só volta se o alvo (ex.: a folha aberta) estiver na tela
            if ((!p.texto.isEmpty() || !p.desc.isEmpty() || !p.viewId.isEmpty()) && buscar(p) == null) return null;
            return svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) ? null : "não consegui apertar Voltar.";
        }
        if (p.rolar > 0) rolarAteAchar(p);
        if (p.verificar) { // confere que um texto CONTENDO p.texto está na tela (até 15 s)
            if (usb) return esperarNo(p) != null ? null : "Não encontrei “" + p.nomeAlvo() + "” na tela.";
            String alvo = norm(p.texto);
            long fim = SystemClock.uptimeMillis() + ESPERA_NO_MS;
            while (SystemClock.uptimeMillis() < fim) {
                for (AccessibilityNodeInfo n : coletarNos())
                    if (norm(n.getText()).contains(alvo) || norm(n.getContentDescription()).contains(alvo)) return null;
                dormir(500);
            }
            for (AccessibilityNodeInfo r : raizesDoApp()) Diagnostico.salvarTela(svc, r, "falhou", true);
            return "não encontrei “" + p.texto + "” na tela " + Plataforma.daRede(macro.plataforma) + ".";
        }
        if (p.opcional) {
            AccessibilityNodeInfo o = null;
            long fim = SystemClock.uptimeMillis() + 4000;
            while (o == null && SystemClock.uptimeMillis() < fim) {
                o = buscar(p);
                if (o == null) dormir(400);
            }
            if (o == null) return null; // passo opcional: não apareceu, segue
        }
        AccessibilityNodeInfo n = esperarNo(p);
        if (n == null && !usb && !p.reservaAba.isEmpty()) n = planoB(p);
        if (n == null && usb && !p.zonaUsb.isEmpty() && zonas.containsKey(p.zonaUsb)) {
            Rect zona = zonas.get(p.zonaUsb);
            if (zona != null) {
                dormir(250);
                int x = sorteio(zona.left, zona.right - 1), y = sorteio(zona.top, zona.bottom - 1);
                return gesto(x, y, sorteio(65, 120)) ? null : "não consegui tocar na área de “" + p.nomeAlvo() + "”.";
            }
        }
        if (n == null) {
            // guarda como estava a tela para corrigir a macro depois (pasta diagnostico)
            for (AccessibilityNodeInfo r : raizesDoApp()) Diagnostico.salvarTela(svc, r, "falhou", true);
            Diagnostico.salvarTexto(svc, "falha_busca.txt", explicarBusca(p));
        }
        if (n == null) return "não encontrei “" + p.nomeAlvo() + "” na tela " + Plataforma.daRede(macro.plataforma) + ".";
        if (p.verificar) return null; // só precisava estar na tela
        // TRAVA: macro de RASCUNHO nunca toca em "Publicar/Postar" (nem por engano de tela/posição).
        if (!"publicado".equals(macro.resultado) && ehBotaoPublicar(n)) {
            for (AccessibilityNodeInfo r : raizesDoApp()) Diagnostico.salvarTela(svc, r, "bloqueado", true);
            return "TRAVA DE SEGURANÇA: o passo ia tocar em “Publicar/Postar”. Parei sem tocar (esta macro só salva rascunho).";
        }
        Rect zona = zonas.get(p.zonaUsb);
        if (zona != null && (!n.refresh() || !cruzarZona(n, zona, new Rect())))
            return "O elemento “" + p.nomeAlvo() + "” está fora da zona calibrada.";
        if (p.ligar && jaLigado(n)) return null; // chave já ligada: tocar desligaria
        switch (p.tipo) {
            case Macro.TIPO_TEXTO: {
                String valor = Macro.substituir(p.valor, vars);
                if (p.enter) {
                    if (!digitar(n, valor)) return "não consegui escrever no campo “" + p.nomeAlvo() + "”.";
                    dormir(400);
                    return apertarEnter(n) ? null : "não consegui apertar Enter/Buscar no campo “" + p.nomeAlvo() + "”.";
                }
                return digitar(n, valor) ? null : "não consegui escrever no campo “" + p.nomeAlvo() + "”.";
            }
            case Macro.TIPO_TOQUE_LONGO:
                return tocarLongo(n) ? null : "não consegui fazer o toque longo em “" + p.nomeAlvo() + "”.";
            default:
                if (zona != null)
                    return tocarNaZona(n, zona) ? null : "Zona sem ponto seguro para “" + p.nomeAlvo() + "”.";
                if (p.gesto) {
                    Rect r = new Rect();
                    n.getBoundsInScreen(r);
                    return gesto(r.centerX(), r.centerY(), usb ? sorteio(65, 120) : 80) ? null : "não consegui tocar em “" + p.nomeAlvo() + "”.";
                }
                return clicar(n) ? null : "não consegui tocar em “" + p.nomeAlvo() + "”.";
        }
    }

    /**
     * Plano B da âncora (ex.: o produto não está em “Minhas Curtidas”): toca na aba reserva
     * (“Todos”), escreve a busca, aperta Buscar e procura o MESMO nome de novo (rolando).
     */
    private AccessibilityNodeInfo planoB(Macro.Passo p) throws Cancelado {
        AccessibilityNodeInfo aba = null;
        for (AccessibilityNodeInfo x : coletarNos())
            if (!x.isEditable() && norm(x.getText()).equals(norm(p.reservaAba))) { aba = x; break; }
        if (aba == null) return null;
        if (!clicar(aba)) {
            Rect r = new Rect();
            aba.getBoundsInScreen(r);
            gesto(r.centerX(), r.centerY(), 80);
        }
        dormir(2500);
        String busca = Macro.substituir(p.reservaBusca, vars);
        if (!busca.isEmpty()) {
            AccessibilityNodeInfo campo = null;
            for (AccessibilityNodeInfo x : coletarNos()) if (x.isEditable()) { campo = x; break; }
            if (campo == null || !digitar(campo, busca)) return null;
            dormir(400);
            apertarEnter(campo);
            dormir(4500);
        }
        if (p.rolar > 0) rolarAteAchar(p);
        return esperarNo(p);
    }

    private static final java.util.Set<String> PALAVRAS_PUBLICAR = new java.util.HashSet<>(java.util.Arrays.asList(
            "publicar", "postar", "post", "publish", "publicar agora", "postar agora", "compartilhar agora", "agendar"));

    /** O nó (ou um filho/neto dele, ex.: botão com ícone + texto) é um botão de publicar? */
    private static boolean ehBotaoPublicar(AccessibilityNodeInfo n) {
        if (n == null) return false;
        if (PALAVRAS_PUBLICAR.contains(norm(n.getText())) || PALAVRAS_PUBLICAR.contains(norm(n.getContentDescription())))
            return true;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo f = n.getChild(i);
            if (f == null) continue;
            if (PALAVRAS_PUBLICAR.contains(norm(f.getText())) || PALAVRAS_PUBLICAR.contains(norm(f.getContentDescription())))
                return true;
            for (int j = 0; j < f.getChildCount(); j++) {
                AccessibilityNodeInfo g = f.getChild(j);
                if (g != null && (PALAVRAS_PUBLICAR.contains(norm(g.getText())) || PALAVRAS_PUBLICAR.contains(norm(g.getContentDescription()))))
                    return true;
            }
        }
        return false;
    }

    /** Para o diagnóstico: o que a busca enxergou quando não achou o passo. */
    private String explicarBusca(Macro.Passo p) {
        StringBuilder sb = new StringBuilder();
        sb.append("passo: ").append(p.descricao()).append("\nviewId=").append(p.viewId)
                .append(" texto=").append(p.texto).append(" desc=").append(p.desc).append(" dica=").append(p.dica).append('\n');
        List<AccessibilityWindowInfo> janelas = null;
        try {
            janelas = svc.getWindows();
        } catch (RuntimeException ignored) {
        }
        sb.append("janelas: ").append(janelas == null ? "null" : janelas.size()).append('\n');
        if (janelas != null)
            for (AccessibilityWindowInfo w : janelas) {
                AccessibilityNodeInfo r = w.getRoot();
                sb.append(" - tipo=").append(w.getType()).append(" ativa=").append(w.isActive())
                        .append(" pacote=").append(r == null ? "sem raiz" : r.getPackageName()).append('\n');
            }
        List<AccessibilityNodeInfo> raizes = raizesDoApp();
        sb.append("raizes do app: ").append(raizes.size()).append('\n');
        int total = 0, visiveis = 0;
        ArrayDeque<AccessibilityNodeInfo> fila = new ArrayDeque<>(raizes);
        while (!fila.isEmpty() && total < LIMITE_NOS) {
            AccessibilityNodeInfo n = fila.poll();
            total++;
            if (n.isVisibleToUser()) visiveis++;
            String id = MacroRecorder.s(n.getViewIdResourceName());
            if (!p.viewId.isEmpty() && idBate(id, p.viewId))
                sb.append("ACHOU id visivel=").append(n.isVisibleToUser()).append(" enabled=").append(n.isEnabled()).append('\n');
            for (int i = 0; i < n.getChildCount(); i++) {
                AccessibilityNodeInfo f = n.getChild(i);
                if (f != null) fila.add(f);
            }
        }
        sb.append("nos: ").append(total).append(" visiveis: ").append(visiveis).append('\n');
        sb.append("buscar agora: ").append(buscar(p) != null).append('\n');
        return sb.toString();
    }

    private void checar() throws Cancelado {
        if (cancelado || Thread.currentThread().isInterrupted()) throw new Cancelado();
    }

    private void dormir(long ms) throws Cancelado {
        long fim = SystemClock.uptimeMillis() + ms;
        while (true) {
            checar();
            long falta = fim - SystemClock.uptimeMillis();
            if (falta <= 0) return;
            try {
                Thread.sleep(Math.min(falta, 200));
            } catch (InterruptedException e) {
                throw new Cancelado();
            }
        }
    }

    private boolean esperarApp() throws Cancelado {
        long fim = SystemClock.uptimeMillis() + ESPERA_NO_MS;
        while (SystemClock.uptimeMillis() < fim) {
            if (!raizesDoApp().isEmpty()) return true;
            dormir(400);
        }
        return false;
    }

    /** Espera até 15 s pelo nó; se não achar, rola a tela para frente uma vez e espera mais um pouco. */
    private AccessibilityNodeInfo esperarNo(Macro.Passo p) throws Cancelado {
        long fim = SystemClock.uptimeMillis() + ESPERA_NO_MS;
        boolean rolou = false;
        while (true) {
            checar();
            AccessibilityNodeInfo n = buscar(p);
            if (n != null) return n;
            if (SystemClock.uptimeMillis() >= fim) {
                if (rolou) return null;
                rolou = true;
                rolarParaFrente();
                fim = SystemClock.uptimeMillis() + ESPERA_APOS_ROLAR_MS;
            }
            dormir(500);
        }
    }

    // ------------------------------------------------------------------ busca de nós

    private List<AccessibilityNodeInfo> raizesDoApp() {
        if (usb) {
            AccessibilityNodeInfo r = svc.getRootInActiveWindow();
            if (r == null || !ehDoApp(r) || !PostagemControle.telaLiberada(svc))
                return java.util.Collections.emptyList();
            return java.util.Collections.singletonList(r);
        }
        List<AccessibilityNodeInfo> raizes = new ArrayList<>();
        try {
            List<AccessibilityWindowInfo> janelas = svc.getWindows();
            if (janelas != null)
                for (AccessibilityWindowInfo w : janelas) {
                    AccessibilityNodeInfo r = w.getRoot();
                    if (r != null && ehDoApp(r)) raizes.add(r);
                }
        } catch (RuntimeException ignored) {
        }
        if (raizes.isEmpty()) {
            AccessibilityNodeInfo r = svc.getRootInActiveWindow();
            if (r != null && ehDoApp(r)) raizes.add(r);
        }
        return raizes;
    }

    /** Só janelas da rede desta macro (nunca de outros apps). */
    private boolean ehDoApp(AccessibilityNodeInfo n) {
        return Plataforma.pertence(macro.plataforma, n.getPackageName());
    }

    private List<AccessibilityNodeInfo> coletarNos() {
        List<AccessibilityNodeInfo> nos = new ArrayList<>();
        ArrayDeque<AccessibilityNodeInfo> fila = new ArrayDeque<>(raizesDoApp());
        while (!fila.isEmpty() && nos.size() < LIMITE_NOS) {
            AccessibilityNodeInfo n = fila.poll();
            if (n.isVisibleToUser()) nos.add(n);
            for (int i = 0; i < n.getChildCount(); i++) {
                AccessibilityNodeInfo f = n.getChild(i);
                if (f != null) fila.add(f);
            }
        }
        return nos;
    }

    private static List<AccessibilityNodeInfo> filtrar(List<AccessibilityNodeInfo> nos, Filtro f) {
        List<AccessibilityNodeInfo> r = new ArrayList<>();
        for (AccessibilityNodeInfo n : nos) if (f.aceita(n)) r.add(n);
        return r;
    }

    /**
     * Acha o texto-âncora (ex.: nome do produto) e devolve o alvo (ex.: "Adicionar") da MESMA linha.
     * Compara os primeiros 22 caracteres (os apps cortam nomes longos com "…"). Sem âncora → null (não chuta).
     */
    private AccessibilityNodeInfo buscarPelaAncora(List<AccessibilityNodeInfo> nos, Macro.Passo p) {
        String esperado = semAcento(norm(Macro.substituir(p.ancora, vars)).replace("…", "").replace("...", ""));
        if (esperado.length() > 34) esperado = esperado.substring(0, 34);
        if (esperado.length() < 6) return null;
        AccessibilityNodeInfo ancora = null;
        for (AccessibilityNodeInfo n : nos) {
            if (n.isEditable()) continue; // nunca o campo de busca
            String t = semAcento(norm(n.getText()).replace("…", "").replace("...", "")).trim();
            if (t.length() >= 20 && (t.startsWith(esperado) || esperado.startsWith(t))) {
                ancora = n;
                break;
            }
        }
        if (ancora == null) return null;
        Rect ra = new Rect();
        ancora.getBoundsInScreen(ra);
        AccessibilityNodeInfo melhor = null;
        int melhorDist = Integer.MAX_VALUE;
        Rect r = new Rect();
        for (AccessibilityNodeInfo n : nos) {
            boolean bate = (!p.texto.isEmpty() && textoBate(n.getText(), p.texto))
                    || (!p.viewId.isEmpty() && idBate(MacroRecorder.s(n.getViewIdResourceName()), p.viewId));
            if (!bate) continue;
            n.getBoundsInScreen(r);
            if (r.bottom < ra.top - 20) continue; // alvo fica na linha do nome ou logo abaixo
            int d = Math.abs(r.top - ra.top);
            if (d < melhorDist) {
                melhorDist = d;
                melhor = n;
            }
        }
        return melhorDist <= 450 ? melhor : null;
    }

    private AccessibilityNodeInfo buscarProdutoUsb(List<AccessibilityNodeInfo> nos, Macro.Passo p) {
        String nome = norm(Macro.substituir(p.ancora, vars));
        List<AccessibilityNodeInfo> titulos = filtrar(nos, n -> !n.isEditable() && norm(n.getText()).equals(nome));
        if (nome.isEmpty() || titulos.size() != 1) return null;
        AccessibilityNodeInfo linha = titulos.get(0);
        for (int nivel = 0; nivel < 4 && linha != null; nivel++, linha = linha.getParent()) {
            List<AccessibilityNodeInfo> botoes = linha.findAccessibilityNodeInfosByText(p.texto);
            if (botoes == null) continue;
            botoes = filtrar(botoes, n -> n.isVisibleToUser() && norm(n.getText()).equals(norm(p.texto)));
            if (botoes.size() > 1) return null;
            if (botoes.size() == 1) return botoes.get(0);
        }
        return null;
    }

    private AccessibilityNodeInfo buscarUsb(List<AccessibilityNodeInfo> nos, Macro.Passo p) {
        if (!p.ancora.isEmpty()) return buscarProdutoUsb(nos, p);
        boolean campo = Macro.TIPO_TEXTO.equals(p.tipo);
        List<AccessibilityNodeInfo> candidatos = filtrar(nos, n ->
                (!p.viewId.isEmpty() || !p.texto.isEmpty() || !p.desc.isEmpty() || (campo && !p.classe.isEmpty()))
                && (p.classe.isEmpty() || p.classe.contentEquals(n.getClassName() == null ? "" : n.getClassName()))
                && (p.viewId.isEmpty() || idBate(n.getViewIdResourceName(), p.viewId))
                && (p.texto.isEmpty() || textoBate(n.getText(), p.texto))
                && (p.desc.isEmpty() || textoBate(n.getContentDescription(), p.desc))
                && (!campo || n.isEditable()));
        Rect zona = zonas.get(p.zonaUsb);
        if (zona != null && candidatos.size() > 1)
            candidatos = filtrar(candidatos, n -> cruzarZona(n, zona, new Rect()));
        return candidatos.size() == 1 ? candidatos.get(0) : null;
    }

    static String semAcento(String s) {
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "");
    }

    /** Compara só o nome do id ("et_caption"): telas de módulos separados usam outro prefixo de pacote. */
    static boolean idBate(String doNo, String gravado) {
        if (doNo == null || doNo.isEmpty() || gravado == null || gravado.isEmpty()) return false;
        if (doNo.equals(gravado)) return true;
        // telas React Native expõem o id "puro" (sem "pacote:id/")
        return doNo.substring(doNo.lastIndexOf('/') + 1).equals(gravado.substring(gravado.lastIndexOf('/') + 1));
    }

    private static String norm(CharSequence s) {
        if (s == null) return "";
        return s.toString().replaceAll("[\\u200B-\\u200D\\uFEFF]", "").replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
    }

    /** Compara o texto do nó com o gravado; se tiver variáveis, compara por "contém". */
    private boolean textoBate(CharSequence doNo, String gravado) {
        if (gravado == null || gravado.isEmpty()) return false;
        String no = norm(doNo);
        if (no.isEmpty()) return false;
        if (Macro.contemVariavel(gravado)) {
            String esperado = norm(Macro.substituir(gravado, vars));
            if (esperado.isEmpty()) return false;
            return no.contains(esperado) || (no.length() >= 10 && esperado.startsWith(no));
        }
        // "Avançar||Próximo": aceita qualquer um dos nomes (o app da rede troca o texto entre versões/testes A/B).
        for (String alt : gravado.split("\\|\\|")) {
            String g = norm(alt);
            if (g.isEmpty()) continue;
            if (comecaAtual ? no.startsWith(g) : no.equals(g)) return true;
        }
        return false;
    }

    /** Ordem: viewId+texto, viewId, texto, contentDescription, dica, texto interno, classe+posição. */
    private AccessibilityNodeInfo buscar(final Macro.Passo p) {
        List<AccessibilityNodeInfo> nos = coletarNos();
        if (nos.isEmpty()) return null;
        if (usb) return buscarUsb(nos, p);
        if (!p.ancora.isEmpty()) return buscarPelaAncora(nos, p);
        final boolean ehTexto = Macro.TIPO_TEXTO.equals(p.tipo);
        final String txt = ehTexto ? "" : p.texto;
        List<AccessibilityNodeInfo> c;
        if (!p.viewId.isEmpty() && !txt.isEmpty()) {
            c = filtrar(nos, n -> idBate(MacroRecorder.s(n.getViewIdResourceName()), p.viewId) && textoBate(n.getText(), txt));
            if (!c.isEmpty()) return melhor(c, p);
        }
        // Passo ESTRITO (álbum, aba, botão crítico): só serve o elemento com o TEXTO certo.
        // Nunca cai para "mesmo id/mesma classe perto da posição" — foi assim que a Shopee abriu
        // o álbum "Screen recordings" no lugar de "FabricaAfiliados" e postou o vídeo errado.
        if (p.estrito) {
            if (!p.viewId.isEmpty() || txt.isEmpty()) return null;
            c = filtrar(nos, n -> textoBate(n.getText(), txt));
            return c.isEmpty() ? null : melhor(c, p);
        }
        if (!p.viewId.isEmpty()) {
            c = filtrar(nos, n -> idBate(MacroRecorder.s(n.getViewIdResourceName()), p.viewId));
            if (!c.isEmpty()) return melhor(c, p);
        }
        if (!txt.isEmpty()) {
            c = filtrar(nos, n -> textoBate(n.getText(), txt));
            if (!c.isEmpty()) return melhor(c, p);
        }
        if (!p.desc.isEmpty()) {
            c = filtrar(nos, n -> textoBate(n.getContentDescription(), p.desc));
            if (!c.isEmpty()) return melhor(c, p);
        }
        if (ehTexto && !p.dica.isEmpty()) {
            c = filtrar(nos, n -> textoBate(n.getHintText(), p.dica) || (n.isEditable() && textoBate(n.getText(), p.dica)));
            if (!c.isEmpty()) return melhor(c, p);
        }
        if (!p.textoInterno.isEmpty()) {
            c = filtrar(nos, n -> textoBate(n.getText(), p.textoInterno) || textoBate(n.getContentDescription(), p.textoInterno));
            if (!c.isEmpty()) return melhor(c, p);
        }
        if (!p.classe.isEmpty() && p.telaL > 0 && p.telaA > 0) {
            c = filtrar(nos, n -> p.classe.equals(MacroRecorder.s(n.getClassName())) && distancia(n, p) <= 0.12);
            if (!c.isEmpty()) return melhor(c, p);
        }
        return null;
    }

    /** Distância normalizada (0..~1.4) entre o centro do nó e o centro gravado. */
    private double distancia(AccessibilityNodeInfo n, Macro.Passo p) {
        if (p.telaL <= 0 || p.telaA <= 0 || telaL <= 0 || telaA <= 0) return 0;
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        double dx = r.exactCenterX() / telaL - ((p.esq + p.dir) / 2.0) / p.telaL;
        double dy = r.exactCenterY() / telaA - ((p.topo + p.base) / 2.0) / p.telaA;
        return Math.sqrt(dx * dx + dy * dy);
    }

    private AccessibilityNodeInfo melhor(List<AccessibilityNodeInfo> c, Macro.Passo p) {
        if (c.size() == 1) return c.get(0);
        boolean ehTexto = Macro.TIPO_TEXTO.equals(p.tipo);
        AccessibilityNodeInfo melhor = null;
        double melhorNota = Double.MAX_VALUE;
        for (AccessibilityNodeInfo n : c) {
            double nota = distancia(n, p);
            if (p.indice >= 0 && MacroRecorder.indiceEntreIrmaos(n) == p.indice) nota -= 0.05;
            if (ehTexto && !n.isEditable()) nota += 0.5;
            if (!n.isEnabled()) nota += 0.3;
            if (nota < melhorNota) {
                melhorNota = nota;
                melhor = n;
            }
        }
        return melhor;
    }

    private void rolarParaFrente() {
        AccessibilityNodeInfo maior = null;
        long maiorArea = -1;
        Rect r = new Rect();
        for (AccessibilityNodeInfo n : coletarNos()) {
            if (!n.isScrollable()) continue;
            n.getBoundsInScreen(r);
            long area = (long) r.width() * r.height();
            if (area > maiorArea) {
                maiorArea = area;
                maior = n;
            }
        }
        if (maior != null) maior.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);
    }

    // ------------------------------------------------------------------ ações

    private boolean cruzarZona(AccessibilityNodeInfo n, Rect zona, Rect area) {
        if (!ehDoApp(n) || !n.isVisibleToUser() || !n.isEnabled()) return false;
        n.getBoundsInScreen(area);
        return area.intersect(zona) && area.intersect(0, 0, telaL, telaA)
                && area.width() >= 3 && area.height() >= 3;
    }

    private boolean tocarNaZona(AccessibilityNodeInfo n, Rect zona) throws Cancelado {
        Rect area = new Rect();
        AccessibilityNodeInfo raiz = svc.getRootInActiveWindow();
        if (raiz == null || !ehDoApp(raiz) || raiz.getWindowId() != n.getWindowId()
                || !n.refresh() || !cruzarZona(n, zona, area) || ehBotaoPublicar(n)) return false;
        area.inset(area.width() / 8, area.height() / 8);
        int x = sorteio(area.left, area.right - 1), y = sorteio(area.top, area.bottom - 1);
        Rect botao = new Rect();
        for (AccessibilityNodeInfo no : coletarNos()) {
            if (!PALAVRAS_PUBLICAR.contains(norm(no.getText()))
                    && !PALAVRAS_PUBLICAR.contains(norm(no.getContentDescription()))) continue;
            for (AccessibilityNodeInfo alvo = no; alvo != null; alvo = alvo.getParent()) {
                alvo.getBoundsInScreen(botao);
                if ((alvo == no || alvo.isClickable()) && botao.contains(x, y)) return false;
                if (alvo.isClickable()) break;
            }
        }
        return gesto(x, y, sorteio(65, 120));
    }

    private boolean clicar(AccessibilityNodeInfo n) throws Cancelado {
        AccessibilityNodeInfo a = n;
        for (int d = 0; a != null && d < 6; d++) {
            if (a.isClickable() && a.isEnabled()) {
                if (usb && ehBotaoPublicar(a)) return false;
                if (a.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
                break;
            }
            a = a.getParent();
        }
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        return gesto(r.centerX(), r.centerY(), 80);
    }

    private boolean tocarLongo(AccessibilityNodeInfo n) throws Cancelado {
        AccessibilityNodeInfo a = n;
        for (int d = 0; a != null && d < 6; d++) {
            if (a.isLongClickable() && a.isEnabled()) {
                if (a.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)) return true;
                break;
            }
            a = a.getParent();
        }
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        return gesto(r.centerX(), r.centerY(), 900);
    }

    private boolean deslizar(int x1, int y1, int x2, int y2, long duracao) throws Cancelado {
        Path path = new Path();
        path.moveTo(x1, y1);
        path.lineTo(x2, y2);
        return despachar(path, duracao);
    }

    private boolean gesto(int x, int y, long duracao) throws Cancelado {
        if (x < 0 || y < 0 || (telaL > 0 && x > telaL) || (telaA > 0 && y > telaA)) return false;
        Path path = new Path();
        path.moveTo(x, y);
        return despachar(path, duracao);
    }

    private boolean despachar(Path path, long duracao) throws Cancelado {
        if (usb && raizesDoApp().isEmpty()) return false;
        GestureDescription g = new GestureDescription.Builder()
                .addStroke(new GestureDescription.StrokeDescription(path, 0, duracao))
                .build();
        final CountDownLatch latch = new CountDownLatch(1);
        final boolean[] ok = {false};
        boolean enviado = svc.dispatchGesture(g, new AccessibilityService.GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription gestureDescription) {
                ok[0] = true;
                latch.countDown();
            }

            @Override
            public void onCancelled(GestureDescription gestureDescription) {
                latch.countDown();
            }
        }, null);
        if (!enviado) return false;
        try {
            latch.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            throw new Cancelado();
        }
        return ok[0];
    }

    private static AccessibilityNodeInfo acharEditavel(AccessibilityNodeInfo n, int prof) {
        if (n == null || prof > 5) return null;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo f = n.getChild(i);
            if (f == null) continue;
            if (f.isEditable()) return f;
            AccessibilityNodeInfo r = acharEditavel(f, prof + 1);
            if (r != null) return r;
        }
        return null;
    }

    private AccessibilityNodeInfo focoDeEntrada() {
        for (AccessibilityNodeInfo r : raizesDoApp()) {
            AccessibilityNodeInfo f = r.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            if (f != null && f.isEditable()) return f;
        }
        return null;
    }

    /** Aperta a tecla de ação do teclado (Buscar/Enter) no campo. */
    private boolean apertarEnter(AccessibilityNodeInfo n) {
        AccessibilityNodeInfo alvo = n.isEditable() ? n : acharEditavel(n, 0);
        if (alvo == null) alvo = focoDeEntrada();
        if (alvo == null || android.os.Build.VERSION.SDK_INT < 30) return false;
        alvo.refresh();
        return alvo.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.getId());
    }

    private boolean digitar(AccessibilityNodeInfo n, String valor) throws Cancelado {
        AccessibilityNodeInfo alvo = n.isEditable() ? n : acharEditavel(n, 0);
        if (alvo == null) {
            clicar(n);
            dormir(700);
            alvo = focoDeEntrada();
        }
        if (alvo == null) return false;
        if (!alvo.isFocused()) {
            alvo.performAction(AccessibilityNodeInfo.ACTION_FOCUS);
            dormir(300);
        }
        Bundle b = new Bundle();
        b.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, valor);
        if (alvo.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, b)) return true;
        // Plano B: colar da área de transferência
        svc.copiarTexto("Fábrica", valor);
        dormir(300);
        return alvo.performAction(AccessibilityNodeInfo.ACTION_PASTE);
    }
}
