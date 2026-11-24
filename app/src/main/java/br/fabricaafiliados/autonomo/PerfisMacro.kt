package br.fabricaafiliados.autonomo

import android.content.Context
import androidx.room.withTransaction
import kotlinx.coroutines.flow.first

/** Cadastro de macros Shopee; cada ID possui passos, boxes e templates independentes. */
internal object PerfisMacro {
    suspend fun adicionar(c: Context, nome: String, banco: FabricaDb = FabricaDb.obter(c)): Long = banco.withTransaction {
        val rotulo = nome.trim()
        require(rotulo.isNotEmpty() && rotulo.length <= 80) { "Informe um nome de até 80 caracteres." }
        require(banco.dao().macros().first().none { it.pacote == MacroPadraoShopee.PACOTE_SHOPEE && it.nome.equals(rotulo, true) }) {
            "Já existe uma macro com esse nome."
        }
        banco.salvarMacro(Macro(nome = rotulo, pacote = MacroPadraoShopee.PACOTE_SHOPEE), MacroPadraoShopee.obterPassos())
    }

    suspend fun ativar(c: Context, id: Long, banco: FabricaDb = FabricaDb.obter(c)) {
        val macro = banco.dao().macro(id)
        require(macro?.pacote == MacroPadraoShopee.PACOTE_SHOPEE && banco.dao().passos(id).isNotEmpty()) {
            "Escolha uma macro da Shopee com passos cadastrados."
        }
        Configuracoes.definirMacroDePublicacao(c, id)
    }
}
