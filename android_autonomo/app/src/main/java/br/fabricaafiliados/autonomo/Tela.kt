package br.fabricaafiliados.autonomo

import android.app.Activity
import android.graphics.Color
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel

abstract class Tela : Activity() {
    protected val tarefas = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    protected val db get() = FabricaDb.obter(this)

    protected fun layout(titulo: String): LinearLayout {
        val margem = (resources.displayMetrics.density * 20).toInt()
        val raiz = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(margem, margem, margem, margem)
        }
        raiz.addView(TextView(this).apply { text = titulo; textSize = 26f; setTextColor(Color.rgb(155, 40, 18)) })
        setContentView(ScrollView(this).apply { addView(raiz) })
        return raiz
    }

    protected fun LinearLayout.texto(valor: String) = TextView(this@Tela).also {
        it.text = valor
        it.textSize = 16f
        addView(it)
    }

    protected fun LinearLayout.botao(rotulo: String, acao: () -> Unit) = Button(this@Tela).also {
        it.text = rotulo
        it.isAllCaps = false
        it.setOnClickListener { acao() }
        addView(it)
    }

    protected fun aviso(texto: String) = Toast.makeText(this, texto, Toast.LENGTH_LONG).show()

    override fun onDestroy() {
        tarefas.cancel()
        super.onDestroy()
    }
}
