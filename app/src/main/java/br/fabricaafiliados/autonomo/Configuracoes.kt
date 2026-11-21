package br.fabricaafiliados.autonomo

import android.content.Context

/**
 * Preferencias operacionais que nao pertencem ao banco.
 *
 * A macro de publicacao e a escolha de confirmacao ficam aqui porque sao
 * configuracoes de aparelho, nao dados de fila.
 */
internal object Configuracoes {
    private const val ARQUIVO = "operacao"
    private const val CHAVE_MACRO = "macroPublicacao"
    private const val CHAVE_CONFIRMAR = "confirmacaoManual"

    private fun prefs(c: Context) = c.getSharedPreferences(ARQUIVO, Context.MODE_PRIVATE)

    /** Id da macro que publica na Shopee. Nulo significa publicacao desassistida desligada. */
    fun macroDePublicacao(c: Context): Long? =
        prefs(c).getLong(CHAVE_MACRO, 0L).takeIf { it > 0L }

    fun definirMacroDePublicacao(c: Context, id: Long?) {
        check(prefs(c).edit().putLong(CHAVE_MACRO, id ?: 0L).commit())
    }

    /**
     * Quando falso (padrao), a macro bem-sucedida e tratada como publicada.
     * Quando verdadeiro, o operador confirma o desfecho antes de fechar a postagem.
     */
    fun confirmacaoManual(c: Context): Boolean = prefs(c).getBoolean(CHAVE_CONFIRMAR, false)

    fun pararAntesPublicar(c: Context): Boolean = prefs(c).getBoolean("pararAntesPublicar", false)
    fun definirPararAntesPublicar(c: Context, ativa: Boolean) {
        check(prefs(c).edit().putBoolean("pararAntesPublicar", ativa).commit())
    }

    fun definirConfirmacaoManual(c: Context, ativa: Boolean) {
        check(prefs(c).edit().putBoolean(CHAVE_CONFIRMAR, ativa).commit())
    }
}
