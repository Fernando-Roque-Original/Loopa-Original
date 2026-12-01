package br.fabricaafiliados.autonomo

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.text.InputType
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.security.MessageDigest
import java.time.LocalDate
import java.util.Locale

internal class FlowSemCreditosException(mensagem: String, val confirmada: Boolean = false) : IllegalStateException(mensagem)

internal data class OpcaoContaFlow(
    val indice: Int,
    val descricao: String,
    val chave: String,
    val googleOne: Boolean,
    val jaSelecionada: Boolean = false,
)

/** Lógica pura para escolher a próxima conta disponível no menu do Google Flow sem expor e-mails. */
internal object RotacaoContasFlow {
    private val REGEX_EMAIL = Regex("[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}")

    fun chave(descricao: String): String {
        val email = REGEX_EMAIL.find(descricao)?.value?.lowercase(Locale.ROOT)
        val base = email ?: descricao.lowercase(Locale.ROOT)
            .removePrefix("perfil,")
            .removePrefix("profile,")
            .removePrefix("usar ")
            .removePrefix("use ")
            .substringBefore(". conta")
            .substringBefore(" conta do google")
            .substringBefore(" google account")
            .trim()
        val digest = MessageDigest.getInstance("SHA-256").digest(base.toByteArray())
        return digest.take(8).joinToString("") { "%02x".format(it.toInt() and 255) }
    }

    fun ehTelaLogin(nos: List<CandidatoNo>): Boolean = nos.any { n ->
        n.visible && n.enabled && (
            n.contentDesc.equals("Criar com o Google Flow", true) ||
                n.contentDesc.equals("Create with Google Flow", true) ||
                n.contentDesc.contains("Menu de contas", true) ||
                n.contentDesc.contains("Account menu", true) ||
                n.contentDesc.startsWith("Continuar como ", true) ||
                n.contentDesc.startsWith("Continue as ", true)
            )
    }

    fun extrairOpcoes(nos: List<CandidatoNo>): List<OpcaoContaFlow> =
        nos.mapNotNull { n ->
            if (!n.visible || !n.enabled || !n.clickable) return@mapNotNull null
            val desc = n.contentDesc
            val ehUsar = (desc.startsWith("Usar ", true) || desc.startsWith("Use ", true)) &&
                !desc.equals("Usar avatar", true) &&
                !desc.equals("Use avatar", true) &&
                (REGEX_EMAIL.containsMatchIn(desc) ||
                    desc.contains("Conta", true) ||
                    desc.contains("Account", true) ||
                    desc.contains("Google", true))
            val ehSelecionada = (desc.contains("Conta selecionada", true) || desc.contains("Selected account", true)) &&
                REGEX_EMAIL.containsMatchIn(desc)
            if (!ehUsar && !ehSelecionada) return@mapNotNull null
            OpcaoContaFlow(
                indice = n.indice,
                descricao = desc,
                chave = chave(desc),
                googleOne = desc.contains("Google One", true),
                jaSelecionada = ehSelecionada,
            )
        }.distinctBy { it.chave }

    fun emailContaAtiva(nos: List<CandidatoNo>): String? {
        return nos.filter { it.visible }.flatMap { n ->
            REGEX_EMAIL.findAll(n.contentDesc.ifBlank { n.texto }).map { it.value.lowercase(Locale.ROOT) }.toList()
        }.distinct().singleOrNull()
    }

    fun escolherProxima(
        opcoes: List<OpcaoContaFlow>,
        esgotadas: Set<String>,
        emailAlvo: String? = null,
        permitidas: Set<String> = emptySet(),
    ): OpcaoContaFlow? {
        val disponiveis = if (permitidas.isNotEmpty()) {
            opcoes.filter { it.chave in permitidas && it.chave !in esgotadas }
        } else {
            opcoes.filter { it.chave !in esgotadas }
        }
        if (!emailAlvo.isNullOrBlank()) {
            val chaveAlvo = chave(emailAlvo)
            val exata = disponiveis.firstOrNull { it.chave == chaveAlvo }
            if (exata != null) return exata
        }
        return disponiveis.firstOrNull { it.googleOne } ?: disponiveis.firstOrNull()
    }

    fun temOutraDisponivel(
        permitidas: Set<String>,
        esgotadas: Set<String>,
        chaveAtual: String?,
    ): Boolean = if (permitidas.isEmpty()) true else permitidas.any { it != chaveAtual && it !in esgotadas }

    fun limiteTrocas(totalContasConfiguradas: Int): Int =
        maxOf(4, (totalContasConfiguradas - 1).coerceAtLeast(0))
}

/**
 * Gerencia contas do Google Flow no mesmo padrão do Gemini:
 * - Lista configurável de contas (se vazia, herda automaticamente as contas do Gemini);
 * - Rodízio proativo a cada vídeo (opcional, ligado por padrão);
 * - Registro diário de contas com créditos esgotados (somente por hash anônimo).
 */
internal object ContasFlow {
    private fun prefs(c: Context) = c.getSharedPreferences("contas_flow", Context.MODE_PRIVATE)
    private fun hoje() = LocalDate.now().toString()

    fun configuradas(c: Context): List<String> =
        prefs(c).getString("contas", "").orEmpty().lines().filter(String::isNotBlank)

    /** Contas efetivas do Flow: usa a lista própria se definida, senão reaproveita as contas do Gemini. */
    fun efetivas(c: Context): List<String> =
        configuradas(c).ifEmpty { ContasGemini.configuradas(c) }

    fun salvar(c: Context, emails: List<String>) {
        val contas = emails.map { it.trim().lowercase(Locale.ROOT) }.filter(String::isNotBlank).distinct()
        require(contas.all(ContasGemini::emailValido)) { "Informe um e-mail válido em cada campo." }
        check(prefs(c).edit().putString("contas", contas.joinToString("\n")).commit())
    }

    fun rotacionarCadaVideo(c: Context): Boolean =
        prefs(c).getBoolean("rotacionar_cada_video", true)

    fun definirRotacionarCadaVideo(c: Context, ativo: Boolean) {
        check(prefs(c).edit().putBoolean("rotacionar_cada_video", ativo).commit())
    }

    fun ultimaUsada(c: Context): String? =
        prefs(c).getString("ultima_usada", null)?.takeIf { it.isNotBlank() }

    fun registrarUso(c: Context, email: String) {
        val limpo = email.trim().lowercase(Locale.ROOT)
        if (limpo.isNotBlank()) {
            prefs(c).edit().putString("ultima_usada", limpo).apply()
        }
    }

    /** Escolhe a próxima conta em rodízio (igual ao Gemini), pulando contas marcadas sem créditos hoje. */
    fun proximaParaRodizio(c: Context, exceto: Set<String> = emptySet()): String? {
        val contas = efetivas(c)
        if (contas.isEmpty()) return null
        val esgotadasChaves = esgotadasHoje(c)
        val indisponiveis = contas.filter {
            RotacaoContasFlow.chave(it) in esgotadasChaves || it in exceto
        }.toSet()
        return RotacaoContasGemini.proxima(contas, ultimaUsada(c), indisponiveis)
    }

    fun chavesPermitidas(c: Context): Set<String> =
        efetivas(c).map(RotacaoContasFlow::chave).toSet()

    fun esgotadasHoje(c: Context): MutableSet<String> {
        val p = prefs(c)
        if (p.getString("dia", "") != hoje()) return mutableSetOf()
        return p.getStringSet("esgotadas", emptySet()).orEmpty().toMutableSet()
    }

    fun marcarEsgotadaHoje(c: Context, descricaoConta: String): String {
        val k = RotacaoContasFlow.chave(descricaoConta)
        val atual = esgotadasHoje(c)
        atual += k
        check(prefs(c).edit().putString("dia", hoje()).putStringSet("esgotadas", atual).commit())
        FabricaLog.w("ContasFlow", "Conta Flow [$k] marcada como sem créditos em ${hoje()} (${atual.size} esgotada(s) hoje).")
        return k
    }

    fun limparHoje(c: Context) {
        prefs(c).edit().remove("dia").remove("esgotadas").apply()
    }
}

/** Editor visual de contas do Google Flow, igual ao EditorContasGemini + opção de rodízio por vídeo. */
internal object EditorContasFlow {
    fun abrir(activity: Activity, aoSalvar: () -> Unit) {
        val campos = mutableListOf<EditText>()
        val linhas = mutableListOf<LinearLayout>()
        val rotulos = mutableListOf<TextView>()
        val densidade = activity.resources.displayMetrics.density
        fun dp(n: Int) = (n * densidade).toInt()
        val conteudo = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(12))
        }
        conteudo.addView(TextView(activity).apply {
            text = "Informe as contas Google conectadas no Google Flow. Se deixar vazio, o Flow usa automaticamente as contas do Gemini."
        })
        val chkRodizio = CheckBox(activity).apply {
            text = "Alternar conta do Flow a cada vídeo (igual ao Gemini)"
            isChecked = ContasFlow.rotacionarCadaVideo(activity)
            setPadding(0, dp(10), 0, dp(6))
        }
        conteudo.addView(chkRodizio)

        val esgotadas = ContasFlow.esgotadasHoje(activity).size
        if (esgotadas > 0) {
            conteudo.addView(Button(activity).apply {
                text = "♻️ Limpar bloqueio de créditos hoje ($esgotadas conta(s))"
                setOnClickListener {
                    ContasFlow.limparHoje(activity)
                    Toast.makeText(activity, "Bloqueio diário de créditos do Flow limpo.", Toast.LENGTH_SHORT).show()
                    isEnabled = false
                    text = "✓ Bloqueio diário limpo"
                }
            })
        }

        val lista = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        conteudo.addView(lista)
        fun renumerar() {
            campos.forEachIndexed { i, campo ->
                rotulos[i].text = "E-mail Flow ${i + 1}"
                campo.contentDescription = "E-mail Flow ${i + 1}"
            }
        }
        fun adicionar(email: String = "") {
            val linha = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            val rotulo = TextView(activity).apply { setPadding(0, dp(12), 0, dp(4)) }
            linha.addView(rotulo)
            val entrada = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            val campo = EditText(activity).apply {
                hint = "nome@gmail.com"
                textSize = 16f
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                setSingleLine(true)
                setText(email)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            entrada.addView(campo)
            entrada.addView(Button(activity).apply {
                text = "×"
                contentDescription = "Remover este e-mail"
                layoutParams = LinearLayout.LayoutParams(dp(44), dp(48))
                setOnClickListener {
                    val indice = campos.indexOf(campo)
                    if (indice >= 0) {
                        campos.removeAt(indice); linhas.removeAt(indice); rotulos.removeAt(indice)
                        lista.removeView(linha); renumerar()
                    }
                }
            })
            linha.addView(entrada)
            campos.add(campo); linhas.add(linha); rotulos.add(rotulo)
            lista.addView(linha); renumerar()
        }
        val contas = ContasFlow.configuradas(activity).ifEmpty { ContasGemini.configuradas(activity) }
        contas.forEach(::adicionar)
        repeat((2 - contas.size).coerceAtLeast(0)) { adicionar() }
        conteudo.addView(Button(activity).apply {
            text = "+ Adicionar e-mail"
            setOnClickListener { adicionar(); campos.last().requestFocus() }
        })
        val scroll = ScrollView(activity).apply { addView(conteudo) }
        val d = AlertDialog.Builder(activity).setTitle("Contas do Google Flow").setView(scroll)
            .setNegativeButton("Cancelar", null).setPositiveButton("Salvar", null).create()
        d.setOnShowListener {
            d.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                campos.forEach { it.error = null }
                val invalido = campos.firstOrNull { it.text.isNotBlank() && !ContasGemini.emailValido(it.text.toString()) }
                if (invalido != null) {
                    invalido.error = "Informe um e-mail válido neste campo"
                    invalido.requestFocus()
                } else {
                    runCatching {
                        ContasFlow.salvar(activity, campos.map { it.text.toString() })
                        ContasFlow.definirRotacionarCadaVideo(activity, chkRodizio.isChecked)
                    }
                        .onSuccess { aoSalvar(); d.dismiss() }
                        .onFailure { Toast.makeText(activity, it.message ?: "Não foi possível salvar as contas do Flow.", Toast.LENGTH_LONG).show() }
                }
            }
        }
        d.show()
        scroll.layoutParams = scroll.layoutParams.apply { height = (activity.resources.displayMetrics.heightPixels * .55f).toInt() }
    }
}
