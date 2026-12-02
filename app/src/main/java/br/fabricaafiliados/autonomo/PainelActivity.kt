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
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

class PainelActivity : Tela() {
    private var botaoCapaVideo: android.widget.Button? = null
    private val pedidoImagemCapa = 3701

    private fun atualizarBotaoCapa() {
        botaoCapaVideo?.text = "Capa: ${Configuracoes.tipoCapaVideo(this).rotulo}"
    }

    private fun escolherImagemCapa() {
        startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            type = "image/*"; addCategory(Intent.CATEGORY_OPENABLE)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }, pedidoImagemCapa)
    }

    @Deprecated("Compatibilidade com o seletor de documentos do Android")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != pedidoImagemCapa || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        botaoCapaVideo?.isEnabled = false
        tarefas.launch {
            try {
                withContext(Dispatchers.IO) { CapasVideo.importar(this@PainelActivity, uri) }
                atualizarBotaoCapa()
                aviso("Sua capa foi salva no aplicativo para as próximas montagens.")
            } catch (e: Exception) {
                aviso(if (e is java.io.IOException) "Não foi possível importar essa imagem. Escolha outra capa."
                    else e.message ?: "Não foi possível importar a capa. Escolha uma imagem válida.")
            } finally { botaoCapaVideo?.isEnabled = true }
        }
    }
    private lateinit var botaoApiShopee: android.widget.Button
    private lateinit var cardRoi: LinearLayout
    private lateinit var statusBadge: TextView
    private lateinit var statusTexto: TextView
    private lateinit var botaoModoTrabalho: android.widget.Button
    private lateinit var statusGeminiCota: TextView
    private lateinit var statusTeste: TextView
    private lateinit var publicacao: LinearLayout
    private lateinit var conferir: LinearLayout
    private lateinit var comecarTodos: android.widget.Button
    private lateinit var comecarSelecionadas: android.widget.Button
    private lateinit var recomecarSelecionadas: android.widget.Button
    private val filasSelecionadas = mutableSetOf<String>()
    /** Vídeos escolhidos um a um, na ordem em que o operador tocou. */
    private val itensEscolhidos = mutableListOf<Long>()
    private val botoesEscolha = mutableMapOf<Long, android.widget.Button>()
    private lateinit var fazerEscolhidos: android.widget.Button
    private lateinit var limparEscolhidos: android.widget.Button
    private var secoesProducao = emptyList<SecaoFila>()
    private var iniciandoLote = false
    private lateinit var filasProducao: LinearLayout
    private lateinit var fila: LinearLayout
    private lateinit var macros: LinearLayout
    private var macrosCadastradas = emptyList<Macro>()
    private lateinit var cardNoturno: LinearLayout
    private lateinit var cardMotorIa: LinearLayout
    private lateinit var statusMotorIa: TextView
    private val logosIa = mutableListOf<Triple<android.widget.ImageView, android.widget.ImageView, TextView>>()
    private lateinit var opcoesPublicar: LinearLayout
    private val gruposAbertos = mutableMapOf<String, Boolean>()
    private var abaSelecionada = 0

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("aba_selecionada", abaSelecionada)
        outState.putStringArrayList("filas_selecionadas", ArrayList(filasSelecionadas))
        outState.putLongArray("itens_escolhidos", itensEscolhidos.toLongArray())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        abaSelecionada = savedInstanceState?.getInt("aba_selecionada")
            ?: intent.getIntExtra("aba", 0).coerceIn(0, 3)
        filasSelecionadas.addAll(savedInstanceState?.getStringArrayList("filas_selecionadas").orEmpty())
        savedInstanceState?.getLongArray("itens_escolhidos")?.let { itensEscolhidos.addAll(it.toList()) }
        val limiteInicial = Configuracoes.limiteDiario(this)
        val raiz = layout(
            "loopa",
            "Vídeos que vendem, no automático",
            sobreposicaoDp = 44,
            marca = true,
            acaoTemaCabecalho = { abrirSeletorTema() },
        )

        // CARD 1: Status Geral e Controle da Agenda (Hero)
        val cardHero = raiz.card()
        statusBadge = cardHero.badge("🟢 SISTEMA PRONTO", COR_EMERALD_TEXTO, COR_EMERALD_FUNDO)
        statusTexto = cardHero.texto("Verificando configuração…", tamanhoSp = 15f)

        botaoModoTrabalho = cardHero.botao("💼 Modo Trabalho") { abrirAcessibilidadeModoTrabalho() }
        atualizarBotaoModoTrabalho()

        cardHero.botao("⚡ Ligar ou Pausar Agenda Diária") { alternarAgenda() }
        val modoTemaAtual = TemaApp.modo(this)
        cardHero.botaoSecundario("${modoTemaAtual.emoji} Aparência do app: ${modoTemaAtual.rotulo} (Sistema / Claro / Escuro)") {
            abrirSeletorTema()
        }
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
        val botaoChavesIa = cardHero.botaoSecundario("⚙️ Configurar Chaves de IA (River / Gemini / NVIDIA)") {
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
        fun rotuloRoupas() = if (Configuracoes.storyboardRoupas(this))
            "👕 Roupas: personalizado com modelo" else "👕 Roupas: padrão geral"
        val botaoRoupas = cardHero.botaoSecundario(rotuloRoupas()) { }
        botaoRoupas.setOnClickListener {
            AlertDialog.Builder(this)
                .setTitle("Como gerar vídeos de roupas?")
                .setSingleChoiceItems(arrayOf("Personalizado: Storyboard com modelo", "Padrão geral: mesmas regras dos outros produtos"),
                    if (Configuracoes.storyboardRoupas(this)) 0 else 1) { dialogo, indice ->
                    Configuracoes.definirStoryboardRoupas(this, indice == 0)
                    botaoRoupas.text = rotuloRoupas()
                    dialogo.dismiss()
                    aviso("Escolha salva para as próximas preparações. Vídeos já preparados mantêm sua configuração.")
                }.setNegativeButton("Cancelar", null).show()
        }
        cardHero.textoMuted("Personalizado: roupa no modelo e Storyboard configurado abaixo. Padrão geral: segue os mesmos métodos, ordem e enquadramentos dos demais produtos. Vale para novas preparações.")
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
        cardHero.addView(android.widget.Switch(this).apply {
            text = "Auto-selecionar montagem local em produtos complexos"
            isChecked = Configuracoes.autoLocalProdutosComplexos(this@PainelActivity)
            setOnCheckedChangeListener { _, ativo ->
                Configuracoes.definirAutoLocalProdutosComplexos(this@PainelActivity, ativo)
                aviso(
                    if (ativo) "Produtos complexos (muitas peças/botões/textos) irão direto para montagem local."
                    else "Todos os produtos seguirão a ordem padrão de motores."
                )
            }
            estilizarChave(this)
        })
        cardHero.textoMuted("Ligado: kits com muitas peças, eletrônicos cheios de botões/visores ou estampas textuais densas pulam Flow/Gemini para evitar artefatos.")
        cardHero.addView(android.widget.Switch(this).apply {
            text = "Ordenar fila por maior comissão (R$)"
            isChecked = Configuracoes.priorizarFilaPorComissao(this@PainelActivity)
            setOnCheckedChangeListener { _, ativo ->
                Configuracoes.definirPriorizarFilaPorComissao(this@PainelActivity, ativo)
                aviso(if (ativo) "A próxima produção priorizará a maior comissão em reais."
                    else "A próxima produção seguirá a ordem de entrada.")
            }
            estilizarChave(this)
        })
        cardHero.addView(android.widget.Switch(this).apply {
            text = "Legendas sincronizadas (Whisper) no Local + voz Gemini"
            isChecked = Configuracoes.legendasWhisperLocalGemini(this@PainelActivity)
            setOnCheckedChangeListener { _, ativo ->
                Configuracoes.definirLegendasWhisperLocalGemini(this@PainelActivity, ativo)
                aviso(
                    if (ativo) "Local + voz Gemini usará legendas sincronizadas palavra-por-palavra via Groq Whisper."
                    else "Local + voz Gemini voltará ao padrão sem legenda."
                )
            }
            estilizarChave(this)
        })
        cardHero.textoMuted("Desligado (padrão): sem legenda sobre o vídeo. A auditoria automática da voz (mudo/portunhol/CTA cortado) e o corte de silêncio continuam sempre ativos.")
        cardHero.botaoSecundario("🎨 Capa e foto no vídeo") {
            val opcoes = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.VERTICAL
                setPadding(24, 16, 24, 16)
            }
            fun chave(texto: String, atual: Boolean, salvar: (Boolean) -> Unit) {
                opcoes.addView(android.widget.Switch(this).apply {
                    text = texto; isChecked = atual
                    setOnCheckedChangeListener { _, ativo -> salvar(ativo) }
                    estilizarChave(this)
                })
            }
            botaoCapaVideo = android.widget.Button(this).apply {
                setOnClickListener {
                    val tipos = TipoCapaVideo.entries
                    AlertDialog.Builder(this@PainelActivity).setTitle("Escolher capa do vídeo")
                        .setSingleChoiceItems(tipos.map { it.rotulo }.toTypedArray(), tipos.indexOf(Configuracoes.tipoCapaVideo(this@PainelActivity))) { d, i ->
                            d.dismiss()
                            if (tipos[i] == TipoCapaVideo.PERSONALIZADA) {
                                if (CapasVideo.personalizada(this@PainelActivity).isFile) {
                                    Configuracoes.definirTipoCapaVideo(this@PainelActivity, TipoCapaVideo.PERSONALIZADA)
                                    atualizarBotaoCapa()
                                } else escolherImagemCapa()
                            } else {
                                Configuracoes.definirTipoCapaVideo(this@PainelActivity, tipos[i])
                                atualizarBotaoCapa()
                            }
                        }.setNegativeButton("Cancelar", null).show()
                }
            }
            atualizarBotaoCapa()
            opcoes.addView(botaoCapaVideo)
            opcoes.addView(android.widget.Button(this).apply {
                text = "Escolher ou trocar imagem personalizada"
                setOnClickListener { escolherImagemCapa() }
            })
            chave("Legendas da fala na tela (separadas do post)", Configuracoes.legendasFalaVideo(this)) { Configuracoes.definirLegendasFalaVideo(this, it) }
            opcoes.addView(android.widget.Button(this).apply {
                fun atualizar() { text = "Foto nos vídeos gerados: ${Configuracoes.fotoIdentificacao(this@PainelActivity).rotulo}" }
                atualizar()
                setOnClickListener {
                    val modos = FotoIdentificacao.entries
                    AlertDialog.Builder(this@PainelActivity).setTitle("Foto real nos vídeos gerados")
                        .setSingleChoiceItems(modos.map { it.rotulo }.toTypedArray(), modos.indexOf(Configuracoes.fotoIdentificacao(this@PainelActivity))) { d, i ->
                            Configuracoes.definirFotoIdentificacao(this@PainelActivity, modos[i]); atualizar(); d.dismiss()
                        }.setNegativeButton("Cancelar", null).show()
                }
            })
            opcoes.addView(android.widget.TextView(this).apply {
                text = "Escolha sem capa, Ofertas Absurdas com a foto do produto ou sua própria imagem pronta. A imagem personalizada é usada inteira, sem marca adicionada; prefira 9:16. Montagens locais não recebem foto fixa no canto. Vale nas próximas montagens."
            })
            AlertDialog.Builder(this).setTitle("Identidade dos vídeos")
                .setView(android.widget.ScrollView(this).apply { addView(opcoes) })
                .setPositiveButton("Concluir", null).show()
        }
        cardHero.addView(android.widget.Switch(this).apply {
            text = "Usar modo Storyboard nas próximas produções"
            isChecked = PlanoStoryboard.padrao(this@PainelActivity)
            setOnCheckedChangeListener { _, ativo -> PlanoStoryboard.definirPadrao(this@PainelActivity, ativo) }
            estilizarChave(this)
        })
        val botaoStoryboard = cardHero.botaoSecundario("Storyboard · ${PlanoStoryboard.configurado(this).resumo}") {}
        botaoStoryboard.setOnClickListener {
            val planos = PlanoStoryboard.combinacoes
            AlertDialog.Builder(this).setTitle("Geradores do Storyboard")
                .setSingleChoiceItems(planos.map { it.resumo }.toTypedArray(), planos.indexOf(PlanoStoryboard.configurado(this))) { dialogo, indice ->
                    PlanoStoryboard.salvar(this, planos[indice])
                    botaoStoryboard.text = "Storyboard · ${planos[indice].resumo}"
                    dialogo.dismiss()
                    aviso("Escolha salva para as próximas produções Storyboard.")
                }.setNegativeButton("Cancelar", null).show()
        }
        cardHero.textoMuted("Storyboard: gera e salva uma imagem 2×3; depois anima essa imagem no gerador escolhido. Também disponível como método de cada item da fila.")
        fun rotuloCriatividade(): String = "🎨 Criatividade dos vídeos: ${Configuracoes.nivelCriatividade(this).rotulo}"
        val botaoCriatividade = cardHero.botaoSecundario(rotuloCriatividade()) { }
        botaoCriatividade.setOnClickListener {
            val niveis = NivelCriatividade.entries
            val opcoes = niveis.map { "${it.rotulo}\n${it.descricao}" }.toTypedArray()
            AlertDialog.Builder(this)
                .setTitle("Criatividade dos vídeos (Gemini, Flow e Storyboard)")
                .setSingleChoiceItems(opcoes, niveis.indexOf(Configuracoes.nivelCriatividade(this))) { dialogo, indice ->
                    Configuracoes.definirNivelCriatividade(this, niveis[indice])
                    botaoCriatividade.text = rotuloCriatividade()
                    dialogo.dismiss()
                    aviso("Nível ${niveis[indice].rotulo} vale para as próximas produções. Vídeos já em andamento mantêm o pedido original.")
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }
        cardHero.textoMuted("Em todos os níveis o produto continua copiado das fotos reais e passa pela análise visual. Equilibrado e Criativo mudam câmera, enquadramento e cenário; a montagem local não muda.")
        fun rotuloModoFlow(): String =
            if (Configuracoes.flowComercialStoryboard(this)) "🎬 Modo Flow: Comercial (1 imagem Storyboard → 3 trechos)"
            else "🎞 Modo Flow: Clássico (2–3 cenas separadas)"
        val botaoModoFlow = cardHero.botaoSecundario(rotuloModoFlow()) { }
        botaoModoFlow.setOnClickListener {
            val comercialAtual = Configuracoes.flowComercialStoryboard(this)
            val opcoes = arrayOf(
                "🎬 Flow Comercial (1 imagem Storyboard → 3 trechos)",
                "🎞 Flow Clássico (2–3 cenas separadas)",
            )
            AlertDialog.Builder(this)
                .setTitle("Modo do Google Flow")
                .setSingleChoiceItems(opcoes, if (comercialAtual) 0 else 1) { dialogo, which ->
                    val novoComercial = which == 0
                    Configuracoes.definirFlowComercialStoryboard(this, novoComercial)
                    botaoModoFlow.text = rotuloModoFlow()
                    dialogo.dismiss()
                    aviso(
                        if (novoComercial) "Flow Comercial ativado: gera uma imagem Storyboard 2×3 e três trechos de vídeo para a montagem."
                        else "Flow Clássico ativado: gera 2–3 cenas separadas."
                    )
                }
                .setNegativeButton("Cancelar", null)
                .show()
        }
        cardHero.botaoSecundario("👤 Configurar contas do Gemini") {
            EditorContasGemini.abrir(this) { aviso("Contas do Gemini salvas.") }
        }
        cardHero.botaoSecundario("👤 Configurar contas do Flow") {
            EditorContasFlow.abrir(this) { aviso("Contas do Google Flow salvas.") }
        }
        cardHero.botaoSecundario("🧹 Limpar projetos do Google Flow") {
            val opcoes = arrayOf(
                "Limpar conta atual do Google Flow",
                "Limpar TODAS as contas do Google Flow",
                "Limpar apenas caches locais do Flow (sem abrir o app)",
            )
            AlertDialog.Builder(this)
                .setTitle("Limpeza do Google Flow")
                .setItems(opcoes) { _, which ->
                    when (which) {
                        0, 1 -> {
                            val todasContas = which == 1
                            if (!exigirModoTrabalho()) return@setItems
                            if (packageManager.getLaunchIntentForPackage(FlowRepositorio.PACOTE_GOOGLE) == null) {
                                aviso("Instale o Google Flow pela Play Store primeiro.")
                                return@setItems
                            }
                            val svc = ShopeeAutoPosterService.instancia
                            if (svc == null) {
                                aviso("Ative a acessibilidade da Loopa nas configurações do Android.")
                                return@setItems
                            }
                            if (svc.estaOcupado()) {
                                aviso("O celular está executando outra automação agora. Aguarde terminar.")
                                return@setItems
                            }
                            val iniciou = svc.iniciarLimpezaFlow(todasContas = todasContas)
                            aviso(
                                if (iniciou) {
                                    if (todasContas) "Limpeza do Flow iniciada em todas as contas. Não mexa no celular."
                                    else "Limpeza da conta atual do Flow iniciada. Não mexa no celular."
                                } else {
                                    "Desbloqueie o celular e aguarde a tarefa atual para limpar o Flow."
                                }
                            )
                        }
                        2 -> tarefas.launch {
                            val removidos = LimpezaFlow.limparSessoesLocaisInativas(this@PainelActivity)
                            aviso(
                                if (removidos > 0) "$removidos cache(s) local(is) do Flow removido(s)."
                                else "Nenhum cache local inativo do Flow para remover."
                            )
                        }
                    }
                }
                .setNegativeButton("Cancelar", null)
                .show()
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

        botaoApiShopee = cardHero.botaoSecundario("🔗 API de Afiliados Shopee · " + ConfigShopeeApi.modo(this).name) {
            startActivity(Intent(this, ShopeeApiActivity::class.java))
        }

        cardRoi = raiz.card()
        atualizarRoiShopee()

        cardNoturno = raiz.card()
        desenharModoNoturno()

        val cardFarmacao = raiz.card()
        cardFarmacao.tituloSecao("🌱 Farmação")
        cardFarmacao.textoMuted("Busque os melhores produtos pela API Shopee ou pelas listas do modo noturno. Use o popup para ativar ou parar a qualquer momento — o que já estiver separado vai direto para você preparar na fila.")
        cardFarmacao.botaoPrimario("🌱 Ativar / Parar Farmação (Popup)") {
            abrirPopupFarmacao()
        }
        cardFarmacao.botaoSecundario("🪟 Mostrar / ocultar popup flutuante na tela") {
            if (PopupFarmacaoOverlay.estaVisivel()) {
                PopupFarmacaoOverlay.ocultar()
                aviso("Popup flutuante da Farmação ocultado.")
            } else if (PopupFarmacaoOverlay.mostrar(this)) {
                aviso("Popup flutuante da Farmação exibido na tela.")
            } else {
                aviso("Ative o Modo Trabalho ou a permissão de sobreposição para exibir o popup flutuante.")
            }
        }
        cardFarmacao.botaoSecundario("⚙️ Configurar limites e acompanhar Farmação") {
            startActivity(Intent(this, FarmacaoActivity::class.java))
        }

        // CARD 2: Publicação Automática Shopee (Boxes Nomeados + Teste Completo)
        val cardShopee = raiz.card()
        cardShopee.tituloSecao("🎬 Publicação automática na Shopee")
        statusTeste = cardShopee.textoMuted("Pronto para executar testes ou publicações com detecção por boxes.")
        cardShopee.botaoPrimario("📦 Postagem em massa · intervalos variados") {
            startActivity(Intent(this, PostagemMassaActivity::class.java))
        }
        publicacao = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }.also(cardShopee::addView)

        opcoesPublicar = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }.also(cardShopee::addView)
        val parar = android.widget.Switch(this).apply {
            text = "Preparar postagens sem clicar em Publicar"
            isChecked = Configuracoes.pararAntesPublicar(this@PainelActivity)
            setTextColor(COR_TEXTO_PADRAO)
            setOnCheckedChangeListener { _, ativo -> Configuracoes.definirPararAntesPublicar(this@PainelActivity, ativo) }
        }
        estilizarChave(parar)
        opcoesPublicar.addView(parar)
        opcoesPublicar.textoMuted("Quando ligado, a Shopee fica aberta para revisar o produto e publicar manualmente.")

        opcoesPublicar.addView(android.widget.Switch(this).apply {
            text = "Rolar Shopee Vídeo por 1 minuto após postar"
            isChecked = Configuracoes.rolarVideoAposPostar(this@PainelActivity)
            setTextColor(COR_TEXTO_PADRAO)
            setOnCheckedChangeListener { _, ativo -> Configuracoes.definirRolarVideoAposPostar(this@PainelActivity, ativo) }
            estilizarChave(this)
        })
        opcoesPublicar.textoMuted("Desligado: encerra após postar, fecha a Shopee e apaga a tela sem navegar no feed.")

        // CARD 3: Radar de Achadinhos & Mineração com IA
        val cardRadar = raiz.card()
        cardRadar.tituloSecao("🛍 Como trazer produtos")
        cardRadar.textoMuted("Escolha um dos caminhos. Todo produto entra na fila em espera até você tocar em Começar.")
        caminhoProduto(cardRadar, "🔥", "Radar de achadinhos", "A IA encontra produtos virais por nicho para você.", destaque = true) {
            startActivity(Intent(this, RadarActivity::class.java))
        }
        caminhoProduto(cardRadar, "🏪", "Lojas com Comissão Extra", "Consulte lojas por maior comissão e escolha os produtos para importar.") {
            abrirLojasComissaoExtra()
        }
        caminhoProduto(cardRadar, "🏪", "Importar loja inteira da Shopee", "Cole o link de uma loja e monte a fila com todos os produtos ranqueados para vídeo.") {
            abrirImportacaoLoja()
        }
        caminhoProduto(cardRadar, "🔗", "Colar link de um produto", "Copiou um link da Shopee? Cole aqui e pronto.") { colarLinkProduto() }
        caminhoProduto(cardRadar, "📤", "Compartilhar pela Shopee", "No anúncio, toque em Compartilhar e escolha Loopa. Acumula na fila sem sair da Shopee.") {
            val abrir = packageManager.getLaunchIntentForPackage(MacroPadraoShopee.PACOTE_SHOPEE)
            if (abrir != null) startActivity(abrir) else aviso("Instale o app da Shopee para compartilhar produtos.")
        }

        // CARD 4: Como Usar (Guia Rápido Intuitivo)
        val cardGuia = raiz.card()
        cardGuia.tituloSecao("💡 Como postar qualquer produto:")
        desenharPassos(cardGuia, listOf(
            "Abra a Shopee e escolha qualquer produto.",
            "Toque no ícone de Compartilhar do anúncio.",
            "Escolha 'Loopa' na lista.",
        ))
        cardGuia.textoMuted("Compartilhe ou cole o anúncio. Ele acumula na fila sem sair da Shopee até você tocar em Começar. Use Começar selecionadas ou Começar todas as filas para produzir um vídeo por vez.")

        // CARD 5: Conferência (Vídeos Aguardando Aprovação)
        val cardConferir = raiz.card()
        cardConferir.tituloSecao("👀 Vídeos para você conferir")
        conferir = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }.also(cardConferir::addView)

        val cardProducao = raiz.card()
        cardProducao.tituloSecao("🏪 Filas de produção por loja")
        cardProducao.textoMuted("Selecione as lojas e comece várias filas de uma vez (incluindo itens em espera, pausados da Farmação e falhados), preservando pedidos e clipes. O celular produz um vídeo por vez; vídeos concluídos seguem para conferência.")
        cardProducao.textoMuted("Quer escolher quais vídeos fazer e em que ordem? Toque em \"Escolher\" em cada produto da fila, na ordem desejada (1º, 2º, 3º…), e depois em Fazer escolhidos na ordem.")
        fazerEscolhidos = cardProducao.botaoPrimario("🎯 Fazer escolhidos na ordem (0)") {
            val ordem = itensEscolhidos.toList()
            executarLote(ordem) {
                itensEscolhidos.clear()
                atualizarEscolhidos()
            }
        }
        limparEscolhidos = cardProducao.botaoSecundario("Limpar escolha") {
            itensEscolhidos.clear()
            atualizarEscolhidos()
        }
        comecarSelecionadas = cardProducao.botaoPrimario("▶ Começar selecionadas (0)") { iniciarFilasSelecionadas() }
        recomecarSelecionadas = cardProducao.botaoSecundario("🔄 Recomeçar selecionadas (0)") { iniciarFilasSelecionadas() }
        comecarTodos = cardProducao.botaoPrimario("▶ Começar todas as filas (0)") {
            if (!exigirModoTrabalho()) return@botaoPrimario
            tarefas.launch {
                processarCompartilhamentosPendentes()
                val total = FilaLocal.comecarTodos(this@PainelActivity)
                val pendentes = withContext(Dispatchers.IO) { db.dao().paraPreparar().size }
                aviso(when {
                    total > 0 -> "$total anúncio(s) iniciados na fila. Serão produzidos um por vez."
                    pendentes > 0 -> "Fila retomada ($pendentes anúncio(s) em andamento)."
                    else -> "Nenhum anúncio pendente ou com falha nas filas."
                })
            }
        }
        filasProducao = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }.also(cardProducao::addView)

        val cardFila = raiz.card()
        cardFila.tituloSecao("📦 Fila de postagem · vídeos concluídos")
        cardFila.botaoSecundario("🧹 Limpar armazenamento (já postados e cache)") {
            abrirLimpezaArmazenamento()
        }
        cardFila.textoMuted("Confira e aprove os vídeos concluídos para agendar a postagem. Toque nos grupos para abrir ou fechar.")
        fila = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }.also(cardFila::addView)

        // CARD 7: Automações Extras (Discreto no rodapé)
        val cardExtras = raiz.card()
        cardExtras.tituloSecao("⚙️ Outros Aplicativos (Opcional)")
        cardExtras.textoMuted("A Shopee já está pronta com os 20 passos por BoxDetector. Grave macros aqui apenas para apps externos (ex: Gemini no Chrome ou TikTok).")
        cardExtras.textoMuted("Ao gravar, o app mede a pausa entre um toque e o outro e repete no mesmo compasso (mínimo de 1,2 s).")
        cardExtras.botaoSecundario("Gravar macro para outro app") { escolherApp() }
        macros = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }.also(cardExtras::addView)

        // Resumo flutuante sobre o cabeçalho: status do sistema + contadores da fila
        val cardResumo = raiz.card().apply { elevation = dp(4).toFloat() }
        (statusBadge.parent as? android.view.ViewGroup)?.removeView(statusBadge)
        (statusTexto.parent as? android.view.ViewGroup)?.removeView(statusTexto)
        cardResumo.addView(statusBadge)
        cardResumo.addView(statusTexto)
        val grade = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        cardResumo.addView(grade)
        val dicaResumo = TextView(this).apply {
            textSize = 13f
            typeface = fonteMedia
            setTextColor(COR_TEXTO_PADRAO)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(8).toFloat(); setColor(COR_SUBCARD)
            }
        }
        cardResumo.addView(dicaResumo, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(10) })

        // Motor de IA à vista na primeira tela: logos com ✓/✕; tocar troca principal ou abre a configuração
        cardMotorIa = raiz.card()
        cardMotorIa.tituloSecao("🤖 Motor de IA")
        val gradeIa = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        cardMotorIa.addView(gradeIa)
        logosIa.clear()
        val linhasIndices = listOf(listOf(0, 1, 2), listOf(3, 4, 5, 6))
        linhasIndices.forEachIndexed { idxLinha, indices ->
            val linhaIa = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                if (idxLinha > 0) setPadding(0, dp(8), 0, 0)
            }
            indices.forEach { i ->
                val nome = LogoIa.nomes[i]
                val logo = android.widget.ImageView(this)
                val selo = android.widget.ImageView(this)
                val rotulo = TextView(this).apply {
                    text = nome
                    textSize = if (indices.size >= 4) 11f else 12f
                    typeface = fonteMedia
                    gravity = Gravity.CENTER
                    maxLines = 1
                    setPadding(0, dp(5), 0, 0)
                }
                val moldura = android.widget.FrameLayout(this).apply {
                    addView(logo, android.widget.FrameLayout.LayoutParams(dp(42), dp(42), Gravity.CENTER))
                    addView(selo, android.widget.FrameLayout.LayoutParams(dp(18), dp(18), Gravity.TOP or Gravity.END))
                }
                val coluna = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER_HORIZONTAL
                    setPadding(dp(2), dp(4), dp(2), dp(4))
                    isClickable = true
                    addView(moldura, LinearLayout.LayoutParams(dp(50), dp(48)))
                    addView(rotulo)
                    setOnClickListener {
                        val slot = SlotIa.deIndice(i)
                        tarefas.launch {
                            val (salvo, principalAtual) = withContext(Dispatchers.IO) {
                                val cfg = db.dao().config()
                                (slot in ProvedoresIa.salvos(this@PainelActivity, cfg)) to
                                    ProvedoresIa.principal(this@PainelActivity, cfg)
                            }
                            if (salvo && principalAtual != slot) {
                                val ok = withContext(Dispatchers.IO) {
                                    ProvedoresIa.definirPrincipal(this@PainelActivity, db.dao(), slot)
                                }
                                if (ok) {
                                    ResumoAgenda.atualizarLogo(this@PainelActivity)
                                    atualizarMotorIa()
                                    aviso("★ ${slot.titulo} agora é a IA principal (demais seguem como fallback).")
                                    return@launch
                                }
                            }
                            startActivity(
                                Intent(this@PainelActivity, SetupWizardActivity::class.java)
                                    .putExtra("editar", true)
                                    .putExtra("rolar_para", "ia")
                                    .putExtra("slot_ia", slot.id)
                            )
                        }
                    }
                }
                linhaIa.addView(coluna, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                logo.layoutParams = android.widget.FrameLayout.LayoutParams(dp(42), dp(42), Gravity.CENTER)
                LogoIa.aplicar(this, logo, i, ::dp)
                logosIa += Triple(logo, selo, rotulo)
            }
            gradeIa.addView(linhaIa)
        }
        statusMotorIa = cardMotorIa.texto("", tamanhoSp = 13f).apply { setPadding(0, dp(10), 0, 0); gravity = Gravity.CENTER }
        cardMotorIa.isClickable = true
        cardMotorIa.background = android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(Color.parseColor("#1FEE4D2D")), cardMotorIa.background, null)
        cardMotorIa.setOnClickListener { botaoChavesIa.performClick() }
        atualizarMotorIa()

        val cardAgenda = raiz.card()
        cardAgenda.tituloSecao("📅 Agenda de postagens")
        cardAgenda.textoMuted("Veja o dia e o horário em que cada vídeo vai ser postado e mude quando quiser.")
        cardAgenda.botaoPrimario("📅 Abrir agenda") { startActivity(Intent(this, AgendaActivity::class.java)) }

        // Organiza os cartões em abas (Início · Produtos · Vídeos · Postar), na ordem do trabalho
        val abrirAba = organizarEmAbas(raiz, listOf(
            Aba("Início", R.drawable.ic_aba_inicio, "COMECE AQUI",
                "Veja se o sistema está pronto, ligue a agenda e ajuste as configurações.",
                listOf(cardMotorIa, cardHero, cardRoi, cardGuia), destaque = cardResumo),
            Aba("Produtos", R.drawable.ic_aba_produtos, "PASSO 1 · ESCOLHER PRODUTOS",
                "Encontre produtos com o Radar, cole um link ou deixe o modo noturno buscar enquanto você dorme.",
                listOf(cardFarmacao, cardRadar, cardNoturno)),
            Aba("Vídeos", R.drawable.ic_aba_videos, "PASSO 2 · PRODUZIR E CONFERIR",
                "Toque em Começar para produzir os vídeos. Assista e aprove cada um antes de ele ir para a agenda.",
                listOf(cardProducao, cardConferir, cardFila)),
            Aba("Postar", R.drawable.ic_aba_postar, "PASSO 3 · PUBLICAR NA SHOPEE",
                "Escolha a macro do seu celular e como a publicação deve terminar.",
                listOf(cardAgenda, cardShopee, cardExtras)),
        ), inicial = abaSelecionada, aoMudarAba = { abaSelecionada = it })

        // Contadores do resumo: só leem a fila; tocar leva para a aba Vídeos
        // O caminho do vídeo: Na fila › Conferir › Agendados › Publicados
        val etapas = listOf(
            Triple("⏳", "Na fila", COR_TEXTO_TITULO), Triple("👀", "Conferir", COR_SHOPEE),
            Triple("📅", "Agendados", COR_AZUL_TEXTO), Triple("✅", "Publicados", COR_EMERALD_TEXTO),
        ).mapIndexed { i, (emoji, rotulo, cor) -> etapa(grade, emoji, rotulo, cor, ultimo = i == 3) {
            // "Agendados" abre a agenda; as outras etapas levam à aba Vídeos.
            if (i == 2) startActivity(Intent(this, AgendaActivity::class.java)) else abrirAba(2)
        } }
        val contadores = etapas.map { it.numero }
        tarefas.launch {
            db.dao().fila().collectLatest { itens ->
                val e = itens.groupingBy { it.estado }.eachCount()
                fun soma(vararg est: Estado) = est.sumOf { e[it.name] ?: 0 }
                val valores = listOf(
                    soma(Estado.AGUARDANDO_INICIO, Estado.PENDENTE, Estado.PREPARANDO, Estado.AGUARDANDO_FLOW,
                        Estado.MONTANDO_FLOW, Estado.IMPORTANDO_VIDEO),
                    soma(Estado.PRONTO, Estado.CONFERIR_PUBLICACAO),
                    soma(Estado.APROVADO, Estado.AGENDADO, Estado.AGUARDA_DESBLOQUEIO, Estado.EXECUTANDO),
                    soma(Estado.PUBLICADO),
                )
                contadores.zip(valores).forEach { (tv, v) -> animarNumero(tv, v) }
                etapas.forEachIndexed { i, et -> et.destacar(i == 1 && valores[1] > 0, valores[i] > 0) }
                val (fila, conferir, agendados, publicados) = valores
                fun pl(n: Int, um: String, varios: String) = if (n == 1) "1 $um" else "$n $varios"
                dicaResumo.text = when {
                    conferir > 0 -> "👀  ${pl(conferir, "vídeo espera", "vídeos esperam")} sua revisão. Toque em Conferir."
                    fila > 0 -> "⏳  ${pl(fila, "produto está", "produtos estão")} na fila de produção."
                    agendados > 0 -> "📅  ${pl(agendados, "vídeo aprovado aguarda", "vídeos aprovados aguardam")} o horário de postar."
                    publicados > 0 -> "✅  Tudo em dia: ${pl(publicados, "vídeo publicado", "vídeos publicados")}."
                    else -> "👋  Comece pela aba Produtos: encontre ou cole o link de um produto."
                }
            }
        }

        // Garante que a macro da Shopee com 20 boxes nomeados esteja criada e ativa no banco
        tarefas.launch {
            MacroPadraoShopee.garantirMacroPadrao(this@PainelActivity)
        }

        // Filas de produção por loja e fila de postagem somente com vídeos concluídos.
        tarefas.launch {
            db.dao().fila().collectLatest { itens ->
                val iniciaveis = itens.count(FilaLocal::podeIniciarNaFila)
                val pendentesFila = itens.count { it.estado == Estado.PENDENTE.name && !it.farmacaoPausada }
                comecarTodos.isEnabled = iniciaveis > 0 || pendentesFila > 0
                comecarTodos.text = "▶ Começar todas as filas (${if (iniciaveis > 0) iniciaveis else pendentesFila})"
                filasProducao.removeAllViews()
                fila.removeAllViews()
                val fuso = ZoneId.of(db.dao().config()?.fuso ?: "America/Bahia")
                val produtos = db.dao().todosProdutos().associateBy { it.id }
                val secoes = AgrupamentoFila.agruparPainel(itens, produtos)
                secoesProducao = secoes.filter { it.filaProducao }
                filasSelecionadas.retainAll(secoesProducao.map { it.chave }.toSet())
                atualizarSelecaoFilas()
                val escolhiveis = itens.filter(FilaLocal::podeIniciarNaFila).map { it.id }.toSet()
                itensEscolhidos.retainAll(escolhiveis)
                botoesEscolha.clear()
                atualizarEscolhidos()
                if (secoesProducao.isNotEmpty()) {
                    filasProducao.botaoSecundario("Selecionar todas as filas / limpar seleção") {
                        val selecionar = filasSelecionadas.size != secoesProducao.size
                        filasSelecionadas.clear()
                        if (selecionar) filasSelecionadas.addAll(secoesProducao.map { it.chave })
                        // Atualiza os checks visíveis sem reconstruir a lista nem perder a rolagem.
                        for (i in 0 until filasProducao.childCount) {
                            val linha = filasProducao.getChildAt(i) as? LinearLayout ?: continue
                            for (j in 0 until linha.childCount) {
                                (linha.getChildAt(j) as? android.widget.CheckBox)?.isChecked = selecionar
                            }
                        }
                        atualizarSelecaoFilas()
                    }
                }
                if (secoes.none { it.filaProducao }) {
                    filasProducao.estadoVazio("🏪", "Nenhuma produção na fila", "Importe uma loja ou adicione um produto na aba Produtos.")
                }
                if (secoes.none { !it.filaProducao }) {
                    fila.estadoVazio("📦", "Nenhum vídeo concluído", "Os vídeos aparecerão aqui quando a produção terminar.")
                }
                val controlesSecao = mutableListOf<Triple<String, TextView, LinearLayout>>()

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
                    (if (secoes.any { it.filaProducao }) filasProducao else fila).addView(barraControle)
                }

                for (secao in secoes) {
                    val destino = if (secao.filaProducao) filasProducao else fila
                    val abertoInicial = gruposAbertos[secao.chave] ?: secao.abertoPorPadrao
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
                        text = secao.titulo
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
                    if (secao.filaProducao) cabecalho.addView(android.widget.CheckBox(this@PainelActivity).apply {
                        contentDescription = "Selecionar fila ${secao.titulo}"
                        buttonTintList = android.content.res.ColorStateList.valueOf(COR_SHOPEE)
                        isChecked = secao.chave in filasSelecionadas
                        setOnCheckedChangeListener { _, marcada ->
                            if (marcada) filasSelecionadas.add(secao.chave) else filasSelecionadas.remove(secao.chave)
                            atualizarSelecaoFilas()
                        }
                    })
                    cabecalho.addView(seta)
                    cabecalho.addView(tituloGrupo)
                    cabecalho.addView(contador)
                    destino.addView(cabecalho)

                    val corpoGrupo = LinearLayout(this@PainelActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(6), 0, 0, dp(6))
                        visibility = if (abertoInicial) android.view.View.VISIBLE else android.view.View.GONE
                    }
                    destino.addView(corpoGrupo)
                    controlesSecao += Triple(secao.chave, seta, corpoGrupo)

                    cabecalho.setOnClickListener {
                        val novoAberto = !(gruposAbertos[secao.chave] ?: secao.abertoPorPadrao)
                        gruposAbertos[secao.chave] = novoAberto
                        seta.text = if (novoAberto) "▼" else "▶"
                        corpoGrupo.visibility = if (novoAberto) android.view.View.VISIBLE else android.view.View.GONE
                    }

                    if (secao.filaProducao) {
                        val esperando = secao.itens.count { it.estado == Estado.AGUARDANDO_INICIO.name }
                        val falhasOuPausados = secao.itens.count {
                            it.estado != Estado.AGUARDANDO_INICIO.name && FilaLocal.podeIniciarNaFila(it)
                        }
                        val iniciaveisLoja = esperando + falhasOuPausados
                        val autorizados = secao.itens.count { it.estado == Estado.PENDENTE.name && !it.farmacaoPausada }
                        val resumoLoja = buildString {
                            append("$esperando em espera")
                            if (falhasOuPausados > 0) append(" · $falhasOuPausados falha/pausa")
                            append(" · $autorizados autorizados · ${secao.itens.size} no total")
                        }
                        corpoGrupo.textoMuted(resumoLoja)
                        corpoGrupo.botaoPrimario("▶ Começar esta fila (${if (iniciaveisLoja > 0) iniciaveisLoja else autorizados})") {
                            executarLote(secao.itens.map { it.id })
                        }.isEnabled = iniciaveisLoja > 0 || autorizados > 0
                        corpoGrupo.botaoSecundario("🔄 Recomeçar / retomar esta fila") {
                            executarLote(secao.itens.map { it.id })
                        }
                    }

                    for (item in secao.itens) {
                        val produto = produtos[item.produtoId] ?: continue
                        val sub = corpoGrupo.subcard(paddingDp = 14)
                        val horario = item.horario?.let { FORMATAR.format(Instant.ofEpochMilli(it).atZone(fuso)) }.orEmpty()
                        val (rotuloEstado, corEstado) = descreverEstado(item.estado, horario)

                        // Cabeçalho do item, como um pedido na Shopee: foto, título, status e lixeira
                        val linha = LinearLayout(this@PainelActivity).apply {
                            orientation = LinearLayout.HORIZONTAL
                            gravity = Gravity.TOP
                        }
                        linha.addView(miniatura(FotosBase.Conjunto.de(item.fotosBase).usadas, emojiDoGrupo(secao.grupo)))
                        val textos = LinearLayout(this@PainelActivity).apply {
                            orientation = LinearLayout.VERTICAL
                            setPadding(dp(12), 0, dp(4), 0)
                        }
                        textos.addView(TextView(this@PainelActivity).apply {
                            text = produto.titulo ?: produto.origem
                            textSize = 14.5f
                            typeface = fonteSemi
                            setTextColor(COR_TEXTO_TITULO)
                            maxLines = 2
                            ellipsize = android.text.TextUtils.TruncateAt.END
                        })
                        textos.addView(TextView(this@PainelActivity).apply {
                            text = "●  $rotuloEstado"
                            textSize = 12.5f
                            typeface = fonteMedia
                            setTextColor(corEstado)
                            setPadding(0, dp(4), 0, 0)
                        })
                        linha.addView(textos, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                        linha.addView(ImageButton(this@PainelActivity).apply {
                            setImageResource(R.drawable.ic_lixeira)
                            imageTintList = android.content.res.ColorStateList.valueOf(COR_SETA)
                            background = android.graphics.drawable.RippleDrawable(
                                android.content.res.ColorStateList.valueOf(Color.parseColor("#1FEE4D2D")), null,
                                android.graphics.drawable.ColorDrawable(COR_CARD))
                            layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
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
                        if (item.farmacaoPausada) {
                            sub.textoMuted("⏸ Produção pausada pela Farmação. O pedido e os clipes já obtidos foram preservados.")
                            sub.botaoPrimario("🌱 Configurar / retomar Farmação") {
                                startActivity(Intent(this@PainelActivity, FarmacaoActivity::class.java))
                            }
                            sub.botaoSecundario("Retomar este vídeo fora da Farmação") {
                                tarefas.launch {
                                    try {
                                        aviso(if (ModoFarmacao.liberarItem(this@PainelActivity, item.id)) "Vídeo liberado para continuar na fila."
                                            else "Aguarde a produção atual terminar e pause a sessão de Farmação antes de liberar este item.")
                                    } catch (e: Exception) { aviso(e.message.orEmpty()) }
                                }
                            }
                            continue
                        }
                        if (item.estado in EM_PRODUCAO) {
                            sub.addView(android.widget.ProgressBar(this@PainelActivity, null, android.R.attr.progressBarStyleHorizontal).apply {
                                isIndeterminate = true
                                indeterminateTintList = android.content.res.ColorStateList.valueOf(COR_SHOPEE)
                            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(4)).apply { topMargin = dp(10) })
                        }
                        sub.addView(rastreio(etapaDe(item.estado), item.estado == Estado.ERRO.name,
                            item.estado == Estado.DESCARTADO.name || item.estado == Estado.CANCELADO.name))
                        if (!item.detalhe.isNullOrBlank()) sub.textoMuted(item.detalhe)
                        if (item.id in escolhiveis) {
                            botoesEscolha[item.id] = sub.botaoSecundario(rotuloEscolha(item.id)) {
                                if (!itensEscolhidos.remove(item.id)) itensEscolhidos.add(item.id)
                                atualizarEscolhidos()
                            }
                        }
                        if (item.estado == Estado.AGUARDANDO_INICIO.name) {
                            sub.botaoPrimario("▶ Começar") {
                                if (!exigirModoTrabalho()) return@botaoPrimario
                                tarefas.launch {
                                    FilaLocal.preparar(this@PainelActivity, item.id)
                                    aviso("Anúncio autorizado. A produção seguirá a sequência da fila.")
                                }
                            }
                        }
                        if (item.estado == Estado.PREPARANDO.name) {
                            sub.botaoSecundario("🔄 Reiniciar preparação agora") {
                                if (!exigirModoTrabalho()) return@botaoSecundario
                                tarefas.launch {
                                    FilaLocal.avancar(this@PainelActivity, substituir = true)
                                    aviso("Preparação reiniciada agora.")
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
                            val pacoteErro = FlowRepositorio.carregar(this@PainelActivity, item.id)
                            if (pacoteErro != null) {
                                val jaTemClipe = pacoteErro.motor == "local" || FlowRepositorio.completos(this@PainelActivity, item.id)
                                sub.botaoPrimario(if (jaTemClipe) "🎬 Montar vídeo já gerado" else "🎥 Ver / retomar geração") {
                                    startActivity(Intent(this@PainelActivity, FlowActivity::class.java).putExtra("id", item.id))
                                }
                            } else {
                                sub.botao("Tentar preparar novamente") {
                                    if (!exigirModoTrabalho()) return@botao
                                    tarefas.launch {
                                        val mudado = db.dao().mudarEstado(item.id, Estado.ERRO.name, Estado.PENDENTE.name, null, System.currentTimeMillis())
                                        if (mudado == 1) FilaLocal.preparar(this@PainelActivity, item.id, substituir = true)
                                    }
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
                    conferir.estadoVazio("🎉", "Nada para conferir agora", "Quando um vídeo ficar pronto, ele aparece aqui para você assistir e aprovar.")
                }
                for (item in itens) {
                    val produto = db.dao().produto(item.produtoId) ?: continue
                    val sub = conferir.subcard(paddingDp = 14)
                    sub.background = android.graphics.drawable.GradientDrawable().apply {
                        cornerRadius = dp(10).toFloat(); setColor(COR_SHOPEE_CLARO); setStroke(dp(1), COR_BORDA_SHOPEE)
                    }
                    val linha = LinearLayout(this@PainelActivity).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        setPadding(0, 0, 0, dp(10))
                    }
                    linha.addView(miniatura(FotosBase.Conjunto.de(item.fotosBase).usadas, "🎬", 72))
                    val ponto = TextView(this@PainelActivity).apply {
                        text = "●  NOVO · ESPERANDO SUA REVISÃO"
                        textSize = 11.5f
                        typeface = fonteSemi
                        letterSpacing = 0.03f
                        setTextColor(COR_SHOPEE_PRESS)
                    }
                    ponto.animate().alpha(0.35f).setDuration(700).withEndAction { ponto.animate().alpha(1f).setDuration(700).start() }.start()
                    linha.addView(LinearLayout(this@PainelActivity).apply {
                        orientation = LinearLayout.VERTICAL
                        setPadding(dp(12), 0, 0, 0)
                        addView(ponto)
                        addView(TextView(this@PainelActivity).apply {
                            text = produto.titulo ?: produto.origem
                            textSize = 14.5f; typeface = fonteSemi; setTextColor(COR_TEXTO_TITULO)
                            maxLines = 3; ellipsize = android.text.TextUtils.TruncateAt.END
                            setPadding(0, dp(4), 0, 0)
                        })
                    }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                    sub.addView(linha)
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

    /** Uma etapa do caminho do vídeo: ícone, número e rótulo; seta para a próxima. */
    private inner class Etapa(val bloco: LinearLayout, val icone: android.widget.ImageView, val numero: TextView,
                              val rotulo: TextView, val cor: Int) {
        private var pulsando = false
        fun destacar(precisaDeVoce: Boolean, temItens: Boolean) {
            numero.setTextColor(if (temItens) cor else COR_DESABILITADO)
            rotulo.setTextColor(if (precisaDeVoce) COR_SHOPEE_PRESS else COR_TEXTO_MUTED)
            rotulo.typeface = if (precisaDeVoce) fonteSemi else fonteRegular
            bloco.background = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(Color.parseColor("#1FEE4D2D")),
                android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat()
                    setColor(if (precisaDeVoce) COR_SHOPEE_CLARO else Color.TRANSPARENT)
                    if (precisaDeVoce) setStroke(dp(1), COR_BORDA_SHOPEE)
                }, android.graphics.drawable.ColorDrawable(COR_CARD))
            if (precisaDeVoce && !pulsando) {
                pulsando = true
                pulsar()
            } else if (!precisaDeVoce) pulsando = false
        }
        private fun pulsar() {
            if (!pulsando) { icone.scaleX = 1f; icone.scaleY = 1f; return }
            icone.animate().scaleX(1.15f).scaleY(1.15f).setDuration(550).withEndAction {
                icone.animate().scaleX(1f).scaleY(1f).setDuration(550).withEndAction { pulsar() }.start()
            }.start()
        }
    }

    private fun etapa(grade: LinearLayout, emoji: String, rotulo: String, cor: Int, ultimo: Boolean, aoTocar: () -> Unit): Etapa {
        val icone = android.widget.ImageView(this).apply {
            setImageDrawable(IconeEmoji.drawable(this@PainelActivity, emoji, 30))
            importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        val numero = TextView(this).apply {
            text = "0"
            textSize = 22f
            typeface = fonteNegrito
            setTextColor(cor)
            gravity = Gravity.CENTER
            includeFontPadding = false
            setPadding(0, dp(6), 0, 0)
            tag = 0
        }
        val txt = TextView(this).apply {
            text = rotulo
            textSize = 11.5f
            setTextColor(COR_TEXTO_MUTED)
            gravity = Gravity.CENTER
            maxLines = 1
        }
        val bloco = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(0, dp(10), 0, dp(8))
            contentDescription = rotulo
            addView(icone, LinearLayout.LayoutParams(dp(30), dp(30)))
            addView(numero)
            addView(txt)
            setOnClickListener {
                animate().scaleX(0.94f).scaleY(0.94f).setDuration(80).withEndAction {
                    animate().scaleX(1f).scaleY(1f).setDuration(140).start()
                    aoTocar()
                }.start()
            }
        }
        grade.addView(bloco, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        if (!ultimo) {
            grade.addView(android.widget.ImageView(this).apply {
                setImageDrawable(getDrawable(R.drawable.ic_seta)!!.mutate().apply { setTint(COR_SETA) })
                importantForAccessibility = android.view.View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(dp(12), dp(14)))
        }
        return Etapa(bloco, icone, numero, txt, cor)
    }

    private fun colarLinkProduto() {
            val campo = EditText(this).apply { hint = "https://shopee.com.br/product/…"; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI }
            val dialogo = AlertDialog.Builder(this).setTitle("Adicionar produto por link").setView(campo)
                .setNegativeButton("Cancelar", null).setPositiveButton("Adicionar", null).create()
            dialogo.setOnShowListener {
                dialogo.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                    val link = LinkShopee.doTexto(campo.text.toString())
                    if (link == null) { campo.error = "Cole um link válido de produto da Shopee"; return@setOnClickListener }
                    if (LinkShopee.ehLinkLoja(link)) {
                        dialogo.dismiss()
                        abrirImportacaoLoja(link.toString())
                        return@setOnClickListener
                    }
                    FilaCompartilhamento.enfileirar(this, link.toString(), link.toString())
                    tarefas.launch { processarFilaCompartilhamento() }
                    dialogo.dismiss()
                }
            }
            dialogo.show()
    }

    /** Um caminho para trazer produtos: ícone grande, título, frase e seta; o principal em laranja. */
    private fun caminhoProduto(destino: LinearLayout, emoji: String, titulo: String, desc: String,
                               destaque: Boolean = false, acao: () -> Unit) {
        destino.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(14), dp(12), dp(14))
            contentDescription = titulo
            val fundo = if (destaque) android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                intArrayOf(TemaApp.atual.cabecalhoTopo, TemaApp.atual.cabecalhoBase)).apply { cornerRadius = dp(12).toFloat() }
            else android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(12).toFloat(); setColor(COR_SUBCARD); setStroke(dp(1), COR_BORDA)
            }
            background = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(Color.parseColor(if (destaque) "#33FFFFFF" else "#1FEE4D2D")), fundo, null)
            elevation = if (destaque) dp(3).toFloat() else 0f
            addView(android.widget.ImageView(this@PainelActivity).apply {
                setImageDrawable(IconeEmoji.drawable(this@PainelActivity, emoji, 46))
                if (destaque) background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = dp(14).toFloat(); setColor(Color.parseColor("#26FFFFFF"))
                }
            }, LinearLayout.LayoutParams(dp(46), dp(46)).apply { rightMargin = dp(12) })
            addView(LinearLayout(this@PainelActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(this@PainelActivity).apply {
                    text = titulo; textSize = 15.5f; typeface = fonteSemi
                    setTextColor(if (destaque) Color.WHITE else COR_TEXTO_TITULO)
                })
                addView(TextView(this@PainelActivity).apply {
                    text = desc; textSize = 12.5f; typeface = fonteRegular
                    setTextColor(if (destaque) Color.parseColor("#FFF1EC") else COR_TEXTO_MUTED)
                    setPadding(0, dp(2), 0, 0)
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(android.widget.ImageView(this@PainelActivity).apply {
                setImageDrawable(getDrawable(R.drawable.ic_seta)!!.mutate().apply {
                    setTint(if (destaque) Color.WHITE else COR_SETA)
                })
            }, LinearLayout.LayoutParams(dp(18), dp(18)).apply { leftMargin = dp(6) })
            setOnClickListener {
                animate().scaleX(0.97f).scaleY(0.97f).setDuration(80).withEndAction {
                    animate().scaleX(1f).scaleY(1f).setDuration(140).start()
                }.start()
                acao()
            }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(10) })
    }

    /** Status do item em português claro, com a cor do grupo. */
    private fun atualizarSelecaoFilas() {
        val quantidade = secoesProducao.count { it.chave in filasSelecionadas }
        comecarSelecionadas.text = "▶ Começar selecionadas ($quantidade)"
        recomecarSelecionadas.text = "🔄 Recomeçar selecionadas ($quantidade)"
        comecarSelecionadas.isEnabled = quantidade > 0 && !iniciandoLote
        recomecarSelecionadas.isEnabled = quantidade > 0 && !iniciandoLote
    }

    private fun rotuloEscolha(id: Long): String {
        val posicao = itensEscolhidos.indexOf(id)
        return if (posicao < 0) "☐ Escolher para fazer" else "✅ ${posicao + 1}º da ordem · tocar para tirar"
    }

    private fun atualizarEscolhidos() {
        for ((id, botao) in botoesEscolha) botao.text = rotuloEscolha(id)
        fazerEscolhidos.text = "🎯 Fazer escolhidos na ordem (${itensEscolhidos.size})"
        fazerEscolhidos.isEnabled = itensEscolhidos.isNotEmpty() && !iniciandoLote
        limparEscolhidos.isEnabled = itensEscolhidos.isNotEmpty()
    }

    private fun iniciarFilasSelecionadas() {
        val ids = secoesProducao.filter { it.chave in filasSelecionadas }.flatMap { it.itens }.map { it.id }
        executarLote(ids)
    }

    private fun executarLote(ids: List<Long>, aoConcluir: () -> Unit = {}) {
        if (iniciandoLote || ids.isEmpty() || !exigirModoTrabalho()) return
        iniciandoLote = true
        atualizarSelecaoFilas()
        atualizarEscolhidos()
        tarefas.launch {
            try {
                val total = FilaLocal.comecarSelecionadas(this@PainelActivity, ids)
                aoConcluir()
                val emAndamento = withContext(Dispatchers.IO) {
                    db.dao().todasPostagens().count {
                        it.id in ids && !it.farmacaoPausada && it.estado in EM_PRODUCAO
                    }
                }
                aviso(when {
                    total > 0 -> "$total produto(s) autorizados. As filas serão produzidas um vídeo por vez."
                    emAndamento > 0 -> "$emAndamento produto(s) selecionado(s) já em produção."
                    else -> "Nenhum produto elegível para começar nas filas selecionadas. Atualize a seleção."
                })
            } catch (e: Exception) { aviso("Não foi possível iniciar as filas: ${e.message}") }
            finally { iniciandoLote = false; atualizarSelecaoFilas(); atualizarEscolhidos() }
        }
    }

    private fun abrirPopupFarmacao() {
        tarefas.launch {
            val resumo = withContext(Dispatchers.IO) {
                ModoFarmacao.recuperarInterrompida(this@PainelActivity)
                ModoFarmacao.resumo(this@PainelActivity)
            }
            val ativa = ModoFarmacao.ativa(this@PainelActivity)
            val poolPendente = if (ativa) FarmacaoService.instancia?.tamanhoPoolAtual() ?: 0 else 0
            val textoPool = if (poolPendente > 0) "\n\n📋 $poolPendente candidato(s) já separado(s) na lista: ao parar, eles serão enviados para você preparar na fila." else ""
            val acaoPrincipal = if (ativa) "⏹ Parar e mandar lista pra fila" else "▶ Ativar Farmação"
            val textoOverlay = if (PopupFarmacaoOverlay.estaVisivel()) "🪟 Ocultar popup flutuante" else "🪟 Fixar popup flutuante na tela"
            AlertDialog.Builder(this@PainelActivity)
                .setTitle(if (ativa) "🌱 Farmação ATIVA" else "🌱 Farmação PARADA")
                .setMessage(resumo + textoPool)
                .setPositiveButton(acaoPrincipal) { _, _ ->
                    tarefas.launch {
                        try {
                            if (ativa) {
                                val enviados = withContext(Dispatchers.IO) {
                                    ModoFarmacao.suspender(
                                        this@PainelActivity,
                                        "PAUSADA",
                                        "Parada pelo popup. Produtos separados prontos para preparar.",
                                    )
                                }
                                FarmacaoService.instancia?.stopSelf()
                                aviso(
                                    if (enviados > 0) "Farmação parada! $enviados produto(s) separado(s) enviado(s) para preparar na fila."
                                    else "Farmação parada! Todos os produtos separados estão prontos nas filas por loja.",
                                )
                            } else {
                                val anterior = ModoFarmacao.sessao(this@PainelActivity)
                                val cfg = anterior?.config ?: ModoFarmacao.configuracao(this@PainelActivity)
                                val podeRetomar = anterior != null && anterior.estado !in setOf("CONCLUIDA", "ENCERRADA") &&
                                    cfg.limiteDeExecucao(ModoFarmacao.bateria(this@PainelActivity), anterior.acumuladoMs) == null
                                withContext(Dispatchers.IO) {
                                    ModoFarmacao.iniciar(this@PainelActivity, cfg, retomar = podeRetomar)
                                }
                                aviso(if (podeRetomar) "Farmação ativada (retomando sessão)." else "Farmação ativada!")
                            }
                        } catch (e: Exception) {
                            aviso(e.message ?: "Não foi possível alterar a Farmação.")
                        }
                    }
                }
                .setNeutralButton(textoOverlay) { _, _ ->
                    if (PopupFarmacaoOverlay.estaVisivel()) {
                        PopupFarmacaoOverlay.ocultar()
                        aviso("Popup flutuante da Farmação ocultado.")
                    } else if (PopupFarmacaoOverlay.mostrar(this@PainelActivity)) {
                        aviso("Popup flutuante da Farmação fixado na tela.")
                    } else {
                        aviso("Ative o Modo Trabalho ou a permissão de sobreposição para exibir o popup flutuante.")
                    }
                }
                .setNegativeButton("⚙️ Configurar") { _, _ ->
                    startActivity(Intent(this@PainelActivity, FarmacaoActivity::class.java))
                }
                .show()
        }
    }

    private fun descreverEstado(estado: String, horario: String): Pair<String, Int> = when (estado) {
        Estado.AGUARDANDO_INICIO.name -> "Em espera · toque em Começar" to COR_TEXTO_MUTED
        Estado.PENDENTE.name -> "Na fila de produção" to COR_AMBER_TEXTO
        Estado.PREPARANDO.name -> "Preparando roteiro e fotos…" to COR_AMBER_TEXTO
        Estado.AGUARDANDO_FLOW.name -> "Gerando o vídeo…" to COR_AMBER_TEXTO
        Estado.MONTANDO_FLOW.name -> "Montando o vídeo…" to COR_AMBER_TEXTO
        Estado.IMPORTANDO_VIDEO.name -> "Importando o vídeo…" to COR_AMBER_TEXTO
        Estado.PRONTO.name -> "Pronto para você conferir" to COR_SHOPEE_PRESS
        Estado.ERRO.name -> "Erro na produção" to COR_ERRO_TEXTO
        Estado.APROVADO.name -> "Aprovado · esperando horário" to COR_AZUL_TEXTO
        Estado.AGENDADO.name -> (if (horario.isBlank()) "Agendado" else "Agendado · $horario") to COR_AZUL_TEXTO
        Estado.AGUARDA_DESBLOQUEIO.name -> "Esperando o celular desbloquear" to COR_AMBER_TEXTO
        Estado.EXECUTANDO.name -> "Publicando agora…" to COR_SHOPEE_PRESS
        Estado.CONFERIR_PUBLICACAO.name -> "Confira se publicou na Shopee" to COR_SHOPEE_PRESS
        Estado.PUBLICADO.name -> (if (horario.isBlank()) "Publicado" else "Publicado · $horario") to COR_EMERALD_TEXTO
        Estado.DESCARTADO.name -> "Descartado" to COR_TEXTO_MUTED
        else -> estado to COR_TEXTO_MUTED
    }

    private fun emojiDoGrupo(g: GrupoFila) = when (g) {
        GrupoFila.EM_ANDAMENTO -> "🎬"; GrupoFila.ATENCAO -> "👀"; GrupoFila.EM_ESPERA -> "⏳"
        GrupoFila.AGENDADOS -> "📅"; GrupoFila.PUBLICADOS -> "✅"; GrupoFila.DESCARTADOS -> "🗑"
    }

    /** Em que ponto do caminho o vídeo está: 0 Fila · 1 Produção · 2 Conferência · 3 Agenda · 4 Publicado. */
    private fun etapaDe(estado: String) = when (estado) {
        Estado.AGUARDANDO_INICIO.name, Estado.PENDENTE.name -> 0
        Estado.PREPARANDO.name, Estado.AGUARDANDO_FLOW.name, Estado.MONTANDO_FLOW.name,
        Estado.IMPORTANDO_VIDEO.name, Estado.ERRO.name -> 1
        Estado.PRONTO.name -> 2
        Estado.APROVADO.name, Estado.AGENDADO.name, Estado.AGUARDA_DESBLOQUEIO.name,
        Estado.EXECUTANDO.name, Estado.CONFERIR_PUBLICACAO.name -> 3
        Estado.PUBLICADO.name -> 4
        else -> 0
    }

    /** Linha de rastreio do vídeo, como o rastreio de entrega da Shopee. */
    private fun rastreio(atual: Int, erro: Boolean, inativo: Boolean): android.view.View {
        val nomes = listOf("Fila", "Produção", "Conferência", "Agenda", "Publicado")
        val cinza = COR_BORDA
        val corAtiva = when { inativo -> COR_DESABILITADO; else -> COR_SHOPEE }
        val tabela = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(12), 0, dp(2))
        }
        nomes.forEachIndexed { i, nome ->
            val feito = i <= atual
            val corPonto = when {
                erro && i == atual -> COR_ERRO_TEXTO
                feito -> corAtiva
                else -> cinza
            }
            val coluna = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
            }
            val trilho = android.widget.FrameLayout(this)
            // linha que liga as etapas: metade esquerda (vinda da anterior) e metade direita (indo à próxima)
            trilho.addView(LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(android.view.View(this@PainelActivity).apply {
                    setBackgroundColor(if (feito) corAtiva else cinza)
                    visibility = if (i > 0) android.view.View.VISIBLE else android.view.View.INVISIBLE
                }, LinearLayout.LayoutParams(0, dp(2), 1f))
                addView(android.view.View(this@PainelActivity).apply {
                    setBackgroundColor(if (i + 1 <= atual) corAtiva else cinza)
                    visibility = if (i < nomes.lastIndex) android.view.View.VISIBLE else android.view.View.INVISIBLE
                }, LinearLayout.LayoutParams(0, dp(2), 1f))
            }, android.widget.FrameLayout.LayoutParams(android.widget.FrameLayout.LayoutParams.MATCH_PARENT, dp(2), Gravity.CENTER_VERTICAL))
            val tamanho = if (i == atual) 14 else 10
            trilho.addView(android.view.View(this).apply {
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(corPonto)
                    if (i == atual) setStroke(dp(3), Color.argb(70, Color.red(corPonto), Color.green(corPonto), Color.blue(corPonto)))
                }
            }, android.widget.FrameLayout.LayoutParams(dp(tamanho + if (i == atual) 6 else 0), dp(tamanho + if (i == atual) 6 else 0), Gravity.CENTER))
            coluna.addView(trilho, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(20)))
            coluna.addView(TextView(this).apply {
                text = nome
                textSize = 10f
                typeface = if (i == atual) fonteSemi else fonteRegular
                setTextColor(if (i == atual) (if (erro) COR_ERRO_TEXTO else COR_TEXTO_TITULO) else COR_TEXTO_MUTED)
                gravity = Gravity.CENTER
                maxLines = 1
            })
            tabela.addView(coluna, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }
        return tabela
    }

    /** Colorido + ✓ verde em todas as IAs salvas; ★ na principal; cinza + ✕ nas não configuradas. */
    private fun atualizarMotorIa() {
        tarefas.launch {
            val (salvos, principal) = withContext(Dispatchers.IO) {
                val cfg = db.dao().config()
                ProvedoresIa.salvos(this@PainelActivity, cfg) to ProvedoresIa.principal(this@PainelActivity, cfg)
            }
            val cinza = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(0f) })
            val emCooldown = CircuitBreakerIa.slotsEmCooldown()
            logosIa.forEachIndexed { i, (logo, selo, rotulo) ->
                val slot = SlotIa.deIndice(i)
                val temChave = slot in salvos
                val ehPrincipal = slot == principal && temChave
                val pausadoSeg = emCooldown[slot]
                logo.colorFilter = if (temChave) null else cinza
                logo.background?.colorFilter = if (temChave) null else cinza
                logo.alpha = when {
                    pausadoSeg != null -> 0.55f
                    ehPrincipal -> 1f
                    temChave -> 0.9f
                    else -> 0.45f
                }
                selo.setImageResource(if (temChave) R.drawable.ic_status_ok else R.drawable.ic_status_off)
                rotulo.text = when {
                    pausadoSeg != null -> "⏳ ${LogoIa.nomes[i]}"
                    ehPrincipal -> "★ ${LogoIa.nomes[i]}"
                    else -> LogoIa.nomes[i]
                }
                rotulo.setTextColor(when {
                    pausadoSeg != null -> COR_AMBER_TEXTO
                    ehPrincipal -> COR_EMERALD_TEXTO
                    temChave -> COR_TEXTO_TITULO
                    else -> COR_TEXTO_MUTED
                })
                rotulo.typeface = if (ehPrincipal) fonteNegrito else if (temChave) fonteSemi else fonteMedia
            }
            if (principal != null && salvos.isNotEmpty()) {
                val fallbacks = OrdemProvedoresIa.ordenar(principal, salvos).drop(1).map { it.first.titulo }
                val base = if (fallbacks.isEmpty()) {
                    "★ ${principal.titulo} principal · toque em outra IA para adicionar"
                } else {
                    "★ ${principal.titulo} principal · Fallbacks: ${fallbacks.joinToString(", ")} · toque no ícone para trocar"
                }
                val infoBreaker = CircuitBreakerIa.resumoStatus()
                statusMotorIa.text = if (infoBreaker != null) "$base\n$infoBreaker" else base
                statusMotorIa.setTextColor(if (emCooldown.isNotEmpty()) COR_AMBER_TEXTO else COR_EMERALD_TEXTO)
            } else {
                statusMotorIa.text = "Nenhuma IA conectada · toque para colocar sua chave"
                statusMotorIa.setTextColor(COR_SHOPEE_PRESS)
            }
        }
    }

    /** Conta do valor anterior até o novo, para o número "andar" na tela. */
    private fun animarNumero(tv: TextView, novo: Int) {
        val antigo = tv.tag as? Int ?: 0
        tv.tag = novo
        if (antigo == novo) { tv.text = novo.toString(); return }
        android.animation.ValueAnimator.ofInt(antigo, novo).apply {
            duration = 600
            interpolator = android.view.animation.DecelerateInterpolator(1.6f)
            addUpdateListener { tv.text = (it.animatedValue as Int).toString() }
            start()
        }
    }

    /** "Como postar" como passo a passo: círculos numerados ligados por uma linha. */
    private fun desenharPassos(destino: LinearLayout, passos: List<String>) {
        passos.forEachIndexed { i, frase ->
            val linha = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            val coluna = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
            }
            coluna.addView(TextView(this).apply {
                text = (i + 1).toString()
                textSize = 13f
                typeface = fonteSemi
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(COR_SHOPEE)
                }
            }, LinearLayout.LayoutParams(dp(26), dp(26)))
            if (i < passos.lastIndex) {
                coluna.addView(android.view.View(this).apply { setBackgroundColor(COR_BORDA_SHOPEE) },
                    LinearLayout.LayoutParams(dp(2), dp(22)))
            }
            linha.addView(coluna, LinearLayout.LayoutParams(dp(26), LinearLayout.LayoutParams.WRAP_CONTENT))
            linha.addView(TextView(this).apply {
                text = frase
                textSize = 14.5f
                setTextColor(COR_TEXTO_TITULO)
                setPadding(dp(12), dp(3), 0, 0)
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            destino.addView(linha)
        }
        destino.addView(android.view.View(this), LinearLayout.LayoutParams(1, dp(10)))
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        tarefas.launch(Dispatchers.IO) { PostagemEmMassa.garantirAgendado(this@PainelActivity) }
        if (::cardMotorIa.isInitialized) atualizarMotorIa()
        atualizarBotaoModoTrabalho()
        if (::botaoApiShopee.isInitialized) botaoApiShopee.text = "🔗 API de Afiliados Shopee · " + ConfigShopeeApi.modo(this).name
        if (::cardRoi.isInitialized) atualizarRoiShopee()
        if (::cardNoturno.isInitialized) desenharModoNoturno()
        atualizarStatusGeminiCota()
        if (::publicacao.isInitialized && macrosCadastradas.isNotEmpty()) desenharPublicacao(macrosCadastradas)
        val linkLojaPendente = intent?.getStringExtra("link_loja")
        if (!linkLojaPendente.isNullOrBlank()) {
            val buscarDireto = intent?.getBooleanExtra(PaginaBolhaShopee.EXTRA_BUSCAR_LOJA_DIRETO, false) == true
            intent?.removeExtra("link_loja")
            intent?.removeExtra(PaginaBolhaShopee.EXTRA_BUSCAR_LOJA_DIRETO)
            if (buscarDireto) buscarEExibirProdutosLoja(linkLojaPendente)
            else abrirImportacaoLoja(linkLojaPendente)
        }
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
                // Diz exatamente o que falta (antes sempre culpava a chave, mesmo já validada)
                val faltam = Permissoes.faltam(this@PainelActivity, cfg)
                statusTexto.text = when {
                    faltam.isEmpty() -> "Tudo pronto. Abra 'Configurar Chaves de IA' e toque em 'Concluir Configuração'."
                    faltam.size == 1 && faltam[0] == "chave de IA validada" -> "Toque no Motor de IA abaixo para colocar e validar sua chave."
                    else -> "Falta: " + faltam.joinToString(", ") + ". Toque em 'Configurar Chaves de IA' para concluir."
                }
            }
        }
    }

    private fun atualizarRoiShopee() {
        cardRoi.removeAllViews()
        cardRoi.visibility = if (ConfigShopeeApi.ativa(this)) android.view.View.VISIBLE else android.view.View.GONE
        if (!ConfigShopeeApi.ativa(this)) return
        cardRoi.tituloSecao("Desempenho Shopee · 30 dias")
        val resumo = cardRoi.textoMuted("Carregando comissões…")
        cardRoi.botaoSecundario("Ver produtos, motores e sincronizar") { startActivity(Intent(this, RoiShopeeActivity::class.java)) }
        tarefas.launch {
            runCatching { SincronizadorShopee.resumo(this@PainelActivity, 30) }.onSuccess {
                resumo.text = "Pendentes: " + ResumoFinanceiroShopee.dinheiro(it.pendentes) +
                    " · validadas: " + ResumoFinanceiroShopee.dinheiro(it.validadas) +
                    " · produtos que converteram: " + it.produtos.size
            }.onFailure { resumo.text = "Relatório salvo indisponível." }
        }
    }

    private fun atualizarBotaoModoTrabalho() {
        if (!::botaoModoTrabalho.isInitialized) return
        val ativo = ModoTrabalho.ativo(this)
        val corFundo = if (ativo) Color.parseColor("#C62828") else COR_EMERALD_TEXTO
        botaoModoTrabalho.text = if (ativo) "🚪 Sair do Modo Trabalho" else "💼 Modo Trabalho"
        botaoModoTrabalho.setTextColor(Color.WHITE)
        botaoModoTrabalho.background = android.graphics.drawable.GradientDrawable().apply {
            setColor(corFundo)
            cornerRadius = dp(6).toFloat()
        }
    }

    private fun abrirAcessibilidadeModoTrabalho() {
        aviso(ModoTrabalho.motivoBloqueio(this)
            ?: "Desative a acessibilidade da Loopa para sair do Modo Trabalho.")
        runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
            .onFailure { aviso("Abra Configurações → Acessibilidade manualmente.") }
    }

    private fun horaNoturna(minutos: Int) = "%02d:%02d".format(java.util.Locale.ROOT, minutos / 60, minutos % 60)

    private fun desenharModoNoturno() {
        val cfg = ModoNoturno.config(this)
        cardNoturno.removeAllViews()
        // Cartão em tons de noite: azul-escuro com texto claro
        cardNoturno.background = android.graphics.drawable.GradientDrawable(
            android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
            intArrayOf(Color.parseColor("#1B2444"), Color.parseColor("#2E3D6E"))).apply { cornerRadius = dp(10).toFloat() }
        val claro = Color.parseColor("#E8ECFF")
        val suave = Color.parseColor("#B7C0E6")

        val topo = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        topo.addView(TextView(this).apply { text = "🌙"; textSize = 26f }, LinearLayout.LayoutParams(dp(40), dp(40)))
        topo.addView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(TextView(this@PainelActivity).apply {
                text = "Modo noturno"; textSize = 17f; typeface = fonteNegrito; setTextColor(Color.WHITE)
            })
            addView(TextView(this@PainelActivity).apply {
                text = "Prepara vídeos enquanto você dorme"; textSize = 12.5f; typeface = fonteRegular; setTextColor(suave)
            })
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        cardNoturno.addView(topo)

        val ligar = android.widget.Switch(this).apply {
            text = "Buscar e preparar produtos à noite"
            isChecked = cfg.ativo
        }
        estilizarChave(ligar)
        ligar.setTextColor(Color.WHITE)
        cardNoturno.addView(ligar, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })

        // Janela de horário em destaque
        cardNoturno.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(10).toFloat(); setColor(Color.parseColor("#26FFFFFF"))
            }
            addView(TextView(this@PainelActivity).apply {
                text = "${horaNoturna(cfg.inicioMin)}  →  ${horaNoturna(cfg.fimMin)}"
                textSize = 20f; typeface = fonteNegrito; setTextColor(Color.WHITE)
            })
            addView(TextView(this@PainelActivity).apply {
                text = if (cfg.usarFarmacao) "Farmação\nlimites próprios" else "a cada 30 min\n${MetodoGeracao.nome(cfg.metodo)}"
                textSize = 12f; typeface = fonteMedia; setTextColor(claro)
                gravity = Gravity.END
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8); bottomMargin = dp(8) })

        val resumo = cardNoturno.texto("Consultando o próximo horário…", cor = claro, tamanhoSp = 13f)
        tarefas.launch { resumo.text = ModoNoturno.resumo(this@PainelActivity) }
        ligar.setOnCheckedChangeListener { _, ativo ->
            tarefas.launch {
                runCatching { ModoNoturno.salvar(this@PainelActivity, ModoNoturno.config(this@PainelActivity).copy(ativo = ativo)) }
                    .onFailure { aviso(it.message.orEmpty()) }
                desenharModoNoturno()
            }
        }

        // Detalhes recolhidos em "Como funciona"
        val detalhes = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = android.view.View.GONE }
        detalhes.texto(
            if (ConfigShopeeApi.ativa(this))
                "Catálogo oficial em background, sem abrir a Shopee. Prioriza comissão, vendas, avaliações e evita duplicados ou horários com produção em andamento. Não publica."
            else
                "Prioriza Tendências e Mais vendidos da Shopee, com vendas e avaliações observadas. Pula produtos já recebidos e horários com produção em andamento. Não publica.",
            cor = suave, tamanhoSp = 12.5f
        )
        detalhes.texto(
            if (ConfigShopeeApi.ativa(this))
                "Novas buscas param no fim da janela; o vídeo já iniciado pode concluir depois. Os geradores nos apps (Gemini/Flow) precisam da acessibilidade ativa; o vídeo local roda 100% em background."
            else
                "Novas buscas param no fim da janela; o vídeo já iniciado pode concluir depois. A busca na Shopee e os geradores nos apps precisam da acessibilidade ativa. PIN, padrão ou senha impedem o despertar automático.",
            cor = suave, tamanhoSp = 12.5f
        )
        val comoFunciona = TextView(this).apply {
            text = "Como funciona  ›"
            textSize = 13f; typeface = fonteSemi; setTextColor(Color.WHITE)
            setPadding(0, dp(6), 0, dp(6))
            setOnClickListener {
                val abrir = detalhes.visibility != android.view.View.VISIBLE
                detalhes.visibility = if (abrir) android.view.View.VISIBLE else android.view.View.GONE
                text = if (abrir) "Como funciona  ⌄" else "Como funciona  ›"
            }
        }
        cardNoturno.addView(comoFunciona)
        cardNoturno.addView(detalhes)

        cardNoturno.addView(android.widget.Button(this).apply {
            text = "🕐  Configurar horário e método noturno"
            isAllCaps = false; textSize = 14f; typeface = fonteSemi
            setTextColor(Color.WHITE); stateListAnimator = null
            minHeight = dp(48); minimumHeight = dp(48)
            background = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(Color.parseColor("#33FFFFFF")),
                android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = dp(8).toFloat(); setColor(Color.TRANSPARENT); setStroke(dp(1), Color.parseColor("#80FFFFFF"))
                }, null)
            setOnClickListener { configurarModoNoturno() }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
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
        val usarFarmacao = android.widget.CheckBox(this).apply {
            text = "Usar Farmação no modo noturno"; setTextColor(COR_TEXTO_PADRAO); isChecked = cfg.usarFarmacao
        }.also(campos::addView)
        campos.textoMuted("Desligado: busca simples a cada 30 minutos. Ligado: uma sessão de Farmação com opções próprias, encerrada pelos limites ou pelo fim da janela.")
        campos.botaoSecundario("Configurar subopções da Farmação noturna") {
            startActivity(Intent(this, FarmacaoActivity::class.java).putExtra("configurar_noturno", true))
        }
        usarFarmacao.setOnCheckedChangeListener { _, marcada ->
            cfg = cfg.copy(usarFarmacao = marcada)
            metodo.isEnabled = !marcada
        }
        metodo.isEnabled = !cfg.usarFarmacao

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
                if (resumo.downloadsTemporariosFlow > 0) add("• ${resumo.downloadsTemporariosFlow} download(s) temporários do Flow/Gemini")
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

        // Celular ativo em destaque: qual macro está valendo e como está a calibração
        val calibrados = macroAtual?.let { BoxRepositorio.quantidadeCalibrados(this, it.id) } ?: 0
        publicacao.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(if (macroAtual != null) COR_SUBCARD else COR_AMBER_FUNDO)
                setStroke(dp(1), COR_BORDA)
            }
            addView(android.widget.ImageView(this@PainelActivity).apply {
                setImageDrawable(IconeEmoji.drawable(this@PainelActivity, if (macroAtual != null) "📱" else "⚠️", 46))
            }, LinearLayout.LayoutParams(dp(46), dp(46)).apply { rightMargin = dp(12) })
            addView(LinearLayout(this@PainelActivity).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(this@PainelActivity).apply {
                    text = if (macroAtual != null) "MACRO ATIVA NESTE CELULAR" else "NENHUMA MACRO ATIVA"
                    textSize = 11f; typeface = fonteSemi; letterSpacing = 0.05f
                    setTextColor(if (macroAtual != null) COR_TEXTO_MUTED else COR_AMBER_TEXTO)
                })
                addView(TextView(this@PainelActivity).apply {
                    text = macroAtual?.nome ?: "Escolha ou adicione uma macro abaixo"
                    textSize = if (macroAtual != null) 18f else 14f
                    typeface = fonteNegrito
                    setTextColor(COR_TEXTO_TITULO)
                })
                if (macroAtual != null) addView(TextView(this@PainelActivity).apply {
                    val calibrada = calibrados > 0
                    text = when {
                        calibrada -> "✓ $calibrados boxes calibrados neste celular"
                        macroAtual.nome == MacroPadraoShopee.NOME_MACRO_PADRAO -> "Usando os boxes de referência do Redmi Note 8"
                        else -> "Ainda não calibrada: calibre e teste antes de usar"
                    }
                    textSize = 12.5f; typeface = fonteMedia
                    setTextColor(if (calibrada) COR_EMERALD_TEXTO else COR_AMBER_TEXTO)
                    setPadding(0, dp(2), 0, 0)
                })
            }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(4) })

        publicacao.botaoSecundario("📱 Escolher macro ativa") {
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
        publicacao.botaoSecundario("➕ Adicionar macro para outro celular") { adicionarMacroShopee() }
        publicacao.textoMuted("Cada macro guarda seus próprios passos e calibração. Selecione o perfil e calibre no celular em que ele será usado.")

        // Como publicar: duas opções lado a lado (toque para escolher)
        publicacao.rotuloGrupo("COMO PUBLICAR")
        val manual = Configuracoes.confirmacaoManual(this)
        val modos = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun opcaoModo(emoji: String, titulo: String, desc: String, ativo: Boolean, valorManual: Boolean) = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
            contentDescription = titulo
            background = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(Color.parseColor("#1FEE4D2D")),
                android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = dp(10).toFloat()
                    setColor(if (ativo) COR_SHOPEE_CLARO else COR_CARD)
                    setStroke(dp(if (ativo) 2 else 1), if (ativo) COR_SHOPEE else COR_BORDA)
                }, null)
            addView(LinearLayout(this@PainelActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(android.widget.ImageView(this@PainelActivity).apply {
                    setImageDrawable(IconeEmoji.drawable(this@PainelActivity, emoji, 30))
                }, LinearLayout.LayoutParams(dp(30), dp(30)))
                addView(android.view.View(this@PainelActivity), LinearLayout.LayoutParams(0, 1, 1f))
                addView(android.widget.ImageView(this@PainelActivity).apply {
                    setImageResource(R.drawable.ic_status_ok)
                    alpha = if (ativo) 1f else 0f
                }, LinearLayout.LayoutParams(dp(20), dp(20)))
            })
            addView(TextView(this@PainelActivity).apply {
                text = titulo; textSize = 14f; typeface = fonteSemi
                setTextColor(if (ativo) COR_SHOPEE_PRESS else COR_TEXTO_TITULO)
                setPadding(0, dp(8), 0, dp(2))
            })
            addView(TextView(this@PainelActivity).apply {
                text = desc; textSize = 12f; typeface = fonteRegular; setTextColor(COR_TEXTO_MUTED)
            })
            setOnClickListener {
                if (manual == valorManual) return@setOnClickListener
                Configuracoes.definirConfirmacaoManual(this@PainelActivity, valorManual)
                aviso(if (valorManual) "Você confirmará cada postagem." else "Modo 100% automático ativado.")
                desenharPublicacao(macros)
            }
        }
        modos.addView(opcaoModo("⚡", "100% automático", "A macro posta direto no perfil.", !manual, false),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f).apply { rightMargin = dp(8) })
        modos.addView(opcaoModo("✋", "Com minha confirmação", "Você confere antes de finalizar.", manual, true),
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f))
        publicacao.addView(modos, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(6) })
        if (::opcoesPublicar.isInitialized) {
            (opcoesPublicar.parent as? android.view.ViewGroup)?.removeView(opcoesPublicar)
            publicacao.addView(opcoesPublicar)
        }

        if (macroAtual != null) {
            publicacao.rotuloGrupo("TESTAR")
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

            publicacao.rotuloGrupo("AJUSTAR A MACRO")
            publicacao.botaoSecundario("✏️ Editar passos de ${macroAtual.nome}") {
                if (!exigirModoTrabalho()) return@botaoSecundario
                startActivity(Intent(this, MacroEditorActivity::class.java).putExtra("id", macroAtual.id))
            }
            publicacao.botaoSecundario("🎯 Calibrar ${macroAtual.nome} passo a passo") { iniciarCalibracao(macroAtual) }
            publicacao.botaoSecundario("↩️ Restaurar sequência e boxes desta macro") {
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

    }

    private fun abrirLojasComissaoExtra(pagina: Int = 1) {
        if (!ConfigShopeeApi.ativa(this)) {
            aviso("Ative a API de Afiliados Shopee para consultar lojas com comissão extra.")
            startActivity(Intent(this, ShopeeApiActivity::class.java))
            return
        }
        val carregando = AlertDialog.Builder(this)
            .setTitle("🏪 Lojas com Comissão Extra")
            .setMessage("Buscando lojas por maior comissão…")
            .setCancelable(false).show()
        tarefas.launch {
            try {
                val lojas = withContext(Dispatchers.IO) {
                    requireNotNull(ConfigShopeeApi.cliente(this@PainelActivity))
                        .lojas(null, page = pagina, sortType = ShopeeGraphql.SORT_LOJA_MAIOR_COMISSAO)
                }
                if (isFinishing || isDestroyed) return@launch
                val conteudo = LinearLayout(this@PainelActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(20), dp(8), dp(20), dp(8))
                }
                val elegiveis = lojas.filter { it.comissao?.let { taxa -> taxa.isFinite() && taxa > 0 } == true }
                    .sortedByDescending { it.comissao }
                var dialogo: AlertDialog? = null
                if (elegiveis.isEmpty()) conteudo.textoMuted("Nenhuma loja com comissão disponível nesta página.")
                elegiveis.forEach { loja ->
                    conteudo.texto(loja.nome, tamanhoSp = 16f)
                    conteudo.textoMuted("Comissão: ${ResumoFinanceiroShopee.percentual(loja.comissao!!)}")
                    conteudo.botaoSecundario("Importar loja") {
                        dialogo?.dismiss()
                        buscarEExibirProdutosLoja("https://shopee.com.br/shop/${loja.shopId}")
                    }
                }
                val construtor = AlertDialog.Builder(this@PainelActivity)
                    .setTitle("🏪 Lojas com Comissão Extra · $pagina")
                    .setView(android.widget.ScrollView(this@PainelActivity).apply { addView(conteudo) })
                    .setNegativeButton("Fechar", null)
                if (lojas.size >= 20) construtor.setPositiveButton("Próxima página") { _, _ -> abrirLojasComissaoExtra(pagina + 1) }
                if (pagina > 1) construtor.setNeutralButton("Anterior") { _, _ -> abrirLojasComissaoExtra(pagina - 1) }
                dialogo = construtor.show()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isFinishing && !isDestroyed) aviso(e.message ?: "Não foi possível consultar as lojas.")
            } finally {
                carregando.dismiss()
            }
        }
    }

    private fun abrirImportacaoLoja(linkInicial: String? = null) {
        val campo = EditText(this).apply {
            hint = "https://shopee.com.br/nomedaloja ou https://s.shopee.com.br/..."
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            if (!linkInicial.isNullOrBlank()) {
                setText(linkInicial)
                setSelection(text.length)
            }
        }
        val dialogo = AlertDialog.Builder(this)
            .setTitle("🏪 Importar produtos de uma loja")
            .setMessage("Cole o link da loja na Shopee (link direto, link curto s.shopee.com.br, link de um produto da loja ou ID da loja) para buscar todos os produtos ranqueados para vídeo e montar sua fila.")
            .setView(campo)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Buscar produtos", null)
            .create()
        dialogo.setOnShowListener {
            dialogo.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val entrada = campo.text.toString().trim()
                if (entrada.isBlank()) {
                    campo.error = "Cole o link ou ID da loja da Shopee"
                    return@setOnClickListener
                }
                dialogo.dismiss()
                buscarEExibirProdutosLoja(entrada)
            }
        }
        dialogo.show()
    }

    private fun buscarEExibirProdutosLoja(entrada: String) {
        val statusView = TextView(this).apply {
            text = "Conectando à Shopee…"
            setPadding(dp(20), dp(16), dp(20), dp(16))
            textSize = 14f
        }
        val carregando = AlertDialog.Builder(this)
            .setTitle("Buscando produtos da loja…")
            .setView(statusView)
            .setCancelable(false)
            .create()
        carregando.show()

        tarefas.launch {
            try {
                val (resultado, jaNaFilaChaves) = withContext(Dispatchers.IO) {
                    val res = ImportacaoLojaShopee.buscarProdutosDaLoja(this@PainelActivity, entrada) { msg ->
                        runOnUiThread {
                            if (!isFinishing && !isDestroyed) statusView.text = msg
                        }
                    }
                    val ativos = ImportacaoLojaShopee.filtrarJaNaFila(db, res.produtos)
                    res to ativos
                }
                if (carregando.isShowing) carregando.dismiss()
                if (!isFinishing && !isDestroyed) {
                    mostrarSelecaoProdutosLoja(resultado, jaNaFilaChaves)
                }
            } catch (e: Exception) {
                if (carregando.isShowing) carregando.dismiss()
                if (!isFinishing && !isDestroyed) {
                    AlertDialog.Builder(this@PainelActivity)
                        .setTitle("Não foi possível importar a loja")
                        .setMessage(e.message ?: "Erro ao buscar os produtos da loja.")
                        .setPositiveButton("OK", null)
                        .show()
                }
            }
        }
    }

    private fun mostrarSelecaoProdutosLoja(resultado: ResultadoLojaShopee, jaNaFilaChaves: Set<String>) {
        val novos = resultado.produtos.filter { ImportacaoLojaShopee.chaveProduto(it) !in jaNaFilaChaves }
        val qtdJaNaFila = resultado.produtos.size - novos.size
        if (novos.isEmpty()) {
            val detalheParcial = resultado.avisoParcial?.let { "\n\n⚠️ $it" }.orEmpty()
            AlertDialog.Builder(this)
                .setTitle("🏪 ${resultado.nomeLoja}" + if (resultado.catalogoParcial) " · catálogo parcial" else "")
                .setMessage("Todos os ${resultado.produtos.size} produto(s) encontrados desta loja já estão na sua fila.$detalheParcial")
                .setPositiveButton("Entendi", null)
                .show()
            return
        }

        val marcados = BooleanArray(novos.size) { true }
        val rotulos = novos.map { p ->
            val score = InteligenciaOfertasShopee.pontuarProduto(p).score.toInt()
            val detalhes = buildList {
                if (score > 0) add("★ $score/100")
                p.precoMin?.let { add("R$ ${"%.2f".format(java.util.Locale("pt", "BR"), it)}") }
                p.vendas?.takeIf { it > 0 }?.let { add("$it vendas") }
                p.comissaoPct?.takeIf { it > 0 }?.let { add("${"%.0f".format(it * 100)}% com.") }
            }
            val sufixo = if (detalhes.isNotEmpty()) "\n${detalhes.joinToString(" · ")}" else ""
            (p.titulo ?: p.urlCanonica ?: p.origem).take(85) + sufixo
        }.toTypedArray()

        fun executarImportacao(iniciarProducao: Boolean): Boolean {
            if (iniciarProducao && !exigirModoTrabalho()) return false
            val escolhidos = novos.indices.filter { marcados[it] }.map { novos[it] }
            if (escolhidos.isEmpty()) {
                aviso("Marque pelo menos um produto para adicionar à fila.")
                return false
            }
            tarefas.launch {
                try {
                    val resumo = withContext(Dispatchers.IO) {
                        ImportacaoLojaShopee.enfileirar(db, escolhidos, iniciarProducao = iniciarProducao)
                    }
                    if (iniciarProducao && resumo.adicionados > 0) {
                        FilaLocal.avancar(this@PainelActivity)
                    }
                    val acaoTxt = if (iniciarProducao) "à fila desta loja, com produção autorizada" else "à fila desta loja em espera (abra a loja na aba Vídeos e toque em Começar esta fila)"
                    aviso("🏪 ${resultado.nomeLoja}: ${resumo.adicionados} produto(s) adicionados $acaoTxt!")
                } catch (e: Exception) {
                    aviso("Erro ao salvar fila da loja: ${e.message}")
                }
            }
            return true
        }

        val tituloResumo = DialogoProdutosLoja.formatarTitulo(
            nomeLoja = resultado.nomeLoja,
            novos = novos.size,
            jaNaFila = qtdJaNaFila,
            catalogoParcial = resultado.catalogoParcial,
        )

        DialogoProdutosLoja.mostrar(this, tituloResumo, rotulos, marcados, resultado.avisoParcial, ::executarImportacao)
    }

    companion object {
        private val FORMATAR = DateTimeFormatter.ofPattern("dd/MM HH:mm")
        private val filaCompartilhamentoMutex = kotlinx.coroutines.sync.Mutex()
        private val EM_PRODUCAO = setOf(
            Estado.PREPARANDO.name, Estado.AGUARDANDO_FLOW.name, Estado.MONTANDO_FLOW.name,
            Estado.IMPORTANDO_VIDEO.name, Estado.EXECUTANDO.name,
        )

        /**
         * Consome todos os itens pendentes na fila de compartilhamento em segundo plano,
         * acumulando-os no banco em AGUARDANDO_INICIO sem abrir a tela do aplicativo.
         */
        suspend fun processarCompartilhamentosEmSegundoPlano(context: Context): Int = withContext(Dispatchers.IO) {
            var adicionados = 0
            while (FilaCompartilhamento.tamanho(context) > 0) {
                if (processarFilaCompartilhamentoSincrono(context) != null) adicionados++
            }
            adicionados
        }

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
            filaCompartilhamentoMutex.withLock {
                val pendente = FilaCompartilhamento.retirar(context) ?: return@withLock null
                val url = pendente.url
                val titulo = pendente.titulo

                FabricaLog.i("ShopeeShare", "Processando fila de compartilhamento: $url (${FilaCompartilhamento.tamanho(context)} restantes)")

                val origem = LinkShopee.doTexto(url)
                if (origem == null) {
                    FabricaLog.w("ShopeeShare", "URL inválida na fila, descartada: $url")
                    return@withLock null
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
}
