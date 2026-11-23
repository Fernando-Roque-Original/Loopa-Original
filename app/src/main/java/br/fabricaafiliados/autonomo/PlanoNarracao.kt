package br.fabricaafiliados.autonomo

import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale

/** Clima é direção de áudio; nunca autoriza inventar uma característica do produto. */
enum class ClimaCena(val codigo: String, val rotulo: String) {
    CURIOSO("curioso", "Curioso · gancho"),
    PRECISAO("precisao", "Precisão · detalhe comprovado"),
    PROCESSO("processo", "Processo · explicação"),
    TENSAO("tensao", "Impacto · destaque"),
    CONCLUSAO("conclusao", "Conclusão · carrinho");

    companion object {
        private fun normalizar(s: String) = Normalizer.normalize(s, Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT).trim()
        fun ler(codigo: String?): ClimaCena? = entries.firstOrNull { it.codigo == normalizar(codigo.orEmpty()) }
        fun inferirTexto(texto: String): ClimaCena {
            val t = normalizar(texto)
            return when {
                "carrinho" in t -> CONCLUSAO
                '?' in texto || "..." in texto || '…' in texto -> CURIOSO
                listOf("detalhe", "medida", "acabamento", "precis", "delicad").any(t::contains) -> PRECISAO
                '!' in texto || listOf("impacto", "urgente", "oferta").any(t::contains) -> TENSAO
                else -> PROCESSO
            }
        }
        fun resolver(cena: CenaNarracao, indice: Int, total: Int): ClimaCena {
            ler(cena.clima)?.let { return it }
            if (indice == 0) return CURIOSO
            if (total > 1 && indice == total - 1) return CONCLUSAO
            return inferirTexto(cena.texto)
        }
    }
}

data class CenaNarracao(val texto: String, val clima: String? = null)

internal object PlanoNarracao {
    private fun normalizar(s: String) = s.trim().replace(Regex("\\s+"), " ")

    /** Um plano novo deve narrar exatamente o roteiro validado, na mesma ordem. */
    fun validar(roteiro: String, cenas: List<CenaNarracao>) {
        require(cenas.size in 1..12 && cenas.all { it.texto.isNotBlank() && it.texto.length <= 2000 }) {
            "Use de uma a doze cenas de narração com até 2000 caracteres cada."
        }
        require(normalizar(cenas.joinToString(" ") { it.texto }) == normalizar(roteiro)) {
            "As cenas precisam reproduzir o roteiro completo, sem acrescentar nem omitir texto."
        }
        require(cenas.all { it.clima.isNullOrBlank() || ClimaCena.ler(it.clima) != null }) { "Clima de cena inválido." }
    }

    fun resolver(roteiro: String, cenas: List<CenaNarracao> = emptyList()): List<CenaNarracao> {
        require(roteiro.isNotBlank()) { "Roteiro ausente." }
        if (cenas.isNotEmpty()) { validar(roteiro, cenas); return cenas }
        val frases = roteiro.trim().split(Regex("(?<=[.!?…])\\s+|[\\r\\n]+"))
            .filter(String::isNotBlank)
        // Roteiros antigos continuam legíveis; não é necessário regenerar com IA.
        val partes = if (frases.size <= 12) frases else frases.chunked((frases.size + 11) / 12).map { it.joinToString(" ") }
        return partes.map { CenaNarracao(it) }.also { validar(roteiro, it) }
    }

    fun deJson(a: JSONArray?): List<CenaNarracao> = if (a == null) emptyList() else
        (0 until a.length()).map { i -> a.getJSONObject(i).let {
            CenaNarracao(it.optString("texto", it.optString("narracao")).trim(),
                it.optString("clima").takeIf(String::isNotBlank))
        } }

    fun json(cenas: List<CenaNarracao>) = JSONArray().apply {
        cenas.forEach { c -> put(JSONObject().put("texto", c.texto).apply {
            c.clima?.takeIf(String::isNotBlank)?.let { put("clima", it) }
        }) }
    }
}
