package br.fabricaafiliados.celular;

import android.graphics.Rect;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Grava as interações do usuário DENTRO do app da rede escolhida (Shopee ou TikTok): cliques,
 * toques longos e textos digitados. Eventos de qualquer outro pacote são descartados.
 */
final class MacroRecorder {
    private final List<Macro.Passo> passos = new ArrayList<>();
    private final String legenda;
    private final String busca;
    private final String link;
    private final String produto;
    private final long inicio = System.currentTimeMillis();
    private String ultimaChaveClique = "";
    private long ultimoCliqueEm;
    private final String plataforma;
    private String pacoteUsado = "";

    MacroRecorder(VideoFila referencia, String plataforma) {
        this.plataforma = Plataforma.normalizar(plataforma);
        legenda = referencia == null ? "" : normalizar(referencia.legendaPara(plataforma));
        busca = referencia == null ? "" : normalizar(referencia.busca);
        link = referencia == null ? "" : normalizar(referencia.link);
        produto = referencia == null ? "" : referencia.produto;
    }

    String plataforma() {
        return plataforma;
    }

    synchronized int quantidade() {
        return passos.size();
    }

    /** Retorna true se um novo passo foi adicionado. */
    synchronized boolean aoEvento(AccessibilityEvent e, int telaL, int telaA) {
        CharSequence pkg = e.getPackageName();
        if (!Plataforma.pertence(plataforma, pkg)) return false;
        int tipo = e.getEventType();
        if (pacoteUsado.isEmpty() && (tipo == AccessibilityEvent.TYPE_VIEW_CLICKED
                || tipo == AccessibilityEvent.TYPE_VIEW_LONG_CLICKED || tipo == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED))
            pacoteUsado = pkg.toString();
        if (tipo == AccessibilityEvent.TYPE_VIEW_CLICKED || tipo == AccessibilityEvent.TYPE_VIEW_LONG_CLICKED) {
            AccessibilityNodeInfo n = e.getSource();
            Macro.Passo p;
            if (n != null) {
                p = descrever(n, telaL, telaA);
            } else {
                // O toque trocou de tela antes do evento chegar (o botão já sumiu): usa a
                // "foto" dos botões tirada antes do toque para saber qual foi.
                p = daFoto(e, telaL, telaA);
                if (p == null) return false;
            }
            p.tipo = tipo == AccessibilityEvent.TYPE_VIEW_LONG_CLICKED ? Macro.TIPO_TOQUE_LONGO : Macro.TIPO_CLIQUE;
            String chave = p.tipo + "|" + p.viewId + "|" + p.texto + "|" + p.desc + "|" + p.esq + "," + p.topo;
            long agora = System.currentTimeMillis();
            if (chave.equals(ultimaChaveClique) && agora - ultimoCliqueEm < 400) return false; // evento duplicado
            ultimaChaveClique = chave;
            ultimoCliqueEm = agora;
            passos.add(p);
            return true;
        }
        if (tipo == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) {
            AccessibilityNodeInfo n = e.getSource();
            // Contadores ("12/2200") e outros textos não editáveis também mudam: ignora.
            if (n != null && !n.isEditable()) return false;
            String txt;
            if (n != null && n.getText() != null) txt = n.getText().toString();
            else txt = juntar(e.getText());
            if (n != null && n.isPassword()) txt = ""; // nunca grava senhas
            Macro.Passo ultimo = passos.isEmpty() ? null : passos.get(passos.size() - 1);
            if (n == null) {
                if (ultimo != null && Macro.TIPO_TEXTO.equals(ultimo.tipo)) {
                    ultimo.valor = txt;
                    ultimo.valorOriginal = txt;
                }
                return false;
            }
            Macro.Passo p = descrever(n, telaL, telaA);
            p.tipo = Macro.TIPO_TEXTO;
            p.texto = "";        // o conteúdo do campo muda; não serve para identificar o campo
            p.textoOriginal = "";
            p.textoInterno = "";
            p.textoInternoOriginal = "";
            if (ultimo != null && Macro.TIPO_TEXTO.equals(ultimo.tipo) && chaveCampo(ultimo).equals(chaveCampo(p))) {
                ultimo.valor = txt; // continua digitando no mesmo campo: guarda só o texto final
                ultimo.valorOriginal = txt;
                return false;
            }
            p.valor = txt;
            p.valorOriginal = txt;
            passos.add(p);
            return true;
        }
        return false;
    }

    // ------------------------------------------------------------------ foto da tela
    /** Botões clicáveis da tela atual, guardados enquanto ainda existem. */
    private List<Macro.Passo> foto = new ArrayList<>();
    private long fotoEm;

    /** Chamado nas mudanças de tela/conteúdo do app gravado (com intervalo mínimo). */
    synchronized void fotografar(AccessibilityNodeInfo raiz, int telaL, int telaA, boolean forcar) {
        if (raiz == null || !Plataforma.pertence(plataforma, raiz.getPackageName())) return;
        long agora = System.currentTimeMillis();
        if (!forcar && agora - fotoEm < 80) return;
        fotoEm = agora;
        List<Macro.Passo> nova = new ArrayList<>();
        coletar(raiz, telaL, telaA, nova, 0);
        if (!nova.isEmpty()) foto = nova;
    }

    private void coletar(AccessibilityNodeInfo n, int telaL, int telaA, List<Macro.Passo> saida, int prof) {
        if (n == null || prof > 40 || saida.size() > 400) return;
        if (n.isClickable() || n.isLongClickable()) saida.add(descrever(n, telaL, telaA));
        for (int i = 0; i < n.getChildCount(); i++) coletar(n.getChild(i), telaL, telaA, saida, prof + 1);
    }

    private Macro.Passo daFoto(AccessibilityEvent e, int telaL, int telaA) {
        String classe = s(e.getClassName());
        String txt = juntar(e.getText());
        String desc = s(e.getContentDescription());
        Macro.Passo melhor = null;
        for (Macro.Passo f : foto) {
            if (!classe.isEmpty() && !classe.equals(f.classe)) continue;
            boolean bateTexto = !txt.isEmpty() && txt.equals(f.texto);
            boolean bateDesc = !desc.isEmpty() && desc.equals(f.desc);
            boolean semNada = txt.isEmpty() && desc.isEmpty() && f.texto.isEmpty() && f.desc.isEmpty();
            if (bateTexto || bateDesc) {
                melhor = f;
                break;
            }
            if (semNada && melhor == null) melhor = f;
        }
        if (melhor == null) return null;
        Macro.Passo p = melhor.copia();
        p.telaL = telaL;
        p.telaA = telaA;
        p.tempo = agoraRelativo();
        return p;
    }

    private static String chaveCampo(Macro.Passo p) {
        if (!p.viewId.isEmpty()) return p.viewId;
        return p.classe + "|" + p.dica + "|" + p.esq;
    }

    private long agoraRelativo() {
        return System.currentTimeMillis() - inicio;
    }

    private Macro.Passo descrever(AccessibilityNodeInfo n, int telaL, int telaA) {
        Macro.Passo p = new Macro.Passo();
        p.viewId = s(n.getViewIdResourceName());
        p.texto = s(n.getText());
        p.textoOriginal = p.texto;
        p.desc = s(n.getContentDescription());
        p.classe = s(n.getClassName());
        p.pacote = s(n.getPackageName());
        p.dica = s(n.getHintText());
        p.editavel = n.isEditable();
        Rect r = new Rect();
        n.getBoundsInScreen(r);
        p.esq = r.left;
        p.topo = r.top;
        p.dir = r.right;
        p.base = r.bottom;
        p.telaL = telaL;
        p.telaA = telaA;
        p.indice = indiceEntreIrmaos(n);
        if (p.texto.isEmpty() && p.desc.isEmpty()) {
            p.textoInterno = primeiroTexto(n, 0);
            p.textoInternoOriginal = p.textoInterno;
        }
        p.tempo = agoraRelativo();
        return p;
    }

    static int indiceEntreIrmaos(AccessibilityNodeInfo n) {
        AccessibilityNodeInfo pai = n.getParent();
        if (pai == null) return -1;
        for (int i = 0; i < pai.getChildCount(); i++) {
            AccessibilityNodeInfo f = pai.getChild(i);
            if (f != null && f.equals(n)) return i;
        }
        return -1;
    }

    private static String primeiroTexto(AccessibilityNodeInfo n, int prof) {
        if (n == null || prof > 4) return "";
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo f = n.getChild(i);
            if (f == null) continue;
            String t = s(f.getText());
            if (t.isEmpty()) t = s(f.getContentDescription());
            if (!t.isEmpty()) return t;
            t = primeiroTexto(f, prof + 1);
            if (!t.isEmpty()) return t;
        }
        return "";
    }

    static String s(CharSequence cs) {
        return cs == null ? "" : cs.toString();
    }

    private static String juntar(List<CharSequence> l) {
        StringBuilder sb = new StringBuilder();
        if (l != null) for (CharSequence cs : l) if (cs != null) sb.append(cs);
        return sb.toString();
    }

    static String normalizar(String s) {
        return s == null ? "" : s.replace("\r\n", "\n").trim();
    }

    /** Troca a legenda/busca/link do vídeo de referência por variáveis. */
    private String aplicarVariaveis(String original, boolean campoDeTexto) {
        if (original == null || original.isEmpty()) return original == null ? "" : original;
        String r = normalizar(original);
        if (legenda.length() >= 8) {
            if (r.contains(legenda)) r = r.replace(legenda, Macro.VAR_LEGENDA);
            else if (campoDeTexto && r.length() >= 15 && legenda.startsWith(r)) r = Macro.VAR_LEGENDA; // legenda cortada pelo app
        }
        if (link.length() >= 8 && r.contains(link)) r = r.replace(link, Macro.VAR_LINK);
        if (busca.length() >= 3) {
            Matcher m = Pattern.compile(Pattern.quote(busca), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE).matcher(r);
            if (m.find()) {
                r = m.replaceAll(Matcher.quoteReplacement(Macro.VAR_BUSCA));
            } else if (campoDeTexto && r.length() >= 3
                    && busca.toLowerCase(Locale.ROOT).startsWith(r.toLowerCase(Locale.ROOT))) {
                r = Macro.VAR_BUSCA; // usuário digitou só o começo do termo de busca
            }
        }
        return r.equals(normalizar(original)) ? original : r;
    }

    /** Encerra a gravação e monta a macro (com variáveis detectadas). */
    synchronized Macro finalizar() {
        Macro m = new Macro();
        m.criadaEm = System.currentTimeMillis();
        m.referencia = produto;
        m.plataforma = plataforma;
        m.pacote = pacoteUsado;
        for (Macro.Passo p : passos) {
            if (Macro.TIPO_TEXTO.equals(p.tipo)) {
                p.valor = aplicarVariaveis(p.valor, true);
            } else {
                p.texto = aplicarVariaveis(p.texto, false);
                p.desc = aplicarVariaveis(p.desc, false);
                p.textoInterno = aplicarVariaveis(p.textoInterno, false);
            }
            m.passos.add(p);
        }
        m.resultado = deduzirResultado(m.passos);
        return m;
    }

    static String deduzirResultado(List<Macro.Passo> passos) {
        for (int i = passos.size() - 1; i >= 0; i--) {
            Macro.Passo p = passos.get(i);
            if (Macro.TIPO_TEXTO.equals(p.tipo)) continue;
            String t = (p.texto + " " + p.desc + " " + p.textoInterno).toLowerCase(Locale.ROOT);
            if (t.contains("rascunho")) return "rascunho";
            if (t.contains("publicar") || t.contains("postar")) return "publicado";
        }
        return "rascunho";
    }
}
