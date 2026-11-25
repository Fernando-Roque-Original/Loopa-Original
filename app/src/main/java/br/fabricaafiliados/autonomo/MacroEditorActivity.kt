package br.fabricaafiliados.autonomo

import android.app.AlertDialog
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import kotlinx.coroutines.launch

class MacroEditorActivity : Tela() {
    private var macro: Macro? = null
    private val passos = mutableListOf<PassoMacro>()
    private lateinit var lista: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!verificarModoTrabalho()) return
        val raiz = layout("Editar passos da macro")
        raiz.texto("Coordenadas são frações da tela de 0 a 1. Para digitação, use um ID, a dica do campo ou deixe em branco para usar o campo em foco.")
        val adicionar = raiz.botao("Adicionar passo") { editar(null) }
        val salvar = raiz.botao("Salvar macro") {
            val atual = macro ?: return@botao
            tarefas.launch {
                try {
                    db.salvarMacro(atual.copy(atualizadoEm = System.currentTimeMillis()), passos.toList())
                    finish()
                } catch (e: Exception) { aviso(e.message ?: "Não foi possível salvar.") }
            }
        }
        adicionar.isEnabled = false
        salvar.isEnabled = false
        lista = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }.also(raiz::addView)
        tarefas.launch {
            val id = intent.getLongExtra("id", 0)
            macro = db.dao().macro(id)
            if (macro == null) { aviso("Macro não encontrada."); finish(); return@launch }
            passos.addAll(db.dao().passos(id))
            adicionar.isEnabled = true
            salvar.isEnabled = true
            atualizar()
        }
    }

    override fun onResume() {
        super.onResume()
        if (!isFinishing) verificarModoTrabalho()
    }

    private fun verificarModoTrabalho(): Boolean {
        val motivo = ModoTrabalho.motivoBloqueio(this) ?: return true
        aviso(motivo)
        finish()
        return false
    }

    private fun atualizar() {
        lista.removeAllViews()
        for ((i, p) in passos.withIndex()) {
            lista.texto("${i + 1}. ${p.tipo} ${p.seletor} · pausa ${p.esperaMs} ms")
            lista.botao("Editar este passo") { editar(i) }
            lista.botao("Testar este passo") {
                if (!exigirModoTrabalho()) return@botao
                val atual = macro ?: return@botao
                if (ShopeeAutoPosterService.instancia?.testarPasso(atual.pacote, p, atual.id) != true)
                    aviso("Ative a acessibilidade ou aguarde a execução atual.")
            }
            if (i > 0) lista.botao("Subir passo") { mover(i, i - 1) }
            if (i + 1 < passos.size) lista.botao("Descer passo") { mover(i, i + 1) }
            lista.botao("Retirar passo") { passos.removeAt(i); atualizar() }
        }
    }

    private fun mover(antes: Int, depois: Int) {
        passos.add(depois, passos.removeAt(antes))
        atualizar()
    }

    private fun editar(i: Int?) {
        if (i == null && passos.size >= 100) { aviso("A macro aceita até 100 passos."); return }
        val atual = i?.let(passos::get) ?: PassoMacro(tipo = TipoPasso.CLICK_NODE_TEXT.name)
        val painel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val tipo = Spinner(this).apply {
            adapter = ArrayAdapter(this@MacroEditorActivity, android.R.layout.simple_spinner_dropdown_item,
                TipoPasso.entries.map { it.name })
            setSelection(TipoPasso.valueOf(atual.tipo).ordinal)
        }.also(painel::addView)
        fun campo(nome: String, valor: String) = EditText(this).apply {
            hint = nome
            setText(valor)
            setSingleLine(true)
        }.also(painel::addView)
        val seletor = campo("Seletor exato (ID, texto ou dica)", atual.seletor)
        val texto = campo("Texto a digitar", atual.texto)
        val pontos = campo("x, y, x2, y2", listOf(atual.x, atual.y, atual.x2, atual.y2).joinToString(","))
        val duracao = campo("Duração em ms", atual.duracaoMs.toString())
        val espera = campo("Pausa depois do passo em ms", atual.esperaMs.toString())
        val dialogo = AlertDialog.Builder(this).setTitle("Passo da macro").setView(painel)
            .setNegativeButton("Cancelar", null).setPositiveButton("Aplicar", null).show()
        dialogo.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val acao = TipoPasso.entries[tipo.selectedItemPosition]
            val p = pontos.text.toString().split(',').map { it.trim().toFloatOrNull() }
            val ms = duracao.text.toString().toLongOrNull()
            val pausa = espera.text.toString().toLongOrNull()
            val sel = seletor.text.toString().trim().take(240)
            if (p.size != 4 || p.any { it == null || it !in 0f..1f } || ms == null || ms !in 0..120_000 ||
                pausa == null || pausa !in 0..120_000 ||
                (acao in setOf(TipoPasso.CLICK_NODE_ID, TipoPasso.CLICK_NODE_TEXT, TipoPasso.CLICK_BOX) && sel.isEmpty())) {
                aviso("Confira o seletor, os quatro valores de 0 a 1 e os tempos de até 120000 ms.")
                return@setOnClickListener
            }
            val novo = atual.copy(tipo = acao.name, seletor = sel, texto = texto.text.toString().take(4000),
                x = requireNotNull(p[0]), y = requireNotNull(p[1]), x2 = requireNotNull(p[2]), y2 = requireNotNull(p[3]),
                duracaoMs = ms, esperaMs = pausa)
            if (i == null) passos.add(novo) else passos[i] = novo
            atualizar()
            dialogo.dismiss()
        }
    }
}
