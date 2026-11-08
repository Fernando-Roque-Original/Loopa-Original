package br.fabricaafiliados.celular;

import android.content.Context;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;

/** Cliente HTTP da Central (servidor Python no PC, porta 8765). Nunca chamar na thread principal. */
final class CentralApi {
    private CentralApi() {}

    static final int PORTA = 8765;
    static final String APP = "fabrica-afiliados";
    static final String CABECALHO_TOKEN = "X-Fabrica-Token";

    /** Erro com mensagem já em português para mostrar ao usuário. */
    static class ErroCentral extends IOException {
        final int codigo;

        ErroCentral(int codigo, String msg) {
            super(msg);
            this.codigo = codigo;
        }
    }

    static final class NaoAutorizado extends ErroCentral {
        NaoAutorizado() {
            super(401, "A Central recusou o acesso. Pareie o celular novamente.");
        }
    }

    static final class Resposta {
        int codigo;
        String corpo = "";

        JSONObject json() {
            try {
                return new JSONObject(corpo);
            } catch (JSONException e) {
                return null;
            }
        }
    }

    /** "192.168.0.10" → "http://192.168.0.10:8765"; aceita também "http://10.0.2.2:8765/". */
    static String normalizar(String entrada) {
        if (entrada == null) return "";
        String s = entrada.trim();
        if (s.isEmpty()) return "";
        if (!s.startsWith("http://") && !s.startsWith("https://")) s = "http://" + s;
        try {
            URL u = new URL(s);
            if (u.getHost() == null || u.getHost().isEmpty()) return "";
            int porta = u.getPort() == -1 ? PORTA : u.getPort();
            return u.getProtocol() + "://" + u.getHost() + ":" + porta;
        } catch (MalformedURLException e) {
            return "";
        }
    }

    private static String lerTudo(InputStream is) throws IOException {
        try (InputStream in = is) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            return new String(out.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    static Resposta requisitar(String url, String metodo, String token, JSONObject corpo,
                               int tConexao, int tLeitura) throws IOException {
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        try {
            con.setConnectTimeout(tConexao);
            con.setReadTimeout(tLeitura);
            con.setRequestMethod(metodo);
            con.setUseCaches(false);
            con.setRequestProperty("Accept", "application/json");
            con.setRequestProperty("Accept-Encoding", "identity"); // ver abrirDownload: gzip perde o último byte
            if (token != null && !token.isEmpty()) con.setRequestProperty(CABECALHO_TOKEN, token);
            if (corpo != null) {
                byte[] b = corpo.toString().getBytes(StandardCharsets.UTF_8);
                con.setDoOutput(true);
                con.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                con.setFixedLengthStreamingMode(b.length);
                try (OutputStream os = con.getOutputStream()) {
                    os.write(b);
                }
            }
            Resposta r = new Resposta();
            r.codigo = con.getResponseCode();
            InputStream is = r.codigo >= 400 ? con.getErrorStream() : con.getInputStream();
            r.corpo = is == null ? "" : lerTudo(is);
            return r;
        } finally {
            con.disconnect();
        }
    }

    /** Retorna o JSON do ping se for uma Central da Fábrica; senão null. Não lança exceção. */
    static JSONObject ping(String base, int timeoutMs) {
        try {
            Resposta r = requisitar(base + "/m/ping", "GET", null, null, timeoutMs, timeoutMs * 2);
            if (r.codigo != 200) return null;
            JSONObject j = r.json();
            if (j != null && APP.equals(j.optString("app"))) return j;
        } catch (IOException | RuntimeException ignored) {
        }
        return null;
    }

    static JSONObject parear(String base, String codigo, String aparelho) throws IOException {
        JSONObject corpo = new JSONObject();
        try {
            corpo.put("codigo", codigo);
            corpo.put("aparelho", aparelho);
        } catch (JSONException e) {
            throw new ErroCentral(0, "Erro interno ao montar o pedido.");
        }
        Resposta r = requisitar(base + "/m/parear", "POST", null, corpo, 5000, 15000);
        JSONObject j = r.json();
        if (r.codigo == 200 && j != null && j.optBoolean("ok") && !j.optString("token").isEmpty()) return j;
        String erro = j != null ? j.optString("erro", "") : "";
        if (erro.isEmpty()) {
            if (r.codigo == 403) erro = "Código incorreto ou expirado.";
            else if (r.codigo == 429) erro = "Muitas tentativas. Aguarde um pouco e tente de novo.";
            else erro = "A Central respondeu com erro (" + r.codigo + ").";
        }
        throw new ErroCentral(r.codigo, erro);
    }

    static void perderPareamento(Context c) {
        Prefs.limparPareamento(c);
        Notificacoes.pareamentoPerdido(c);
        Eventos.notificar();
    }

    /**
     * Endereços para tentar, na ordem: modo "auto" = o que está em uso + rede de casa + Tailscale;
     * "rede" ou "tailscale" = só o endereço daquele tipo (se a Central já mandou um).
     */
    static java.util.List<String> bases(Context c) {
        java.util.LinkedHashSet<String> s = new java.util.LinkedHashSet<>();
        String modo = Prefs.conexaoModo(c);
        java.util.List<String> ordem = Prefs.conexaoOrdem(c);
        if ("auto".equals(modo) || ordem.isEmpty()) s.add(Prefs.baseUrl(c));
        s.addAll(ordem);
        s.remove("");
        return new java.util.ArrayList<>(s);
    }

    /** Erro de rede (não chegou na Central) — vale tentar o outro endereço. */
    static boolean semConexao(IOException e) {
        return !(e instanceof ErroCentral);
    }

    /** Faz a requisição no 1º endereço que responder e passa a usar esse endereço. */
    private static Resposta requisitarComTroca(Context c, String caminho, String metodo, String token, JSONObject corpo,
                                               int tLeitura) throws IOException {
        IOException ultimo = null;
        for (String base : bases(c)) {
            try {
                Resposta r = requisitar(base + caminho, metodo, token, corpo, 5000, tLeitura);
                if (!base.equals(Prefs.baseUrl(c))) Prefs.definirBase(c, base);
                return r;
            } catch (IOException e) {
                if (!semConexao(e)) throw e;
                ultimo = e;
            }
        }
        throw ultimo != null ? ultimo : new ErroCentral(0, "O celular ainda não está pareado com a Central.");
    }

    /** Por onde o app está falando com a Central agora (para mostrar na tela). */
    static String descreverConexao(Context c) {
        String b = Prefs.baseUrl(c);
        String via = b.contains("://100.") ? "Tailscale" : (b.contains("127.0.0.1") || b.contains("localhost")) ? "cabo USB" : "mesma rede";
        String modo = Prefs.conexaoModo(c);
        String m = "tailscale".equals(modo) ? "só Tailscale" : "rede".equals(modo) ? "só mesma rede" : "automático";
        return "Conexão: " + via + " (" + b.replace("http://", "") + ") · modo " + m;
    }

    private static Resposta autenticado(Context c, String caminho, String metodo, JSONObject corpo,
                                        int tLeitura) throws IOException {
        String base = Prefs.baseUrl(c);
        String token = Prefs.token(c);
        if (base.isEmpty() || token.isEmpty())
            throw new ErroCentral(0, "O celular ainda não está pareado com a Central.");
        Resposta r = requisitarComTroca(c, caminho, metodo, token, corpo, tLeitura);
        if (r.codigo == 401) {
            perderPareamento(c);
            throw new NaoAutorizado();
        }
        if (r.codigo != 200) {
            JSONObject j = r.json();
            String e = j != null ? j.optString("erro", "") : "";
            throw new ErroCentral(r.codigo, e.isEmpty() ? "A Central respondeu com erro (" + r.codigo + ")." : e);
        }
        return r;
    }

    static JSONObject fila(Context c) throws IOException {
        Resposta r = autenticado(c, "/m/fila", "GET", null, 20000);
        JSONObject j = r.json();
        if (j == null || !j.optBoolean("ok", false)) throw new ErroCentral(r.codigo, "Resposta inválida da Central.");
        return j;
    }

    /** Macros prontas que a Central tem para este celular ({"shopee": {...}, "tiktok": {...}}). */
    static JSONObject macros(Context c) throws IOException {
        Resposta r = autenticado(c, "/m/macros", "GET", null, 15000);
        JSONObject j = r.json();
        return j == null ? null : j.optJSONObject("macros");
    }

    static org.json.JSONArray pedidosLink(Context c) throws IOException {
        JSONObject j = autenticado(c, "/m/pedidos_link", "GET", null, 15000).json();
        return j == null ? null : j.optJSONArray("pedidos");
    }

    static JSONObject enviarLink(Context c, String id, String link, String erro) throws IOException {
        JSONObject corpo = new JSONObject();
        try {
            corpo.put("id", id);
            corpo.put("link", link);
            corpo.put("erro", erro);
        } catch (JSONException e) {
            return null;
        }
        Resposta r = requisitarComTroca(c, "/m/link", "POST", Prefs.token(c), corpo, 30000);
        return r.json();
    }

    static void status(Context c, String id, String plataforma, String etapa, String detalhe) throws IOException {
        JSONObject corpo = new JSONObject();
        try {
            corpo.put("id", id);
            corpo.put("etapa", etapa);
            corpo.put("detalhe", detalhe == null ? "" : detalhe);
            corpo.put("plataforma", Plataforma.normalizar(plataforma));
        } catch (JSONException e) {
            return;
        }
        autenticado(c, "/m/status", "POST", corpo, 15000);
    }

    /** Abre o download do vídeo (já com resposta 200). Quem chama deve dar disconnect(). */
    static HttpURLConnection abrirDownload(Context c, String caminho) throws IOException {
        String base = Prefs.baseUrl(c);
        String token = Prefs.token(c);
        if (base.isEmpty() || token.isEmpty())
            throw new ErroCentral(0, "O celular ainda não está pareado com a Central.");
        String url = caminho.startsWith("http") ? caminho : base + (caminho.startsWith("/") ? "" : "/") + caminho;
        HttpURLConnection con = (HttpURLConnection) new URL(url).openConnection();
        con.setConnectTimeout(8000);
        con.setReadTimeout(30000);
        con.setUseCaches(false);
        con.setRequestProperty(CABECALHO_TOKEN, token);
        // Sem isto o cliente HTTP do Android pede gzip por padrão e, com o servidor
        // Python da Central, perde o ÚLTIMO byte do vídeo ("unexpected end of stream").
        // Testado no emulador: padrão = 6850797/6850798 bytes; identity = completo.
        con.setRequestProperty("Accept-Encoding", "identity");
        int cod;
        try {
            cod = con.getResponseCode();
        } catch (IOException e) {
            con.disconnect();
            throw e;
        }
        if (cod == 401) {
            con.disconnect();
            perderPareamento(c);
            throw new NaoAutorizado();
        }
        if (cod != 200) {
            con.disconnect();
            throw new ErroCentral(cod, "A Central não entregou o vídeo (erro " + cod + ").");
        }
        return con;
    }

    static String mensagemAmigavel(Throwable e) {
        if (e instanceof ErroCentral) return e.getMessage();
        if (e instanceof SocketTimeoutException) return "A Central demorou demais para responder.";
        if (e instanceof ConnectException || e instanceof NoRouteToHostException || e instanceof UnknownHostException)
            return "Não foi possível conectar à Central. Verifique se o PC está ligado com a Central aberta e se o celular está no mesmo Wi‑Fi ou com o Tailscale ligado.";
        String m = e == null ? null : e.getMessage();
        return "Falha de comunicação" + (m == null || m.isEmpty() ? "." : ": " + m);
    }
}
