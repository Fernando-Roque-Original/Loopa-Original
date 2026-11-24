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
    private const val CHAVE_LIMITE_DIARIO = "limiteDiario"

    private fun prefs(c: Context) = c.getSharedPreferences(ARQUIVO, Context.MODE_PRIVATE)

    /** Quantidade máxima de postagens automáticas por dia na agenda (1..30, padrão 15). */
    fun limiteDiario(c: Context): Int =
        prefs(c).getInt(CHAVE_LIMITE_DIARIO, Agenda.LIMITE_DIARIO)
            .coerceIn(Agenda.MIN_DIARIO, Agenda.MAX_DIARIO)

    fun definirLimiteDiario(c: Context, quantidade: Int) {
        require(quantidade in Agenda.MIN_DIARIO..Agenda.MAX_DIARIO) {
            "A quantidade diária deve ficar entre ${Agenda.MIN_DIARIO} e ${Agenda.MAX_DIARIO}."
        }
        check(prefs(c).edit().putInt(CHAVE_LIMITE_DIARIO, quantidade).commit())
    }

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

    /** Mantém o comportamento anterior até o operador desativar a navegação final. */
    fun rolarVideoAposPostar(c: Context): Boolean = prefs(c).getBoolean("rolarVideoAposPostar", true)
    fun definirRolarVideoAposPostar(c: Context, ativa: Boolean) {
        check(prefs(c).edit().putBoolean("rolarVideoAposPostar", ativa).commit())
    }

    fun pararAntesPublicar(c: Context): Boolean = prefs(c).getBoolean("pararAntesPublicar", false)
    fun definirPararAntesPublicar(c: Context, ativa: Boolean) {
        check(prefs(c).edit().putBoolean("pararAntesPublicar", ativa).commit())
    }

    fun definirConfirmacaoManual(c: Context, ativa: Boolean) {
        check(prefs(c).edit().putBoolean(CHAVE_CONFIRMAR, ativa).commit())
    }
}
