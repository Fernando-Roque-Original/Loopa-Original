package br.fabricaafiliados.autonomo

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ImageButton
import android.view.Gravity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class PainelActivity : Tela() {
    private lateinit var statusBadge: TextView
    private lateinit var statusTexto: TextView
    private lateinit var botaoModoTrabalho: android.widget.Button
    private lateinit var statusGeminiCota: TextView
    private lateinit var statusTeste: TextView
    private lateinit var publicacao: LinearLayout
    private lateinit var conferir: LinearLayout
    private lateinit var comecarTodos: android.widget.Button
    private lateinit var fila: LinearLayout
    private lateinit var macros: LinearLayout
    private var macrosCadastradas = emptyList<Macro>()
    private lateinit var cardNoturno: LinearLayout
    private val gruposAbertos = mutableMapOf<GrupoFila, Boolean>().apply {
        GrupoFila.entries.forEach { put(it, it.abertoPorPadrao) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val limiteInicial = Configuracoes.limiteDiario(this)
        val raiz = layout("ShopeeMachine", "Automação no próprio celular · $limiteInicial vídeos por dia")

        // CARD 1: Status Geral e Controle da Agenda (Hero)
        val cardHero = raiz.card()
        statusBadge = cardHero.badge("🟢 SISTEMA PRONTO", COR_EMERALD_TEXTO, COR_EMERALD_FUNDO)
        statusTexto = cardHero.texto("Verificando configuração…", tamanhoSp = 15f)

        botaoModoTrabalho = cardHero.botao("💼 Modo Trabalho") { abrirAcessibilidadeModoTrabalho() }
        atualizarBotaoModoTrabalho()

        cardHero.botao("⚡ Ligar ou Pausar Agenda Diária") { alternarAgenda() }
        fun rotuloLimite(): String {
            val qtd = Configuracoes.limiteDiario(this)
            return "📅 Postagens por dia: $qtd · alterar agenda"
        }
        val botaoLimite = cardHero.botaoSecundario(rotuloLimite()) { }
        botaoLimite.setOnClickListener {
            val atual = Configuracoes.limiteDiario(this)
            val campo = EditText(this).apply {
                inputType = InputType.TYPE_CLASS_NUMBER
                setText(atual.toString())
                setSelection(text.length)
                hint = "${Agenda.MIN_DIARIO} a ${Agenda.MAX_DIARIO}"
            }
            val dialogo = AlertDialog.Builder(this)
                .setTitle("Quantidade de postagens por dia")
                .setMessage("Informe entre ${Agenda.MIN_DIARIO} e ${Agenda.MAX_DIARIO} postagens por dia. Os horários da agenda (08:00 às 23:00) serão recalculados na hora.")
                .setView(campo)
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Salvar e recalcular", null)
                .create()
            dialogo.setOnShowListener {
                dialogo.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    val valor = campo.text.toString().trim().toIntOrNull()
                    if (valor == null || valor !in Agenda.MIN_DIARIO..Agenda.MAX_DIARIO) {
                        campo.error = "Escolha um número entre ${Agenda.MIN_DIARIO} e ${Agenda.MAX_DIARIO}"
                        return@setOnClickListener
                    }
                    Configuracoes.definirLimiteDiario(this, valor)
                    botaoLimite.text = rotuloLimite()
                    dialogo.dismiss()
                    tarefas.launch {
                        withContext(Dispatchers.IO) {
                            FilaLocal.reagendarAgenda(
                                this@PainelActivity,
                                "Grade recalculada para $valor postagem(ns) por dia.",
                            )
                        }
                        onResume()
                        aviso("Agenda alterada para $valor postagem(ns) por dia. Horários recalculados.")
                    }
                }
            }
            dialogo.show()
        }
        cardHero.botaoSecundario("⚙️ Configurar Chaves de IA (River / Gemini / NVIDIA)") {
            startActivity(Intent(this, SetupWizardActivity::class.java).putExtra("editar", true))
        }
        fun rotuloOrdem() = "🎥 Ordem: " + FlowRepositorio.ordem(this).joinToString(" → ", transform = OrdemGeracao::nome)
        fun rotuloMetodos(): String {
            val desat = FlowRepositorio.desativados(this)
            return if (desat.isEmpty()) "🔌 Métodos de vídeo: todos ativos"
            else "🔌 Métodos desativados: ${desat.joinToString(", ", transform = OrdemGeracao::nome)}"
        }
        val motor = cardHero.botaoSecundario(rotuloOrdem()) { }
        val botaoMetodos = cardHero.botaoSecundario(rotuloMetodos()) { }
        motor.setOnClickListener {
            val atual = FlowRepositorio.ordem(this)
            if (atual.size <= 1) {
                aviso("Apenas ${OrdemGeracao.nome(atual.single())} está ativo. Ative outro método para definir uma ordem.")
                return@setOnClickListener
            }
            val escolhidos = mutableListOf<String>()
            fun escolherProximo() {
                val restantes = atual.filter { it !in escolhidos }
                if (restantes.size == 1) {
                    escolhidos += restantes.single()
                    FlowRepositorio.salvarOrdem(this, escolhidos)
                    motor.text = rotuloOrdem()
                    tarefas.launch {
                        withContext(Dispatchers.IO) {
                            OrdemGeracao.sincronizarPendentesComPreferencia(this@PainelActivity)
                        }
                        aviso("Ordem salva e aplicada à fila.")
                    }
                    return
                }
                AlertDialog.Builder(this).setTitle("${escolhidos.size + 1}ª opção de geração")
                    .setItems(restantes.map(OrdemGeracao::nome).toTypedArray()) { _, indice ->
                        escolhidos += restantes[indice]
                        escolherProximo()
                    }.setNegativeButton("Cancelar", null).show()
            }
            escolherProximo()
        }
        botaoMetodos.setOnClickListener {
            val todos = OrdemGeracao.motores
            val desatAtual = FlowRepositorio.desativados(this)
            val marcados = BooleanArray(todos.size) { todos[it] !in desatAtual }
            val dialogo = AlertDialog.Builder(this)
                .setTitle("Ativar ou desativar métodos de vídeo")
                .setMultiChoiceItems(todos.map(OrdemGeracao::nome).toTypedArray(), marcados) { _, which, isChecked ->
                    marcados[which] = isChecked
                }
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Salvar", null)
                .create()
            dialogo.setOnShowListener {
                dialogo.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    val novosDesativados = todos.indices.filter { !marcados[it] }.map { todos[it] }.toSet()
                    if (novosDesativados.size >= todos.size) {
                        aviso("Mantenha pelo menos um método de geração ativo.")
                        return@setOnClickListener
                    }
                    FlowRepositorio.definirDesativados(this, novosDesativados)
                    motor.text = rotuloOrdem()
                    botaoMetodos.text = rotuloMetodos()
                    dialogo.dismiss()
                    tarefas.launch {
                        withContext(Dispatchers.IO) {
                            OrdemGeracao.sincronizarPendentesComPreferencia(this@PainelActivity)
                        }
                        if (::cardNoturno.isInitialized) desenharModoNoturno()
                        val ativosTxt = FlowRepositorio.ordem(this@PainelActivity)
                            .joinToString(" → ", transform = OrdemGeracao::nome)
                        aviso("Métodos salvos. Ativos: $ativosTxt.")
                    }
                }
            }
            dialogo.show()
        }
        cardHero.botaoSecundario("👤 Configurar contas do Gemini") {
            EditorContasGemini.abrir(this) { aviso("Contas do Gemini salvas.") }
        }
        cardHero.botaoSecundario("🎙 Vozes offline · Dora e Alex") {
            startActivity(Intent(this, VozActivity::class.java))
        }
        statusGeminiCota = cardHero.badge("", COR_AMBER_TEXTO, COR_AMBER_FUNDO).apply {
            visibility = android.view.View.GONE
            setOnClickListener {
                val motivo = CotaGemini.motivo(this@PainelActivity).orEmpty()
                AlertDialog.Builder(this@PainelActivity)
                    .setTitle("Espera do Gemini ativa")
                    .setMessage(
                        (CotaGemini.resumoEspera(this@PainelActivity) ?: "Espera concluída.") +
                            (if (motivo.isNotBlank()) "\n\nAviso observado: ${motivo.take(220)}" else "") +
                            "\n\nO app respeita a espera desta conta e pode tentar outra conta cadastrada. Deseja liberar esta antes?"
                    )
                    .setNegativeButton("Manter espera", null)
                    .setPositiveButton("Liberar Gemini agora") { _, _ ->
                        CotaGemini.limpar(this@PainelActivity)
                        atualizarStatusGeminiCota()
                        aviso("Espera do Gemini limpa.")
                    }.show()
            }
        }

        cardNoturno = raiz.card()
        desenharModoNoturno()

        // CARD 2: Publicação Automática Shopee (Boxes Nomeados + Teste Completo)
        val cardShopee = raiz.card()
        cardShopee.tituloSecao("🎬 Publicação Automática Shopee (BoxDetector)")
        statusTeste = cardShopee.textoMuted("Pronto para executar testes ou publicações com detecção por boxes.")
        publicacao = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }.also(cardShopee::addView)

        val parar = android.widget.Switch(this).apply {
            text = "Preparar postagens sem clicar em Publicar"
            isChecked = Configuracoes.pararAntesPublicar(this@PainelActivity)
            setTextColor(COR_TEXTO_PADRAO)
            setOnCheckedChangeListener { _, ativo -> Configuracoes.definirPararAntesPublicar(this@PainelActivity, ativo) }
        }
        cardShopee.addView(parar)
        cardShopee.textoMuted("Quando ligado, a Shopee fica aberta para revisar o produto e publicar manualmente.")

        cardShopee.addView(android.widget.Switch(this).apply {
            text = "Rolar Shopee Vídeo por 1 minuto após postar"
            isChecked = Configuracoes.rolarVideoAposPostar(this@PainelActivity)
            setTextColor(COR_TEXTO_PADRAO)
            setOnCheckedChangeListener { _, ativo -> Configuracoes.definirRolarVideoAposPostar(this@PainelActivity, ativo) }
        })
        cardShopee.textoMuted("Desligado: encerra após postar, fecha a Shopee e apaga a tela sem navegar no feed.")

        // CARD 3: Radar de Achadinhos & Mineração com IA
        val cardRadar = raiz.card()
        cardRadar.tituloSecao("🔥 Descobrir Produtos (Radar de Achadinhos)")
        cardRadar.textoMuted("Encontre produtos virais por nicho ou cole um link da Shopee diretamente sem precisar compartilhar.")
        cardRadar.botaoPrimario("🔍 Minerar Achadinhos em Alta (Radar de IA)") {
            startActivity(Intent(this, RadarActivity::class.java))
        }

        cardRadar.botaoSecundario("🔗 Colar link de um produto") {
            val campo = EditText(this).apply { hint = "https://shopee.com.br/product/…"; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI }
            val dialogo = AlertDialog.Builder(this).setTitle("Adicionar produto por link").setView(campo)
                .setNegativeButton("Cancelar", null).setPositiveButton("Adicionar", null).create()
            dialogo.setOnShowListener {
                dialogo.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    val link = LinkShopee.doTexto(campo.text.toString())
                    if (link == null) { campo.error = "Cole um link válido de produto da Shopee"; return@setOnClickListener }
                    FilaCompartilhamento.enfileirar(this, link.toString(), link.toString())
                    tarefas.launch { processarFilaCompartilhamento() }
                    dialogo.dismiss()
                }
            }
            dialogo.show()
        }

        // CARD 4: Como Usar (Guia Rápido Intuitivo)
        val cardGuia = raiz.card()
        cardGuia.tituloSecao("💡 Como postar qualquer produto:")
        cardGuia.texto("1. Abra a Shopee e escolha qualquer produto.")
        cardGuia.texto("2. Toque no ícone de Compartilhar do anúncio.")
        cardGuia.texto("3. Escolha 'Fábrica Shopee Autônoma'.")
        cardGuia.textoMuted("Compartilhe ou cole o anúncio. Ele aguardará você tocar em Começar. Use Começar todos em espera para produzir um vídeo por vez. Deixe o celular desbloqueado. Confira e aprove o resultado antes do agendamento.")

        // CARD 5: Conferência (Vídeos Aguardando Aprovação)
        val cardConferir = raiz.card()
        cardConferir.tituloSecao("🔍 Vídeos para Conferência")
        conferir = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }.also(cardConferir::addView)

        // CARD 6: Fila de Postagens do Dia
        val cardFila = raiz.card()
        cardFila.tituloSecao("📦 Fila de Postagens de Hoje")
        comecarTodos = cardFila.botaoPrimario("▶ Começar todos em espera") {
            if (!exigirModoTrabalho()) return@botaoPrimario
            tarefas.launch {
                processarCompartilhamentosPendentes()
                val total = FilaLocal.comecarTodos(this@PainelActivity)
                aviso(if (total > 0) "$total anúncio(s) na fila. Serão produzidos um por vez." else "Nenhum anúncio aguardando início.")
            }
        }
        cardFila.botaoSecundario("🧹 Limpar armazenamento (já postados e cache)") {
            abrirLimpezaArmazenamento()
        }
        cardFila.textoMuted("Links recebidos ficam em espera. Toque nos grupos abaixo para abrir ou fechar.")
        fila = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }.also(cardFila::addView)

        // CARD 7: Automações Extras (Discreto no rodapé)
        val cardExtras = raiz.card()
        cardExtras.tituloSecao("⚙️ Outros Aplicativos (Opcional)")
        cardExtras.textoMuted("A Shopee já está pronta com os 20 passos por BoxDetector. Grave macros aqui apenas para apps externos (ex: Gemini no Chrome ou TikTok).")
        cardExtras.textoMuted("Ao gravar, o app mede a pausa entre um toque e o outro e repete no mesmo compasso (mínimo de 1,2 s).")
        cardExtras.botaoSecundario("Gravar macro para outro app") { escolherApp() }
        macros = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }.also(cardExtras::addView)

        // Garante que a macro da Shopee com 20 boxes nomeados esteja criada e ativa no banco
        tarefas.launch {
            MacroPadraoShopee.garantirMacroPadrao(this@PainelActivity)
        }

        // Observa a fila de vídeos (agrupada em seções expansíveis/recolhíveis)
        tarefas.launch {
            db.dao().fila().collectLatest { itens ->
                comecarTodos.isEnabled = itens.any { it.estado == Estado.AGUARDANDO_INICIO.name }
                comecarTodos.text = "▶ Começar todos em espera (${itens.count { it.estado == Estado.AGUARDANDO_INICIO.name }})"
                fila.removeAllViews()
                val fuso = ZoneId.of(db.dao().config()?.fuso ?: "America/Bahia")
                if (itens.isEmpty()) {
                    fila.textoMuted("Nenhum produto na fila ainda. Compartilhe um link da Shopee para começar.")
                    return@collectLatest
                }
                val secoes = AgrupamentoFila.agrupar(itens)
                val controlesSecao = mutableListOf<Triple<GrupoFila, TextView, LinearLayout>>()

                if (secoes.size > 1) {
                    val barraControle = LinearLayout(this@PainelActivity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                        ).apply { bottomMargin = dp(8) }
                    }
                    fun botaoControle(rotulo: String, abrir: Boolean) = TextView(this@PainelActivity).apply {
                        text = rotulo
                        textSize = 12f
                        setTextColor(COR_AZUL_TEXTO)
                        gravity = Gravity.CENTER
                        setPadding(dp(10), dp(6), dp(10), dp(6))
                        background = android.graphics.drawable.GradientDrawable().apply {
                            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                            cornerRadius = dp(10).toFloat()
                            setColor(COR_SUBCARD)
                            setStroke(dp(1), COR_BORDA)
                        }
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                            if (abrir) rightMargin = dp(6) else leftMargin = dp(6)
                        }
                        setOnClickListener {
                            for ((grupo, seta, corpo) in controlesSecao) {
                                gruposAbertos[grupo] = abrir
                                seta.text = if (abrir) "▼" else "▶"
                                corpo.visibility = if (abrir) android.view.View.VISIBLE else android.view.View.GONE
                            }
                        }
                    }
                    barraControle.addView(botaoControle("▼ Abrir todos", true))
                    barraControle.addView(botaoControle("▶ Fechar todos", false))
                    fila.addView(barraControle)
                }

                for (secao in secoes) {
                    val abertoInicial = gruposAbertos[secao.grupo] ?: secao.grupo.abertoPorPadrao
                    val (corBadgeTexto, corBadgeFundo) = when (secao.grupo) {
                        GrupoFila.PUBLICADOS -> COR_EMERALD_TEXTO to COR_EMERALD_FUNDO
                        GrupoFila.AGENDADOS -> COR_AZUL_TEXTO to COR_AZUL_FUNDO
                        GrupoFila.EM_ANDAMENTO, GrupoFila.ATENCAO -> COR_AMBER_TEXTO to COR_AMBER_FUNDO
                        GrupoFila.EM_ESPERA, GrupoFila.DESCARTADOS -> COR_TEXTO_MUTED to COR_CARD
                    }

                    val cabecalho = LinearLayout(this@PainelActivity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(dp(12), dp(11), dp(12), dp(11))
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT,
                        ).apply { bottomMargin = dp(8) }
                        background = android.graphics.drawable.GradientDrawable().apply {
                            shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                            cornerRadius = dp(12).toFloat()
                            setColor(COR_SUBCARD)
                            setStroke(dp(1), COR_BORDA)
                        }
                        isClickable = true
                        isFocusable = true
                    }
                    val seta = TextView(this@PainelActivity).apply {
                        text = if (abertoInicial) "▼" else "▶"
                        textSize = 13f
                        setTextColor(COR_TEXTO_MUTED)
                        setPadding(0, 0, dp(8), 0)
                    }
                    val tituloGrupo = TextView(this@PainelActivity).apply {
                        text = secao.grupo.titulo
                        textSize = 14f
                        setTypeface(null, android.graphics.Typeface.BOLD)
                        setTextColor(COR_TEXTO_TITULO)
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                    }
                    val contador = TextView(this@PainelActivity).apply {
                        text = secao.itens.size.toString()
                        textSize = 12f
                        setTypeface(null, android.graphics.Typeface.BOLD)
                        setTextColor(corBadgeTexto)
                        setPadding(dp(10), dp(3), dp(10), dp(3))
                        background = badgeDrawable(corBadgeFundo)
                    }
                    cabecalho.addView(seta)
                    cabecalho.addView(tituloGrupo)
                    cabecalho.addView(contador)
                    fila.addView(cabecalho)

                    val corpoGrupo = LinearLayout(this@PainelActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(6), 0, 0, dp(6))
                        visibility = if (abertoInicial) android.view.View.VISIBLE else android.view.View.GONE
                    }
                    fila.addView(corpoGrupo)
                    controlesSecao += Triple(secao.grupo, seta, corpoGrupo)

                    cabecalho.setOnClickListener {
                        val novoAberto = !(gruposAbertos[secao.grupo] ?: secao.grupo.abertoPorPadrao)
                        gruposAbertos[secao.grupo] = novoAberto
                        seta.text = if (novoAberto) "▼" else "▶"
                        corpoGrupo.visibility = if (novoAberto) android.view.View.VISIBLE else android.view.View.GONE
                    }

                    for (item in secao.itens) {
                        val produto = db.dao().produto(item.produtoId) ?: continue
                        val sub = corpoGrupo.subcard()
                        val horario = item.horario?.let { FORMATAR.format(Instant.ofEpochMilli(it).atZone(fuso)) }.orEmpty()

                        val corT: Int
                        val corF: Int
                        when (item.estado) {
                            Estado.PUBLICADO.name -> { corT = COR_EMERALD_TEXTO; corF = COR_EMERALD_FUNDO }
                            Estado.AGENDADO.name -> { corT = COR_AZUL_TEXTO; corF = COR_AZUL_FUNDO }
                            Estado.PREPARANDO.name -> { corT = COR_AMBER_TEXTO; corF = COR_AMBER_FUNDO }
                            Estado.ERRO.name -> { corT = Color.parseColor("#FCA5A5"); corF = Color.parseColor("#7F1D1D") }
                            else -> { corT = COR_TEXTO_MUTED; corF = COR_CARD }
                        }

                        val linha = LinearLayout(this@PainelActivity).apply { gravity = Gravity.CENTER_VERTICAL }
                        val estado = LinearLayout(this@PainelActivity).apply {
                            orientation = LinearLayout.VERTICAL
                            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                        }
                        estado.badge("${if (item.estado == Estado.AGUARDANDO_INICIO.name) "EM ESPERA" else if (item.estado == Estado.PENDENTE.name) "NA FILA" else item.estado} $horario".trim(), corT, corF)
                        linha.addView(estado)
                        linha.addView(ImageButton(this@PainelActivity).apply {
                            setImageResource(android.R.drawable.ic_menu_delete)
                            imageTintList = android.content.res.ColorStateList.valueOf(COR_AMBER_TEXTO)
                            setBackgroundColor(Color.TRANSPARENT)
                            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
                            contentDescription = "Remover da fila: ${produto.titulo ?: "anúncio ${item.id}"}"
                            isEnabled = item.estado != Estado.EXECUTANDO.name
                            alpha = if (isEnabled) 1f else .35f
                            setOnClickListener {
                                isEnabled = false
                                tarefas.launch {
                                    try {
                                        if (FilaLocal.remover(this@PainelActivity, item.id)) aviso("Removido da fila.")
                                        else aviso("A postagem já está em execução. Aguarde terminar.")
                                    } catch (e: Exception) { aviso("Não foi possível remover: ${e.message}") }
                                    finally { isEnabled = true }
                                }
                            }
                        })
                        sub.addView(linha)
                        sub.texto(produto.titulo ?: produto.origem, tamanhoSp = 14f)
                        if (!item.detalhe.isNullOrBlank()) sub.textoMuted(item.detalhe)
                        if (item.estado == Estado.AGUARDANDO_INICIO.name) {
                            sub.botaoPrimario("▶ Começar") {
                                if (!exigirModoTrabalho()) return@botaoPrimario
                                tarefas.launch {
                                    FilaLocal.preparar(this@PainelActivity, item.id)
                                    aviso("Anúncio autorizado. A produção seguirá a sequência da fila.")
                                }
                            }
                        }
                        if (item.estado == Estado.AGUARDANDO_FLOW.name || item.estado == Estado.MONTANDO_FLOW.name) {
                            val motorAtual = FlowRepositorio.carregar(this@PainelActivity, item.id)?.motor
                                ?: FlowRepositorio.motor(this@PainelActivity)
                            val nomeMotor = OrdemGeracao.nome(motorAtual)
                            sub.botaoPrimario(
                                if (item.estado == Estado.MONTANDO_FLOW.name) "🎬 Montando vídeo ($nomeMotor)"
                                else "🎥 Gerar / acompanhar vídeo ($nomeMotor)"
                            ) {
                                startActivity(Intent(this@PainelActivity, FlowActivity::class.java).putExtra("id", item.id))
                            }
                        }
                        if (item.estado == Estado.PRONTO.name) {
                            sub.botaoPrimario("Conferir e aprovar vídeo") {
                                startActivity(Intent(this@PainelActivity, ConferenciaActivity::class.java).putExtra("id", item.id))
                            }
                        }

                        if (item.estado == Estado.ERRO.name) {
                            sub.botao("Tentar preparar novamente") {
                                if (!exigirModoTrabalho()) return@botao
                                tarefas.launch {
                                    val mudado = db.dao().mudarEstado(item.id, Estado.ERRO.name, Estado.PENDENTE.name, null, System.currentTimeMillis())
                                    if (mudado == 1) FilaLocal.preparar(this@PainelActivity, item.id)
                                }
                            }
                        }
                        // Permite analisar qualquer item da fila (vídeo, fotos, roteiro, legenda, horário e ações).
                        if (item.estado !in listOf(Estado.PRONTO.name, Estado.CONFERIR_PUBLICACAO.name)) {
                            sub.botaoSecundario(
                                if (!item.videoUri.isNullOrBlank()) "👁️ Analisar vídeo e anúncio"
                                else "👁️ Analisar anúncio"
                            ) {
                                startActivity(Intent(this@PainelActivity, ConferenciaActivity::class.java).putExtra("id", item.id))
                            }
                        }
                        // "Abrir vídeo e anúncio" leva o vídeo direto para a Shopee
                        // (ACTION_SEND), ou seja, permite publicar sem passar pela
                        // conferência. Antes aparecia tambem em PRONTO, o que
                        // anulava o portao de aprovacao: o operador publicava o
                        // video sem nunca ter aprovado. Fica restrito aos estados
                        // que ja tem decisao humana registrada.
                        val podeAbrirNaShopee = item.estado in listOf(
                            Estado.APROVADO.name, Estado.AGENDADO.name, Estado.CONFERIR_PUBLICACAO.name,
                        )
                        if (item.videoUri != null && podeAbrirNaShopee) {
                            sub.botaoSecundario("Abrir vídeo e anúncio") { abrirPostagem(item, produto) }
                        }
                        if (item.estado == Estado.CONFERIR_PUBLICACAO.name) {
                            sub.botao("Confirmar que publiquei na Shopee") {
                                startActivity(Intent(this@PainelActivity, ConferenciaActivity::class.java).putExtra("id", item.id))
                            }
                        }
                    }
                }
            }
        }

        // Observa itens para conferência
        tarefas.launch {
            db.dao().paraConferir().collectLatest { itens ->
                conferir.removeAllViews()
                if (itens.isEmpty()) {
                    conferir.textoMuted("Nenhum vídeo aguardando aprovação no momento.")
                }
                for (item in itens) {
                    val produto = db.dao().produto(item.produtoId) ?: continue
                    val sub = conferir.subcard()
                    sub.badge("AGUARDANDO SUA REVISÃO", COR_AMBER_TEXTO, COR_AMBER_FUNDO)
                    sub.texto(produto.titulo ?: produto.origem, tamanhoSp = 14f)
                    sub.botao("👁️ Conferir Vídeo e Roteiro") {
                        startActivity(Intent(this@PainelActivity, ConferenciaActivity::class.java).putExtra("id", item.id))
                    }
                }
            }
        }

        // Observa macros
        tarefas.launch {
            db.dao().macros().collectLatest { itens ->
                macrosCadastradas = itens
                desenharPublicacao(itens)
                macros.removeAllViews()
                val outras = itens.filter { it.pacote != MacroPadraoShopee.PACOTE_SHOPEE }
                if (outras.isEmpty()) {
                    macros.textoMuted("Nenhuma macro externa cadastrada.")
                }
                for (macro in outras) {
                    val sub = macros.subcard()
                    sub.texto("${macro.nome} (${macro.pacote})")
                    sub.botaoSecundario("Testar macro") {
                        if (!exigirModoTrabalho()) return@botaoSecundario
                        if (ShopeeAutoPosterService.instancia?.executarMacro(macro.id) != true)
                            aviso("Ative a acessibilidade para testar.")
                    }
                    sub.botaoSecundario("Ver passos") {
                        if (!exigirModoTrabalho()) return@botaoSecundario
                        startActivity(Intent(this@PainelActivity, MacroEditorActivity::class.java).putExtra("id", macro.id))
                    }
                }
            }
        }

    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        atualizarBotaoModoTrabalho()
        if (::cardNoturno.isInitialized) desenharModoNoturno()
        atualizarStatusGeminiCota()
        if (::publicacao.isInitialized && macrosCadastradas.isNotEmpty()) desenharPublicacao(macrosCadastradas)
        tarefas.launch {
            // Processa fila de compartilhamento se houver (exceto se o TesteAutomatico estiver controlando a fila)
            if (!TesteAutomatico.estaExecutando()) {
                processarFilaCompartilhamento()
            }

            FilaLocal.avancar(this@PainelActivity)
            MacroPadraoShopee.garantirMacroPadrao(this@PainelActivity)
            val cfg = db.dao().config()
            val limiteHoje = Configuracoes.limiteDiario(this@PainelActivity)
            if (cfg?.setupCompleto == true) {
                if (cfg.agendaLigada) {
                    statusBadge.text = "🟢 AGENDA ATIVA"
                    statusBadge.background = badgeDrawable(COR_EMERALD_FUNDO)
                    statusBadge.setTextColor(COR_EMERALD_TEXTO)
                    statusTexto.text = "$limiteHoje postagem(ns) por dia ativadas no seu perfil da Shopee."
                } else {
                    statusBadge.text = "⏸️ AGENDA PAUSADA"
                    statusBadge.background = badgeDrawable(COR_AMBER_FUNDO)
                    statusBadge.setTextColor(COR_AMBER_TEXTO)
                    statusTexto.text = "Agendamento pausado ($limiteHoje/dia). A preparação e a geração dos vídeos continuam disponíveis."
                }
                ResumoAgenda.agendarPeriodica(this@PainelActivity)
                ResumoAgenda.atualizar(this@PainelActivity)
            } else {
                statusBadge.text = "⚠️ CONFIGURAÇÃO PENDENTE"
                statusBadge.background = badgeDrawable(COR_AMBER_FUNDO)
                statusBadge.setTextColor(COR_AMBER_TEXTO)
                statusTexto.text = "Toque em 'Configurar Chaves' para validar sua API."
            }
        }
    }

    private fun atualizarBotaoModoTrabalho() {
        if (!::botaoModoTrabalho.isInitialized) return
        val ativo = ModoTrabalho.ativo(this)
        val corFundo = if (ativo) Color.parseColor("#B91C1C") else Color.parseColor("#059669")
        botaoModoTrabalho.text = if (ativo) "🚪 Sair do Modo Trabalho" else "💼 Modo Trabalho"
        botaoModoTrabalho.setTextColor(Color.WHITE)
        botaoModoTrabalho.background = android.graphics.drawable.GradientDrawable().apply {
            setColor(corFundo)
            cornerRadius = dp(12).toFloat()
        }
    }

    private fun abrirAcessibilidadeModoTrabalho() {
        aviso(ModoTrabalho.motivoBloqueio(this)
            ?: "Desative a acessibilidade do ShopeeMachine para sair do Modo Trabalho.")
        runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            .onFailure { aviso("Abra Configurações → Acessibilidade manualmente.") }
    }

    private fun horaNoturna(minutos: Int) = "%02d:%02d".format(java.util.Locale.ROOT, minutos / 60, minutos % 60)

    private fun desenharModoNoturno() {
        val cfg = ModoNoturno.config(this)
        cardNoturno.removeAllViews()
        cardNoturno.tituloSecao("Modo noturno · preparar para amanhã")
        val ligar = android.widget.Switch(this).apply {
            text = "Buscar e preparar produtos à noite"
            setTextColor(COR_TEXTO_PADRAO)
            isChecked = cfg.ativo
        }
        cardNoturno.addView(ligar)
        cardNoturno.texto("${horaNoturna(cfg.inicioMin)} até ${horaNoturna(cfg.fimMin)} · a cada 30 minutos\n${MetodoGeracao.nome(cfg.metodo)}", tamanhoSp = 14f)
        cardNoturno.textoMuted("Prioriza Tendências e Mais vendidos da Shopee, com vendas e avaliações observadas. Pula produtos já recebidos e horários com produção em andamento. Não publica.")
        cardNoturno.textoMuted("Novas buscas param no fim da janela; o vídeo já iniciado pode concluir depois. A busca na Shopee e os geradores nos apps precisam da acessibilidade ativa. PIN, padrão ou senha impedem o despertar automático.")
        val resumo = cardNoturno.textoMuted("Consultando o próximo horário…")
        tarefas.launch { resumo.text = ModoNoturno.resumo(this@PainelActivity) }
        ligar.setOnCheckedChangeListener { _, ativo ->
            tarefas.launch {
                runCatching { ModoNoturno.salvar(this@PainelActivity, ModoNoturno.config(this@PainelActivity).copy(ativo = ativo)) }
                    .onFailure { aviso(it.message.orEmpty()) }
                desenharModoNoturno()
            }
        }
        cardNoturno.botaoSecundario("Configurar horário e método noturno") { configurarModoNoturno() }
    }

    private fun configurarModoNoturno() {
        var cfg = ModoNoturno.config(this)
        val campos = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), 0) }
        val inicio = campos.botaoSecundario("Início: ${horaNoturna(cfg.inicioMin)}") { }
        val fim = campos.botaoSecundario("Fim: ${horaNoturna(cfg.fimMin)}") { }
        fun escolherHora(ehInicio: Boolean) {
            val horas = (0 until 1440 step 30).toList()
            AlertDialog.Builder(this).setTitle(if (ehInicio) "Início das buscas" else "Fim das buscas")
                .setItems(horas.map(::horaNoturna).toTypedArray()) { _, i ->
                    runCatching { if (ehInicio) cfg.copy(inicioMin = horas[i]) else cfg.copy(fimMin = horas[i]) }
                        .onSuccess { cfg = it; inicio.text = "Início: ${horaNoturna(cfg.inicioMin)}"; fim.text = "Fim: ${horaNoturna(cfg.fimMin)}" }
                        .onFailure { aviso("Início e fim precisam ser diferentes.") }
                }.show()
        }
        inicio.setOnClickListener { escolherHora(true) }; fim.setOnClickListener { escolherHora(false) }
        val metodo = campos.botaoSecundario("Método: ${MetodoGeracao.nome(cfg.metodo)}") { }
        metodo.setOnClickListener {
            val opcoes = MetodoGeracao.opcoesAtivas(FlowRepositorio.desativados(this))
            AlertDialog.Builder(this).setTitle("Método do modo noturno")
                .setItems(opcoes.map(MetodoGeracao::nome).toTypedArray()) { _, i ->
                    cfg = cfg.copy(metodo = opcoes[i]); metodo.text = "Método: ${MetodoGeracao.nome(cfg.metodo)}"
                }.show()
        }
        campos.textoMuted("Padrão tenta a ordem do painel. Uma escolha específica usa somente aquele método.")
        AlertDialog.Builder(this).setTitle("Configurar modo noturno").setView(campos)
            .setNegativeButton("Cancelar", null).setPositiveButton("Salvar") { _, _ ->
                tarefas.launch {
                    runCatching { ModoNoturno.salvar(this@PainelActivity, cfg) }.onFailure { aviso(it.message.orEmpty()) }
                    desenharModoNoturno()
                }
            }.show()
    }

    private fun atualizarStatusGeminiCota() {
        val resumo = CotaGemini.resumoEspera(this)
        if (resumo == null) {
            statusGeminiCota.visibility = android.view.View.GONE
        } else {
            statusGeminiCota.text = "⏳ $resumo (toque para gerenciar)"
            statusGeminiCota.visibility = android.view.View.VISIBLE
        }
    }

    private fun badgeDrawable(cor: Int) = android.graphics.drawable.GradientDrawable().apply {
        shape = android.graphics.drawable.GradientDrawable.RECTANGLE
        cornerRadius = dp(20).toFloat()
        setColor(cor)
    }

    private fun abrirLimpezaArmazenamento() {
        if (ShopeeAutoPosterService.instancia?.estaOcupado() == true) {
            aviso("Aguarde a tarefa atual terminar antes de limpar o armazenamento.")
            return
        }
        aviso("Analisando arquivos no armazenamento…")
        tarefas.launch {
            val resumo = try {
                LimpezaArmazenamento.analisar(this@PainelActivity)
            } catch (e: Exception) {
                aviso("Não foi possível analisar o armazenamento: ${e.message}")
                return@launch
            }
            if (resumo.vazio) {
                aviso("Armazenamento limpo! Nenhum arquivo antigo ou já postado para apagar.")
                return@launch
            }
            val detalhes = buildList {
                if (resumo.videosGaleria > 0) add("• ${resumo.videosGaleria} vídeo(s) na galeria (já postados, descartados ou antigos)")
                if (resumo.fotosReferenciaGaleria > 0) add("• ${resumo.fotosReferenciaGaleria} foto(s) temporárias do Flow/Gemini")
                if (resumo.arquivosInternos > 0) add("• ${resumo.arquivosInternos} pasta(s)/arquivo(s) internos de clipes e fotos antigos")
                if (resumo.pastasCache > 0) add("• ${resumo.pastasCache} pasta(s) de cache temporário")
            }.joinToString("\n")
            AlertDialog.Builder(this@PainelActivity)
                .setTitle("Liberar ${LimpezaArmazenamento.formatarBytes(resumo.bytesTotal)}?")
                .setMessage(
                    "Arquivos encontrados para remoção segura:\n\n$detalhes\n\n" +
                        "Vídeos pendentes, agendados, em produção ou aguardando conferência NÃO serão tocados. " +
                        "O histórico de publicados continua salvo para controle do limite diário."
                )
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Apagar agora") { _, _ ->
                    tarefas.launch {
                        try {
                            val feito = LimpezaArmazenamento.limpar(this@PainelActivity)
                            aviso("Limpeza concluída! ${LimpezaArmazenamento.formatarBytes(feito.bytesTotal)} liberados.")
                        } catch (e: Exception) {
                            aviso("Erro na limpeza: ${e.message}")
                        }
                    }
                }
                .show()
        }
    }

    private fun alternarAgenda() {
        tarefas.launch {
            val cfg = db.dao().config()
            if (cfg?.setupCompleto != true || Permissoes.faltam(this@PainelActivity, cfg).isNotEmpty()) {
                aviso("Complete a configuração inicial e confira as permissões.")
                return@launch
            }
            db.dao().salvarConfig(cfg.copy(agendaLigada = !cfg.agendaLigada))
            if (!cfg.agendaLigada) FilaLocal.distribuir(this@PainelActivity) else FilaLocal.atualizarAlarme(this@PainelActivity)
            onResume()
        }
    }

    /**
     * Processa a fila de compartilhamento (URLs recebidas via share intent).
     * Verifica se há URL pendente na SharedPreferences e a adiciona à fila.
     */
    private fun processarFilaCompartilhamento() {
        tarefas.launch { processarCompartilhamentosPendentes() }
    }

    private suspend fun processarCompartilhamentosPendentes() {
        try {
            var adicionados = 0
            while (FilaCompartilhamento.tamanho(this) > 0) {
                if (processarFilaCompartilhamentoSincrono(this) != null) adicionados++
            }
            if (adicionados > 0) aviso("$adicionados anúncio(s) em espera. Toque em Começar para produzir.")
        } catch (e: Exception) {
            FabricaLog.e("ShopeeShare", "Erro ao registrar compartilhamento: ${e.message}", e)
            aviso("Não foi possível adicionar o link: ${e.message}")
        }
    }

    private fun dispararTesteCompleto() {
        if (!exigirModoTrabalho()) return
        if (TesteAutomatico.estaExecutando()) {
            aviso("Já existe um Teste Completo em execução.")
            return
        }
        statusTeste.text = "🧪 Iniciando Teste Completo (9 etapas)..."
        statusTeste.setTextColor(COR_AZUL_TEXTO)
        val iniciou = TesteAutomatico.iniciar(
            context = this,
            aoProgresso = { msg ->
                statusTeste.text = "🧪 $msg"
                statusTeste.setTextColor(COR_AZUL_TEXTO)
            },
            aoFinalizar = { relatorio ->
                statusTeste.text = if (relatorio.sucessoTotal) {
                    "✅ Teste Completo concluído em ${"%.1f".format(relatorio.duracaoTotalMs / 1000.0)}s · Boxes ${"%.0f".format(relatorio.taxaDeteccaoBoxes)}%"
                } else {
                    "⚠️ Teste finalizado com pendências (${"%.1f".format(relatorio.duracaoTotalMs / 1000.0)}s). Toque para ver o relatório."
                }
                statusTeste.setTextColor(if (relatorio.sucessoTotal) COR_EMERALD_TEXTO else COR_AMBER_TEXTO)
                if (!isFinishing && !isDestroyed) {
                    mostrarRelatorioTeste(relatorio)
                }
            }
        )
        if (iniciou) {
            aviso("Teste Completo iniciado! Acompanhe na tela ou via logcat -s FabricaAuto.")
        }
    }

    private fun mostrarRelatorioTeste(relatorio: TesteAutomatico.RelatorioTeste) {
        AlertDialog.Builder(this)
            .setTitle(if (relatorio.sucessoTotal) "✅ Relatório do Teste Completo" else "⚠️ Relatório do Teste Completo")
            .setMessage(relatorio.textoResumo())
            .setPositiveButton("Fechar", null)
            .setNeutralButton("Copiar Relatório") { _, _ ->
                getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("Relatório Fábrica", "${relatorio.textoResumo()}\n\n${relatorio.resumoMetricas}"))
                aviso("Relatório copiado.")
            }
            .show()
    }

    /**
     * Inicia o overlay visual de calibração por Bounding Boxes ([CalibracaoOverlayView]).
     */
    private fun iniciarCalibracao(macro: Macro) {
        if (!exigirModoTrabalho()) return
        if (ShopeeAutoPosterService.instancia?.estaOcupado() == true) {
            aviso("Aguarde o trabalho atual terminar para calibrar.")
            return
        }
        if (!android.provider.Settings.canDrawOverlays(this)) {
            AlertDialog.Builder(this)
                .setTitle("Autorize a janela flutuante")
                .setMessage("O overlay de calibração precisa ficar por cima da Shopee para capturar os boxes visuais.")
                .setPositiveButton("Autorizar") { _, _ ->
                    startActivity(Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")))
                }
                .setNegativeButton("Cancelar", null)
                .show()
            return
        }
        if (ShopeeAutoPosterService.instancia == null) {
            aviso("Ative o Serviço de Acessibilidade antes de calibrar.")
            return
        }
        startService(Intent(this, CalibradorPassosService::class.java)
            .putExtra("macroId", macro.id).putExtra("pacote", macro.pacote))
        aviso("Calibrador visual de boxes aberto sobre a Shopee. Escolha o passo e toque em Calibrar Box.")
    }

    private fun escolherApp() {
        if (!exigirModoTrabalho()) return
        val apps = packageManager.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .filter { it.activityInfo.packageName != packageName }.distinctBy { it.activityInfo.packageName }
            .sortedBy { it.loadLabel(packageManager).toString().lowercase() }
        AlertDialog.Builder(this)
            .setTitle("Automação de outro aplicativo")
            .setMessage("A automação da Shopee já está pronta com os 20 passos por boxes!\n\nUse esta opção apenas se desejar gravar cliques para outro aplicativo (ex: Gemini ou TikTok).")
            .setPositiveButton("Continuar") { _, _ ->
                AlertDialog.Builder(this).setTitle("Selecione o aplicativo alvo")
                    .setItems(apps.map { it.loadLabel(packageManager).toString() }.toTypedArray()) { _, i ->
                        val nome = EditText(this).apply { hint = "Nome da automação"; inputType = InputType.TYPE_CLASS_TEXT }
                        AlertDialog.Builder(this).setTitle("Nome da automação").setView(nome)
                            .setNegativeButton("Cancelar", null).setPositiveButton("Gravar") { _, _ ->
                                if (!exigirModoTrabalho()) return@setPositiveButton
                                val rotulo = nome.text.toString().trim().take(80)
                                if (rotulo.isBlank()) aviso("Informe o nome da macro.")
                                else startService(Intent(this, MacroRecorderOverlayService::class.java)
                                    .putExtra("nome", rotulo).putExtra("pacote", apps[i].activityInfo.packageName))
                            }.show()
                    }.show()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    private fun abrirPostagem(item: PostagemAgendada, produto: Produto) {
        val uri = Uri.parse(item.videoUri)
        val clip = getSystemService(ClipboardManager::class.java)
        val caixa = AlertDialog.Builder(this).setTitle(produto.titulo ?: "Vídeo para a Shopee")
            .setMessage("Selecione o anúncio correspondente em Adicionar Produto. Confira o carrinho laranja antes de publicar.")
            .setNeutralButton("Copiar nome do anúncio") { _, _ ->
                clip.setPrimaryClip(ClipData.newPlainText("Anúncio Shopee", produto.titulo))
            }
            .setNegativeButton("Copiar legenda") { _, _ ->
                clip.setPrimaryClip(ClipData.newPlainText("Legenda Shopee", item.legenda))
            }
            .setPositiveButton("Abrir vídeo na Shopee") { _, _ ->
                val enviar = Intent(Intent.ACTION_SEND).setType("video/mp4").setPackage("com.shopee.br")
                    .putExtra(Intent.EXTRA_STREAM, uri)
                    .apply { clipData = ClipData.newUri(contentResolver, "Vídeo", uri) }
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                try { startActivity(enviar) } catch (_: android.content.ActivityNotFoundException) {
                    packageManager.getLaunchIntentForPackage("com.shopee.br")?.let(::startActivity)
                    aviso("Abra Shopee Vídeo e selecione o vídeo FAB-${item.id} no álbum FabricaAfiliados.")
                }
                tarefas.launch {
                    db.dao().mudarEstado(item.id, item.estado, Estado.CONFERIR_PUBLICACAO.name,
                        "Confira o vídeo e o carrinho na Shopee.", System.currentTimeMillis())
                    FilaLocal.atualizarAlarme(this@PainelActivity)
                }
            }
        caixa.show()
    }

    private fun adicionarMacroShopee() {
        if (!exigirModoTrabalho()) return
        val nome = EditText(this).apply {
            hint = "Nome do celular ou da macro"
            setSingleLine(true)
            filters = arrayOf(android.text.InputFilter.LengthFilter(80))
        }
        val dialogo = AlertDialog.Builder(this).setTitle("Adicionar macro da Shopee")
            .setMessage("A nova macro começa com a sequência padrão e calibração independente. Depois selecione e calibre no celular de destino.")
            .setView(nome).setNegativeButton("Cancelar", null).setPositiveButton("Adicionar", null).create()
        dialogo.setOnShowListener {
            val salvar = dialogo.getButton(AlertDialog.BUTTON_POSITIVE)
            salvar.setOnClickListener {
                salvar.isEnabled = false
                tarefas.launch {
                    runCatching { withContext(Dispatchers.IO) { PerfisMacro.adicionar(this@PainelActivity, nome.text.toString()) } }
                        .onSuccess { aviso("Macro cadastrada. Escolha-a em Escolher macro ativa para calibrar."); dialogo.dismiss() }
                        .onFailure { nome.error = it.message; salvar.isEnabled = true }
                }
            }
        }
        dialogo.show()
    }

    private fun desenharPublicacao(macros: List<Macro>) {
        publicacao.removeAllViews()
        val escolhida = Configuracoes.macroDePublicacao(this)
        val macroAtual = macros.firstOrNull { it.id == escolhida }
            ?: macros.firstOrNull { it.nome == MacroPadraoShopee.NOME_MACRO_PADRAO }

        publicacao.botaoSecundario("Escolher macro ativa") {
            if (!exigirModoTrabalho()) return@botaoSecundario
            val shopee = macrosCadastradas.filter { it.pacote == MacroPadraoShopee.PACOTE_SHOPEE }
            if (shopee.isEmpty()) { aviso("Cadastre uma macro da Shopee primeiro."); return@botaoSecundario }
            val marcada = shopee.indexOfFirst { it.id == Configuracoes.macroDePublicacao(this) }
            AlertDialog.Builder(this).setTitle("Macro ativa neste celular")
                .setSingleChoiceItems(shopee.map { it.nome }.toTypedArray(), marcada) { dialogo, indice ->
                    if (!exigirModoTrabalho()) return@setSingleChoiceItems
                    if (ShopeeAutoPosterService.instancia?.estaOcupado() == true) {
                        aviso("Aguarde o trabalho atual terminar para trocar a macro.")
                        return@setSingleChoiceItems
                    }
                    tarefas.launch {
                        runCatching { PerfisMacro.ativar(this@PainelActivity, shopee[indice].id) }
                            .onSuccess {
                                desenharPublicacao(macrosCadastradas)
                                aviso("Macro ativa: ${shopee[indice].nome}")
                                dialogo.dismiss()
                            }.onFailure { aviso(it.message.orEmpty()) }
                    }
                }.setNegativeButton("Cancelar", null).show()
        }
        publicacao.botaoSecundario("Adicionar macro para outro celular") { adicionarMacroShopee() }
        publicacao.textoMuted("Cada macro guarda seus próprios passos e calibração. Selecione o perfil e calibre no celular em que ele será usado.")

        if (macroAtual != null) {
            val calibrados = BoxRepositorio.quantidadeCalibrados(this, macroAtual.id)
            publicacao.badge("ATIVA · ${macroAtual.nome}", COR_EMERALD_TEXTO, COR_EMERALD_FUNDO)
            publicacao.textoMuted(when {
                calibrados > 0 -> "$calibrados boxes com calibração própria neste celular."
                macroAtual.nome == MacroPadraoShopee.NOME_MACRO_PADRAO -> "Usando os boxes de referência do Redmi Note 8 e os passos salvos."
                else -> "Base cadastrada. Calibre e teste no celular de destino antes de usar."
            })

            publicacao.botaoPrimario("🧪 Teste Completo (Produto Aleatório)") {
                dispararTesteCompleto()
            }

            publicacao.botaoSecundario("▶️ Testar Macro na Shopee agora") {
                if (!exigirModoTrabalho()) return@botaoSecundario
                tarefas.launch {
                    val postagem = db.dao().aprovados().firstOrNull() ?: db.dao().paraPreparar().firstOrNull()
                    val produto = postagem?.let { db.dao().produto(it.produtoId) }
                    val vars = if (postagem != null) Publicacao.variaveisDe(postagem, produto) else mapOf(
                        "BUSCA" to "Organizador", "busca" to "Organizador",
                        "LEGENDA" to "Organizador multiuso #casa", "legenda" to "Organizador multiuso #casa",
                        "PRODUTO" to "Organizador Móvel Com 4 Prateleiras",
                    )
                    if (ShopeeAutoPosterService.instancia?.executarMacro(macroAtual.id, vars) != true) {
                        aviso("Ative o Serviço de Acessibilidade para testar.")
                    } else {
                        aviso("Iniciando teste da macro com BoxDetector na Shopee...")
                    }
                }
            }
        } else {
            publicacao.badge("⚠️ NENHUMA MACRO ATIVA", COR_AMBER_TEXTO, COR_AMBER_FUNDO)
            publicacao.texto("Nenhuma macro da Shopee selecionada.")
        }

        if (macroAtual != null) {
            publicacao.botaoSecundario("Editar passos de ${macroAtual.nome}") {
                if (!exigirModoTrabalho()) return@botaoSecundario
                startActivity(Intent(this, MacroEditorActivity::class.java).putExtra("id", macroAtual.id))
            }
            publicacao.botaoSecundario("🎯 Calibrar ${macroAtual.nome} passo a passo") { iniciarCalibracao(macroAtual) }
            publicacao.botaoSecundario("Restaurar sequência e boxes desta macro") {
                if (!exigirModoTrabalho()) return@botaoSecundario
                AlertDialog.Builder(this).setTitle("Restaurar ${macroAtual.nome}?")
                    .setMessage("Os passos e a calibração deste perfil voltarão à base padrão. As outras macros serão preservadas.")
                    .setNegativeButton("Cancelar", null).setPositiveButton("Restaurar") { _, _ ->
                        if (!exigirModoTrabalho()) return@setPositiveButton
                        if (ShopeeAutoPosterService.instancia?.estaOcupado() == true) {
                            aviso("Aguarde o trabalho atual terminar.")
                        } else tarefas.launch {
                            runCatching {
                                withContext(Dispatchers.IO) {
                                    db.salvarMacro(macroAtual.copy(atualizadoEm = System.currentTimeMillis()), MacroPadraoShopee.obterPassos())
                                    BoxRepositorio.restaurarPadroes(this@PainelActivity, macroAtual.id)
                                }
                            }.onSuccess {
                                desenharPublicacao(macrosCadastradas)
                                aviso("Macro ${macroAtual.nome} restaurada.")
                            }.onFailure { aviso(it.message.orEmpty()) }
                        }
                    }.show()
            }
        }

        TesteAutomatico.ultimoRelatorio?.let { rel ->
            publicacao.botaoSecundario("📊 Ver Último Relatório do Teste Completo") {
                mostrarRelatorioTeste(rel)
            }
        }

        val manual = Configuracoes.confirmacaoManual(this)
        val subConf = publicacao.subcard()
        subConf.texto(
            if (manual) "Modo com confirmação: você confere antes de finalizar."
            else "Modo 100% automático: a macro posta direto no perfil sem intervenção manual.",
            tamanhoSp = 13f,
            cor = COR_TEXTO_MUTED
        )
        subConf.botaoSecundario(if (manual) "⚡ Mudar para 100% Automático" else "✋ Pedir minha confirmação antes de postar") {
            Configuracoes.definirConfirmacaoManual(this, !manual)
            aviso(if (manual) "Modo 100% automático ativado." else "Você confirmará cada postagem.")
            desenharPublicacao(macros)
        }
    }

    companion object {
        private val FORMATAR = DateTimeFormatter.ofPattern("dd/MM HH:mm")

        /**
         * Consome um item pendente da `share_queue`, valida a URL Shopee,
         * persiste em Room em AGUARDANDO_INICIO. Produção só após autorização explícita.
         *
         * A fila e FIFO ([FilaCompartilhamento]): consome o mais antigo. Item com
         * URL invalida e descartado, mas devolvido no log, para nao travar a fila
         * atras de um link que nunca vai resolver.
         */
        suspend fun processarFilaCompartilhamentoSincrono(
            context: Context,
            reiniciarSeExistir: Boolean = false,
            imagensPreExtraidas: String? = null,
        ): PostagemAgendada? = withContext(Dispatchers.IO) {
            val pendente = FilaCompartilhamento.retirar(context) ?: return@withContext null
            val url = pendente.url
            val titulo = pendente.titulo

            FabricaLog.i("ShopeeShare", "Processando fila de compartilhamento: $url (${FilaCompartilhamento.tamanho(context)} restantes)")

            val origem = LinkShopee.doTexto(url)
            if (origem == null) {
                FabricaLog.w("ShopeeShare", "URL inválida na fila, descartada: $url")
                return@withContext null
            }

            try {
                val db = FabricaDb.obter(context)
                val item = db.receber(origem.toString(), titulo, aguardarInicio = !reiniciarSeExistir)
                if (!imagensPreExtraidas.isNullOrBlank() && imagensPreExtraidas != "[]") {
                    db.dao().produto(item.produtoId)?.let { prodAtual ->
                        if (prodAtual.imagens.isBlank() || prodAtual.imagens == "[]") {
                            db.dao().atualizarProduto(prodAtual.copy(imagens = imagensPreExtraidas))
                        }
                    }
                }
                if (reiniciarSeExistir && item.estado != Estado.PENDENTE.name) {
                    db.dao().reiniciarParaTeste(item.id, "Reiniciado para Teste Completo.", System.currentTimeMillis())
                }
                if (reiniciarSeExistir) FilaLocal.preparar(context, item.id, substituir = true)
                db.dao().postagem(item.id) ?: item
            } catch (e: Exception) {
                FilaCompartilhamento.devolver(context, pendente)
                throw e
            }
        }
    }
}
