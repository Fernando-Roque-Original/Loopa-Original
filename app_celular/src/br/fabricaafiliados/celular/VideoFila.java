package br.fabricaafiliados.celular;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Um vídeo aprovado na fila da Central. */
final class VideoFila {
    String id = "";
    String produto = "";
    String legenda = "";
    /** Legenda curta da Shopee (limite de 150 caracteres); vazia = usar a normal. */
    String legendaShopee = "";
    String busca = "";
    String link = "";
    /** Página do produto na Shopee (sem link de afiliado): usada para curtir antes de postar. */
    String urlProduto = "";
    String video = "";
    long tamanho;
    double atualizado;
    String status = "pendente";
    /** Redes onde o vídeo ainda não foi postado (null = Central antiga, sem o campo). */
    List<String> pendenteEm;
    final Map<String, String> statusPorRede = new LinkedHashMap<>();

    static VideoFila deJson(JSONObject o) {
        VideoFila v = new VideoFila();
        v.id = o.optString("id", "");
        v.produto = o.optString("produto", "");
        v.legenda = o.optString("legenda", "");
        v.legendaShopee = o.optString("legenda_shopee", "");
        v.busca = o.optString("busca", "");
        v.link = o.optString("link", "");
        v.urlProduto = o.optString("url_produto", "");
        v.video = o.optString("video", "");
        v.tamanho = o.optLong("tamanho", 0L);
        v.atualizado = o.optDouble("atualizado", 0d);
        v.status = o.optString("status", "pendente");
        JSONArray pe = o.optJSONArray("pendente_em");
        if (pe != null) {
            v.pendenteEm = new ArrayList<>();
            for (int i = 0; i < pe.length(); i++) {
                String p = pe.optString(i, "");
                if (!p.isEmpty()) v.pendenteEm.add(p);
            }
        }
        JSONObject spr = o.optJSONObject("status_por_rede");
        if (spr != null) {
            JSONArray nomes = spr.names();
            if (nomes != null)
                for (int i = 0; i < nomes.length(); i++) {
                    String k = nomes.optString(i);
                    v.statusPorRede.put(k, spr.optString(k, ""));
                }
        }
        return v;
    }

    /** Lê a lista a partir do JSON de /m/fila (ou do cache). Nunca lança exceção. */
    static List<VideoFila> daFila(String json) {
        List<VideoFila> lista = new ArrayList<>();
        if (json == null || json.isEmpty()) return lista;
        try {
            JSONArray arr = new JSONObject(json).optJSONArray("videos");
            if (arr == null) return lista;
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                VideoFila v = deJson(o);
                if (!v.id.isEmpty()) lista.add(v);
            }
        } catch (JSONException ignored) {
        }
        return lista;
    }

    static List<VideoFila> doCache(Context c) {
        return daFila(Prefs.filaJson(c));
    }

    static VideoFila porId(Context c, String id) {
        for (VideoFila v : doCache(c)) if (v.id.equals(id)) return v;
        return null;
    }

    /** Status do vídeo em uma rede ("" se a Central não informou). */
    String statusEm(String plataforma) {
        String s = statusPorRede.get(plataforma);
        if (s != null && !s.isEmpty()) return s;
        if (Plataforma.SHOPEE.equals(plataforma) && statusPorRede.isEmpty()) return status;
        return "";
    }

    /** Ainda falta postar nesta rede? */
    boolean pendente(String plataforma) {
        if (pendenteEm != null) return pendenteEm.contains(plataforma);
        String s = statusEm(plataforma);
        return !"rascunho".equals(s) && !"publicado".equals(s);
    }

    /** Falta postar em alguma rede? */
    boolean pendenteEmAlguma() {
        if (pendenteEm != null) return !pendenteEm.isEmpty();
        for (String p : Plataforma.TODAS) if (pendente(p)) return true;
        return false;
    }

    String caminhoVideo() {
        if (video != null && !video.isEmpty()) return video;
        try {
            return "/m/video?id=" + URLEncoder.encode(id, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            return "/m/video?id=" + id;
        }
    }

    /** Legenda certa para a rede (a Shopee aceita no máximo 150 caracteres). */
    String legendaPara(String plataforma) {
        if (Plataforma.SHOPEE.equals(Plataforma.normalizar(plataforma)) && !legendaShopee.isEmpty()) return legendaShopee;
        return legenda;
    }

    Map<String, String> variaveis(String plataforma) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("{LEGENDA}", legendaPara(plataforma));
        m.put("{BUSCA}", busca);
        m.put("{LINK}", link);
        m.put("{PRODUTO}", produto);
        return m;
    }

    static String rotuloStatus(String s) {
        if (s == null) return "Desconhecido";
        switch (s) {
            case "pendente": return "Pendente (ainda não baixado)";
            case "baixado": return "Baixado – aguardando postagem";
            case "postando": return "Postando…";
            case "rascunho": return "Rascunho salvo";
            case "publicado": return "Publicado";
            case "erro": return "Erro na postagem";
            default: return s;
        }
    }
}
