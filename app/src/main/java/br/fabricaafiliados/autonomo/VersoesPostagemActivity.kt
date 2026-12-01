package br.fabricaafiliados.autonomo

import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.widget.CheckBox
import kotlinx.coroutines.launch

class VersoesPostagemActivity : Tela() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getLongExtra("id", 0)
        val raiz = layout("Posts por versão", "Cada versão escolhida vira um post separado do mesmo produto.")
        val card = raiz.card()
        card.textoMuted("Assista às versões na conferência e marque quais quer publicar. Você pode escolher as duas, inclusive uma versão que a IA tenha reprovado, após conferir por conta própria. As repetições e seus intervalos são configurados na postagem em massa.")
        val selecao = linkedMapOf<String, CheckBox>()
        for (cand in CandidatosVideo.listar(this, id)) {
            val avaliacao = when (cand.aprovadoIa) { true -> "IA aprovou"; false -> "IA reprovou · confira com atenção"; null -> "sem parecer da IA" }
            selecao[cand.id] = CheckBox(this).apply {
                text = "${cand.rotulo} · $avaliacao"; setTextColor(COR_TEXTO_PADRAO)
            }.also(card::addView)
        }
        val preparar = card.botaoPrimario("Aprovar versões escolhidas e preparar posts") {}
        preparar.setOnClickListener {
            val ids = selecao.filter { it.value.isChecked }.keys.toList()
            if (ids.isEmpty()) { aviso("Selecione uma ou mais versões."); return@setOnClickListener }
            AlertDialog.Builder(this).setTitle("Preparar ${ids.size} posts separados?")
                .setMessage("Ao confirmar, você aprova as versões selecionadas. Elas aparecerão na postagem em massa, onde você escolhe quando iniciar, quantas vezes postar e os intervalos. Os posts já publicados continuam no histórico; selecionar uma versão já publicada prepara uma nova postagem dela.")
                .setNegativeButton("Voltar", null).setPositiveButton("Confirmar versões") { _, _ ->
                    preparar.isEnabled = false
                    tarefas.launch {
                        try {
                            val criados = PostsDerivados.criarVersoes(this@VersoesPostagemActivity, id, ids, aprovar = true)
                            aviso("${criados.size} posts preparados separadamente.")
                            startActivity(Intent(this@VersoesPostagemActivity, PostagemMassaActivity::class.java))
                            finish()
                        } catch (e: Exception) { aviso(e.message.orEmpty()); preparar.isEnabled = true }
                    }
                }.show()
        }
    }
}
