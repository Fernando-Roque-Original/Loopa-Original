package br.fabricaafiliados.autonomo

import android.content.Context
import java.security.MessageDigest
import java.time.LocalDate
import java.util.Locale

internal class FlowSemCreditosException(mensagem: String) : IllegalStateException(mensagem)

internal data class OpcaoContaFlow(val indice: Int, val descricao: String, val chave: String, val googleOne: Boolean)

/** Lógica pura para escolher a próxima conta disponível no menu do Google Flow sem expor e-mails. */
internal object RotacaoContasFlow {
    fun chave(descricao: String): String {
        val email = Regex("[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}")
            .find(descricao)?.value?.lowercase(Locale.ROOT)
        val base = email ?: descricao.lowercase(Locale.ROOT)
            .removePrefix("perfil,")
            .removePrefix("usar ")
            .substringBefore(". conta")
            .substringBefore(" conta do google")
            .trim()
        val digest = MessageDigest.getInstance("SHA-256").digest(base.toByteArray())
        return digest.take(8).joinToString("") { "%02x".format(it.toInt() and 255) }
    }

    fun extrairOpcoes(nos: List<CandidatoNo>): List<OpcaoContaFlow> =
        nos.filter { it.visible && it.enabled && it.clickable && it.contentDesc.startsWith("Usar ", true) }
            .map { n ->
                OpcaoContaFlow(
                    indice = n.indice,
                    descricao = n.contentDesc,
                    chave = chave(n.contentDesc),
                    googleOne = n.contentDesc.contains("Google One", true),
                )
            }

    fun emailContaAtiva(nos: List<CandidatoNo>): String? {
        val email = Regex("[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}")
        return nos.filter { it.visible }.flatMap { n ->
            email.findAll(n.contentDesc.ifBlank { n.texto }).map { it.value.lowercase(Locale.ROOT) }.toList()
        }.distinct().singleOrNull()
    }

    fun escolherProxima(opcoes: List<OpcaoContaFlow>, esgotadas: Set<String>): OpcaoContaFlow? {
        val disponiveis = opcoes.filter { it.chave !in esgotadas }
        return disponiveis.firstOrNull { it.googleOne } ?: disponiveis.firstOrNull()
    }
}

/** Persiste por dia quais contas do Google Flow zeraram créditos (somente por hash anônimo). */
internal object ContasFlow {
    private fun prefs(c: Context) = c.getSharedPreferences("contas_flow", Context.MODE_PRIVATE)
    private fun hoje() = LocalDate.now().toString()

    fun esgotadasHoje(c: Context): MutableSet<String> {
        val p = prefs(c)
        if (p.getString("dia", "") != hoje()) return mutableSetOf()
        return p.getStringSet("esgotadas", emptySet()).orEmpty().toMutableSet()
    }

    fun marcarEsgotadaHoje(c: Context, descricaoConta: String): String {
        val k = RotacaoContasFlow.chave(descricaoConta)
        val atual = esgotadasHoje(c)
        atual += k
        check(prefs(c).edit().putString("dia", hoje()).putStringSet("esgotadas", atual).commit())
        FabricaLog.w("ContasFlow", "Conta Flow [$k] marcada como sem créditos em ${hoje()} (${atual.size} esgotada(s) hoje).")
        return k
    }

    fun limparHoje(c: Context) {
        prefs(c).edit().remove("dia").remove("esgotadas").apply()
    }
}
