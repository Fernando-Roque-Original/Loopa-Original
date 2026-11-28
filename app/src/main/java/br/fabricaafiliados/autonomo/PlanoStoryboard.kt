package br.fabricaafiliados.autonomo

import android.content.Context
import org.json.JSONObject

internal enum class GeradorStoryboard(val chave: String, val titulo: String) {
    GEMINI("gemini", "Gemini"), FLOW("flow", "Flow");
    companion object {
        fun de(chave: String): GeradorStoryboard = entries.single { it.chave == chave }
    }
}

/** Copiado para o pacote: alterações no painel valem somente para as próximas produções. */
internal data class PlanoStoryboard(val imagem: GeradorStoryboard, val video: GeradorStoryboard) {
    val resumo get() = "Imagem: ${imagem.titulo} → Vídeo: ${video.titulo}"
    fun json(): JSONObject = JSONObject().put("imagem", imagem.chave).put("video", video.chave)
    companion object {
        val combinacoes = GeradorStoryboard.entries.flatMap { imagem -> GeradorStoryboard.entries.map { PlanoStoryboard(imagem, it) } }
        fun de(j: JSONObject) = PlanoStoryboard(GeradorStoryboard.de(j.getString("imagem")), GeradorStoryboard.de(j.getString("video")))
        fun configurado(c: Context): PlanoStoryboard {
            val p = c.getSharedPreferences("storyboard", Context.MODE_PRIVATE)
            return PlanoStoryboard(GeradorStoryboard.de(p.getString("imagem", "flow")!!), GeradorStoryboard.de(p.getString("video", "flow")!!))
        }
        fun salvar(c: Context, plano: PlanoStoryboard) {
            check(c.getSharedPreferences("storyboard", Context.MODE_PRIVATE).edit()
                .putString("imagem", plano.imagem.chave).putString("video", plano.video.chave).commit())
        }
        fun padrao(c: Context) = c.getSharedPreferences("storyboard", Context.MODE_PRIVATE).getBoolean("padrao", false)
        fun definirPadrao(c: Context, ativo: Boolean) {
            check(c.getSharedPreferences("storyboard", Context.MODE_PRIVATE).edit().putBoolean("padrao", ativo).commit())
        }
    }
}
