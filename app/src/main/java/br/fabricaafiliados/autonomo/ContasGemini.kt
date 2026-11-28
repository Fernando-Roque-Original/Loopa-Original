package br.fabricaafiliados.autonomo

import android.content.Context
import kotlinx.coroutines.delay
import java.util.Locale

/** Cada conta é visitada uma vez por vídeo; a próxima geração continua o ciclo. */
internal object RotacaoContasGemini {
    fun proxima(contas: List<String>, ultima: String?, indisponiveis: Set<String> = emptySet()): String? {
        if (contas.isEmpty()) return null
        val inicio = (contas.indexOf(ultima) + 1) % contas.size
        return (contas.drop(inicio) + contas.take(inicio)).firstOrNull { it !in indisponiveis }
    }
}

/** Usa o seletor oficial de contas já conectadas no Android, sem clones nem senhas. */
internal object ContasGemini {
    private fun prefs(c: Context) = c.getSharedPreferences("contas_gemini", Context.MODE_PRIVATE)
    fun configuradas(c: Context): List<String> = prefs(c).getString("contas", "").orEmpty().lines().filter(String::isNotBlank)
    fun emailValido(email: String): Boolean = email.trim().matches(Regex("[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}"))
    fun salvar(c: Context, texto: String) = salvar(c, texto.split(Regex("[\\s,;]+")))
    fun salvar(c: Context, emails: List<String>) {
        val contas = emails.map { it.trim().lowercase(Locale.ROOT) }.filter(String::isNotBlank).distinct()
        require(contas.all(::emailValido)) { "Informe um e-mail válido em cada campo." }
        check(prefs(c).edit().putString("contas", contas.joinToString("\n")).commit())
    }
    fun ativa(c: Context): String = prefs(c).getString("ativa", "").orEmpty()
    fun chaveCota(c: Context): String = ativa(c).takeIf(String::isNotBlank)?.let { "geracao_video_conta_$it" } ?: "geracao_video"
    fun disponivel(c: Context, exceto: String? = null, tentadas: Set<String> = emptySet()): String? {
        val contas = configuradas(c)
        val agora = System.currentTimeMillis()
        val bloqueadas = contas.filter {
            c.getSharedPreferences("geracao_video_conta_$it", Context.MODE_PRIVATE)
                .getLong("gemini_bloqueado_ate", 0L) > agora
        }.toSet()
        val ultima = prefs(c).getString("ultima_tentativa", null) ?: ativa(c)
        return RotacaoContasGemini.proxima(contas, ultima, bloqueadas + tentadas + listOfNotNull(exceto))
    }

    private fun chaveSessao(pacote: PacoteFlow, paraImagem: Boolean = false) = "sessao_${pacote.id}_${pacote.versao}" + if (paraImagem) "_imagem" else ""
    fun vinculada(c: Context, pacote: PacoteFlow): String? = prefs(c).getString(chaveSessao(pacote), null)

    internal fun reservar(c: Context, pacote: PacoteFlow, nova: Boolean, paraImagem: Boolean = false): String? {
        if (configuradas(c).isEmpty()) return null
        val vinculada = prefs(c).getString(chaveSessao(pacote, paraImagem), null)
        val conta = vinculada ?: if (paraImagem) RotacaoContasGemini.proxima(configuradas(c), ativa(c))
            else if (nova) disponivel(c, tentadas = pacote.contasGeminiTentadas.toSet())
            else ativa(c).takeIf(String::isNotBlank)
        check(!conta.isNullOrBlank()) { "Nenhuma conta Gemini disponível. Aguarde a renovação da cota." }
        // Persiste antes da interface: falhar ao selecionar também deve avançar o ciclo.
        if (vinculada == null) check(prefs(c).edit().putString(chaveSessao(pacote, paraImagem), conta)
            .putString("ultima_tentativa", conta).commit())
        return conta
    }

    suspend fun preparar(svc: ShopeeAutoPosterService, pacote: PacoteFlow, nova: Boolean, paraImagem: Boolean = false) {
        val conta = reservar(svc, pacote, nova, paraImagem) ?: return
        selecionar(svc, conta)
        check(prefs(svc).edit().putString("ativa", conta).commit())
    }

    internal suspend fun selecionar(svc: ShopeeAutoPosterService, email: String) {
        val ui = FlowInterface(svc, GeminiAutomatico.PACOTE)
        svc.atualizarPopupTrabalho("Selecionando conta Gemini…")
        // O Google compartilha a conta com Gemini e expõe o seletor nativo, inclusive
        // nas versões em que o avatar do Gemini não aparece na acessibilidade.
        svc.abrirAplicativo(GeminiAutomatico.PACOTE)
        if (ui.todosNos().any { it.resourceId.endsWith("/og_compact_header") }) ui.voltar()
        val perfil = ui.esperar("Seletor de conta Google indisponível.", 25_000, teste = ::ehPerfil)
        if (!perfil.contentDesc.contains(email, true)) {
            ui.tocar(perfil)
            val cabecalho = ui.esperar("Menu de contas Google indisponível.", 15_000) {
                it.resourceId.endsWith("/og_compact_header") || it.resourceId.endsWith("/og_selected_account_email")
            }
            if (!cabecalho.contentDesc.contains(email, true) && !cabecalho.texto.equals(email, true)) {
                if (cabecalho.resourceId.endsWith("/og_compact_header")) ui.tocar(cabecalho)
                var alvo: CandidatoNo? = null
                repeat(12) {
                    if (alvo != null) return@repeat
                    alvo = ui.todosNos().firstOrNull { temEmail(it, email) && !it.resourceId.endsWith("/og_compact_header") }
                    if (alvo == null) {
                        val (nos, mapa) = svc.coletarCandidatosComMapa(GeminiAutomatico.PACOTE)
                        var no = nos.firstOrNull { it.resourceId.endsWith("/accounts") }?.let { mapa[it.indice] }
                        var rolou = false
                        repeat(6) {
                            val atual = no
                            if (!rolou && atual != null && atual.isScrollable) rolou = atual.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                            no = atual?.parent
                        }
                        if (!rolou) {
                            val lista = nos.firstOrNull { it.resourceId.endsWith("/accounts") && it.visible } ?: return@repeat
                            val tela = svc.tamanhoTela()
                            val x = lista.caixa.centerX.toFloat() / tela.x
                            svc.despacharGesto(x, (lista.caixa.bottom - 24f) / tela.y, x, (lista.caixa.top + 24f) / tela.y, 350)
                        }
                        delay(450)
                    }
                }
                checkNotNull(alvo) { "Conta $email não encontrada. Adicione-a ao Android e permita o acesso ao Gemini." }
                ui.tocar(requireNotNull(alvo))
                delay(1200)
            } else ui.voltar()
        }
        var confirmado = ui.esperar("O Google não confirmou a conta selecionada.", 20_000, teste = ::ehPerfil)
        if (!confirmado.contentDesc.contains(email, true)) {
            ui.tocar(confirmado)
            confirmado = ui.esperar("Não foi possível confirmar a conta selecionada. Nenhum pedido foi enviado.", 12_000) {
                (it.resourceId.endsWith("/og_compact_header_secondary_text") || it.resourceId.endsWith("/og_selected_account_email")) && it.texto.equals(email, true)
            }
            check(confirmado.texto.equals(email, true))
            ui.voltar()
        }
        svc.abrirAplicativo(GeminiAutomatico.PACOTE_ATALHO)
        ui.esperar("O Gemini não abriu após a seleção de conta.", 25_000) {
            it.editable || it.resourceId.contains("assistant_robin_")
        }
    }
    internal fun ehPerfil(n: CandidatoNo): Boolean = n.visible && n.enabled && !n.resourceId.endsWith("/og_compact_header") && (
        n.resourceId.endsWith("/googleapp_selected_account_disc") ||
        n.resourceId.endsWith("/og_apd_ring_view") || n.resourceId.endsWith("/account_switcher") ||
            n.contentDesc.startsWith("Conta conectada:", true) ||
            n.contentDesc.startsWith("Conta do Google", true) || n.contentDesc.startsWith("Google Account", true))
    private fun temEmail(n: CandidatoNo, email: String): Boolean =
        (n.texto.equals(email, true) || n.contentDesc.contains(email, true)) && !n.editable
}
