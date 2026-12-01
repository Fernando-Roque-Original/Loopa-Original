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
    private lateinit var locaisSemConferencia: CheckBox
    private lateinit var repetirVideo: CheckBox
    private lateinit var quantidadeRepeticoes: EditText
    private lateinit var intervaloRepeticao: EditText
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
            AlertDialog.Builder(this).setMessage("Encerrar as próximas postagens deste lote? Os vídeos e posts restantes são preservados para você decidir quando continuar. Uma postagem já iniciada pode concluir.")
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
        locaisSemConferencia = CheckBox(this).apply {
            text = "Postar locais validados sem conferência"; setTextColor(COR_TEXTO_PADRAO)
            isChecked = savedInstanceState?.getBoolean("locais_sem_conferencia") ?: cfg.dispensarConferenciaLocal
        }.also(ritmo::addView)
        ritmo.textoMuted("Inclui montagem local com voz offline ou voz do Gemini auditada, usando fotos do próprio produto e roteiro validado. Para esses vídeos, o lote envia diretamente, sem parar no formulário ou pedir confirmação por vídeo. Os demais mantêm a conferência.")
        locaisSemConferencia.setOnCheckedChangeListener { _, _ -> carregar() }
        repetirVideo = CheckBox(this).apply {
            text = "Repetir os mesmos vídeos neste lote (opcional)"; setTextColor(COR_TEXTO_PADRAO)
            isChecked = savedInstanceState?.getBoolean("repetir_video") ?: (cfg.repeticoes > 1 &&
                PostagemEmMassa.sessao(this@PostagemMassaActivity)?.estado in setOf("ATIVA", "PAUSADA"))
        }.also(ritmo::addView)
        ritmo.textoMuted("Número total de postagens por vídeo (1 = uma única vez)")
        quantidadeRepeticoes = ritmo.campo("De 1 a 100", cfg.repeticoes.toString()).apply { inputType = InputType.TYPE_CLASS_NUMBER }
        ritmo.textoMuted("Intervalo mínimo para repetir o mesmo vídeo, em segundos (3600 = 1 hora)")
        intervaloRepeticao = ritmo.campo("De 60 a 2592000 segundos", cfg.intervaloRepeticaoSeg.toString()).apply { inputType = InputType.TYPE_CLASS_NUMBER }
        ritmo.textoMuted("Cada repetição terá seu próprio post e histórico. O lote respeita tanto este intervalo quanto o intervalo normal entre postagens. O padrão é postar uma única vez.")
        repetirVideo.setOnCheckedChangeListener { _, _ -> atualizar() }
        val videos = raiz.card()
        videos.tituloSecao("Vídeos disponíveis para o lote")
        videos.textoMuted("O lote tem sua própria cadência, independente da grade e do limite diário da agenda. Uma falha ou confirmação manual pendente pausa o lote para revisão.")
        videos.botaoSecundario("Selecionar todos / limpar seleção") {
            val marcar = selecionados.size != candidatos.size
            selecionados.clear()
            if (marcar) selecionados.addAll(candidatos.map { it.id })
            checks.forEach { it.isChecked = marcar }
            atualizar()
        }
        videos.botaoSecundario("Atualizar vídeos disponíveis") { carregar() }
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
        outState.putBoolean("locais_sem_conferencia", locaisSemConferencia.isChecked)
        outState.putBoolean("repetir_video", repetirVideo.isChecked)
    }
    private fun carregar() {
        tarefas.launch {
            candidatos = PostagemEmMassa.candidatos(db, ConfigPostagemMassa(dispensarConferenciaLocal = locaisSemConferencia.isChecked))
            selecionados.retainAll(candidatos.map { it.id }.toSet())
            lista.removeAllViews(); checks.clear()
            if (candidatos.isEmpty()) lista.textoMuted("Nenhum vídeo disponível. Aprove vídeos na aba Vídeos ou ative a opção de locais validados sem conferência.")
            for (item in candidatos) {
                val produto = db.dao().produto(item.produtoId)
                val check = CheckBox(this@PostagemMassaActivity).apply {
                    text = "#${item.id} · ${produto?.titulo ?: "Produto ${item.produtoId}"}" + item.rotuloVersao?.let { " · $it" }.orEmpty() +
                        if (item.estado == Estado.PRONTO.name) " · Local validado, sem conferência" else ""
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
        locaisSemConferencia.isEnabled = !ativoOuPausado
        repetirVideo.isEnabled = !ativoOuPausado
        quantidadeRepeticoes.isEnabled = !ativoOuPausado && repetirVideo.isChecked
        intervaloRepeticao.isEnabled = !ativoOuPausado && repetirVideo.isChecked
    }
    private fun confirmar() {
        val ids = candidatos.filter { it.id in selecionados }.map { it.id }
        val cfg = try {
            ConfigPostagemMassa(base.text.toString().toIntOrNull() ?: error("Informe o intervalo em segundos."),
                variacao.text.toString().toIntOrNull() ?: error("Informe a variação em segundos."), locaisSemConferencia.isChecked,
                if (repetirVideo.isChecked) quantidadeRepeticoes.text.toString().toIntOrNull() ?: error("Informe o número de postagens por vídeo.") else 1,
                if (repetirVideo.isChecked) intervaloRepeticao.text.toString().toIntOrNull() ?: error("Informe o intervalo entre repetições.") else 3600)
        } catch (e: Exception) { aviso(e.message.orEmpty()); return }
        if (ids.size * cfg.repeticoes > 500) { aviso("Selecione até 500 posts no total, contando as repetições."); return }
        AlertDialog.Builder(this).setTitle("Começar ${ids.size * cfg.repeticoes} postagens?")
            .setMessage("O primeiro vídeo será iniciado em cerca de 10 segundos. Depois de cada postagem, o app aguardará de ${cfg.minimoSeg} a ${cfg.maximoSeg} segundos. Os vídeos selecionados sairão da grade diária e seguirão este lote." +
                (if (cfg.dispensarConferenciaLocal) " Montagens locais validadas serão liberadas e publicadas sem conferência por vídeo." else "") +
                (if (cfg.repeticoes > 1) " Cada vídeo será postado ${cfg.repeticoes} vezes, com pelo menos ${cfg.intervaloRepeticaoSeg} segundos entre repetições." else " Cada vídeo será postado uma única vez."))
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
