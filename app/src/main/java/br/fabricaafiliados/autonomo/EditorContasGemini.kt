package br.fabricaafiliados.autonomo

import android.app.Activity
import android.app.AlertDialog
import android.text.InputType
import android.view.ViewGroup
import android.widget.*

internal object EditorContasGemini {
    fun abrir(activity: Activity, aoSalvar: () -> Unit) {
        val campos = mutableListOf<EditText>()
        val linhas = mutableListOf<LinearLayout>()
        val rotulos = mutableListOf<TextView>()
        val densidade = activity.resources.displayMetrics.density
        fun dp(n: Int) = (n * densidade).toInt()
        val conteudo = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(12))
        }
        conteudo.addView(TextView(activity).apply {
            text = "Informe as contas Google já conectadas no Android e com acesso a vídeos no Gemini."
        })
        val lista = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        conteudo.addView(lista)
        fun renumerar() {
            campos.forEachIndexed { i, campo ->
                rotulos[i].text = "E-mail ${i + 1}"
                campo.contentDescription = "E-mail Gemini ${i + 1}"
            }
        }
        fun adicionar(email: String = "") {
            val linha = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            val rotulo = TextView(activity).apply { setPadding(0, dp(16), 0, dp(4)) }
            linha.addView(rotulo)
            val entrada = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            val campo = EditText(activity).apply {
                hint = "nome@gmail.com"
                textSize = 16f
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                setSingleLine(true)
                setText(email)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            entrada.addView(campo)
            entrada.addView(Button(activity).apply {
                text = "×"
                contentDescription = "Remover este e-mail"
                layoutParams = LinearLayout.LayoutParams(dp(44), dp(48))
                setOnClickListener {
                    val indice = campos.indexOf(campo)
                    if (indice >= 0) {
                        campos.removeAt(indice); linhas.removeAt(indice); rotulos.removeAt(indice)
                        lista.removeView(linha); renumerar()
                    }
                }
            })
            linha.addView(entrada)
            campos.add(campo); linhas.add(linha); rotulos.add(rotulo)
            lista.addView(linha); renumerar()
        }
        val contas = ContasGemini.configuradas(activity)
        contas.forEach(::adicionar)
        repeat((2 - contas.size).coerceAtLeast(0)) { adicionar() }
        conteudo.addView(Button(activity).apply {
            text = "+ Adicionar e-mail"
            setOnClickListener { adicionar(); campos.last().requestFocus() }
        })
        val scroll = ScrollView(activity).apply { addView(conteudo) }
        val d = AlertDialog.Builder(activity).setTitle("Contas do Gemini").setView(scroll)
            .setNegativeButton("Cancelar", null).setPositiveButton("Salvar", null).create()
        d.setOnShowListener {
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                campos.forEach { it.error = null }
                val invalido = campos.firstOrNull { it.text.isNotBlank() && !ContasGemini.emailValido(it.text.toString()) }
                if (invalido != null) {
                    invalido.error = "Informe um e-mail válido neste campo"
                    invalido.requestFocus()
                } else {
                    runCatching { ContasGemini.salvar(activity, campos.map { it.text.toString() }) }
                        .onSuccess { aoSalvar(); d.dismiss() }
                        .onFailure { Toast.makeText(activity, it.message ?: "Não foi possível salvar as contas.", Toast.LENGTH_LONG).show() }
                }
            }
        }
        d.show()
        // Mantém Salvar/Cancelar acessíveis mesmo com muitas contas cadastradas.
        scroll.layoutParams = scroll.layoutParams.apply { height = (activity.resources.displayMetrics.heightPixels * .52f).toInt() }
    }
}
