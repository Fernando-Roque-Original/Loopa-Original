package br.fabricaafiliados.autonomo

import android.content.Context

/** Uma permissão marcada no Android não garante que o serviço esteja respondendo. */
internal object ModoTrabalho {
    fun motivoBloqueio(habilitada: Boolean, conectado: Boolean, respondendo: Boolean): String? = when {
        !habilitada -> "Entre no Modo Trabalho: ative a acessibilidade do ShopeeMachine antes de usar qualquer macro."
        !conectado || !respondendo -> "A acessibilidade do ShopeeMachine não está respondendo. Desative e ative o serviço novamente para entrar no Modo Trabalho."
        else -> null
    }

    fun motivoBloqueio(c: Context): String? {
        val servico = ShopeeAutoPosterService.instancia
        return motivoBloqueio(
            habilitada = Permissoes.acessibilidadeAtiva(c),
            conectado = servico != null,
            respondendo = servico?.prontoParaMacros() == true,
        )
    }

    fun ativo(c: Context): Boolean = motivoBloqueio(c) == null
}
