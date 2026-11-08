package br.fabricaafiliados.celular;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Macro gravada ("grava uma vez, repete muitas"): lista de passos salva em JSON. */
final class Macro {
    /** Arquivo antigo (versão só-Shopee); é lido como macro da Shopee. */
    static final String ARQUIVO_ANTIGO = "macro.json";

    static final String TIPO_CLIQUE = "clique";
    static final String TIPO_TOQUE_LONGO = "toque_longo";
    static final String TIPO_TEXTO = "texto";
    static final String TIPO_VOLTAR = "voltar"; // botão Voltar do Android (fecha teclado/folhas)

    static final String VAR_LEGENDA = "{LEGENDA}";
    static final String VAR_BUSCA = "{BUSCA}";
    static final String VAR_LINK = "{LINK}";
    static final String VAR_PRODUTO = "{PRODUTO}";
    static final String[] VARIAVEIS = {VAR_LEGENDA, VAR_BUSCA, VAR_LINK, VAR_PRODUTO};

    int versao = 1;
    long criadaEm;
    /** O que a macro faz no fim: "rascunho" ou "publicado" (informado à Central). */
    String resultado = "rascunho";
    /** Produto usado como referência durante a gravação. */
    String referencia = "";
    /** "shopee" ou "tiktok". */
    String plataforma = Plataforma.SHOPEE;
    /** Pacote Android usado na gravação (ex.: com.zhiliaoapp.musically). */
    String pacote = "";
    /** Se preenchido, abre este endereço no app (em vez da tela inicial). */
    String abrirUrl = "";
    /** Abre o app pelo "Compartilhar" do Android com o ARQUIVO exato do vídeo (nunca "o 1º da galeria"). */
    boolean compartilharVideo;
    int versaoCalibracao;
    JSONObject calibracaoUsb;
    final List<Passo> passos = new ArrayList<>();

    /** Um passo: o alvo (identidade do nó) e a ação. */
    static final class Passo {
        String tipo = TIPO_CLIQUE;
        String valor = "";            // texto a digitar (pode ter variáveis)
        String valorOriginal = "";
        String viewId = "";
        String texto = "";            // texto do nó (pode ter variáveis → comparação "contém")
        String textoOriginal = "";
        String desc = "";             // contentDescription
        String classe = "";
        String pacote = "";
        String dica = "";             // hint (campos de texto)
        String textoInterno = "";     // 1º texto de um descendente, quando o nó não tem texto
        String textoInternoOriginal = "";
        int indice = -1;              // posição entre os irmãos
        int esq, topo, dir, base;     // boundsInScreen na gravação
        int telaL, telaA;             // tamanho da tela na gravação
        boolean editavel;
        long tempo;                   // ms desde o início da gravação
        boolean gesto;                // tocar pela posição do elemento (botões que não aceitam clique de acessibilidade)
        long esperaMs;                // espera extra depois do passo (telas que carregam devagar)
        boolean enter;                // depois de escrever, aperta "Enter/Buscar" do teclado
        /** Texto (pode ter variáveis) da LINHA certa: entre vários alvos iguais, usa o da linha com esse texto. */
        String ancora = "";
        boolean verificar;            // só confere que o elemento está na tela (não toca)
        boolean opcional;             // se não aparecer em poucos segundos, pula o passo (ex.: "OK" que só às vezes aparece)
        boolean comeca;               // texto/desc do nó só precisa COMEÇAR com o gravado (descrições longas)
        boolean ligar;                // chave (switch): só toca se estiver DESLIGADA
        int rolar;                    // desliza a tela para cima até N vezes procurando o alvo
        /** Plano B da âncora: se o alvo não estiver na lista, toca nesta aba (ex.: "Todos"),
         *  escreve {@link #reservaBusca} no campo de busca, aperta Buscar e procura de novo. */
        String reservaAba = "";
        String reservaBusca = "";
        /** Só aceita o elemento cujo TEXTO bate (sem cair para id/classe/posição parecidos). */
        boolean estrito;
        String zonaUsb = "";

        Passo copia() {
            Passo p = new Passo();
            p.tipo = tipo; p.valor = valor; p.valorOriginal = valorOriginal; p.viewId = viewId;
            p.texto = texto; p.textoOriginal = textoOriginal; p.desc = desc; p.classe = classe;
            p.pacote = pacote; p.dica = dica; p.textoInterno = textoInterno;
            p.textoInternoOriginal = textoInternoOriginal; p.indice = indice;
            p.esq = esq; p.topo = topo; p.dir = dir; p.base = base;
            p.telaL = telaL; p.telaA = telaA; p.editavel = editavel; p.tempo = tempo;
            p.gesto = gesto; p.esperaMs = esperaMs; p.enter = enter; p.opcional = opcional; p.ancora = ancora; p.verificar = verificar;
            p.comeca = comeca; p.ligar = ligar; p.rolar = rolar;
            p.reservaAba = reservaAba; p.reservaBusca = reservaBusca; p.estrito = estrito; p.zonaUsb = zonaUsb;
            return p;
        }

        JSONObject paraJson() throws JSONException {
            JSONObject o = new JSONObject();
            o.put("tipo", tipo);
            o.put("valor", valor);
            o.put("valorOriginal", valorOriginal);
            o.put("viewId", viewId);
            o.put("texto", texto);
            o.put("textoOriginal", textoOriginal);
            o.put("desc", desc);
            o.put("classe", classe);
            o.put("pacote", pacote);
            o.put("dica", dica);
            o.put("textoInterno", textoInterno);
            o.put("textoInternoOriginal", textoInternoOriginal);
            o.put("indice", indice);
            JSONArray b = new JSONArray();
            b.put(esq).put(topo).put(dir).put(base);
            o.put("bounds", b);
            o.put("telaL", telaL);
            o.put("telaA", telaA);
            o.put("editavel", editavel);
            o.put("tempo", tempo);
            if (gesto) o.put("gesto", true);
            if (esperaMs > 0) o.put("espera", esperaMs);
            if (enter) o.put("enter", true);
            if (opcional) o.put("opcional", true);
            if (verificar) o.put("verificar", true);
            if (!ancora.isEmpty()) o.put("ancora", ancora);
            if (comeca) o.put("comeca", true);
            if (ligar) o.put("ligar", true);
            if (rolar > 0) o.put("rolar", rolar);
            if (!reservaAba.isEmpty()) o.put("reservaAba", reservaAba);
            if (!reservaBusca.isEmpty()) o.put("reservaBusca", reservaBusca);
            if (estrito) o.put("estrito", true);
            if (!zonaUsb.isEmpty()) o.put("zonaUsb", zonaUsb);
            return o;
        }

        static Passo deJson(JSONObject o) {
            Passo p = new Passo();
            p.tipo = o.optString("tipo", TIPO_CLIQUE);
            p.valor = o.optString("valor", "");
            p.valorOriginal = o.optString("valorOriginal", p.valor);
            p.viewId = o.optString("viewId", "");
            p.texto = o.optString("texto", "");
            p.textoOriginal = o.optString("textoOriginal", p.texto);
            p.desc = o.optString("desc", "");
            p.classe = o.optString("classe", "");
            p.pacote = o.optString("pacote", "");
            p.dica = o.optString("dica", "");
            p.textoInterno = o.optString("textoInterno", "");
            p.textoInternoOriginal = o.optString("textoInternoOriginal", p.textoInterno);
            p.indice = o.optInt("indice", -1);
            JSONArray b = o.optJSONArray("bounds");
            if (b != null && b.length() == 4) {
                p.esq = b.optInt(0);
                p.topo = b.optInt(1);
                p.dir = b.optInt(2);
                p.base = b.optInt(3);
            }
            p.telaL = o.optInt("telaL", 0);
            p.telaA = o.optInt("telaA", 0);
            p.editavel = o.optBoolean("editavel", false);
            p.tempo = o.optLong("tempo", 0L);
            p.gesto = o.optBoolean("gesto", false);
            p.esperaMs = Math.max(0L, Math.min(60000L, o.optLong("espera", 0L)));
            p.enter = o.optBoolean("enter", false);
            p.opcional = o.optBoolean("opcional", false);
            p.verificar = o.optBoolean("verificar", false);
            p.ancora = o.optString("ancora", "");
            p.comeca = o.optBoolean("comeca", false);
            p.ligar = o.optBoolean("ligar", false);
            p.rolar = Math.max(0, Math.min(10, o.optInt("rolar", 0)));
            p.reservaAba = o.optString("reservaAba", "");
            p.reservaBusca = o.optString("reservaBusca", "");
            p.estrito = o.optBoolean("estrito", false);
            p.zonaUsb = o.optString("zonaUsb", "");
            return p;
        }

        /** Nome curto do alvo para mostrar ao usuário. */
        String nomeAlvo() {
            if (!texto.isEmpty()) return resumir(texto, 40);
            if (!desc.isEmpty()) return resumir(desc, 40);
            if (!dica.isEmpty()) return resumir(dica, 40);
            if (!textoInterno.isEmpty()) return resumir(textoInterno, 40);
            if (!viewId.isEmpty()) {
                int i = viewId.indexOf('/');
                return i >= 0 ? viewId.substring(i + 1) : viewId;
            }
            String cl = classe;
            int i = cl.lastIndexOf('.');
            if (i >= 0) cl = cl.substring(i + 1);
            return (cl.isEmpty() ? "elemento" : cl) + " em (" + ((esq + dir) / 2) + ", " + ((topo + base) / 2) + ")";
        }

        String descricao() {
            switch (tipo) {
                case TIPO_TEXTO:
                    return "Escrever “" + resumir(valor, 50) + "” no campo “" + nomeAlvo() + "”";
                case TIPO_TOQUE_LONGO:
                    return "Toque longo em “" + nomeAlvo() + "”";
                default:
                    return "Tocar em “" + nomeAlvo() + "”";
            }
        }

        boolean temVariavel() {
            return contemVariavel(valor) || contemVariavel(texto) || contemVariavel(textoInterno);
        }
    }

    static String resumir(String s, int max) {
        if (s == null) return "";
        String t = s.replace('\n', ' ').trim();
        return t.length() <= max ? t : t.substring(0, max - 1) + "…";
    }

    static boolean contemVariavel(String s) {
        if (s == null) return false;
        for (String v : VARIAVEIS) if (s.contains(v)) return true;
        return false;
    }

    static String substituir(String s, Map<String, String> vars) {
        if (s == null) return "";
        String r = s;
        for (Map.Entry<String, String> e : vars.entrySet())
            r = r.replace(e.getKey(), e.getValue() == null ? "" : e.getValue());
        return r;
    }

    boolean vazia() {
        return passos.isEmpty();
    }

    JSONObject paraJson() throws JSONException {
        JSONObject o = new JSONObject();
        o.put("versao", versao);
        o.put("criadaEm", criadaEm);
        o.put("resultado", resultado);
        o.put("referencia", referencia);
        o.put("plataforma", plataforma);
        o.put("pacote", pacote);
        if (compartilharVideo) o.put("compartilharVideo", true);
        JSONArray arr = new JSONArray();
        for (Passo p : passos) arr.put(p.paraJson());
        o.put("passos", arr);
        return o;
    }

    static Macro deJson(JSONObject o) {
        Macro m = new Macro();
        m.versao = o.optInt("versao", 1);
        m.versaoCalibracao = o.optInt("versaoCalibracao", 0);
        m.criadaEm = o.optLong("criadaEm", 0L);
        m.resultado = o.optString("resultado", "rascunho");
        m.referencia = o.optString("referencia", "");
        m.plataforma = Plataforma.normalizar(o.optString("plataforma", Plataforma.SHOPEE));
        m.pacote = o.optString("pacote", "");
        m.compartilharVideo = o.optBoolean("compartilharVideo", false);
        JSONArray arr = o.optJSONArray("passos");
        if (arr != null)
            for (int i = 0; i < arr.length(); i++) {
                JSONObject p = arr.optJSONObject(i);
                if (p != null) m.passos.add(Passo.deJson(p));
            }
        return m;
    }

    void salvar(Context c) throws IOException {
        byte[] dados;
        try {
            dados = paraJson().toString(2).getBytes(StandardCharsets.UTF_8);
        } catch (JSONException e) {
            throw new IOException("Não foi possível converter a macro em JSON.", e);
        }
        String arq = arquivo(plataforma);
        File destino = new File(c.getFilesDir(), arq);
        File tmp = new File(c.getFilesDir(), arq + ".tmp");
        try (OutputStream os = new FileOutputStream(tmp)) {
            os.write(dados);
        }
        if (!tmp.renameTo(destino)) {
            //noinspection ResultOfMethodCallIgnored
            destino.delete();
            if (!tmp.renameTo(destino)) throw new IOException("Não foi possível salvar a macro.");
        }
    }

    static String arquivo(String plataforma) {
        return "macro_" + Plataforma.normalizar(plataforma) + ".json";
    }

    /** Retorna null se não houver macro gravada para a rede (ou se o arquivo estiver corrompido). */
    static Macro carregar(Context c, String plataforma) {
        plataforma = Plataforma.normalizar(plataforma);
        File f = new File(c.getFilesDir(), arquivo(plataforma));
        if (!f.isFile() && Plataforma.SHOPEE.equals(plataforma)) f = new File(c.getFilesDir(), ARQUIVO_ANTIGO);
        if (!f.isFile()) return null;
        try (InputStream in = new FileInputStream(f)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            Macro m = deJson(new JSONObject(new String(out.toByteArray(), StandardCharsets.UTF_8)));
            m.plataforma = plataforma;
            return m;
        } catch (IOException | JSONException e) {
            return null;
        }
    }

    static void apagar(Context c, String plataforma) {
        //noinspection ResultOfMethodCallIgnored
        new File(c.getFilesDir(), arquivo(plataforma)).delete();
        if (Plataforma.SHOPEE.equals(Plataforma.normalizar(plataforma))) {
            //noinspection ResultOfMethodCallIgnored
            new File(c.getFilesDir(), ARQUIVO_ANTIGO).delete();
        }
    }
}
