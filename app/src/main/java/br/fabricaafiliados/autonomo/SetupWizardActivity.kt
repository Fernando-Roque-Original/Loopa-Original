package br.fabricaafiliados.autonomo

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.InputType
import android.view.accessibility.AccessibilityManager
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Assistente de Configuração Inicial e Diagnóstico Operacional.
 * Interface moderna em cartões (Taste-Skill) para fácil inspeção de permissões e credenciais.
 */
class SetupWizardActivity : Tela() {
    private lateinit var cardStatus: LinearLayout
    private lateinit var cardIa: LinearLayout
    private lateinit var cardPermissoes: LinearLayout
    private lateinit var cardAtivacao: LinearLayout

    private lateinit var statusTexto: TextView
    private lateinit var provedor: Spinner
    private lateinit var modelo: EditText
    private lateinit var endpoint: EditText
    private lateinit var token: EditText
    private lateinit var consentimento: CheckBox
    private var reavaliar = false
    private var carregandoConfig = false
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val raiz = layout("Configuração da Loopa", "Configuração autônoma do motor de IA e permissões do Android.")

        cardStatus = raiz.card()
        cardIa = raiz.card()
        cardApps = raiz.card()
        cardPermissoes = raiz.card()
        cardAtivacao = raiz.card()

        construirCardStatus()
        construirCardIa()
        construirCardAtivacao()
        construirCardPermissoes()
        construirCardApps()

        // Abertura pelo PC/atalho pode pedir para já mostrar um cartão ("apps" ou "ia")
        when (intent.getStringExtra("rolar_para")) {
            "apps" -> rolarAte(cardApps)
            "ia" -> rolarAte(cardIa)
        }

        carregarDadosSalvos()
    }

    private fun construirCardStatus() {
        cardStatus.removeAllViews()
        cardStatus.tituloSecao("Status do Sistema")
        statusTexto = cardStatus.texto("Verificando permissões e motor de IA…")
    }

    private fun construirCardIa() {
        cardIa.removeAllViews()
        cardIa.tituloSecao("1. Motor de Inteligência Artificial")
        cardIa.textoMuted("A IA cria o roteiro UGC de 9 a 10s sem preço, faz triagem visual e gera legendas SEO.")

        provedor = Spinner(this).apply {
            adapter = ArrayAdapter(this@SetupWizardActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf(
                    "Google Gemini",
                    "NVIDIA NIM",
                    "River / OpenAI compatível (Recomendado)",
                    "Cerebras (Qwen 3.8 Vision)",
                    "Groq (Qwen 3.8 Vision)",
                    "Cohere (Command A Vision)",
                    "OpenRouter (Free Vision)",
                ))
        }
        cardIa.addView(provedor)
        // A escolha aparece como cartões com o logo de cada provedor; a lista acima continua
        // sendo o controle real (os cartões só mudam a seleção dela) e fica escondida.
        provedor.visibility = android.view.View.GONE

        // ① Escolha a IA
        passoIa(cardIa, 1, "Escolha a IA (pode salvar todas ao mesmo tempo)")
        construirCartoesIa(cardIa)
        resumoProvedoresIa = TextView(this).apply {
            textSize = 13f
            typeface = fonteMedia
            setTextColor(COR_TEXTO_MUTED)
            setPadding(dp(2), 0, dp(2), dp(8))
        }
        cardIa.addView(resumoProvedoresIa)
        botaoDefinirPrincipal = cardIa.botaoPrimario("★ Usar como IA principal") {
            definirSelecionadoComoPrincipal()
        }.apply {
            visibility = android.view.View.GONE
        }
        botaoRemoverChave = cardIa.botaoSecundario("🗑 Remover chave desta IA") {
            removerChaveSelecionada()
        }.apply {
            visibility = android.view.View.GONE
        }

        // ② Cole sua chave
        tituloChave = passoIa(cardIa, 2, "Cole sua chave de API")
        ajudaChave = TextView(this).apply {
            textSize = 13f
            typeface = fonteMedia
            setTextColor(COR_SHOPEE_PRESS)
            setPadding(0, 0, 0, dp(8))
            setOnClickListener {
                val url = linkChave(provedor.selectedItemPosition) ?: return@setOnClickListener
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
                    .onFailure { aviso("Não foi possível abrir o navegador.") }
            }
        }
        cardIa.addView(ajudaChave)
        token = cardIa.campo("Cole aqui sua chave", "").apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            typeface = fonteRegular // o Android troca para monoespaçada em campos de senha
            textSize = 16f
            minHeight = dp(56)
        }
        val acoesChave = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        cardIa.addView(acoesChave)
        acoesChave.botaoSecundario("📋 Colar") {
            val texto = getSystemService(android.content.ClipboardManager::class.java)
                ?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()?.trim().orEmpty()
            if (texto.isBlank()) aviso("Nada copiado ainda. Copie a chave no site da IA e toque em Colar.")
            else { token.setText(texto); token.setSelection(texto.length); mostrarResultadoIa(null, null) }
        }
        var visivel = false
        val alternar = acoesChave.botaoSecundario("👁 Mostrar") { }
        alternar.setOnClickListener {
            visivel = !visivel
            val pos = token.selectionEnd
            token.inputType = InputType.TYPE_CLASS_TEXT or
                (if (visivel) InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD else InputType.TYPE_TEXT_VARIATION_PASSWORD)
            token.typeface = fonteRegular
            token.setSelection(pos.coerceIn(0, token.text.length))
            alternar.text = if (visivel) "🙈 Ocultar" else "👁 Mostrar"
        }

        // ③ Testar e salvar
        passoIa(cardIa, 3, "Teste e salve (mantém as outras IAs)")
        resultadoIa = TextView(this).apply {
            textSize = 13.5f
            typeface = fonteMedia
            setPadding(dp(12), dp(10), dp(12), dp(10))
            visibility = android.view.View.GONE
        }

        // Ajustes avançados (já vêm preenchidos): modelo e endereço, recolhidos
        val avancado = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = android.view.View.GONE
        }
        modelo = avancado.campo("Código do modelo", MODELO_PADRAO_RIVER)
        endpoint = avancado.campo("Base HTTPS para River / OpenAI", ENDPOINT_PADRAO_RIVER)
        avancadoIa = avancado

        provedor.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: android.widget.AdapterView<*>?, v: android.view.View?, pos: Int, id: Long) {
                atualizarCartoesIa()
                if (carregandoConfig) return
                val slot = SlotIa.deIndice(pos)
                val salvo = ProvedoresIa.perfil(this@SetupWizardActivity, slot)
                modelo.setText(salvo?.modelo?.ifBlank { slot.modeloPadrao } ?: slot.modeloPadrao)
                endpoint.setText(if (slot == SlotIa.GEMINI) "" else (salvo?.endpoint?.ifBlank { slot.endpointPadrao } ?: slot.endpointPadrao))
                endpoint.isEnabled = slot != SlotIa.GEMINI
                mostrarResultadoIa(null, null)
            }
            override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
        }

        botaoTestarIa = cardIa.botaoPrimario("Testar e Salvar Conexão") { validarChave() }
        cardIa.addView(resultadoIa, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(8) })
        val abrirAvancado = cardIa.botaoSecundario("⚙️ Ajustes avançados (modelo e endereço)") { }
        abrirAvancado.setOnClickListener {
            val abrir = avancado.visibility != android.view.View.VISIBLE
            avancado.visibility = if (abrir) android.view.View.VISIBLE else android.view.View.GONE
        }
        cardIa.addView(avancado)
        atualizarCartoesIa()
    }

    private var ajudaChave: TextView? = null
    private var tituloChave: TextView? = null
    private var resumoProvedoresIa: TextView? = null
    private var botaoDefinirPrincipal: android.widget.Button? = null
    private var botaoRemoverChave: android.widget.Button? = null
    private var resultadoIa: TextView? = null
    private var botaoTestarIa: android.widget.Button? = null
    private var avancadoIa: LinearLayout? = null

    /** Rótulo numerado de cada passo da configuração da IA. */
    private fun passoIa(destino: LinearLayout, numero: Int, titulo: String): TextView {
        val rotulo = TextView(this).apply {
            text = titulo
            textSize = 15f
            typeface = fonteSemi
            setTextColor(COR_TEXTO_TITULO)
        }
        destino.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(0, dp(if (numero == 1) 6 else 14), 0, dp(8))
            addView(TextView(this@SetupWizardActivity).apply {
                text = numero.toString()
                textSize = 12f
                typeface = fonteNegrito
                setTextColor(Color.WHITE)
                gravity = android.view.Gravity.CENTER
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.OVAL
                    setColor(COR_SHOPEE)
                }
            }, LinearLayout.LayoutParams(dp(24), dp(24)).apply { rightMargin = dp(10) })
            addView(rotulo)
        })
        return rotulo
    }

    private fun linkChave(pos: Int): String? = when (pos) {
        0 -> "https://aistudio.google.com/apikey"
        1 -> "https://build.nvidia.com/settings/api-keys"
        2 -> "https://console.river.ai/"
        3 -> "https://cloud.cerebras.ai/"
        4 -> "https://console.groq.com/keys"
        5 -> "https://dashboard.cohere.com/api-keys"
        6 -> "https://openrouter.ai/keys"
        else -> "https://console.river.ai/"
    }

    /** Resultado do teste logo abaixo do botão: verde se conectou, vermelho com o motivo se falhou. */
    private fun mostrarResultadoIa(ok: Boolean?, mensagem: String?) {
        val r = resultadoIa ?: return
        if (ok == null || mensagem == null) { r.visibility = android.view.View.GONE; return }
        r.visibility = android.view.View.VISIBLE
        r.text = mensagem
        r.setTextColor(if (ok) Color.parseColor("#00704A") else COR_ERRO_TEXTO)
        r.background = android.graphics.drawable.GradientDrawable().apply {
            cornerRadius = dp(8).toFloat()
            setColor(if (ok) Color.parseColor("#E3F6EE") else COR_ERRO_FUNDO)
        }
        r.alpha = 0f
        r.translationY = -dp(6).toFloat()
        r.animate().alpha(1f).translationY(0f).setDuration(220).start()
    }

    private fun estadoTesteIa(testando: Boolean) {
        val b = botaoTestarIa ?: return
        b.isEnabled = !testando
        b.text = if (testando) "Testando a chave…" else "Testar e Salvar Conexão"
    }

    private fun construirCardPermissoes() {
        cardPermissoes.removeAllViews()
        cardPermissoes.tituloSecao("2. Permissões Operacionais do Android")
        cardPermissoes.textoMuted("O Android precisa dessas autorizações para publicar na Shopee sem intervenção do PC.")

        val cfg = runCatching { db.dao() }.getOrNull()

        // 1. Acessibilidade
        val acessOk = Permissoes.acessibilidadeAtiva(this)
        itemPermissao(
            "Acessibilidade (Shopee Auto Poster)",
            "Necessário para reproduzir a macro e tocar na tela.",
            acessOk
        ) { abrir(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }

        // 2. Bateria
        val bateriaOk = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        itemPermissao(
            "Bateria sem Restrições",
            "Impede o sistema de suspender a produção de vídeos em segundo plano.",
            bateriaOk
        ) { abrir(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pacoteUri())) }

        // 3. Alarmes exatos
        val alarmesOk = if (Build.VERSION.SDK_INT >= 31) getSystemService(AlarmManager::class.java).canScheduleExactAlarms() else true
        itemPermissao(
            "Alarmes Exatos (Agenda)",
            "Dispara a grade diária nos horários de pico.",
            alarmesOk
        ) {
            if (Build.VERSION.SDK_INT >= 31) abrir(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pacoteUri()))
        }

        // 4. Notificações e Mídias
        val runtimeOk = Permissoes.runtime().all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
        val notifOk = getSystemService(NotificationManager::class.java).areNotificationsEnabled()
        itemPermissao(
            "Notificações e Gravação de Vídeo",
            "Permite salvar o vídeo final na pasta Movies e mostrar resumo na tela de bloqueio.",
            runtimeOk && notifOk
        ) { pedirPermissoes() }

        // 5. Janela flutuante (Overlay)
        val overlayOk = Settings.canDrawOverlays(this)
        itemPermissao(
            "Janela Flutuante (Gravação)",
            "Usado para exibir os controles de gravação sobre outros apps.",
            overlayOk
        ) { abrir(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pacoteUri())) }

        if (ehXiaomi()) cardAvisoMiui()
    }

    /** Xiaomi/Redmi/POCO (MIUI/HyperOS) matam o app e derrubam a acessibilidade mesmo com tudo autorizado. */
    private fun ehXiaomi() = Build.MANUFACTURER.lowercase() in setOf("xiaomi", "redmi", "poco")

    private fun cardAvisoMiui() {
        val sc = cardPermissoes.subcard()
        sc.texto("⚠️ Celular Xiaomi / Redmi / POCO", cor = COR_AMBER_TEXTO, tamanhoSp = 14f)
        sc.textoMuted(
            "O MIUI fecha a Loopa sozinho e desliga a acessibilidade, principalmente depois de atualizar o app. " +
                "Faça uma vez:\n" +
                "1. Ligue a Inicialização automática da Loopa.\n" +
                "2. Em Economia de bateria, escolha Sem restrições.\n" +
                "3. Nos apps recentes, segure a Loopa e toque no cadeado 🔒.\n" +
                "4. Não arraste a Loopa para fora dos recentes.\n" +
                "Se a acessibilidade aparecer como pendente após atualizar, desligue e ligue de novo."
        )
        sc.botaoSecundario("🚀 Abrir Inicialização automática") {
            val autostart = Intent().setComponent(ComponentName("com.miui.securitycenter",
                "com.miui.permcenter.autostart.AutoStartManagementActivity"))
            try { startActivity(autostart) } catch (_: Exception) {
                abrir(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pacoteUri()))
            }
        }
        sc.botaoSecundario("🔋 Abrir configurações do app") {
            abrir(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pacoteUri()))
        }
    }

    private fun itemPermissao(titulo: String, desc: String, ok: Boolean, acao: () -> Unit) {
        val sc = cardPermissoes.subcard()
        sc.texto(titulo, cor = COR_TEXTO_TITULO, tamanhoSp = 14f)
        sc.textoMuted(desc)

        val linhaAcao = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(4), 0, 0)
        }
        val (txtBadge, txtCor, bgCor) = if (ok) {
            Triple("✓ AUTORIZADO", COR_EMERALD_TEXTO, COR_EMERALD_FUNDO)
        } else {
            Triple("PENDENTE", COR_AMBER_TEXTO, COR_AMBER_FUNDO)
        }
        linhaAcao.badge(txtBadge, corTexto = txtCor, corFundo = bgCor)

        if (!ok) {
            linhaAcao.botaoSecundario("Configurar") { acao() }
        }
        sc.addView(linhaAcao)
    }

    private lateinit var cardApps: LinearLayout

    /** Apps que o Loopa usa no celular: mostra se já estão instalados ou leva direto à Play Store. */
    private fun construirCardApps() {
        cardApps.removeAllViews()
        cardApps.tituloSecao("📲 Apps no celular")
        cardApps.textoMuted("O Loopa usa estes apps para gerar e publicar os vídeos. Instale os que faltam e entre com sua conta neles.")
        val apps = listOf(
            listOf("Shopee", "Obrigatório: é onde os vídeos são publicados.", "com.shopee.br", "🛍"),
            listOf("Google", "O Gemini roda dentro do app Google.", "com.google.android.googlequicksearchbox", "🔎"),
            listOf("Gemini", "Para gerar vídeos pelo método Gemini.", "com.google.android.apps.bard", "✨"),
            listOf("Google Flow", "Para gerar vídeos pelo método Flow.", FlowRepositorio.PACOTE_GOOGLE, "🎬"),
        )
        apps.forEachIndexed { i, (nome, uso, pacote, emoji) ->
            val instalado = runCatching { packageManager.getPackageInfo(pacote, 0) }.isSuccess
            val icone = android.widget.ImageView(this).apply {
                val real = if (instalado) runCatching { packageManager.getApplicationIcon(pacote) }.getOrNull() else null
                setImageDrawable(real ?: IconeEmoji.drawable(this@SetupWizardActivity, emoji, 44))
                if (!instalado) alpha = 0.55f
            }
            val textos = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                addView(TextView(this@SetupWizardActivity).apply {
                    text = nome; textSize = 15f; typeface = fonteSemi; setTextColor(COR_TEXTO_TITULO)
                })
                addView(TextView(this@SetupWizardActivity).apply {
                    text = uso; textSize = 12.5f; typeface = fonteRegular; setTextColor(COR_TEXTO_MUTED)
                })
            }
            val acao: android.view.View = if (instalado) TextView(this).apply {
                text = "✓ Instalado"
                textSize = 12.5f
                typeface = fonteSemi
                setTextColor(Color.parseColor("#00704A"))
                setPadding(dp(10), dp(6), dp(10), dp(6))
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = dp(14).toFloat(); setColor(Color.parseColor("#E3F6EE"))
                }
            } else android.widget.Button(this).apply {
                text = "Instalar"
                isAllCaps = false
                textSize = 13.5f
                typeface = fonteSemi
                setTextColor(Color.WHITE)
                stateListAnimator = null
                minWidth = 0; minimumWidth = 0
                minHeight = dp(40); minimumHeight = dp(40)
                setPadding(dp(18), 0, dp(18), 0)
                background = android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(Color.parseColor("#40000000")),
                    android.graphics.drawable.GradientDrawable().apply { cornerRadius = dp(20).toFloat(); setColor(COR_SHOPEE) }, null)
                setOnClickListener { abrirPlayStore(pacote) }
            }
            val linha = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                setPadding(0, dp(10), 0, dp(10))
                addView(icone, LinearLayout.LayoutParams(dp(44), dp(44)).apply { rightMargin = dp(12) })
                addView(textos, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(8) })
                addView(acao)
                if (!instalado) setOnClickListener { abrirPlayStore(pacote) }
            }
            cardApps.addView(linha)
            if (i < apps.lastIndex) cardApps.addView(android.view.View(this).apply { setBackgroundColor(COR_DIVISOR) },
                LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1)))
        }
    }

    private fun rolarAte(cartao: LinearLayout) {
        cartao.postDelayed({
            val raiz = cartao.parent as? android.view.View ?: return@postDelayed
            val scroll = generateSequence(raiz.parent) { it.parent }.filterIsInstance<android.widget.ScrollView>().firstOrNull()
            scroll?.smoothScrollTo(0, raiz.top + cartao.top - dp(12))
        }, 300)
    }

    private fun abrirPlayStore(pacote: String) {
        val loja = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$pacote")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(loja) }.onFailure {
            runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$pacote"))) }
                .onFailure { aviso("Não foi possível abrir a Play Store.") }
        }
    }

    private fun construirCardAtivacao() {
        cardAtivacao.removeAllViews()
        cardAtivacao.tituloSecao("3. Ativação do Sistema")

        consentimento = CheckBox(this).apply {
            text = "Autorizo o serviço a ler elementos visíveis e executar os passos da macro para postagem automática."
            setTextColor(COR_TEXTO_PADRAO)
        }
        cardAtivacao.addView(consentimento)

        cardAtivacao.botaoPrimario("Concluir Configuração e Entrar no Painel") {
            tarefas.launch {
                val atual = db.dao().config() ?: ConfiguracaoApp()
                val faltam = Permissoes.faltam(this@SetupWizardActivity, atual)
                if (faltam.isNotEmpty() || !consentimento.isChecked) {
                    aviso("Complete os itens pendentes e confirme o consentimento.")
                    atualizar()
                    return@launch
                }
                db.dao().salvarConfig(atual.copy(setupCompleto = true, consentimentoEm = System.currentTimeMillis()))
                ResumoAgenda.canais(this@SetupWizardActivity)
                ResumoAgenda.agendarPeriodica(this@SetupWizardActivity)
                ResumoAgenda.atualizarLogo(this@SetupWizardActivity)
                abrirPainel()
            }
        }
    }

    private fun carregarDadosSalvos() {
        val extraToken = intent.getStringExtra("token") ?: intent.getStringExtra("extraToken")
        val extraModelo = intent.getStringExtra("modelo") ?: intent.getStringExtra("extraModelo")
        val extraEndpoint = intent.getStringExtra("endpoint") ?: intent.getStringExtra("extraEndpoint")
        val extraProvedor = intent.getStringExtra("provedor") ?: intent.getStringExtra("extraProvedor")
        val autoValidar = intent.getBooleanExtra("auto_validar", false)

        val extraSlot = SlotIa.deId(intent.getStringExtra("slot_ia"))
        tarefas.launch {
            val atual = db.dao().config()
            withContext(Dispatchers.IO) { ProvedoresIa.sincronizarLegado(this@SetupWizardActivity, atual) }
            carregandoConfig = true
            try {
                if (extraSlot != null) {
                    val salvo = ProvedoresIa.perfil(this@SetupWizardActivity, extraSlot, atual)
                    provedor.setSelection(extraSlot.indiceCartao, false)
                    modelo.setText(salvo?.modelo?.ifBlank { extraSlot.modeloPadrao } ?: extraSlot.modeloPadrao)
                    endpoint.setText(if (extraSlot == SlotIa.GEMINI) "" else (salvo?.endpoint?.ifBlank { extraSlot.endpointPadrao } ?: extraSlot.endpointPadrao))
                    endpoint.isEnabled = extraSlot != SlotIa.GEMINI
                    atualizarCartoesIa()
                    consentimento.isChecked = atual?.consentimentoEm != null
                } else if (atual != null) {
                    FabricaLog.i(
                        "SetupWizard",
                        "Config carregada do banco: provedor=${atual.provedor} modelo=${atual.modelo} endpoint=${atual.endpoint} setupCompleto=${atual.setupCompleto}"
                    )
                    val posDb = SlotIa.deConfig(atual.provedor, atual.endpoint).indiceCartao
                    provedor.setSelection(posDb, false)
                    atualizarCartoesIa()
                    if (atual.modelo.isNotBlank()) modelo.setText(atual.modelo)
                    endpoint.setText(atual.endpoint)
                    endpoint.isEnabled = posDb != 0
                    consentimento.isChecked = atual.consentimentoEm != null
                } else {
                    provedor.setSelection(2, false)
                    modelo.setText(MODELO_PADRAO_RIVER)
                    endpoint.setText(ENDPOINT_PADRAO_RIVER)
                    endpoint.isEnabled = true
                }

                if (!extraToken.isNullOrBlank()) {
                    token.setText(extraToken)
                    if (!extraModelo.isNullOrBlank()) modelo.setText(extraModelo)
                    if (!extraEndpoint.isNullOrBlank()) endpoint.setText(extraEndpoint)
                    if (!extraProvedor.isNullOrBlank()) {
                        val posExtra = when {
                            extraProvedor.contains("NVIDIA", ignoreCase = true) -> SlotIa.NVIDIA.indiceCartao
                            extraProvedor.contains("CEREBRAS", ignoreCase = true) -> SlotIa.CEREBRAS.indiceCartao
                            extraProvedor.contains("GROQ", ignoreCase = true) -> SlotIa.GROQ.indiceCartao
                            extraProvedor.contains("COHERE", ignoreCase = true) -> SlotIa.COHERE.indiceCartao
                            extraProvedor.contains("OPENROUTER", ignoreCase = true) -> SlotIa.OPENROUTER.indiceCartao
                            extraProvedor.contains("OPENAI", ignoreCase = true) ||
                                extraProvedor.contains("RIVER", ignoreCase = true) -> SlotIa.RIVER.indiceCartao
                            else -> SlotIa.GEMINI.indiceCartao
                        }
                        provedor.setSelection(posExtra, false)
                        endpoint.isEnabled = posExtra != 0
                    }
                }
            } finally {
                // Libera o listener no próximo ciclo do Looper, depois do Spinner despachar o evento inicial
                handler.post { carregandoConfig = false }
            }

            val deveAbrirPainel = atual != null &&
                atual.setupCompleto &&
                Permissoes.faltam(this@SetupWizardActivity, atual).isEmpty() &&
                !intent.getBooleanExtra("editar", false) &&
                extraToken.isNullOrBlank()

            if (deveAbrirPainel) {
                abrirPainel()
                return@launch
            }

            atualizar()
            if (!extraToken.isNullOrBlank() && autoValidar) {
                validarChave(autoConcluir = true)
            }
        }
    }

    /** Cartão de provedor: logo, nome, selo ✓/✕. */
    private class CartaoIa(val cartao: android.widget.FrameLayout, val circulo: android.widget.ImageView,
                           val nome: TextView, val detalhe: TextView, val selo: android.widget.ImageView, val cor: Int)
    private val cartoesIa = mutableListOf<CartaoIa>()

    private fun construirCartoesIa(destino: LinearLayout) {
        val cores = listOf(
            Color.parseColor("#8E75B2"), // Gemini
            Color.parseColor("#76B900"), // NVIDIA
            Color.parseColor("#254F9F"), // River
            Color.parseColor("#F15A29"), // Cerebras
            Color.parseColor("#E14B28"), // Groq
            Color.parseColor("#39594D"), // Cohere
            Color.parseColor("#6467F2"), // OpenRouter
        )
        cartoesIa.clear()
        val linhasIndices = listOf(listOf(0, 1, 2), listOf(3, 4, 5, 6))
        linhasIndices.forEachIndexed { idxLinha, indices ->
            val linha = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, dp(if (idxLinha == 0) 4 else 0), 0, dp(if (idxLinha == 0) 8 else 12))
            }
            indices.forEachIndexed { posNaLinha, i ->
                val nomeTxt = LogoIa.nomes[i]
                val cor = cores[i]
                val circulo = android.widget.ImageView(this).also { LogoIa.aplicar(this, it, i, ::dp) }
                val compacto = indices.size >= 4
                val nome = TextView(this).apply {
                    text = nomeTxt
                    textSize = if (compacto) 12f else 14f
                    typeface = fonteSemi
                    setTextColor(COR_TEXTO_TITULO)
                    gravity = android.view.Gravity.CENTER
                    maxLines = 1
                    setPadding(0, dp(6), 0, 0)
                }
                val detalhe = TextView(this).apply {
                    textSize = if (compacto) 10.5f else 11.5f
                    typeface = fonteMedia
                    gravity = android.view.Gravity.CENTER
                    maxLines = 1
                }
                val ladoLogo = dp(if (compacto) 42 else 50)
                val corpo = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = android.view.Gravity.CENTER_HORIZONTAL
                    setPadding(dp(4), dp(12), dp(4), dp(10))
                    addView(circulo, LinearLayout.LayoutParams(ladoLogo, ladoLogo))
                    addView(nome)
                    addView(detalhe)
                }
                val selo = android.widget.ImageView(this)
                val cartao = android.widget.FrameLayout(this).apply {
                    contentDescription = "Provedor $nomeTxt"
                    addView(corpo, android.widget.FrameLayout.LayoutParams(
                        android.widget.FrameLayout.LayoutParams.MATCH_PARENT, android.widget.FrameLayout.LayoutParams.WRAP_CONTENT))
                    addView(selo, android.widget.FrameLayout.LayoutParams(dp(18), dp(18), android.view.Gravity.TOP or android.view.Gravity.END).apply {
                        topMargin = dp(6); rightMargin = dp(6)
                    })
                    setOnClickListener {
                        animate().scaleX(0.95f).scaleY(0.95f).setDuration(80).withEndAction {
                            animate().scaleX(1f).scaleY(1f).setDuration(140).start()
                        }.start()
                        provedor.setSelection(i)
                        provedor.onItemSelectedListener?.onItemSelected(provedor, null, i, i.toLong())
                        token.postDelayed({
                            token.requestFocus()
                            val scroll = generateSequence(token.parent) { it.parent }
                                .filterIsInstance<android.widget.ScrollView>().firstOrNull()
                            val alvo = IntArray(2).also { token.getLocationInWindow(it) }[1]
                            scroll?.smoothScrollBy(0, alvo - dp(260))
                        }, 120)
                    }
                }
                linha.addView(cartao, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    if (posNaLinha < indices.lastIndex) rightMargin = dp(6)
                })
                cartoesIa += CartaoIa(cartao, circulo, nome, detalhe, selo, cor)
            }
            destino.addView(linha)
        }
    }

    /** Colorido + ✓ verde em todas as IAs configuradas; ★ na principal; borda laranja na selecionada. */
    private fun atualizarCartoesIa() {
        if (cartoesIa.isEmpty()) return
        val escolhido = provedor.selectedItemPosition
        val slotEscolhido = SlotIa.deIndice(escolhido)
        tituloChave?.text = "Cole ou atualize a chave do ${slotEscolhido.titulo}"
        ajudaChave?.text = when (escolhido) {
            0 -> "Onde pego minha chave? Abrir o Google AI Studio  ›"
            1 -> "Onde pego minha chave? Abrir o painel da NVIDIA  ›"
            2 -> "Onde pego minha chave? Abrir o console do River  ›"
            3 -> "Onde pego minha chave? Abrir o painel da Cerebras  ›"
            4 -> "Onde pego minha chave? Abrir o console da Groq  ›"
            5 -> "Onde pego minha chave? Abrir o painel da Cohere  ›"
            6 -> "Onde pego minha chave? Abrir o OpenRouter  ›"
            else -> "Onde pego minha chave? Abrir o console do River  ›"
        }
        ajudaChave?.setTextColor(if (linkChave(escolhido) != null) COR_SHOPEE_PRESS else COR_TEXTO_MUTED)
        tarefas.launch {
            val (salvos, principal) = withContext(Dispatchers.IO) {
                val cfg = db.dao().config()
                ProvedoresIa.salvos(this@SetupWizardActivity, cfg) to ProvedoresIa.principal(this@SetupWizardActivity, cfg)
            }
            val cinza = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(0f) })
            cartoesIa.forEachIndexed { i, c ->
                val slot = SlotIa.deIndice(i)
                val temChave = slot in salvos
                val ehPrincipal = slot == principal && temChave
                val marcado = i == escolhido
                c.circulo.background.colorFilter = if (temChave || marcado) null else cinza
                c.circulo.colorFilter = if (temChave || marcado) null else cinza
                c.circulo.alpha = if (temChave || marcado) 1f else 0.7f
                c.nome.setTextColor(if (temChave || marcado) COR_TEXTO_TITULO else COR_TEXTO_MUTED)
                c.selo.setImageResource(if (temChave) R.drawable.ic_status_ok else R.drawable.ic_status_off)
                c.detalhe.text = when {
                    ehPrincipal -> "★ Principal"
                    temChave -> "Salva ✓"
                    marcado -> "Falta chave"
                    else -> "Toque"
                }
                c.detalhe.setTextColor(when {
                    ehPrincipal -> Color.parseColor("#00875A")
                    temChave -> COR_AZUL_TEXTO
                    marcado -> COR_SHOPEE_PRESS
                    else -> COR_TEXTO_MUTED
                })
                c.cartao.background = android.graphics.drawable.RippleDrawable(
                    android.content.res.ColorStateList.valueOf(Color.parseColor("#1FEE4D2D")),
                    android.graphics.drawable.GradientDrawable().apply {
                        cornerRadius = dp(12).toFloat()
                        setColor(if (marcado) COR_SHOPEE_CLARO else COR_CARD)
                        setStroke(dp(if (marcado) 2 else 1), if (marcado) COR_SHOPEE else COR_BORDA)
                    }, null)
            }
            val totalSalvos = salvos.size
            resumoProvedoresIa?.text = if (totalSalvos == 0) {
                "Nenhuma chave salva ainda. Você pode cadastrar vários provedores juntos."
            } else {
                val baseResumo = ProvedoresIa.resumo(this@SetupWizardActivity)
                "$baseResumo ($totalSalvos/${SlotIa.entries.size} salvas)"
            }
            val escolhidoSalvo = slotEscolhido in salvos
            val escolhidoEhPrincipal = slotEscolhido == principal && escolhidoSalvo
            botaoDefinirPrincipal?.apply {
                text = "★ Usar ${slotEscolhido.titulo} como IA principal"
                visibility = if (escolhidoSalvo && !escolhidoEhPrincipal) android.view.View.VISIBLE else android.view.View.GONE
            }
            botaoRemoverChave?.apply {
                text = "🗑 Remover chave de ${slotEscolhido.titulo}"
                visibility = if (escolhidoSalvo) android.view.View.VISIBLE else android.view.View.GONE
            }
            botaoTestarIa?.text = if (escolhidoSalvo) {
                "Atualizar e Testar Chave de ${slotEscolhido.titulo}"
            } else {
                "Testar e Salvar ${slotEscolhido.titulo}"
            }
        }
    }

    private fun definirSelecionadoComoPrincipal() {
        val slot = SlotIa.deIndice(provedor.selectedItemPosition)
        tarefas.launch {
            val ok = withContext(Dispatchers.IO) {
                ProvedoresIa.definirPrincipal(this@SetupWizardActivity, db.dao(), slot)
            }
            if (ok) {
                ResumoAgenda.atualizarLogo(this@SetupWizardActivity)
                atualizarCartoesIa()
                atualizar()
                mostrarResultadoIa(true, "★  ${slot.titulo} agora é a IA principal! As outras chaves seguem ativas como fallback.")
                aviso("${slot.titulo} definida como IA principal.")
            } else {
                mostrarResultadoIa(false, "✕  Não foi possível ativar ${slot.titulo}. Salve a chave novamente.")
            }
        }
    }

    private fun removerChaveSelecionada() {
        val slot = SlotIa.deIndice(provedor.selectedItemPosition)
        android.app.AlertDialog.Builder(this)
            .setTitle("Remover chave de ${slot.titulo}?")
            .setMessage("As chaves das outras IAs serão mantidas.")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Remover") { _, _ ->
                tarefas.launch {
                    withContext(Dispatchers.IO) {
                        ProvedoresIa.removerSlot(this@SetupWizardActivity, db.dao(), slot)
                    }
                    ResumoAgenda.atualizarLogo(this@SetupWizardActivity)
                    atualizarCartoesIa()
                    atualizar()
                    mostrarResultadoIa(null, null)
                    aviso("Chave de ${slot.titulo} removida.")
                }
            }.show()
    }

    private fun validarChave(autoConcluir: Boolean = false) {
        val pos = provedor.selectedItemPosition
        val slot = SlotIa.deIndice(pos)
        val modo = slot.provedor
        val codigo = modelo.text.toString().trim().ifBlank { slot.modeloPadrao }
        val base = if (slot == SlotIa.GEMINI) "" else endpoint.text.toString().trim().ifBlank { slot.endpointPadrao }
        val chave = token.text.toString().trim()
        statusTexto.text = "Testando a chave em ${slot.titulo}…"
        statusTexto.setTextColor(COR_AZUL_TEXTO)
        if (chave.isBlank()) {
            mostrarResultadoIa(false, "✕  Cole a chave no passo 2 antes de testar.")
            return
        }
        estadoTesteIa(true)
        mostrarResultadoIa(null, null)
        FabricaLog.i("SetupWizard", "Validando chave IA: slot=${slot.id} provedor=${modo.name} modelo=$codigo endpoint=$base")
        tarefas.launch {
            try {
                withContext(Dispatchers.IO) { ClienteIa(modo, codigo, base, chave).validarChave() }
                val agora = System.currentTimeMillis()
                val (cfgFinal, virouPrincipal) = withContext(Dispatchers.IO) {
                    val dao = db.dao()
                    val antigo = dao.config()
                    val principalAntes = ProvedoresIa.principal(this@SetupWizardActivity, antigo)
                    val tornarPrincipal = principalAntes == null || principalAntes == slot
                    ProvedoresIa.salvarSlot(
                        c = this@SetupWizardActivity,
                        slot = slot,
                        modelo = codigo,
                        endpoint = base,
                        token = chave,
                        definirPrincipal = tornarPrincipal,
                        agora = agora,
                        cfgAtual = antigo,
                    )
                    val cfgEspelhada = ProvedoresIa.espelharPrincipalNoBanco(
                        c = this@SetupWizardActivity,
                        dao = dao,
                        registrarConsentimento = autoConcluir,
                        agora = agora,
                    )
                    val completaAgora = autoConcluir && Permissoes.faltam(this@SetupWizardActivity, cfgEspelhada).isEmpty()
                    val finalCfg = if (completaAgora) {
                        cfgEspelhada.copy(setupCompleto = true).also { dao.salvarConfig(it) }
                    } else cfgEspelhada
                    finalCfg to (ProvedoresIa.principal(this@SetupWizardActivity, finalCfg) == slot)
                }
                token.text.clear()
                consentimento.isChecked = cfgFinal.consentimentoEm != null
                FabricaLog.i("SetupWizard", "Chave ${slot.titulo} validada e salva (principal=${ProvedoresIa.principal(this@SetupWizardActivity, cfgFinal)?.id} setupCompleto=${cfgFinal.setupCompleto}).")
                ResumoAgenda.atualizarLogo(this@SetupWizardActivity)
                atualizarCartoesIa()
                estadoTesteIa(false)
                val msgOk = if (virouPrincipal) {
                    "✓  ${slot.titulo} conectada e definida como IA principal (outras chaves mantidas como fallback)."
                } else {
                    "✓  ${slot.titulo} conectada e salva como fallback! Toque em '★ Usar ${slot.titulo} como IA principal' se quiser torná-la principal."
                }
                mostrarResultadoIa(true, msgOk)
                aviso("Chave de ${slot.titulo} testada e salva sem apagar as demais!")
                if (autoConcluir && cfgFinal.setupCompleto) {
                    ResumoAgenda.canais(this@SetupWizardActivity)
                    ResumoAgenda.agendarPeriodica(this@SetupWizardActivity)
                    ResumoAgenda.atualizarLogo(this@SetupWizardActivity)
                    abrirPainel()
                } else {
                    atualizar()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                FabricaLog.e("SetupWizard", "Falha ao validar chave de IA: ${e.message}", e)
                statusTexto.text = "Falha no teste da chave: ${e.message ?: "Verifique o token e tente novamente."}"
                statusTexto.setTextColor(COR_ERRO_TEXTO)
                estadoTesteIa(false)
                mostrarResultadoIa(false, "✕  Não funcionou: ${e.message ?: "confira se a chave foi copiada inteira."}")
            }
        }
    }

    private companion object {
        const val MODELO_PADRAO_RIVER = "deepseek-ai/DeepSeek-V4.1-Flash"
        const val ENDPOINT_PADRAO_RIVER = "https://api.river.ai/v1"
    }

    private fun pedirPermissoes() {
        val pendentes = Permissoes.runtime().filter { checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }
        if (pendentes.isNotEmpty()) requestPermissions(pendentes.toTypedArray(), 1)
        else abrir(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
    }

    private fun pacoteUri(): Uri = Uri.parse("package:$packageName")

    private fun abrir(i: Intent) {
        try { startActivity(i) } catch (_: android.content.ActivityNotFoundException) {
            aviso("Abra esta permissão nas configurações do Android.")
        }
    }

    private fun abrirPainel() {
        startActivity(Intent(this, PainelActivity::class.java))
        finish()
    }

    override fun onResume() {
        super.onResume()
        if (::cardApps.isInitialized) construirCardApps()
        atualizar()
        // O servico de acessibilidade pode conectar alguns segundos depois de a
        // tela abrir. Sem reavaliar, o checklist fica mostrando "falta
        // acessibilidade" mesmo com o servico ja ativo.
        //
        // O ticker anterior era recriado a cada onResume e cada instancia
        // reagendava a si mesma enquanto `reavaliar` fosse true: abrir a tela
        // varias vezes (ou voltar de uma permissao) empilhava varios tickers
        // rodando juntos, e cada um chamava atualizar() a cada 1,5s. Agora
        // existe um unico Runnable guardado no campo, sempre removido antes.
        reavaliar = true
        handler.removeCallbacks(tique)
        handler.postDelayed(tique, 1_500)
    }

    private val tique = object : Runnable {
        override fun run() {
            if (!reavaliar) return
            atualizar()
            handler.postDelayed(this, 1_500)
        }
    }

    override fun onPause() {
        reavaliar = false
        handler.removeCallbacks(tique)
        super.onPause()
    }

    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, g: IntArray) {
        super.onRequestPermissionsResult(c, p, g)
        atualizar()
    }

    private fun atualizar() {
        tarefas.launch {
            construirCardPermissoes()
            val faltam = Permissoes.faltam(this@SetupWizardActivity, db.dao().config())
            if (faltam.isEmpty()) {
                statusTexto.text = "✓ Checklist 100% completo! Todas as permissões e IA estão ativas."
                statusTexto.setTextColor(COR_EMERALD_TEXTO)
            } else {
                statusTexto.text = "Atenção: faltam itens para operar 100% autônomo: " + faltam.joinToString(", ")
                statusTexto.setTextColor(COR_AMBER_TEXTO)
            }
        }
    }
}

internal object Permissoes {
    fun runtime(): List<String> = if (Build.VERSION.SDK_INT >= 33)
        listOf(Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_IMAGES)
    else listOf(Manifest.permission.READ_EXTERNAL_STORAGE)

    fun faltam(c: android.content.Context, cfg: ConfiguracaoApp?): List<String> = buildList {
        if (cfg?.chaveValidadaEm == null || cfg.credencialAlias.isEmpty()) add("chave de IA validada")
        if (!acessibilidadeAtiva(c)) add("acessibilidade")
        if (!c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)) add("bateria")
        if (Build.VERSION.SDK_INT >= 31 && !c.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()) add("alarmes exatos")
        if (!c.getSystemService(NotificationManager::class.java).areNotificationsEnabled()) add("notificações")
        if (runtime().any { c.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }) add("mídias e notificações")
        if (!Settings.canDrawOverlays(c)) add("janela flutuante")
    }

    /**
     * O servico esta pronto para uso?
     *
     * A lista de servicos habilitados nao basta: o Android tira o servico dela
     * em algumas situacoes (reinstalacao, economia de bateria) e mantem a
     * conexao viva mesmo assim. Nesse estado a automacao funciona, mas a lista
     * diz o contrario e o app ficava preso dizendo que faltava acessibilidade.
     *
     * A instancia viva e a prova mais confiavel: ela so existe entre
     * onServiceConnected e onDestroy, ou seja, exatamente quando da para tocar
     * na tela. A lista continua sendo consultada como segundo criterio.
     */
    internal fun acessibilidadeAtiva(c: android.content.Context): Boolean {
        if (ShopeeAutoPosterService.instancia != null) return true
        val componente = ComponentName(c, ShopeeAutoPosterService::class.java)
        // O sistema guarda o nome do servico na forma curta (".ShopeeAutoPosterService")
        // quando ele e declarado assim no manifesto, e a comparacao direta com o
        // ComponentName montado pela classe nunca casa. Por isso comparamos as duas
        // formas: a completa e a curta, que e o que o Android devolve aqui.
        val curto = componente.shortClassName
        val completo = componente.className
        return c.getSystemService(AccessibilityManager::class.java)
            .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).any {
                val s = it.resolveInfo.serviceInfo
                val nome = s.name.orEmpty()
                val pacote = s.packageName.orEmpty()
                pacote == componente.packageName && (nome == completo || nome == curto ||
                    nome.endsWith(curto) || ComponentName(pacote, nome) == componente)
            }
    }
}
