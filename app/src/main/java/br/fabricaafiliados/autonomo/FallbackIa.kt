package br.fabricaafiliados.autonomo

import android.content.Context

/**
 * Provedor de IA secundário (fallback) acionado automaticamente pelo [ClienteIa]
 * quando o provedor primário falha (erro HTTP, timeout ou indisponibilidade).
 *
 * A chave fica cifrada em [Segredos] (AndroidKeyStore do próprio aparelho),
 * separada da configuração primária.
 */
internal object FallbackIa {
    private const val ARQUIVO = "fallback_ia"

    private fun prefs(c: Context) = c.getSharedPreferences(ARQUIVO, Context.MODE_PRIVATE)

    fun salvar(c: Context, provedor: Provedor, modelo: String, endpoint: String, token: String) {
        val p = prefs(c)
        val segredos = Segredos(c)
        val antigo = p.getString("credencialAlias", "").orEmpty()
        val novoAlias = segredos.salvar(token.trim())
        check(
            p.edit()
                .putString("provedor", provedor.name)
                .putString("modelo", modelo.trim())
                .putString("endpoint", endpoint.trim())
                .putString("credencialAlias", novoAlias)
                .commit()
        )
        if (antigo.isNotEmpty() && antigo != novoAlias) segredos.remover(antigo)
    }

    fun limpar(c: Context) {
        val p = prefs(c)
        val antigo = p.getString("credencialAlias", "").orEmpty()
        if (antigo.isNotEmpty()) Segredos(c).remover(antigo)
        p.edit().clear().commit()
    }

    fun resumo(c: Context): String? {
        val p = prefs(c)
        val provedor = p.getString("provedor", null) ?: return null
        val modelo = p.getString("modelo", "").orEmpty()
        if (modelo.isBlank()) return null
        return "$provedor/$modelo"
    }

    fun lerCliente(c: Context): ClienteIa? = runCatching {
        val p = prefs(c)
        val provedorNome = p.getString("provedor", null) ?: return null
        val modelo = p.getString("modelo", "").orEmpty()
        val endpoint = p.getString("endpoint", "").orEmpty()
        val alias = p.getString("credencialAlias", "").orEmpty()
        if (modelo.isBlank() || alias.isBlank()) return null
        val token = Segredos(c).ler(alias)
        ClienteIa(Provedor.valueOf(provedorNome), modelo, endpoint, token)
    }.onFailure {
        FabricaLog.w("FallbackIa", "Fallback de IA ignorado por falha na leitura: ${it.message}")
    }.getOrNull()
}
