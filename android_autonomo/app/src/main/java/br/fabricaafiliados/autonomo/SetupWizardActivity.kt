package br.fabricaafiliados.autonomo

import android.Manifest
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
import android.accessibilityservice.AccessibilityServiceInfo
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

class SetupWizardActivity : Tela() {
    private lateinit var status: TextView
    private lateinit var provedor: Spinner
    private lateinit var modelo: EditText
    private lateinit var endpoint: EditText
    private lateinit var token: EditText
    private lateinit var consentimento: CheckBox

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val raiz = layout("Configurar a Fábrica")
        raiz.texto("A agenda é local. A chave da IA é usada apenas para chamadas ao provedor selecionado.")
        status = raiz.texto("Verificando a configuração…")
        provedor = Spinner(this).apply {
            adapter = ArrayAdapter(this@SetupWizardActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("Google Gemini", "NVIDIA NIM", "9router / OpenAI compatível"))
        }.also(raiz::addView)
        modelo = raiz.campo("Código do modelo", "gemini-3.5-flash")
        endpoint = raiz.campo("Base HTTPS para 9router / OpenAI", "")
        token = raiz.campo("Chave de API", "").apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        provedor.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: android.widget.AdapterView<*>?, v: android.view.View?, pos: Int, id: Long) {
                when (pos) {
                    0 -> { // Google Gemini
                        if (modelo.text.isBlank() || modelo.text.toString().contains('/') || modelo.text.toString().startsWith("gemini-3.8")) {
                            modelo.setText("gemini-3.5-flash")
                        }
                        endpoint.setText("")
                        endpoint.isEnabled = false
                    }
                    1 -> { // NVIDIA NIM
                        modelo.setText("meta/llama-3.2-90b-vision-instruct")
                        endpoint.setText("https://integrate.api.nvidia.com/v1")
                        endpoint.isEnabled = true
                    }
                    2 -> { // 9router / OpenAI compatível
                        if (modelo.text.isBlank() || modelo.text.toString() == "gemini-3.5-flash") {
                            modelo.setText("gpt-4o-mini")
                        }
                        if (endpoint.text.isBlank() || endpoint.text.toString() == "https://integrate.api.nvidia.com/v1") {
                            endpoint.setText("https://api.9router.com/v1")
                        }
                        endpoint.isEnabled = true
                    }
                }
            }
            override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
        }
        val validar = raiz.botao("Testar e salvar chave") { validarChave() }
        validar.isEnabled = true
        consentimento = CheckBox(this).apply {
            text = "Autorizo o serviço a ler elementos visíveis e executar os passos que eu gravar no app escolhido."
        }.also(raiz::addView)
        raiz.botao("Acessibilidade") { abrir(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        raiz.botao("Bateria") { abrir(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pacoteUri())) }
        raiz.botao("Alarmes exatos") {
            if (Build.VERSION.SDK_INT >= 31) abrir(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pacoteUri()))
        }
        raiz.botao("Notificações e mídias") { pedirPermissoes() }
        raiz.botao("Janela flutuante de gravação") { abrir(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, pacoteUri())) }
        raiz.botao("Concluir configuração") {
            tarefas.launch {
                val atual = db.dao().config() ?: ConfiguracaoApp()
                val faltam = Permissoes.faltam(this@SetupWizardActivity, atual)
                if (faltam.isNotEmpty() || !consentimento.isChecked) {
                    aviso("Complete o checklist e confirme o consentimento.")
                    atualizar()
                    return@launch
                }
                db.dao().salvarConfig(atual.copy(setupCompleto = true, consentimentoEm = System.currentTimeMillis()))
                // Primeiro resumo permanente: a partir daqui ele acompanha o operador.
                ResumoAgenda.canais(this@SetupWizardActivity)
                ResumoAgenda.agendarPeriodica(this@SetupWizardActivity)
                ResumoAgenda.atualizarLogo(this@SetupWizardActivity)
                abrirPainel()
            }
        }
        tarefas.launch {
            val atual = db.dao().config()
            if (atual != null) {
                if (atual.provedor == Provedor.GEMINI.name) {
                    provedor.setSelection(0)
                } else if (atual.endpoint.contains("nvidia", ignoreCase = true)) {
                    provedor.setSelection(1)
                } else {
                    provedor.setSelection(2)
                }
                if (atual.modelo.isNotBlank()) modelo.setText(atual.modelo)
                endpoint.setText(atual.endpoint)
                consentimento.isChecked = atual.consentimentoEm != null
                if (atual.setupCompleto && Permissoes.faltam(this@SetupWizardActivity, atual).isEmpty()
                    && !intent.getBooleanExtra("editar", false)) abrirPainel()
            }
        }
        val extraToken = intent.getStringExtra("token")
        val extraModelo = intent.getStringExtra("modelo")
        val extraEndpoint = intent.getStringExtra("endpoint")
        val extraProvedor = intent.getStringExtra("provedor")
        if (!extraToken.isNullOrBlank()) {
            token.setText(extraToken)
            if (!extraModelo.isNullOrBlank()) modelo.setText(extraModelo)
            if (!extraEndpoint.isNullOrBlank()) endpoint.setText(extraEndpoint)
            if (!extraProvedor.isNullOrBlank()) {
                if (extraProvedor.contains("NVIDIA", ignoreCase = true)) provedor.setSelection(1)
                else if (extraProvedor.contains("OPENAI", ignoreCase = true) || extraProvedor.contains("9router", ignoreCase = true)) provedor.setSelection(2)
                else provedor.setSelection(0)
            }
            if (intent.getBooleanExtra("auto_validar", false)) {
                validarChave()
            }
        }
    }

    private fun LinearLayout.campo(dica: String, valor: String) = EditText(this@SetupWizardActivity).also {
        it.hint = dica
        it.setSingleLine(true)
        it.setText(valor)
        addView(it)
    }

    private fun validarChave() {
        val pos = provedor.selectedItemPosition
        val modo = if (pos == 0) Provedor.GEMINI else Provedor.OPENAI_COMPATIVEL
        val codigo = modelo.text.toString().trim()
        val base = endpoint.text.toString().trim()
        val chave = token.text.toString().trim()
        status.text = "Testando a chave no provedor…"
        tarefas.launch {
            try {
                withContext(Dispatchers.IO) { ClienteIa(modo, codigo, base, chave).validarChave() }
                val antigo = db.dao().config() ?: ConfiguracaoApp()
                val segredos = Segredos(this@SetupWizardActivity)
                val alias = withContext(Dispatchers.IO) { segredos.salvar(chave) }
                try {
                    db.dao().salvarConfig(antigo.copy(provedor = modo.name, modelo = codigo, endpoint = base,
                        credencialAlias = alias, chaveValidadaEm = System.currentTimeMillis()))
                } catch (e: Exception) {
                    segredos.remover(alias)
                    throw e
                }
                segredos.remover(antigo.credencialAlias)
                token.text.clear()
                atualizar()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status.text = "Teste da chave falhou. ${e.message ?: "Confira as configurações do provedor."}"
            }
        }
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

    private fun abrirPainel() { startActivity(Intent(this, PainelActivity::class.java)); finish() }

    override fun onResume() { super.onResume(); atualizar() }
    override fun onRequestPermissionsResult(c: Int, p: Array<out String>, g: IntArray) {
        super.onRequestPermissionsResult(c, p, g)
        atualizar()
    }

    private fun atualizar() {
        tarefas.launch {
            val faltam = Permissoes.faltam(this@SetupWizardActivity, db.dao().config())
            status.text = if (faltam.isEmpty()) "✓ Checklist operacional. Confirme o consentimento para continuar."
                else "Pendente: " + faltam.joinToString(", ")
            status.setTextColor(if (faltam.isEmpty()) Color.rgb(21, 112, 64) else Color.rgb(157, 38, 24))
        }
    }
}

internal object Permissoes {
    fun runtime(): List<String> = if (Build.VERSION.SDK_INT >= 33)
        listOf(Manifest.permission.POST_NOTIFICATIONS, Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_IMAGES)
    else listOf(Manifest.permission.READ_EXTERNAL_STORAGE)

    fun faltam(c: android.content.Context, cfg: ConfiguracaoApp?): List<String> = buildList {
        if (cfg?.chaveValidadaEm == null || cfg.credencialAlias.isEmpty()) add("chave de IA validada")
        val componente = ComponentName(c, ShopeeAutoPosterService::class.java)
        val acess = c.getSystemService(AccessibilityManager::class.java)
            .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK).any {
                val s = it.resolveInfo.serviceInfo
                ComponentName(s.packageName, s.name) == componente
            }
        if (!acess) add("acessibilidade")
        if (!c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName)) add("bateria")
        if (Build.VERSION.SDK_INT >= 31 && !c.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()) add("alarmes exatos")
        if (!c.getSystemService(NotificationManager::class.java).areNotificationsEnabled()) add("notificações")
        if (runtime().any { c.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED }) add("mídias e notificações")
        if (!Settings.canDrawOverlays(c)) add("janela flutuante")
    }
}
