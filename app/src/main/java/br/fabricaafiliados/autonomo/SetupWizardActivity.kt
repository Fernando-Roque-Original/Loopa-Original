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
        val raiz = layout("Configuração da Fábrica", "Configuração autônoma do motor de IA e permissões do Android.")

        cardStatus = raiz.card()
        cardIa = raiz.card()
        cardPermissoes = raiz.card()
        cardAtivacao = raiz.card()

        construirCardStatus()
        construirCardIa()
        construirCardAtivacao()
        construirCardPermissoes()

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
                listOf("Google Gemini", "NVIDIA NIM", "River / OpenAI compatível (Recomendado)"))
        }
        cardIa.addView(provedor)

        modelo = cardIa.campo("Código do modelo", MODELO_PADRAO_RIVER)
        endpoint = cardIa.campo("Base HTTPS para River / OpenAI", ENDPOINT_PADRAO_RIVER)
        token = cardIa.campo("Chave de API", "").apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }

        provedor.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: android.widget.AdapterView<*>?, v: android.view.View?, pos: Int, id: Long) {
                if (carregandoConfig) return
                when (pos) {
                    0 -> { // Google Gemini
                        if (modelo.text.isBlank() || modelo.text.toString().contains('/') || modelo.text.toString().startsWith("gemini-3.8")) {
                            modelo.setText("gemini-3.1-flash-lite")
                        }
                        endpoint.setText("")
                        endpoint.isEnabled = false
                    }
                    1 -> { // NVIDIA NIM
                        modelo.setText("meta/llama-3.2-90b-vision-instruct")
                        endpoint.setText("https://integrate.api.nvidia.com/v1")
                        endpoint.isEnabled = true
                    }
                    2 -> { // River / OpenAI compatível
                        if (modelo.text.isBlank() || modelo.text.toString() == "gemini-3.1-flash-lite") {
                            modelo.setText(MODELO_PADRAO_RIVER)
                        }
                        if (endpoint.text.isBlank() || endpoint.text.toString() == "https://integrate.api.nvidia.com/v1") {
                            endpoint.setText(ENDPOINT_PADRAO_RIVER)
                        }
                        endpoint.isEnabled = true
                    }
                }
            }
            override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
        }

        cardIa.botaoPrimario("Testar e Salvar Conexão") { validarChave() }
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

        tarefas.launch {
            val atual = db.dao().config()
            carregandoConfig = true
            try {
                if (atual != null) {
                    FabricaLog.i(
                        "SetupWizard",
                        "Config carregada do banco: provedor=${atual.provedor} modelo=${atual.modelo} endpoint=${atual.endpoint} setupCompleto=${atual.setupCompleto}"
                    )
                    val posDb = when {
                        atual.provedor == Provedor.GEMINI.name -> 0
                        atual.endpoint.contains("nvidia", ignoreCase = true) -> 1
                        else -> 2
                    }
                    provedor.setSelection(posDb, false)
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
                            extraProvedor.contains("NVIDIA", ignoreCase = true) -> 1
                            extraProvedor.contains("OPENAI", ignoreCase = true) ||
                                extraProvedor.contains("RIVER", ignoreCase = true) -> 2
                            else -> 0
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

    private fun validarChave(autoConcluir: Boolean = false) {
        val pos = provedor.selectedItemPosition
        val modo = if (pos == 0) Provedor.GEMINI else Provedor.OPENAI_COMPATIVEL
        val codigo = modelo.text.toString().trim()
        val base = endpoint.text.toString().trim()
        val chave = token.text.toString().trim()
        statusTexto.text = "Testando a chave no provedor de IA…"
        statusTexto.setTextColor(COR_AZUL_TEXTO)
        FabricaLog.i("SetupWizard", "Validando chave IA: provedor=${modo.name} modelo=$codigo endpoint=$base")
        tarefas.launch {
            try {
                withContext(Dispatchers.IO) { ClienteIa(modo, codigo, base, chave).validarChave() }
                val antigo = db.dao().config() ?: ConfiguracaoApp()
                val segredos = Segredos(this@SetupWizardActivity)
                val alias = withContext(Dispatchers.IO) { segredos.salvar(chave) }
                val agora = System.currentTimeMillis()
                val novaCfg = antigo.copy(
                    provedor = modo.name,
                    modelo = codigo,
                    endpoint = base,
                    credencialAlias = alias,
                    chaveValidadaEm = agora,
                    consentimentoEm = antigo.consentimentoEm ?: if (autoConcluir) agora else null,
                )
                val completaAgora = autoConcluir && Permissoes.faltam(this@SetupWizardActivity, novaCfg).isEmpty()
                val cfgFinal = if (completaAgora) novaCfg.copy(setupCompleto = true) else novaCfg
                try {
                    db.dao().salvarConfig(cfgFinal)
                } catch (e: Exception) {
                    segredos.remover(alias)
                    throw e
                }
                if (antigo.credencialAlias != alias) segredos.remover(antigo.credencialAlias)
                token.text.clear()
                consentimento.isChecked = cfgFinal.consentimentoEm != null
                FabricaLog.i("SetupWizard", "Chave de IA validada e salva com sucesso (alias=$alias setupCompleto=${cfgFinal.setupCompleto}).")
                aviso("Chave de IA testada e gravada com segurança!")
                if (completaAgora) {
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
                statusTexto.setTextColor(Color.parseColor("#FCA5A5"))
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
