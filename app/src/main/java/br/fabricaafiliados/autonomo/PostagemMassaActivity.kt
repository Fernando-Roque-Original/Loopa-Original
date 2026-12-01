package br.fabricaafiliados.autonomo

import android.app.AlertDialog
import android.os.Bundle
import android.text.InputType
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class PostagemMassaActivity : Tela() {
    private lateinit var estado: TextView
    private lateinit var lista: LinearLayout
    private lateinit var base: EditText
    private lateinit var variacao: EditText
    private lateinit var iniciar: android.widget.Button
    private lateinit var pausar: android.widget.Button
    private lateinit var retomar: android.widget.Button
    private lateinit var encerrar: android.widget.Button
    private var candidatos = emptyList<PostagemAgendada>()
    private val selecionados = mutableSetOf<Long>()
    private val checks = mutableListOf<CheckBox>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selecionados.addAll(savedInstanceState?.getLongArray("selecionados")?.toList().orEmpty())
        val raiz = layout("Postagem em massa", "Selecione vídeos aprovados e escolha a cadência do lote.")
        val sessao = raiz.card()
        sessao.tituloSecao("Seu lote")
        estado = sessao.texto("Carregando…")
        pausar = sessao.botaoSecundario("Pausar lote") { comando { PostagemEmMassa.pausar(this) } }
        retomar = sessao.botaoSecundario("Retomar lote") { comando { PostagemEmMassa.retomar(this) } }
        encerrar = sessao.botaoSecundario("Encerrar lote") {
            AlertDialog.Builder(this).setMessage("Encerrar as próximas postagens deste lote? Os vídeos são preservados e voltam à agenda normal. Uma postagem já iniciada pode concluir.")
                .setNegativeButton("Voltar", null).setPositiveButton("Encerrar") { _, _ -> comando { PostagemEmMassa.encerrar(this) } }.show()
        }
        val cfg = PostagemEmMassa.sessao(this)?.config ?: ConfigPostagemMassa()
        val ritmo = raiz.card()
        ritmo.tituloSecao("Intervalos entre postagens")
        ritmo.textoMuted("O intervalo é contado depois que a postagem anterior termina. Exemplo: 120 segundos com variação de 30 produz intervalos de 1min30 a 2min30. O celular executa uma postagem por vez.")
        ritmo.textoMuted("Intervalo base em segundos (2 minutos = 120)")
        base = ritmo.campo("Intervalo base em segundos (2 minutos = 120)", cfg.intervaloSeg.toString()).apply { inputType = InputType.TYPE_CLASS_NUMBER }
        ritmo.textoMuted("Variação para mais ou para menos, em segundos")
        variacao = ritmo.campo("Variação para mais ou para menos, em segundos", cfg.variacaoSeg.toString()).apply { inputType = InputType.TYPE_CLASS_NUMBER }
        ritmo.textoMuted("Variação zero mantém o intervalo fixo. O Android pode adiar a execução quando o celular estiver ocupado ou bloqueado.")
        val videos = raiz.card()
        videos.tituloSecao("Vídeos já conferidos e aprovados")
        videos.textoMuted("O lote tem sua própria cadência, independente da grade e do limite diário da agenda. Uma falha ou confirmação manual pendente pausa o lote para revisão.")
        videos.botaoSecundario("Selecionar todos / limpar seleção") {
            val marcar = selecionados.size != candidatos.size
            selecionados.clear()
            if (marcar) selecionados.addAll(candidatos.map { it.id })
            checks.forEach { it.isChecked = marcar }
            atualizar()
        }
        videos.botaoSecundario("Atualizar vídeos aprovados") { carregar() }
        lista = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }.also(videos::addView)
        iniciar = videos.botaoPrimario("Iniciar lote selecionado") { confirmar() }
        carregar()
        tarefas.launch {
            withContext(Dispatchers.IO) { PostagemEmMassa.garantirAgendado(this@PostagemMassaActivity) }
            while (true) { atualizar(); delay(1_000) }
        }
    }
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLongArray("selecionados", selecionados.toLongArray())
    }
    private fun carregar() {
        tarefas.launch {
            candidatos = db.dao().candidatosLote()
            selecionados.retainAll(candidatos.map { it.id }.toSet())
            lista.removeAllViews(); checks.clear()
            if (candidatos.isEmpty()) lista.textoMuted("Nenhum vídeo aprovado disponível. Confira e aprove os vídeos na aba Vídeos antes de criar o lote.")
            for (item in candidatos) {
                val produto = db.dao().produto(item.produtoId)
                val check = CheckBox(this@PostagemMassaActivity).apply {
                    text = "#${item.id} · ${produto?.titulo ?: "Produto ${item.produtoId}"}"
                    setTextColor(COR_TEXTO_PADRAO); setPadding(dp(4), dp(10), dp(4), dp(10))
                    isChecked = item.id in selecionados
                    setOnCheckedChangeListener { _, marcada ->
                        if (marcada) selecionados.add(item.id) else selecionados.remove(item.id)
                        atualizar()
                    }
                }
                lista.addView(check); checks += check
            }
            atualizar()
        }
    }
    private fun atualizar() {
        val s = PostagemEmMassa.sessao(this)
        val ativoOuPausado = s?.estado in setOf("ATIVA", "PAUSADA")
        val proximo = s?.takeIf { it.ativa && it.atualId == null && it.proximaEm > System.currentTimeMillis() }
            ?.let { "\nPróxima tentativa: ${Instant.ofEpochMilli(it.proximaEm).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("HH:mm:ss"))}" }.orEmpty()
        estado.text = s?.let { "${it.estado} · ${it.indice}/${it.ids.size} concluídos\n${it.mensagem}$proximo" } ?: "Nenhum lote iniciado."
        pausar.isEnabled = s?.ativa == true
        retomar.isEnabled = s?.estado == "PAUSADA"
        encerrar.isEnabled = ativoOuPausado
        iniciar.isEnabled = !ativoOuPausado && selecionados.isNotEmpty()
        iniciar.text = "Iniciar lote selecionado (${selecionados.size})"
        base.isEnabled = !ativoOuPausado; variacao.isEnabled = !ativoOuPausado
    }
    private fun confirmar() {
        val ids = candidatos.filter { it.id in selecionados }.map { it.id }
        val cfg = try {
            ConfigPostagemMassa(base.text.toString().toIntOrNull() ?: error("Informe o intervalo em segundos."),
                variacao.text.toString().toIntOrNull() ?: error("Informe a variação em segundos."))
        } catch (e: Exception) { aviso(e.message.orEmpty()); return }
        AlertDialog.Builder(this).setTitle("Começar ${ids.size} postagens?")
            .setMessage("O primeiro vídeo será iniciado em cerca de 10 segundos. Depois de cada postagem, o app aguardará de ${cfg.minimoSeg} a ${cfg.maximoSeg} segundos. Os vídeos selecionados sairão da grade diária e seguirão este lote.")
            .setNegativeButton("Voltar", null).setPositiveButton("Começar lote") { _, _ ->
                comando { PostagemEmMassa.iniciar(this, ids, cfg) }
            }.show()
    }
    private fun comando(acao: suspend () -> Unit) {
        tarefas.launch {
            try { withContext(Dispatchers.IO) { acao() }; carregar() }
            catch (e: Exception) { aviso(e.message.orEmpty()) }
            atualizar()
        }
    }
}
