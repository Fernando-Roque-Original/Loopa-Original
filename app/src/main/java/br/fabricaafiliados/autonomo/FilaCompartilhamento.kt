package br.fabricaafiliados.autonomo

import android.content.Context

/**
 * Fila de links compartilhados da Shopee.
 *
 * A versão anterior gravava `pending_url` e `pending_title`, dois campos únicos.
 * Compartilhar A e depois B antes de o painel consumir **substituía** A: a
 * primeira ação do operador desaparecia sem aviso, e o painel mostrava só B.
 *
 * Aqui os itens ficam em ordem FIFO numa única string JSON. O limite de 20 evita
 * crescimento sem controle e descarta os mais antigos, avisando no log — perder
 * o mais antigo é melhor do que perder o mais recente, que é o que o operador
 * acabou de compartilhar.
 */
internal object FilaCompartilhamento {
    private const val PREFS = "share_queue"
    private const val CHAVE = "pendentes"
    private const val MAXIMO = 20
    private const val SEPARADOR_ITEM = "\u001F"
    private const val SEPARADOR_CAMPO = "\u001E"

    data class Item(val url: String, val titulo: String?)

    @Synchronized fun enfileirar(c: Context, url: String, titulo: String?) {
        val prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val atual = listar(c).toMutableList()
        atual += Item(url, titulo)
        while (atual.size > MAXIMO) {
            val descartado = atual.removeAt(0)
            FabricaLog.w("ShopeeShare", "Fila cheia; compartilhamento antigo descartado: ${descartado.url}")
        }
        gravar(prefs, atual)
        // Os campos antigos deixam de ser usados, mas sao limpos para uma
        // instalacao atualizada nao consumir um pendente obsoleto.
        prefs.edit().remove("pending_url").remove("pending_title").apply()
    }

    fun listar(c: Context): List<Item> {
        val bruto = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(CHAVE, null) ?: return emptyList()
        return bruto.split(SEPARADOR_ITEM).mapNotNull { linha ->
            if (linha.isBlank()) return@mapNotNull null
            val partes = linha.split(SEPARADOR_CAMPO)
            val url = partes.getOrNull(0).orEmpty()
            if (url.isBlank()) null else Item(url, partes.getOrNull(1)?.takeIf { it.isNotBlank() })
        }
    }

    /** Remove e devolve o item mais antigo. */
    @Synchronized fun retirar(c: Context): Item? {
        val prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val atual = listar(c)
        if (atual.isEmpty()) return null
        gravar(prefs, atual.drop(1))
        return atual.first()
    }

    /** Devolve o item para a frente da fila quando o processamento falhou. */
    @Synchronized fun devolver(c: Context, item: Item) {
        val prefs = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        gravar(prefs, (listOf(item) + listar(c)).take(MAXIMO))
    }

    fun limpar(c: Context) {
        gravar(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE), emptyList())
    }

    fun tamanho(c: Context): Int = listar(c).size

    private fun gravar(prefs: android.content.SharedPreferences, itens: List<Item>) {
        val texto = itens.joinToString(SEPARADOR_ITEM) { item ->
            // Os separadores nao podem aparecer no conteudo, senao a linha se
            // divide errado e o link e perdido silenciosamente.
            item.url.replace(SEPARADOR_ITEM, "").replace(SEPARADOR_CAMPO, "") + SEPARADOR_CAMPO +
                (item.titulo.orEmpty().replace(SEPARADOR_ITEM, "").replace(SEPARADOR_CAMPO, ""))
        }
        check(prefs.edit().putString(CHAVE, texto).commit()) { "Não foi possível gravar a fila de compartilhamento." }
    }
}
