package br.fabricaafiliados.celular;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/** Configurações e estado persistente do app (SharedPreferences). */
final class Prefs {
    private Prefs() {}

    private static SharedPreferences sp(Context c) {
        return c.getApplicationContext().getSharedPreferences("fabrica", Context.MODE_PRIVATE);
    }

    // ---------- Pareamento ----------
    static String baseUrl(Context c) { return sp(c).getString("base_url", ""); }
    static String token(Context c) { return sp(c).getString("token", ""); }
    static String nomePc(Context c) { return sp(c).getString("nome_pc", ""); }

    static boolean pareado(Context c) {
        return !token(c).isEmpty() && !baseUrl(c).isEmpty();
    }

    static void salvarPareamento(Context c, String base, String token, String nome) {
        sp(c).edit()
                .putString("base_url", base)
                .putString("token", token)
                .putString("nome_pc", nome == null ? "" : nome)
                .apply();
    }

    /** Troca só o endereço em uso (o token continua): usado quando a rede de casa cai e o Tailscale responde. */
    static void definirBase(Context c, String base) { sp(c).edit().putString("base_url", base).apply(); }

    // ---------- Conexão: mesma rede ou Tailscale (escolhido na Central) ----------
    static String conexaoModo(Context c) { return sp(c).getString("conexao_modo", "auto"); }

    /** Endereços que a Central mandou, na ordem de tentativa. */
    static java.util.List<String> conexaoOrdem(Context c) {
        java.util.List<String> l = new java.util.ArrayList<>();
        try {
            JSONArray a = new JSONArray(sp(c).getString("conexao_ordem", "[]"));
            for (int i = 0; i < a.length(); i++) if (!a.optString(i).isEmpty()) l.add(a.optString(i));
        } catch (JSONException ignored) {
        }
        return l;
    }

    static String conexaoEndereco(Context c, String tipo) { return sp(c).getString("conexao_" + tipo, ""); }

    static void aplicarConexao(Context c, JSONObject cx) {
        if (cx == null) return;
        JSONArray ordem = cx.optJSONArray("ordem");
        sp(c).edit()
                .putString("conexao_modo", cx.optString("modo", "auto"))
                .putString("conexao_ordem", ordem == null ? "[]" : ordem.toString())
                .putString("conexao_rede", cx.optString("rede", ""))
                .putString("conexao_tailscale", cx.optString("tailscale", ""))
                .apply();
    }

    // ---------- Vídeos da Fábrica escondidos durante uma postagem (Galeria.ocultarOutros) ----------
    static java.util.Set<String> ocultosGaleria(Context c) {
        return new java.util.HashSet<>(sp(c).getStringSet("ocultos_galeria", new java.util.HashSet<>()));
    }

    static void definirOcultosGaleria(Context c, java.util.Set<String> s) {
        sp(c).edit().putStringSet("ocultos_galeria", new java.util.HashSet<>(s)).commit();
    }

    static void limparPareamento(Context c) {
        sp(c).edit().remove("token").apply();
    }

    // ---------- Postagem automática ----------
    static boolean auto(Context c) { return sp(c).getBoolean("auto", false); }

    static void definirAuto(Context c, boolean v) {
        sp(c).edit().putBoolean("auto", v).putBoolean("config_local", true).apply();
    }

    static int maxDia(Context c) { return sp(c).getInt("max_dia", 3); }

    static void definirMaxDia(Context c, int v) {
        sp(c).edit().putInt("max_dia", Math.max(0, Math.min(100, v))).putBoolean("config_local", true).apply();
    }

    /** Aplica a sugestão da Central (auto / max_dia) apenas se o usuário nunca mexeu nessas opções no celular. */
    static void aplicarSugestaoCentral(Context c, JSONObject fila) {
        if (sp(c).getBoolean("config_local", false) || fila == null) return;
        SharedPreferences.Editor e = sp(c).edit();
        if (fila.has("auto")) e.putBoolean("auto", fila.optBoolean("auto", false));
        if (fila.has("max_dia")) e.putInt("max_dia", Math.max(0, Math.min(100, fila.optInt("max_dia", 3))));
        e.apply();
    }

    // ---------- Fila (cache da última resposta de /m/fila) ----------
    static String filaJson(Context c) { return sp(c).getString("fila", ""); }

    static void definirFilaJson(Context c, String json) { sp(c).edit().putString("fila", json).apply(); }

    static synchronized void atualizarStatusCache(Context c, String id, String plataforma, String status) {
        String json = filaJson(c);
        if (json.isEmpty()) return;
        try {
            JSONObject o = new JSONObject(json);
            JSONArray arr = o.optJSONArray("videos");
            if (arr == null) return;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject v = arr.optJSONObject(i);
                if (v == null || !id.equals(v.optString("id"))) continue;
                if (Plataforma.SHOPEE.equals(plataforma) || !v.has("status_por_rede")) v.put("status", status);
                JSONObject spr = v.optJSONObject("status_por_rede");
                if (spr == null) {
                    spr = new JSONObject();
                    v.put("status_por_rede", spr);
                }
                spr.put(plataforma, status);
                JSONArray pe = v.optJSONArray("pendente_em");
                if (pe != null && ("rascunho".equals(status) || "publicado".equals(status))) {
                    JSONArray novo = new JSONArray();
                    for (int k = 0; k < pe.length(); k++)
                        if (!plataforma.equals(pe.optString(k))) novo.put(pe.optString(k));
                    v.put("pendente_em", novo);
                }
            }
            definirFilaJson(c, o.toString());
        } catch (JSONException ignored) {
        }
    }

    // ---------- Última sincronização ----------
    static void registrarSync(Context c, String msg) {
        sp(c).edit().putString("sync_msg", msg).putLong("sync_quando", System.currentTimeMillis()).apply();
    }

    static String syncMsg(Context c) { return sp(c).getString("sync_msg", ""); }
    static long syncQuando(Context c) { return sp(c).getLong("sync_quando", 0L); }

    // ---------- Contagem diária ----------
    private static String hoje() {
        return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date());
    }

    static int postadosHoje(Context c, String plataforma) {
        if (!hoje().equals(sp(c).getString("hoje_data_" + plataforma, ""))) return 0;
        return sp(c).getInt("hoje_qtd_" + plataforma, 0);
    }

    static synchronized void contarPostagemHoje(Context c, String plataforma) {
        int n = postadosHoje(c, plataforma) + 1;
        sp(c).edit().putString("hoje_data_" + plataforma, hoje()).putInt("hoje_qtd_" + plataforma, n).apply();
    }

    // ---------- TikTok ----------
    static boolean tiktokAtivo(Context c) { return sp(c).getBoolean("tiktok_ativo", true); }
    static void definirTiktokAtivo(Context c, boolean v) { sp(c).edit().putBoolean("tiktok_ativo", v).apply(); }

    /** Chave local por rede: "postado_shopee", "tentado_tiktok"... ("postado" antigo = Shopee). */
    static boolean marcaLocal(Context c, String id, String marca, String plataforma) {
        JSONObject l = local(c, id);
        if (l.optBoolean(marca + "_" + plataforma)) return true;
        return Plataforma.SHOPEE.equals(plataforma) && l.optBoolean(marca);
    }

    static void definirMarcaLocal(Context c, String id, String marca, String plataforma, boolean valor) {
        atualizarLocal(c, id, marca + "_" + plataforma, valor ? Boolean.TRUE : null);
        if (!valor && Plataforma.SHOPEE.equals(plataforma)) atualizarLocal(c, id, marca, null);
    }

    // ---------- Estado local por vídeo (uri baixada, postado, etc.) ----------
    private static JSONObject locais(Context c) {
        try {
            return new JSONObject(sp(c).getString("locais", "{}"));
        } catch (JSONException e) {
            return new JSONObject();
        }
    }

    static synchronized JSONObject local(Context c, String id) {
        JSONObject o = locais(c).optJSONObject(id);
        return o == null ? new JSONObject() : o;
    }

    static synchronized void atualizarLocal(Context c, String id, String chave, Object valor) {
        JSONObject todos = locais(c);
        JSONObject o = todos.optJSONObject(id);
        if (o == null) o = new JSONObject();
        try {
            if (valor == null) o.remove(chave);
            else o.put(chave, valor);
            todos.put(id, o);
        } catch (JSONException ignored) {
        }
        sp(c).edit().putString("locais", todos.toString()).apply();
    }

    /** Evita repetir o aviso "Toque para postar" para o mesmo vídeo. */
    static String ultimoAvisoToque(Context c) { return sp(c).getString("aviso_toque", ""); }
    static void definirUltimoAvisoToque(Context c, String chave) { sp(c).edit().putString("aviso_toque", chave).apply(); }
}
