package br.fabricaafiliados.autonomo

import android.app.Activity
import android.app.AlertDialog
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView

/** Lista rolável e ações empilhadas: nenhuma opção depende do espaço da barra nativa de três botões. */
internal object DialogoProdutosLoja {
    fun mostrar(activity: Activity, titulo: String, rotulos: Array<String>, marcados: BooleanArray,
        aoImportar: (Boolean) -> Boolean): AlertDialog {
        require(rotulos.size == marcados.size)
        fun dp(v: Int) = (v * activity.resources.displayMetrics.density).toInt()
        val paleta = TemaApp.atual
        val conteudo = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, dp(12), dp(8))
        }
        conteudo.addView(TextView(activity).apply {
            text = "Só adicionar mantém os produtos em espera."
            textSize = 14f
            setTextColor(paleta.textoMuted)
            setPadding(dp(4), dp(4), dp(4), dp(8))
        })
        val lista = ListView(activity).apply {
            choiceMode = ListView.CHOICE_MODE_MULTIPLE
            adapter = ArrayAdapter(activity, android.R.layout.simple_list_item_multiple_choice, rotulos)
            marcados.indices.forEach { setItemChecked(it, marcados[it]) }
            setOnItemClickListener { _, _, posicao, _ -> marcados[posicao] = isItemChecked(posicao) }
        }
        conteudo.addView(lista, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val dialogo = AlertDialog.Builder(activity).setTitle(titulo).setView(conteudo).create()
        fun botao(idBotao: Int, rotulo: String, acao: () -> Unit) {
            conteudo.addView(Button(activity).apply {
                id = idBotao
                text = rotulo
                isAllCaps = false
                textSize = 14f
                setTextColor(paleta.shopee)
                minHeight = dp(48)
                setOnClickListener { acao() }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        botao(android.R.id.button1, "Só adicionar à fila") { if (aoImportar(false)) dialogo.dismiss() }
        botao(android.R.id.button3, "Adicionar e começar a produzir") { if (aoImportar(true)) dialogo.dismiss() }
        botao(android.R.id.button2, "Cancelar") { dialogo.dismiss() }
        dialogo.show()
        val altura = (activity.windowManager.currentWindowMetrics.bounds.height() * .90).toInt()
        dialogo.window?.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, altura)
        return dialogo
    }
}
