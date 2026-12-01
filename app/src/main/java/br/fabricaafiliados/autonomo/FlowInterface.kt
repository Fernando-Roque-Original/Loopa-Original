package br.fabricaafiliados.autonomo

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Path
import android.graphics.Point
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.math.abs

/**
 * Regras puras para localizar arquivos reais no DocumentsUI / seletor do Android,
 * ignorando estritamente a caixa de pesquisa (EditText) e linhas de histórico de busca (`🕒 ... ✕`).
 */
internal object SeletorArquivoFlow {
    private val REGEX_ALBUM_FLOW = Regex("""^(FAB-FLOW-\d+)-""", RegexOption.IGNORE_CASE)
    private val IDS_BUSCA_OU_HISTORICO = listOf(
        "search_src_text",
        "search_plate",
        "search_bar",
        "searchbar",
        "search_history",
        "history",
        "suggestion",
        "search_close_btn",
        "clear",
        "chip",
    )

    fun extrairNomeAlbumFlow(nomeArquivo: String): String? =
        REGEX_ALBUM_FLOW.find(nomeArquivo.trim())?.groupValues?.getOrNull(1)

    fun ehNoDeBuscaOuHistorico(n: CandidatoNo, todos: List<CandidatoNo>): Boolean {
        if (n.editable) return true
        if (n.className.endsWith("EditText") || n.className.endsWith("AutoCompleteTextView")) return true
        val idLower = n.resourceId.lowercase()
        if (IDS_BUSCA_OU_HISTORICO.any { idLower.contains(it) }) return true
        if (idLower == "android:id/text1") return true
        val temBotaoRemoverNaMesmaLinha = todos.any { outro ->
            outro.indice != n.indice &&
                outro.visible &&
                abs(outro.caixa.centerY - n.caixa.centerY) <= 48 &&
                outro.caixa.left >= n.caixa.right - 24 &&
                (
                    outro.resourceId.contains("remove", true) ||
                        outro.resourceId.contains("delete", true) ||
                        outro.resourceId.contains("clear", true) ||
                        outro.resourceId.endsWith(":id/icon2", true) ||
                        outro.contentDesc.contains("remover", true) ||
                        outro.contentDesc.contains("excluir", true) ||
                        outro.contentDesc.contains("limpar", true) ||
                        outro.contentDesc.contains("delete", true) ||
                        outro.contentDesc.contains("remove", true) ||
                        outro.contentDesc.contains("clear", true)
                    )
        }
        return temBotaoRemoverNaMesmaLinha
    }

    fun correspondeNomeArquivo(n: CandidatoNo, nomeArquivo: String): Boolean {
        val nomeBase = nomeArquivo.substringBeforeLast('.')
        val ext = nomeArquivo.substringAfterLast('.', "")
        if (n.texto.equals(nomeArquivo, true) ||
            n.contentDesc.equals(nomeArquivo, true) ||
            n.contentDesc.startsWith("$nomeArquivo,", true)
        ) {
            return true
        }
        if (nomeBase.length < 16) return false
        val batePrefixo = n.texto.startsWith(nomeBase, true) || n.contentDesc.startsWith(nomeBase, true)
        if (!batePrefixo) return false
        if (ext.isNotBlank() && (n.texto.endsWith(".$ext", true) || n.contentDesc.contains(".$ext", true))) {
            return true
        }
        val idLower = n.resourceId.lowercase()
        return idLower.endsWith(":id/title") ||
            idLower.endsWith(":id/item_root") ||
            idLower.endsWith(":id/nameplate") ||
            n.contentDesc.contains("KB", true) ||
            n.contentDesc.contains("MB", true) ||
            n.contentDesc.contains("Imagem", true) ||
            n.contentDesc.contains("Image", true)
    }

    fun encontrarArquivoNoPicker(todos: List<CandidatoNo>, nomeArquivo: String): CandidatoNo? {
        val candidatos = todos.filter {
            it.visible && !ehNoDeBuscaOuHistorico(it, todos) && correspondeNomeArquivo(it, nomeArquivo)
        }
        return candidatos.firstOrNull {
            it.resourceId.endsWith(":id/title", true) || it.resourceId.endsWith(":id/item_root", true)
        } ?: candidatos.firstOrNull()
    }

    fun encontrarSugestaoHistorico(todos: List<CandidatoNo>, consulta: String): CandidatoNo? {
        val prefixo = consulta.trim().take(16)
        if (prefixo.length < 8) return null
        return todos.firstOrNull { n ->
            n.visible &&
                !n.editable &&
                !n.className.endsWith("EditText") &&
                !n.className.endsWith("AutoCompleteTextView") &&
                !n.resourceId.contains("search_src_text", true) &&
                ehNoDeBuscaOuHistorico(n, todos) &&
                (n.texto.startsWith(prefixo, true) || n.contentDesc.startsWith(prefixo, true))
        }
    }
}

/** Controles nativos do Flow e do Gemini. Cada ação exige uma pós-condição; nenhuma coordenada fixa. */
internal class FlowInterface(private val svc: ShopeeAutoPosterService, private val google: String = FlowRepositorio.PACOTE_GOOGLE) {
    suspend fun nos(pkg: String = google): List<CandidatoNo> {
        if (!svc.telaLivre()) throw kotlinx.coroutines.CancellationException("Aguardando celular desbloqueado.")
        return svc.coletarCandidatosComMapa(pkg).first.filter { it.visible && it.enabled && it.caixa.valida }
    }

    /** Inclui nós visíveis mesmo desabilitados (útil para avisos de cota/créditos e botões inativos). */
    suspend fun todosNos(pkg: String = google): List<CandidatoNo> {
        if (!svc.telaLivre()) throw kotlinx.coroutines.CancellationException("Aguardando celular desbloqueado.")
        return svc.coletarCandidatosComMapa(pkg).first.filter { it.visible && it.caixa.valida }
    }

    /**
     * Abre o aplicativo (mesmo a frio, fechado em segundo plano) e aguarda até que a interface
     * carregue por completo, sem nunca disparar Voltar durante splash/carregamento.
     */
    suspend fun garantirAppAberto(
        pacoteAlvo: String = google,
        pacoteLancador: String = pacoteAlvo,
        timeoutMs: Long = 38_000L,
        mensagem: String = "O aplicativo alvo não carregou a tempo após abrir.",
        pronto: (List<CandidatoNo>) -> Boolean,
    ) {
        if (svc.raizAlvo(pacoteAlvo) != null && pronto(nos(pacoteAlvo))) return
        svc.abrirAplicativo(pacoteLancador)
        val inicio = SystemClock.elapsedRealtime()
        var ultimoRelancamento = inicio
        val fim = inicio + timeoutMs
        while (SystemClock.elapsedRealtime() < fim) {
            if (!svc.telaLivre()) throw kotlinx.coroutines.CancellationException("Aguardando celular desbloqueado.")
            val lista = nos(pacoteAlvo)
            if (lista.isNotEmpty() && pronto(lista)) {
                PausaAcao.aposAbrirTela()
                return
            }
            val agora = SystemClock.elapsedRealtime()
            if (svc.raizAlvo(pacoteAlvo) == null && agora - ultimoRelancamento >= 7_000L) {
                FabricaLog.i("FlowAuto", "Relançando $pacoteLancador durante abertura a frio.")
                svc.abrirAplicativo(pacoteLancador)
                ultimoRelancamento = agora
            }
            PausaAcao.retryCurto()
        }
        error(mensagem)
    }

    suspend fun esperar(mensagem: String, tempo: Long = 20_000, pkg: String = google, teste: (CandidatoNo) -> Boolean): CandidatoNo {
        val fim = SystemClock.elapsedRealtime() + tempo
        do {
            nos(pkg).firstOrNull(teste)?.let { return it }
            PausaAcao.retryCurto()
        } while (SystemClock.elapsedRealtime() < fim)
        error(mensagem)
    }

    /** A confirmação do compartilhamento também pode iniciar a geração. Nunca a aceita sem recibo. */
    internal suspend fun verificarConfirmacaoEnvioGemini() {
        if (google != GeminiAutomatico.PACOTE) return
        val atuais = todosNos()
        if (!MonitorGemini.temConfirmacaoShare(atuais)) return
        val botao = MonitorGemini.botaoConfirmarShare(atuais)
            ?: error("Confirmação de conteúdo do Gemini sem botão Share/Compartilhar. Nenhum pedido foi enviado.")
        throw ConfirmacaoEnvioGemini(botao)
    }

    internal suspend fun prepararEnvioGemini(prompt: String, quantidadeAnexos: Int, tempoMs: Long = 20_000L,
                                             conferir: suspend () -> Unit = {}): CandidatoNo {
        require(google == GeminiAutomatico.PACOTE && prompt.isNotBlank() && quantidadeAnexos > 0)
        val fim = SystemClock.elapsedRealtime() + tempoMs
        var prontoDesde: Long? = null
        while (SystemClock.elapsedRealtime() < fim) {
            conferir()
            verificarConfirmacaoEnvioGemini()
            val atuais = todosNos()
            val botao = EnvioGemini.localizar(atuais)
            if (MonitorGemini.promptConfirmado(atuais, prompt) &&
                ReferenciasGemini.anexosConfirmados(atuais, quantidadeAnexos) && botao != null) {
                val agora = SystemClock.elapsedRealtime()
                if (prontoDesde == null) prontoDesde = agora
                if (agora - prontoDesde >= 600L) return botao
            } else prontoDesde = null
            delay(200)
        }
        error("Gemini não confirmou texto, anexos e botão Enviar após o compartilhamento. Nenhum pedido foi enviado.")
    }

    suspend fun tocar(c: CandidatoNo, pkg: String = google, forcarGesto: Boolean = false) {
        PausaAutomacao.aguardarLiberacao()
        var ultimoErro = "Controle indisponível antes do toque."
        repeat(3) { tentativa ->
            val (atuais, mapa) = svc.coletarCandidatosComMapa(pkg)
            if (pkg == GeminiAutomatico.PACOTE && EnvioGemini.localizar(listOf(c)) != null) {
                if (MonitorGemini.temConfirmacaoShare(atuais)) {
                    val confirmar = MonitorGemini.botaoConfirmarShare(atuais)
                        ?: error("Confirmação de conteúdo sem botão identificado. Enviar não foi tocado.")
                    throw ConfirmacaoEnvioGemini(confirmar)
                }
            }
            val identidade = atuais.filter {
                it.visible && it.enabled &&
                    it.resourceId == c.resourceId &&
                    it.contentDesc == c.contentDesc &&
                    it.texto == c.texto &&
                    it.className == c.className
            }
            val fallbackIdentidade = if (identidade.isEmpty() && (c.contentDesc.isNotBlank() || c.texto.isNotBlank())) {
                val rotuloAlvo = c.contentDesc.ifBlank { c.texto }.lineSequence().first().trim()
                atuais.filter {
                    it.visible && it.enabled && it.caixa.valida && (
                        (c.contentDesc.isNotBlank() && it.contentDesc.equals(c.contentDesc, true)) ||
                            (c.texto.isNotBlank() && it.texto.equals(c.texto, true)) ||
                            (rotuloAlvo.length >= 3 && it.contentDesc.ifBlank { it.texto }.lineSequence().first().trim().equals(rotuloAlvo, true))
                        )
                }
            } else emptyList()
            val candidatos = identidade.ifEmpty { fallbackIdentidade }
            val atual = candidatos.minByOrNull { abs(it.caixa.centerX - c.caixa.centerX) + abs(it.caixa.centerY - c.caixa.centerY) }
            if (atual == null) {
                ultimoErro = "Controle '${c.contentDesc.ifBlank { c.texto.ifBlank { c.resourceId } }}' mudou antes do toque."
                PausaAcao.retryCurto()
                return@repeat
            }
            if (c.contentDesc.isBlank() && c.texto.isBlank() && atual.caixa != c.caixa) {
                ultimoErro = "O controle sem rótulo mudou de posição."
                PausaAcao.retryCurto()
                return@repeat
            }
            val n = mapa[atual.indice]
            if (n == null || !n.refresh() || !n.isVisibleToUser || !n.isEnabled) {
                ultimoErro = "Controle mudou durante a atualização da tela (tentativa ${tentativa + 1})."
                PausaAcao.retryCurto()
                return@repeat
            }
            val idOk = if (identidade.isNotEmpty()) {
                n.viewIdResourceName.orEmpty() == c.resourceId &&
                    n.contentDescription?.toString().orEmpty() == c.contentDesc &&
                    n.text?.toString().orEmpty() == c.texto
            } else {
                val rotuloAtual = n.contentDescription?.toString().orEmpty().ifBlank { n.text?.toString().orEmpty() }
                val rotuloEsperado = c.contentDesc.ifBlank { c.texto }.lineSequence().first().trim()
                rotuloAtual.lineSequence().first().trim().equals(rotuloEsperado, true)
            }
            if (!idOk) {
                ultimoErro = "Controle mudou; aguarde a interface."
                PausaAcao.retryCurto()
                return@repeat
            }
            if (!forcarGesto) {
                var alvo: AccessibilityNodeInfo? = n
                repeat(4) {
                    val a = alvo
                    if (a != null && a.isClickable && a.isEnabled && a.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                        PausaAcao.entreToques()
                        return
                    }
                    alvo = a?.parent
                }
            }
            gesto(atual.caixa.centerX.toFloat(), atual.caixa.centerY.toFloat(), pkg)
            return
        }
        error(ultimoErro)
    }

    suspend fun botao(desc: String, tempo: Long = 20_000) =
        tocar(esperar("Controle '$desc' indisponível no Flow.", tempo) { it.contentDesc == desc && it.clickable })

    /**
     * Localiza o campo editável a cada tentativa (nunca depende de índice obsoleto de uma árvore
     * anterior), foca o campo antes de preencher (essencial no Flutter para habilitar "Gerar") e
     * tenta colar pela área de transferência se ACTION_SET_TEXT falhar.
     */
    suspend fun preencher(c: CandidatoNo, texto: String, pkg: String = google) {
        var ultimoErro = "Campo de texto indisponível."
        val esperadoTrim = texto.trim()
        val esperadoNorm = esperadoTrim.replace(Regex("\\s+"), " ")
        repeat(3) { tentativa ->
            if (pkg == GeminiAutomatico.PACOTE) verificarConfirmacaoEnvioGemini()
            val (atuais, mapa) = svc.coletarCandidatosComMapa(pkg)
            val editaveis = atuais.filter { it.visible && it.enabled && it.editable && it.caixa.valida }
            val alvoCand = editaveis.filter {
                (c.resourceId.isNotBlank() && it.resourceId == c.resourceId) ||
                    (it.className == c.className && it.hintText == c.hintText)
            }.minByOrNull { abs(it.caixa.centerX - c.caixa.centerX) + abs(it.caixa.centerY - c.caixa.centerY) }
                ?: editaveis.minByOrNull { abs(it.caixa.centerX - c.caixa.centerX) + abs(it.caixa.centerY - c.caixa.centerY) }
            val n = alvoCand?.let { mapa[it.indice] }
            if (pkg == GeminiAutomatico.PACOTE && n != null && n.refresh() && n.isVisibleToUser) {
                // O compartilhamento já preenche o texto. O campo recolhido se anuncia como EditText,
                // mas só vira realmente editável após abrir; não reescreve uma solicitação já correta.
                if (n.text?.toString()?.trim() == esperadoTrim) {
                    PausaAcao.aposDigitar()
                    return
                }
                if (!n.isEditable && alvoCand.resourceId.endsWith("/assistant_robin_input_collapsed_text_half_sheet")) {
                    tocar(alvoCand, pkg)
                    PausaAcao.retryCurto()
                    return@repeat
                }
            }
            if (n == null || !n.refresh() || !n.isEditable || !n.isVisibleToUser) {
                ultimoErro = "Campo de texto mudou durante o carregamento (tentativa ${tentativa + 1})."
                PausaAcao.retryCurto()
                return@repeat
            }
            // Foca o campo primeiro: em apps Flutter (Flow) e Compose (Gemini), preencher sem foco
            // pode atualizar o nó sem disparar o listener que habilita o botão Gerar/Enviar.
            if (!n.isFocused) {
                n.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                if (n.isClickable) n.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                if (tentativa >= 1 && alvoCand.caixa.valida) {
                    runCatching { gesto(alvoCand.caixa.centerX.toFloat(), alvoCand.caixa.centerY.toFloat(), pkg) }
                }
                PausaAcao.retryCurto()
                n.refresh()
            }
            val definido = n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, texto)
            })
            if (!definido) {
                // Contingência por área de transferência
                runCatching {
                    val clip = svc.getSystemService(ClipboardManager::class.java)
                    clip?.setPrimaryClip(ClipData.newPlainText("Prompt", texto))
                    n.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, Bundle().apply {
                        putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 0)
                        putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, n.text?.length ?: 0)
                    })
                    n.performAction(AccessibilityNodeInfo.ACTION_PASTE)
                }
            }
            val prazo = SystemClock.elapsedRealtime() + 8_000L
            while (SystemClock.elapsedRealtime() < prazo) {
                if (pkg == GeminiAutomatico.PACOTE) verificarConfirmacaoEnvioGemini()
                val campos = nos(pkg).filter { it.editable }
                val confirmou = campos.any {
                    it.texto == texto ||
                        it.texto.trim() == esperadoTrim ||
                        it.texto.replace(Regex("\\s+"), " ").trim() == esperadoNorm
                }
                if (confirmou) {
                    PausaAcao.aposDigitar()
                    return
                }
                PausaAcao.aguardar(220L, 450L)
            }
            ultimoErro = "O texto não foi confirmado no campo (tentativa ${tentativa + 1})."
            PausaAcao.retryCurto()
        }
        error(ultimoErro)
    }

    suspend fun enter(pkg: String = google) {
        val (c, m) = svc.coletarCandidatosComMapa(pkg)
        val n = c.firstOrNull { it.visible && it.editable }?.let { m[it.indice] } ?: error("Campo de confirmação indisponível.")
        val ok = if (android.os.Build.VERSION.SDK_INT >= 30) {
            n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        } else false
        if (!ok) {
            // Tenta botão de pesquisa/enter no teclado caso IME_ENTER não seja suportado
            for (win in svc.windows) {
                val r = win.root ?: continue
                val fila = ArrayDeque<AccessibilityNodeInfo>().apply { add(r) }
                while (fila.isNotEmpty()) {
                    val item = fila.removeFirst()
                    val id = item.viewIdResourceName.orEmpty()
                    val desc = item.contentDescription?.toString().orEmpty()
                    if (id.contains("key_pos_ime_action") || desc.equals("Pesquisar", true) || desc.equals("Search", true)) {
                        if (item.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                            PausaAcao.entreToques()
                            return
                        }
                    }
                    for (i in 0 until item.childCount) item.getChild(i)?.let(fila::addLast)
                }
            }
            error("O teclado não confirmou o campo.")
        }
        PausaAcao.entreToques()
    }

    suspend fun voltar() {
        check(svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)) { "Não foi possível voltar na tela." }
        PausaAcao.aposVoltar()
    }

    internal fun tecladoAberto(): Boolean = svc.tecladoAberto()

    /** Fecha somente o teclado virtual (IME) quando estiver cobrindo a barra inferior do Flow. */
    suspend fun fecharTecladoSeAberto() {
        if (!tecladoAberto()) return
        FabricaLog.i("FlowAuto", "Fechando teclado virtual para expor os controles do Flow.")
        svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        val fim = SystemClock.elapsedRealtime() + 1_500L
        while (SystemClock.elapsedRealtime() < fim && tecladoAberto()) {
            PausaAcao.aguardar(180L, 340L)
        }
        PausaAcao.retryCurto()
    }

    internal fun textoVisivelNaoEditavel(nos: List<CandidatoNo>): String =
        nos.filter { it.visible && !it.editable }
            .flatMap { listOf(it.contentDesc, it.texto) }
            .filter(String::isNotBlank)
            .joinToString("\n")

    /** Verifica créditos esgotados, dispensa alerta de saldo baixo e aceita aviso de política do Flow. */
    suspend fun aceitarAvisoSePresente(): Boolean {
        val todos = todosNos()
        val textoCompleto = textoVisivelNaoEditavel(todos)
        val norm = RecusaGeracao.normalizar(textoCompleto)
        PausaFlow.conferirResposta(svc, textoCompleto, reconhecerFalha = false)
        if (RecusaGeracao.ehLimiteCota(textoCompleto)) {
            throw FlowSemCreditosException("Seus créditos diários do Google Flow acabaram nesta conta.")
        }
        val lista = nos()
        val dispensar = lista.firstOrNull {
            it.clickable && (it.contentDesc.equals("Dispensar", true) || it.contentDesc.equals("Dismiss", true))
        }
        if (dispensar != null && (
                norm.contains("creditos do google flow estao acabando") ||
                    norm.contains("running low on credits") ||
                    norm.contains("low on credits")
                )
        ) {
            FabricaLog.i("FlowAuto", "Dispensando alerta informativo de créditos baixos no Flow.")
            tocar(dispensar)
            return true
        }
        val temAviso = lista.any { n ->
            n.contentDesc.equals("Aviso", true) ||
                n.texto.equals("Aviso", true) ||
                n.contentDesc.equals("Notice", true) ||
                n.texto.equals("Notice", true) ||
                n.contentDesc.contains("Política de Uso Proibido", true) ||
                n.contentDesc.contains("direitos necessários", true) ||
                n.contentDesc.contains("Prohibited Use Policy", true)
        }
        if (!temAviso) return false
        val concordo = lista.firstOrNull { n ->
            n.clickable && (
                n.contentDesc.equals("Concordo", true) ||
                    n.texto.equals("Concordo", true) ||
                    n.contentDesc.equals("I agree", true) ||
                    n.texto.equals("I agree", true) ||
                    n.contentDesc.equals("Agree", true) ||
                    n.texto.equals("Agree", true)
                )
        } ?: return false
        FabricaLog.i("FlowAuto", "Aceitando diálogo de aviso do Google Flow (${concordo.contentDesc.ifBlank { concordo.texto }}).")
        tocar(concordo)
        PausaAcao.entreToques()
        return true
    }

    private suspend fun gesto(x: Float, y: Float, pkg: String) {
        PausaAutomacao.aguardarLiberacao()
        check(svc.raizAlvo(pkg) != null) { "O app alvo saiu da tela antes do gesto." }
        val tamanho = Point().also { @Suppress("DEPRECATION") svc.getSystemService(WindowManager::class.java).defaultDisplay.getRealSize(it) }
        check(x > 0 && y > 0 && x < tamanho.x && y < tamanho.y) { "O controle está fora da tela atual." }
        FabricaLog.i("FlowAuto", "Gesto em $pkg: $x,$y; tela ${tamanho.x}x${tamanho.y}.")
        val ok = withTimeoutOrNull(4_000) {
            suspendCancellableCoroutine<Boolean> { cont ->
                val gesto = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(Path().apply { moveTo(x, y) }, 0, 90)).build()
                val enviado = svc.dispatchGesture(gesto, object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(g: GestureDescription) { if (cont.isActive) cont.resume(true) }
                    override fun onCancelled(g: GestureDescription) { if (cont.isActive) cont.resume(false) }
                }, null)
                if (!enviado && cont.isActive) cont.resume(false)
            }
        }
        check(ok == true) { "A interface não confirmou o gesto." }
        PausaAcao.entreToques()
    }

    internal suspend fun arrastar(x1Frac: Float, y1Frac: Float, x2Frac: Float, y2Frac: Float, duracaoMs: Long = 380L, pkg: String = google) {
        PausaAutomacao.aguardarLiberacao()
        if (svc.raizAlvo(pkg) == null) return
        val tamanho = Point().also { @Suppress("DEPRECATION") svc.getSystemService(WindowManager::class.java).defaultDisplay.getRealSize(it) }
        val path = Path().apply {
            moveTo(x1Frac * tamanho.x, y1Frac * tamanho.y)
            lineTo(x2Frac * tamanho.x, y2Frac * tamanho.y)
        }
        withTimeoutOrNull(duracaoMs + 3_000L) {
            suspendCancellableCoroutine<Boolean> { cont ->
                val gesto = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(path, 0, duracaoMs)).build()
                val enviado = svc.dispatchGesture(gesto, object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(g: GestureDescription) { if (cont.isActive) cont.resume(true) }
                    override fun onCancelled(g: GestureDescription) { if (cont.isActive) cont.resume(false) }
                }, null)
                if (!enviado && cont.isActive) cont.resume(false)
            }
        }
        PausaAcao.aposArrastar()
    }

    /**
     * Rola o container rolável vertical de `pkg`: tenta ACTION_SCROLL_FORWARD/BACKWARD com
     * confirmação real na árvore; se não mover (comum no Flutter), usa gesto dentro dos limites.
     */
    suspend fun rolarContainerVertical(pkg: String = google, paraFrente: Boolean = true, duracaoMs: Long = 400L): Boolean {
        if (svc.raizAlvo(pkg) == null) return false
        val tela = svc.tamanhoTela()
        val (antesNos, mapa) = svc.coletarCandidatosComMapa(pkg)
        val assinaturaAntes = antesNos.filter { it.visible && it.caixa.valida }
            .map { "${it.contentDesc}|${it.texto}|${it.caixa.top}" }
        val container = antesNos.filter { cand ->
            val no = mapa[cand.indice] ?: return@filter false
            no.isScrollable && cand.visible && cand.caixa.valida &&
                cand.caixa.height >= (tela.y * 0.25f).toInt().coerceAtLeast(160) &&
                cand.caixa.height >= (cand.caixa.width * 0.65f)
        }.maxByOrNull { it.caixa.area }
        if (container != null) {
            val acao = if (paraFrente) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
            if (mapa[container.indice]?.performAction(acao) == true) {
                PausaAcao.aposArrastar()
                val depoisNos = svc.coletarCandidatosComMapa(pkg).first
                val assinaturaDepois = depoisNos.filter { it.visible && it.caixa.valida }
                    .map { "${it.contentDesc}|${it.texto}|${it.caixa.top}" }
                if (assinaturaDepois != assinaturaAntes) return true
            }
        }
        val w = tela.x.coerceAtLeast(1).toFloat()
        val h = tela.y.coerceAtLeast(1).toFloat()
        if (container != null) {
            val x = (container.caixa.centerX / w).coerceIn(0.15f, 0.85f)
            val topo = ((container.caixa.top + container.caixa.height * 0.20f) / h).coerceIn(0.08f, 0.88f)
            val base = ((container.caixa.bottom - container.caixa.height * 0.16f) / h).coerceIn(topo + 0.08f, 0.92f)
            if (paraFrente) arrastar(x, base, x, topo, duracaoMs, pkg) else arrastar(x, topo, x, base, duracaoMs, pkg)
        } else {
            if (paraFrente) arrastar(0.50f, 0.78f, 0.50f, 0.28f, duracaoMs, pkg)
            else arrastar(0.50f, 0.28f, 0.50f, 0.80f, duracaoMs, pkg)
        }
        val finalNos = svc.coletarCandidatosComMapa(pkg).first
        val assinaturaFinal = finalNos.filter { it.visible && it.caixa.valida }
            .map { "${it.contentDesc}|${it.texto}|${it.caixa.top}" }
        return assinaturaFinal != assinaturaAntes
    }

    /** Retorna `true` se o filtro de Vídeos existe e foi ativado; `false` em versões com grade unificada. */
    suspend fun videos(): Boolean {
        val aba = nos().firstOrNull {
            it.contentDesc.equals("Vídeos", true) || it.contentDesc.equals("Videos", true)
        } ?: return false
        if (!aba.selected) tocar(aba)
        esperar("O Flow não confirmou o filtro de vídeos.") {
            (it.contentDesc.equals("Vídeos", true) || it.contentDesc.equals("Videos", true)) && it.selected
        }
        return true
    }

    suspend fun imagens() {
        val aba = nos().firstOrNull {
            it.contentDesc.equals("Imagens", true) || it.contentDesc.equals("Images", true)
        }
        if (aba != null && !aba.selected) tocar(aba)
    }

    private fun ehBotaoNovo(n: CandidatoNo): Boolean =
        n.clickable && (n.contentDesc.equals("Novo", true) || n.contentDesc.equals("New", true))

    private fun ehCartaoProjetoComNome(n: CandidatoNo, nome: String): Boolean =
        n.contentDesc.startsWith("O título do projeto é $nome,", true) ||
            n.contentDesc.equals("O título do projeto é $nome", true) ||
            n.contentDesc.startsWith("Project title is $nome,", true) ||
            n.contentDesc.equals("Project title is $nome", true)

    private fun ehQualquerCartaoProjeto(n: CandidatoNo): Boolean =
        n.contentDesc.startsWith("O título do projeto é ", true) ||
            n.contentDesc.startsWith("Project title is ", true)

    private fun interfaceFlowCarregada(lista: List<CandidatoNo>, nome: String): Boolean =
        RotacaoContasFlow.ehTelaLogin(lista) || lista.any {
            it.contentDesc.equals("Novo", true) ||
                it.contentDesc.equals("New", true) ||
                it.contentDesc.equals("Criar", true) ||
                it.contentDesc.equals("Create", true) ||
                it.contentDesc.equals("Enviar", true) ||
                it.contentDesc.equals("Upload", true) ||
                it.contentDesc.equals("Adicionar mídia", true) ||
                it.contentDesc.equals("Add media", true) ||
                it.contentDesc.equals("Animar", true) ||
                it.contentDesc.equals("Animate", true) ||
                it.contentDesc.equals("Vídeos", true) ||
                it.contentDesc.equals("Videos", true) ||
                it.contentDesc.equals("Gerar", true) ||
                it.contentDesc.equals("Generate", true) ||
                it.contentDesc.equals("Editar", true) ||
                it.contentDesc.equals("Edit", true) ||
                it.contentDesc.equals("Fechar", true) ||
                it.contentDesc.equals("Close", true) ||
                it.contentDesc.equals("Mais opções", true) ||
                it.contentDesc.equals("More options", true) ||
                it.contentDesc.equals("Dispensar menu", true) ||
                it.contentDesc.equals("Dismiss menu", true) ||
                it.contentDesc.equals("Baixar", true) ||
                it.contentDesc.equals("Download", true) ||
                it.contentDesc.equals("Concordo", true) ||
                it.contentDesc.equals("I agree", true) ||
                it.contentDesc.equals("Aviso", true) ||
                it.contentDesc == nome ||
                ehQualquerCartaoProjeto(it) ||
                it.editable
        }

    suspend fun projeto(nome: String, criarSeAusente: Boolean = true) {
        svc.atualizarPopupTrabalho("Abrindo Google Flow…")
        garantirAppAberto(
            pacoteAlvo = google,
            pacoteLancador = google,
            timeoutMs = 38_000L,
            mensagem = "O Google Flow não abriu a tempo. Verifique se a conta está conectada no app.",
        ) { interfaceFlowCarregada(it, nome) }

        repeat(8) { tentativa ->
            if (svc.raizAlvo(google) == null) {
                garantirAppAberto(google, google, 25_000L) { interfaceFlowCarregada(it, nome) }
            }
            if (aceitarAvisoSePresente()) return@repeat
            val lista = nos()
            if (RotacaoContasFlow.ehTelaLogin(lista)) {
                FabricaLog.i("FlowAuto", "Google Flow abriu na tela de login; conectando conta automaticamente.")
                val alvoLogin = ContasFlow.proximaParaRodizio(svc)
                if (ContasFlow.efetivas(svc).isNotEmpty() && alvoLogin == null) {
                    throw FlowSemCreditosException(
                        "Google Flow está desconectado e todas as contas configuradas estão marcadas sem créditos hoje. Limpe o bloqueio em Contas do Flow ou aguarde a renovação."
                    )
                }
                val entrou = trocarContaFlow(svc, marcarSemCreditos = false, emailAlvo = alvoLogin)
                if (!entrou) {
                    if (ContasFlow.efetivas(svc).isNotEmpty() && ContasFlow.proximaParaRodizio(svc) == null) {
                        throw FlowSemCreditosException("Todas as contas configuradas no Google Flow estão sem créditos hoje.")
                    }
                    error("Google Flow está na tela de login e nenhuma conta disponível pôde ser conectada.")
                }
                return@repeat
            }
            if (lista.any { it.editable && it.texto == nome }) {
                confirmarNome(nome)
                return
            }
            if (lista.any { it.contentDesc == nome && !it.editable }) return
            val cartao = lista.firstOrNull { ehCartaoProjetoComNome(it, nome) }
            if (cartao != null) {
                tocar(cartao)
                esperar("O projeto $nome não abriu.", 25_000) { it.contentDesc == nome && !it.editable }
                return
            }
            if (lista.any(::ehBotaoNovo) || lista.any(::ehQualquerCartaoProjeto)) {
                // A lista pode ter ficado rolada após uma interrupção; procure do topo.
                voltarAoTopoParaNovo()
                // Na abertura a frio, o botão "+ Novo" aparece antes de os cartões dos projetos
                // terminarem de baixar da rede. Aguardamos brevemente a lista popular.
                val fimCarga = SystemClock.elapsedRealtime() + 4_000L
                while (SystemClock.elapsedRealtime() < fimCarga) {
                    val atual = nos()
                    if (atual.any {
                            ehQualquerCartaoProjeto(it) ||
                                it.contentDesc.contains("Nenhum projeto foi encontrado", true) ||
                                it.texto.contains("Nenhum projeto foi encontrado", true) ||
                                it.contentDesc.contains("No projects found", true) ||
                                it.texto.contains("No projects found", true)
                        }
                    ) break
                    delay(400)
                }
                delay(600)
                val existente = procurarNaLista(nome)
                if (existente != null) {
                    tocar(existente)
                } else {
                    check(criarSeAusente) { "O projeto $nome não foi localizado. A geração existente será preservada, sem criar outro projeto." }
                    voltarAoTopoParaNovo()
                    tocar(esperar("Botão Novo indisponível no Flow.", 25_000, teste = ::ehBotaoNovo))
                    val fimNovo = SystemClock.elapsedRealtime() + 45_000L
                    while (SystemClock.elapsedRealtime() < fimNovo) {
                        if (aceitarAvisoSePresente()) continue
                        val atualNovo = nos()
                        val prontoNovo = atualNovo.any {
                            it.contentDesc.equals("Criar", true) ||
                                it.contentDesc.equals("Create", true) ||
                                it.contentDesc.equals("Enviar", true) ||
                                it.contentDesc.equals("Upload", true) ||
                                it.contentDesc.equals("Adicionar mídia", true) ||
                                it.contentDesc.equals("Add media", true) ||
                                it.editable
                        }
                        if (prontoNovo) break
                        PausaAcao.retryCurto()
                    }
                    check(nos().any {
                        it.contentDesc.equals("Criar", true) ||
                            it.contentDesc.equals("Create", true) ||
                            it.contentDesc.equals("Enviar", true) ||
                            it.contentDesc.equals("Upload", true) ||
                            it.contentDesc.equals("Adicionar mídia", true) ||
                            it.contentDesc.equals("Add media", true) ||
                            it.editable
                    }) { "Novo projeto não ficou pronto." }
                    tocar(esperar("Controle 'Mais opções' indisponível no Flow.", 20_000) {
                        it.clickable && (it.contentDesc.equals("Mais opções", true) || it.contentDesc.equals("More options", true))
                    })
                    tocar(esperar("Opção 'Renomear' indisponível no Flow.", 20_000) {
                        it.clickable && (it.contentDesc.equals("Renomear", true) || it.contentDesc.equals("Rename", true))
                    })
                    preencher(esperar("Campo de nome do projeto indisponível.") { it.editable }, nome)
                    confirmarNome(nome)
                }
                esperar("O nome do projeto não foi confirmado.", 25_000) { it.contentDesc == nome && !it.editable }
                return
            }
            // Se já estamos na tela inicial do Flow mas "+ Novo" ainda está carregando, aguarde sem apertar Voltar!
            val naHome = lista.any {
                it.contentDesc.contains("Google Flow", true) ||
                    it.texto.contains("Google Flow", true) ||
                    it.contentDesc.equals("Projetos", true) ||
                    it.texto.equals("Projetos", true) ||
                    it.contentDesc.equals("Projects", true) ||
                    it.texto.equals("Projects", true)
            }
            if (naHome) {
                FabricaLog.i("FlowInterface", "Tela inicial do Flow ainda carregando (tentativa ${tentativa + 1}); aguardando.")
                delay(1_500)
                return@repeat
            }
            // Em telas internas (player, animar, diálogo), prefira o botão nativo Fechar/Voltar
            val fechar = lista.firstOrNull {
                it.clickable && (
                    it.contentDesc.equals("Fechar", true) ||
                        it.contentDesc.equals("Close", true) ||
                        it.contentDesc.equals("Voltar", true) ||
                        it.contentDesc.equals("Back", true) ||
                        it.contentDesc.equals("Navegar para cima", true) ||
                        it.contentDesc.equals("Navigate up", true)
                    )
            }
            if (fechar != null) {
                tocar(fechar)
            } else if (svc.raizAlvo(google) != null) {
                voltar()
            } else {
                delay(1_000)
            }
        }
        error("Não foi possível localizar o projeto $nome no Flow.")
    }

    private fun rolarVerticalmente(acao: Int): Boolean {
        val (todos, mapa) = svc.coletarCandidatosComMapa(google)
        val tela = svc.tamanhoTela()
        val verticais = todos.filter { cand ->
            val no = mapa[cand.indice] ?: return@filter false
            no.isScrollable && cand.caixa.height > cand.caixa.width && cand.caixa.height >= tela.y / 3
        }.sortedByDescending { it.caixa.height }
        for (cand in verticais) {
            if (mapa[cand.indice]?.performAction(acao) == true) return true
        }
        // Fallback: qualquer rolável cuja altura seja pelo menos metade da largura (evita carrossel horizontal)
        val alternativos = todos.filter { cand ->
            val no = mapa[cand.indice] ?: return@filter false
            no.isScrollable && cand.caixa.height >= (cand.caixa.width * 0.65f)
        }.sortedByDescending { it.caixa.height }
        for (cand in alternativos) {
            if (mapa[cand.indice]?.performAction(acao) == true) return true
        }
        return false
    }

    private suspend fun procurarNaLista(nome: String): CandidatoNo? {
        var anteriores: List<String>? = null
        var ciclosSemProgresso = 0
        repeat(40) {
            val (todos, mapa) = svc.coletarCandidatosComMapa(google)
            val alvo = todos.firstOrNull { ehCartaoProjetoComNome(it, nome) }
            if (alvo != null) {
                mapa[alvo.indice]?.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.id)
                return esperar("O projeto foi localizado mas não ficou visível.") { n -> n.contentDesc == alvo.contentDesc }
            }
            if (todos.any {
                    it.visible && (
                        it.contentDesc.contains("Nenhum projeto foi encontrado", true) ||
                            it.texto.contains("Nenhum projeto foi encontrado", true) ||
                            it.contentDesc.contains("No projects found", true) ||
                            it.texto.contains("No projects found", true)
                        )
                }
            ) return null
            val nomes = todos.filter { it.visible && ehQualquerCartaoProjeto(it) }
                .map { it.contentDesc }
            ciclosSemProgresso = if (nomes == anteriores) ciclosSemProgresso + 1 else 0
            anteriores = nomes
            val rolou = rolarVerticalmente(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
            if (!rolou && ciclosSemProgresso >= 1) return null
            if (ciclosSemProgresso >= 3) {
                FabricaLog.w("FlowInterface", "A lista de projetos parou de mudar em '$nome' após $ciclosSemProgresso ciclos.")
                return null
            }
            delay(850)
        }
        error("A lista de projetos é muito longa ou mudou durante a busca; nenhum projeto duplicado foi criado.")
    }

    private suspend fun voltarAoTopoParaNovo() {
        if (nos().any(::ehBotaoNovo)) return
        repeat(25) {
            if (!rolarVerticalmente(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) return@repeat
            delay(350)
            if (nos().any(::ehBotaoNovo)) return
        }
        // Fallback por gesto suave para baixo caso o CustomScrollView do Flutter pare antes do topo
        repeat(6) {
            if (nos().any(::ehBotaoNovo)) return
            arrastar(0.5f, 0.28f, 0.5f, 0.80f, 350L, google)
            if (nos().any(::ehBotaoNovo)) return
        }
        if (nos().none(::ehBotaoNovo)) {
            error("Não foi possível voltar ao topo da lista de projetos para acessar '+ Novo'.")
        }
    }

    private suspend fun confirmarNome(nome: String) {
        val campo = esperar("Nome do projeto não foi preenchido.") { it.editable && it.texto == nome }
        val toleranciaY = maxOf(48, campo.caixa.height / 2)
        val atuais = nos()
        val botaoRotulado = atuais.firstOrNull {
            it.clickable &&
                abs(it.caixa.centerY - campo.caixa.centerY) <= toleranciaY &&
                (
                    it.contentDesc.equals("Salvar", true) ||
                        it.contentDesc.equals("Confirmar", true) ||
                        it.contentDesc.equals("Concluído", true) ||
                        it.contentDesc.equals("Save", true) ||
                        it.contentDesc.equals("Done", true)
                    )
        }
        if (botaoRotulado != null) {
            tocar(botaoRotulado)
            esperar("O nome do projeto não foi salvo.", 20_000) { it.contentDesc == nome && !it.editable }
            return
        }
        val controlesDireita = atuais.filter {
            it.clickable &&
                it.className == "android.widget.Button" &&
                it.contentDesc.isBlank() &&
                it.texto.isBlank() &&
                it.caixa.left >= campo.caixa.left &&
                abs(it.caixa.centerY - campo.caixa.centerY) <= toleranciaY
        }.sortedBy { it.caixa.left }
        val controles = controlesDireita.ifEmpty {
            atuais.filter {
                it.clickable &&
                    it.className == "android.widget.Button" &&
                    it.contentDesc.isBlank() &&
                    it.texto.isBlank() &&
                    abs(it.caixa.centerY - campo.caixa.centerY) <= toleranciaY
            }.sortedBy { it.caixa.left }
        }
        if (controles.isNotEmpty()) {
            // Neste editor, o par à direita do campo é [✓, ×]. Pegamos o primeiro do par final.
            val alvoConfirmar = if (controles.size >= 2) controles.takeLast(2).first() else controles.first()
            delay(600)
            gesto(alvoConfirmar.caixa.centerX.toFloat(), alvoConfirmar.caixa.centerY.toFloat(), google)
        } else {
            runCatching { enter(google) }
        }
        esperar("O nome do projeto não foi salvo.", 20_000) { it.contentDesc == nome && !it.editable }
    }

    private fun detectarPacotePicker(): String? {
        val candidatosPicker = listOf("com.google.android.documentsui", "com.android.documentsui")
        return candidatosPicker.firstOrNull { svc.raizAlvo(it) != null }
    }

    internal fun ehRecursoValido(n: CandidatoNo): Boolean = RecursosFlow.valido(n)

    /** Abre o item registrado, inclusive em grupos, sem usar a referência como resultado. */
    internal suspend fun abrirRecurso(identidade: String) {
        val cartao = esperar("O recurso registrado não apareceu no projeto.", 25_000) {
            ehRecursoValido(it) && RecursosFlow.corresponde(it.contentDesc, identidade)
        }
        val grupo = requireNotNull(RecursosFlow.interpretar(cartao.contentDesc))
        val indice = RecursosFlow.interpretar(identidade)?.quantidade ?: grupo.quantidade
        tocar(cartao)
        if (grupo.quantidade > 1) {
            // Algumas versões abrem diretamente o último resultado e não expõem os
            // seletores do carrossel. A confirmação “2 de 2” já identifica o item.
            val opcao = esperar("O Flow não mostrou o item $indice do grupo.", 10_000) {
                RecursosFlow.itemSelecionado(it, indice, grupo.quantidade) || RecursosFlow.opcaoItem(it, indice)
            }
            if (!RecursosFlow.itemSelecionado(opcao, indice, grupo.quantidade)) tocar(opcao)
            esperar("O Flow não confirmou o item $indice do grupo.", 10_000) {
                RecursosFlow.itemSelecionado(it, indice, grupo.quantidade)
            }
        }
    }

    private fun ehBotaoEnviarMidia(n: CandidatoNo): Boolean =
        n.clickable && (
            n.contentDesc.equals("Enviar", true) ||
                n.contentDesc.equals("Adicionar mídia", true) ||
                n.contentDesc.equals("Carregar", true) ||
                n.contentDesc.equals("Upload", true) ||
                n.contentDesc.equals("Add media", true)
            )

    private fun ehOpcaoUploadImagem(n: CandidatoNo, todos: List<CandidatoNo>, abaImagensAntes: CaixaPx?): Boolean {
        if (!n.clickable || n.selected) return false
        val rotulo = n.contentDesc.ifBlank { n.texto }.trim()
        val ehImagem = rotulo.equals("Imagens", true) ||
            rotulo.equals("Images", true) ||
            rotulo.equals("Galeria", true) ||
            rotulo.equals("Gallery", true) ||
            rotulo.equals("Fotos", true) ||
            rotulo.equals("Photos", true) ||
            rotulo.contains("dispositivo", true) ||
            rotulo.contains("from device", true)
        if (!ehImagem) return false
        // Nunca confundir com a aba de filtro superior "Imagens" (que fica na mesma linha da aba "Vídeos").
        if (abaImagensAntes != null && n.caixa == abaImagensAntes) return false
        val mesmaLinhaVideos = todos.any { outro ->
            outro.indice != n.indice &&
                (outro.contentDesc.equals("Vídeos", true) || outro.contentDesc.equals("Videos", true)) &&
                abs(outro.caixa.centerY - n.caixa.centerY) <= 44
        }
        return !mesmaLinhaVideos
    }

    suspend fun anexar(nomeArquivo: String, refsAntes: Set<String> = emptySet()) {
        svc.atualizarPopupTrabalho("Anexando foto de referência…")
        var picker: String? = null
        for (tentativaAbrir in 1..2) {
            if (aceitarAvisoSePresente()) delay(800)
            // Ao aceitar os termos de uma conta recém-selecionada, o picker pode abrir
            // como continuação do primeiro toque. Não procura outro Enviar sobre ele.
            val jaAberto = detectarPacotePicker()
            if (jaAberto != null && nos(jaAberto).isNotEmpty()) {
                picker = jaAberto
                break
            }
            val antes = nos()
            val abaImagensAntes = antes.firstOrNull {
                it.clickable && (it.contentDesc.equals("Imagens", true) || it.contentDesc.equals("Images", true))
            }?.caixa
            val gatilhoUpload = esperar("Botão 'Enviar' / 'Adicionar mídia' indisponível no Flow.", 18_000, teste = ::ehBotaoEnviarMidia)
            tocar(gatilhoUpload)

            // Algumas versões do Flow abrem o seletor Android direto ao tocar em Enviar;
            // outras abrem um menu/sheet com "Imagens" / "Galeria". Cobrimos ambos sem clicar na aba superior.
            val prazoMenu = SystemClock.elapsedRealtime() + 4_500L
            var clicouOpcaoMenu = false
            while (SystemClock.elapsedRealtime() < prazoMenu) {
                val achouDireto = detectarPacotePicker()
                if (achouDireto != null && nos(achouDireto).isNotEmpty()) {
                    picker = achouDireto
                    break
                }
                val atuais = nos()
                val opcaoImagem = atuais.firstOrNull { ehOpcaoUploadImagem(it, atuais, abaImagensAntes) }
                if (opcaoImagem != null) {
                    tocar(opcaoImagem)
                    clicouOpcaoMenu = true
                    break
                }
                delay(280)
            }
            if (picker == null) {
                val prazoAbrir = SystemClock.elapsedRealtime() + if (tentativaAbrir == 1) 8_000L else 22_000L
                while (SystemClock.elapsedRealtime() < prazoAbrir) {
                    val achou = detectarPacotePicker()
                    if (achou != null && nos(achou).isNotEmpty()) {
                        picker = achou
                        break
                    }
                    if (!clicouOpcaoMenu) {
                        val atuais = nos()
                        val opcaoImagem = atuais.firstOrNull { ehOpcaoUploadImagem(it, atuais, abaImagensAntes) }
                        if (opcaoImagem != null) {
                            tocar(opcaoImagem)
                            clicouOpcaoMenu = true
                        }
                    }
                    delay(350)
                }
            }
            if (picker != null) break
            FabricaLog.w("FlowAuto", "Seletor de arquivos não abriu na tentativa $tentativaAbrir; tentando novamente.")
        }
        val pkgPicker = picker ?: error("O seletor de arquivos do Android não abriu após tocar em Enviar/Imagens.")

        val nomeBase = nomeArquivo.substringBeforeLast('.')

        // Aguarda até 4s para a grade "Imagens recentes" popular antes de abrir a pesquisa
        val prazoLista = SystemClock.elapsedRealtime() + 4_000L
        while (SystemClock.elapsedRealtime() < prazoLista) {
            val atuais = nos(pkgPicker)
            if (SeletorArquivoFlow.encontrarArquivoNoPicker(atuais, nomeArquivo) != null) break
            if (atuais.any { it.resourceId.endsWith(":id/dir_list") || it.resourceId.endsWith(":id/preview_icon") }) {
                delay(500)
                break
            }
            delay(300)
        }

        if (SeletorArquivoFlow.encontrarArquivoNoPicker(nos(pkgPicker), nomeArquivo) == null) {
            val consulta = if (nomeBase.length >= 12) nomeBase else nomeArquivo
            abrirPesquisaNoPicker(pkgPicker)
            preencher(esperar("Campo de pesquisa indisponível no seletor.", 15_000, pkg = pkgPicker) { it.editable }, consulta, pkgPicker)
            runCatching { enter(pkgPicker) }
            val prazoInicial = SystemClock.elapsedRealtime() + 2_200L
            while (SystemClock.elapsedRealtime() < prazoInicial) {
                if (SeletorArquivoFlow.encontrarArquivoNoPicker(nos(pkgPicker), nomeArquivo) != null) break
                delay(300)
            }
            if (SeletorArquivoFlow.encontrarArquivoNoPicker(nos(pkgPicker), nomeArquivo) == null) {
                val sugestao = SeletorArquivoFlow.encontrarSugestaoHistorico(todosNos(pkgPicker), consulta)
                if (sugestao != null) {
                    val xEsquerdo = sugestao.caixa.left + (sugestao.caixa.width * 0.25f).coerceAtLeast(18f)
                    runCatching { gesto(xEsquerdo, sugestao.caixa.centerY.toFloat(), pkgPicker) }
                    delay(900)
                }
            }
            val prazoBusca = SystemClock.elapsedRealtime() + 10_000L
            while (SystemClock.elapsedRealtime() < prazoBusca) {
                if (SeletorArquivoFlow.encontrarArquivoNoPicker(nos(pkgPicker), nomeArquivo) != null) break
                delay(350)
            }
            if (SeletorArquivoFlow.encontrarArquivoNoPicker(nos(pkgPicker), nomeArquivo) == null) {
                // Fallback direto por pasta: Mostrar raízes -> Imagens -> FAB-FLOW-<id>
                val nomeAlbum = SeletorArquivoFlow.extrairNomeAlbumFlow(nomeArquivo)
                var achouPorPasta = false
                if (nomeAlbum != null) {
                    repeat(2) {
                        if (tecladoAberto() || nos(pkgPicker).any { it.editable }) {
                            runCatching { voltar() }
                            delay(500)
                        }
                    }
                    val menuRaizes = nos(pkgPicker).firstOrNull {
                        it.clickable && (it.contentDesc.contains("raízes", true) || it.contentDesc.contains("roots", true))
                    }
                    if (menuRaizes != null) {
                        runCatching { tocar(menuRaizes, pkgPicker) }
                        delay(800)
                        val raizImagens = runCatching {
                            esperar("Raiz 'Imagens' indisponível.", 6_000L, pkg = pkgPicker) {
                                it.texto.equals("Imagens", true) || it.texto.equals("Images", true)
                            }
                        }.getOrNull()
                        if (raizImagens != null) {
                            runCatching { tocar(raizImagens, pkgPicker) }
                            delay(1_100)
                            val pasta = nos(pkgPicker).firstOrNull {
                                !it.editable && (it.texto.equals(nomeAlbum, true) || it.contentDesc.startsWith(nomeAlbum, true))
                            }
                            if (pasta != null) {
                                runCatching { tocar(pasta, pkgPicker) }
                                delay(1_000)
                                val prazoPasta = SystemClock.elapsedRealtime() + 7_000L
                                while (SystemClock.elapsedRealtime() < prazoPasta) {
                                    if (SeletorArquivoFlow.encontrarArquivoNoPicker(nos(pkgPicker), nomeArquivo) != null) {
                                        achouPorPasta = true
                                        break
                                    }
                                    delay(350)
                                }
                            }
                        }
                    }
                }
                check(achouPorPasta) { "A foto exata do anúncio não apareceu no seletor." }
            }
        }

        // Revele o arquivo inteiro antes do ACTION_CLICK: parcialmente visível ele pode não aceitar
        // seleção. O gesto de contingência fica à esquerda do botão que só abre a prévia.
        repeat(3) {
            delay(700)
            val (atuais, mapa) = svc.coletarCandidatosComMapa(pkgPicker)
            val atual = SeletorArquivoFlow.encontrarArquivoNoPicker(atuais, nomeArquivo) ?: return@repeat
            mapa[atual.indice]?.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.id)
            delay(650)
            val (seletor, novoMapa) = svc.coletarCandidatosComMapa(pkgPicker)
            val visivel = SeletorArquivoFlow.encontrarArquivoNoPicker(seletor, nomeArquivo) ?: return@repeat
            val caixa = visivel.caixa
            check(svc.raizAlvo(pkgPicker) != null) { "O seletor saiu da tela antes de escolher a referência." }
            var nativo = false
            var noClique: AccessibilityNodeInfo? = novoMapa[visivel.indice]
            repeat(3) {
                val alvo = noClique
                if (alvo != null && alvo.isClickable && alvo.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    nativo = true
                    return@repeat
                }
                noClique = alvo?.parent
            }
            if (!nativo) nativo = novoMapa[visivel.indice]?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
            FabricaLog.i("FlowAuto", "Seleção nativa da referência: $nativo; limites $caixa.")
            if (!nativo) gesto(caixa.left + caixa.width / 3f, caixa.centerY.toFloat(), pkgPicker)
            delay(1_500)
            if (svc.raizAlvo(google) != null) {
                aguardarReferenciaNoProjeto(refsAntes)
                return
            }
        }
        aguardarReferenciaNoProjeto(refsAntes)
    }

    private suspend fun aguardarReferenciaNoProjeto(refsAntes: Set<String> = emptySet()) {
        val fim = SystemClock.elapsedRealtime() + 90_000L
        while (SystemClock.elapsedRealtime() < fim) {
            if (aceitarAvisoSePresente()) continue
            val validos = nos().filter(::ehRecursoValido)
            if (validos.any { it.contentDesc !in refsAntes }) return
            delay(400)
        }
        error("O Flow não confirmou o envio da referência.")
    }

    private suspend fun abrirPesquisaNoPicker(pkgPicker: String) {
        val prazo = SystemClock.elapsedRealtime() + 12_000L
        while (SystemClock.elapsedRealtime() < prazo) {
            val atuais = nos(pkgPicker)
            // Já está com o campo de busca aberto?
            if (atuais.any { it.editable }) return
            // Barra de busca na tela "Recentes" OU ícone de lupa dentro de uma subpasta
            val gatilho = atuais.firstOrNull { it.resourceId.endsWith(":id/searchbar_title") }
                ?: atuais.firstOrNull { it.resourceId.endsWith(":id/option_menu_search") }
                ?: atuais.firstOrNull {
                    it.clickable && (
                        it.contentDesc.equals("Pesquisar", true) ||
                            it.contentDesc.equals("Search", true) ||
                            it.texto.contains("Pesquisar", true) ||
                            it.texto.contains("Search", true)
                        )
                }
            if (gatilho != null) {
                tocar(gatilho, pkgPicker)
                return
            }
            delay(350)
        }
        // Última tentativa: voltar para a raiz "Recentes"/"Imagens" pelo menu lateral
        val menuRaizes = nos(pkgPicker).firstOrNull {
            it.clickable && (it.contentDesc.contains("raízes", true) || it.contentDesc.contains("roots", true))
        }
        if (menuRaizes != null) {
            tocar(menuRaizes, pkgPicker)
            delay(700)
            val recentes = nos(pkgPicker).firstOrNull {
                it.texto.equals("Recentes", true) || it.texto.equals("Recent", true) ||
                    it.texto.equals("Imagens", true) || it.texto.equals("Images", true)
            }
            if (recentes != null) {
                tocar(recentes, pkgPicker)
                delay(900)
                val gatilho = esperar("Pesquisa de arquivos indisponível.", 10_000, pkg = pkgPicker) {
                    it.editable ||
                        it.resourceId.endsWith(":id/searchbar_title") ||
                        it.resourceId.endsWith(":id/option_menu_search") ||
                        (it.clickable && (it.contentDesc.equals("Pesquisar", true) || it.contentDesc.equals("Search", true)))
                }
                if (!gatilho.editable) tocar(gatilho, pkgPicker)
                return
            }
        }
        error("Pesquisa de arquivos indisponível.")
    }

    private fun ehSeletorModeloFlow(n: CandidatoNo): Boolean = ControlesFlow.seletorModelo(n)

    private suspend fun esperarSeletorModelo(mensagem: String, tempoMs: Long): CandidatoNo {
        val fim = SystemClock.elapsedRealtime() + tempoMs
        var tentouFecharTeclado = false
        while (SystemClock.elapsedRealtime() < fim) {
            if (aceitarAvisoSePresente()) continue
            nos().firstOrNull(::ehSeletorModeloFlow)?.let { return it }
            if (tecladoAberto() && !tentouFecharTeclado) {
                tentouFecharTeclado = true
                fecharTecladoSeAberto()
                continue
            }
            delay(350)
        }
        val resumo = todosNos().mapNotNull { n ->
            val lbl = n.contentDesc.ifBlank { n.texto }.replace('\n', ' ').take(40)
            if (lbl.isBlank()) null else "$lbl(en=${n.enabled},clk=${n.clickable})"
        }.take(14).joinToString("; ")
        FabricaLog.w("FlowAuto", "$mensagem Nós visíveis: [$resumo]")
        error(mensagem)
    }

    suspend fun prepararGeracao(prompt: String, referenciaDesc: String? = null) {
        PausaFlow.exigirDisponivel(svc)
        svc.atualizarPopupTrabalho("Configurando cena no Flow…")
        aceitarAvisoSePresente()
        val imagem = esperar("A referência não apareceu no projeto.", 25_000) { n ->
            if (!referenciaDesc.isNullOrBlank()) {
                n.clickable && n.contentDesc == referenciaDesc
            } else {
                ehRecursoValido(n)
            }
        }
        tocar(imagem)
        aceitarAvisoSePresente()
        tocar(esperar("Controle 'Animar' indisponível no Flow.", 20_000) {
            it.clickable && (it.contentDesc.equals("Animar", true) || it.contentDesc.equals("Animate", true))
        })
        val campo = esperar("O Flow não abriu a animação da referência.", 20_000) { it.editable }
        preencher(campo, prompt)
        // Fecha o teclado virtual após colar o prompt para que a barra inferior (Veo / Gerar) fique visível.
        fecharTecladoSeAberto()

        configurarModoFlow(modoImagem = false)

        // Verifica explicitamente se o Flow avisou falta de créditos antes de esperar "Gerar"
        val textosTela = textoVisivelNaoEditavel(todosNos())
        PausaFlow.conferirResposta(svc, textosTela, reconhecerFalha = false)
        if (RecusaGeracao.confirmada(textosTela)) {
            if (RecusaGeracao.ehLimiteCota(textosTela)) throw FlowSemCreditosException("Google Flow sem créditos disponíveis.")
            error("Google Flow sem créditos disponíveis: ${textosTela.take(200)}")
        }

        val habilitou = aguardarBotaoGerar(12_000L)
        if (!habilitou) {
            // Recuperação segura: se o EditText perdeu foco ou o Flutter não disparou onChanged,
            // reaplica o prompt com foco ativo uma única vez, fecha o teclado e confere de novo (sem clicar Gerar).
            val campoAtual = nos().firstOrNull { it.editable }
            if (campoAtual != null) {
                FabricaLog.w("FlowAuto", "Botão Gerar ainda desabilitado; reforçando preenchimento do prompt.")
                preencher(campoAtual, prompt)
                fecharTecladoSeAberto()
                PausaAcao.aguardar(500L, 1_050L)
            }
            if (!aguardarBotaoGerar(10_000L)) {
                val resumo = todosNos().mapNotNull { n ->
                    val lbl = n.contentDesc.ifBlank { n.texto }.replace('\n', ' ').take(40)
                    if (lbl.isBlank()) null else "$lbl(en=${n.enabled},clk=${n.clickable})"
                }.take(12).joinToString("; ")
                FabricaLog.w("FlowAuto", "Gerar não habilitou. Nós visíveis: [$resumo]")
                val textosFinais = textoVisivelNaoEditavel(todosNos())
                PausaFlow.conferirResposta(svc, textosFinais, reconhecerFalha = false)
                if (RecusaGeracao.ehLimiteCota(textosFinais)) {
                    throw FlowSemCreditosException("Google Flow sem créditos disponíveis.")
                }
                if (RecusaGeracao.confirmada(textosFinais)) {
                    error("Google Flow sem créditos disponíveis.")
                }
                error("O Flow não habilitou a geração. Verifique créditos ou se o prompt foi aceito.")
            }
        }
    }

    /**
     * Configura o painel de modo do Flow para Imagem ou Vídeo (9:16, x1),
     * aceitando Omni ou Veo no modo vídeo conforme disponível na conta.
     */
    private suspend fun tocarConfiguracaoConfirmada(
        mensagem: String, alvo: suspend () -> CandidatoNo, confirmado: (List<CandidatoNo>) -> Boolean,
    ) {
        repeat(2) { tentativa ->
            if (confirmado(nos())) return
            // Flutter pode aceitar ACTION_CLICK sem executar o controle. Só nesse
            // caso tenta o gesto, com identidade e bounds novamente conferidos.
            tocar(alvo(), forcarGesto = tentativa > 0)
            val fim = SystemClock.elapsedRealtime() + 2_500
            do {
                if (confirmado(nos())) return
                delay(200)
            } while (SystemClock.elapsedRealtime() < fim)
        }
        error("$mensagem Nenhum pedido será enviado.")
    }

    internal suspend fun configurarModoFlow(modoImagem: Boolean) {
        val painelAberto: (List<CandidatoNo>) -> Boolean = { lista ->
            lista.any { ControlesFlow.opcaoConfiguracao(it, "9:16") }
        }
        tocarConfiguracaoConfirmada("Configurações de formato indisponíveis no Flow.",
            { esperarSeletorModelo("Seletor de modo indisponível no Flow.", 20_000) }, painelAberto)

        // Alterna aba Imagem / Vídeo quando presente no menu de configurações do Flow
        val abaDesejada = nos().firstOrNull { n ->
            if (modoImagem) ControlesFlow.abaModoImagem(n) else ControlesFlow.abaModoVideo(n)
        }
        if (abaDesejada != null && !abaDesejada.selected) {
            tocar(abaDesejada)
            delay(450)
        }

        for (rotulo in listOf("9:16", "x1")) {
            tocarConfiguracaoConfirmada("O Flow não confirmou $rotulo.",
                { esperar("Configuração $rotulo indisponível. Nenhum pedido será enviado.", 15_000) { ControlesFlow.opcaoConfiguracao(it, rotulo) } },
                { lista -> lista.any { ControlesFlow.opcaoConfiguracao(it, rotulo) && it.selected } })
        }
        // A troca de modo ou quantidade pode recriar o painel: confira os dois juntos.
        check(listOf("9:16", "x1").all { r -> nos().any { ControlesFlow.opcaoConfiguracao(it, r) && it.selected } }) {
            "O Flow alterou o formato ou a quantidade. Nenhum pedido será enviado."
        }

        // No modo Vídeo, aceita Omni ou Veo conforme já selecionado ou disponível
        if (!modoImagem) {
            val modeloAtual = nos().firstOrNull { ControlesFlow.ehModeloVideoAceito(it) }
            if (modeloAtual != null) {
                FabricaLog.i("FlowAuto", "Modelo de vídeo no Flow: ${modeloAtual.contentDesc.ifBlank { modeloAtual.texto }.replace('\n', ' ')}")
            }
        }

        tocarConfiguracaoConfirmada("As configurações do Flow continuam abertas.",
            { esperarSeletorModelo("Controle para fechar configurações indisponível.", 15_000) },
            { !painelAberto(it) })
    }

    /**
     * Etapa 1 do Flow Comercial Cinematográfico: seleciona a foto real do produto no projeto,
     * entra no modo Imagem (9:16, x1) e prepara o prompt do Storyboard 2×3.
     */
    suspend fun prepararGeracaoStoryboard(promptStoryboard: String, referenciaDesc: String? = null) {
        PausaFlow.exigirDisponivel(svc)
        svc.atualizarPopupTrabalho("Etapa 1/2 · Preparando Storyboard 2×3…")
        aceitarAvisoSePresente()
        val imagem = esperar("A referência não apareceu no projeto.", 25_000) { n ->
            if (!referenciaDesc.isNullOrBlank()) n.clickable && n.contentDesc == referenciaDesc
            else ehRecursoValido(n)
        }
        tocar(imagem)
        aceitarAvisoSePresente()
        // Tenta abrir o compositor de imagem a partir da referência (Editar / Usar como referência / Animar -> trocar para Imagem)
        val gatilho = runCatching {
            esperar("Controle de referência indisponível no Flow.", 12_000) { n ->
                n.clickable && (
                    n.contentDesc.equals("Editar", true) ||
                        n.contentDesc.equals("Edit", true) ||
                        n.contentDesc.contains("referência", true) ||
                        n.contentDesc.contains("reference", true) ||
                        n.contentDesc.equals("Animar", true) ||
                        n.contentDesc.equals("Animate", true)
                    )
            }
        }.getOrNull()
        if (gatilho != null) tocar(gatilho)

        val campo = esperar("O Flow não abriu o campo de prompt para o Storyboard.", 20_000) { it.editable }
        preencher(campo, promptStoryboard)
        fecharTecladoSeAberto()

        configurarModoFlow(modoImagem = true)

        val textosTela = textoVisivelNaoEditavel(todosNos())
        PausaFlow.conferirResposta(svc, textosTela, reconhecerFalha = false)
        if (RecusaGeracao.confirmada(textosTela)) {
            if (RecusaGeracao.ehLimiteCota(textosTela)) throw FlowSemCreditosException("Google Flow sem créditos disponíveis.")
            error("Google Flow recusou o Storyboard: ${textosTela.take(200)}")
        }
        if (!aguardarBotaoGerar(12_000L)) {
            nos().firstOrNull { it.editable }?.let {
                preencher(it, promptStoryboard)
                fecharTecladoSeAberto()
                PausaAcao.aguardar(500L, 1_000L)
            }
            check(aguardarBotaoGerar(10_000L)) { "O Flow não habilitou a geração do Storyboard 2×3." }
        }
    }

    /**
     * Etapa 2 do Flow Comercial Cinematográfico: toca no Storyboard 2×3 gerado no mesmo projeto,
     * seleciona modo Vídeo (Animar/Vídeo, 9:16, x1, Omni ou Veo) e prepara o prompt comercial curto.
     */
    suspend fun prepararVideoDeStoryboard(promptVideo: String, storyboardDesc: String) {
        PausaFlow.exigirDisponivel(svc)
        svc.atualizarPopupTrabalho("Etapa 2/2 · Preparando vídeo comercial…")
        aceitarAvisoSePresente()
        abrirRecurso(storyboardDesc)
        aceitarAvisoSePresente()
        tocar(esperar("Controle 'Animar' indisponível no Storyboard.", 20_000) {
            it.clickable && (
                it.contentDesc.equals("Animar", true) ||
                    it.contentDesc.equals("Animate", true) ||
                    ControlesFlow.abaModoVideo(it)
                )
        })
        val campo = esperar("O Flow não abriu o compositor de vídeo do Storyboard.", 20_000) { it.editable }
        preencher(campo, promptVideo)
        fecharTecladoSeAberto()

        configurarModoFlow(modoImagem = false)

        val textosTela = textoVisivelNaoEditavel(todosNos())
        PausaFlow.conferirResposta(svc, textosTela, reconhecerFalha = false)
        if (RecusaGeracao.confirmada(textosTela)) {
            if (RecusaGeracao.ehLimiteCota(textosTela)) throw FlowSemCreditosException("Google Flow sem créditos disponíveis.")
            error("Google Flow sem créditos disponíveis: ${textosTela.take(200)}")
        }
        if (!aguardarBotaoGerar(12_000L)) {
            nos().firstOrNull { it.editable }?.let {
                preencher(it, promptVideo)
                fecharTecladoSeAberto()
                PausaAcao.aguardar(500L, 1_000L)
            }
            check(aguardarBotaoGerar(10_000L)) { "O Flow não habilitou a geração do vídeo a partir do Storyboard." }
        }
    }

    private suspend fun aguardarBotaoGerar(tempoMs: Long): Boolean {
        val fim = SystemClock.elapsedRealtime() + tempoMs
        while (SystemClock.elapsedRealtime() < fim) {
            if (aceitarAvisoSePresente()) continue
            if (ControlesFlow.botaoGerar(nos()) != null) return true
            if (tecladoAberto()) fecharTecladoSeAberto()
            PausaAcao.retryCurto()
        }
        return false
    }

    suspend fun gerar(prompt: String) {
        PausaFlow.exigirDisponivel(svc)
        val alvo = ControlesFlow.botaoGerar(nos()) ?: error("Botão Gerar indisponível. Nenhum pedido foi enviado.")
        tocar(alvo)
        val fim = SystemClock.elapsedRealtime() + 20_000
        while (SystemClock.elapsedRealtime() < fim) {
            val atuais = todosNos()
            val texto = textoVisivelNaoEditavel(atuais)
            PausaFlow.conferirResposta(svc, texto)
            if (RecusaGeracao.ehLimiteCota(texto)) throw FlowSemCreditosException("O Flow informou falta de créditos.")
            check(!RecusaGeracao.confirmada(texto)) { "O Flow recusou a geração: ${texto.take(240)}" }
            if (atuais.any { it.contentDesc.contains("Gerando", true) || it.contentDesc.contains("Generating", true) } ||
                atuais.none { it.editable && it.texto.trim() == prompt.trim() }) return
            PausaAcao.retryCurto()
        }
        error("O Flow manteve o prompt no campo após Gerar. A sessão foi preservada; confira a tela antes de retomar.")
    }

    private fun ehPerfilFlow(n: CandidatoNo): Boolean =
        n.clickable && (n.contentDesc.startsWith("Perfil,", true) || n.contentDesc.startsWith("Profile,", true))

    private fun ehTelaContaFlow(n: CandidatoNo): Boolean =
        n.contentDesc.equals("Conta", true) ||
            n.contentDesc.equals("Account", true) ||
            n.contentDesc.equals("Sair", true) ||
            n.contentDesc.equals("Sign out", true)

    private fun ehBotaoSairFlow(n: CandidatoNo): Boolean =
        n.clickable && (n.contentDesc.equals("Sair", true) || n.contentDesc.equals("Sign out", true))

    private fun ehCtaCriarFlow(n: CandidatoNo): Boolean =
        n.contentDesc.equals("Criar com o Google Flow", true) || n.contentDesc.equals("Create with Google Flow", true)

    private fun ehMenuContasFlow(n: CandidatoNo): Boolean =
        n.contentDesc.contains("Menu de contas", true) || n.contentDesc.contains("Account menu", true)

    private fun ehMenuContasFechado(n: CandidatoNo): Boolean =
        n.clickable && (
            n.contentDesc.contains("Menu de contas fechado", true) ||
                n.contentDesc.contains("Account menu collapsed", true) ||
                n.contentDesc.contains("Account menu closed", true)
            )

    private fun ehBotaoContinuarFlow(n: CandidatoNo): Boolean =
        n.clickable && (
            n.contentDesc.startsWith("Continuar como ", true) ||
                n.contentDesc.startsWith("Continue as ", true)
            )

    /**
     * Alterna para a próxima conta Google disponível no Google Flow (ou para [emailAlvo] no rodízio
     * proativo), validando identidade do e-mail e evitando sair caso já esteja na conta alvo.
     */
    suspend fun trocarContaFlow(
        c: android.content.Context,
        marcarSemCreditos: Boolean = true,
        emailAlvo: String? = null,
    ): Boolean {
        svc.atualizarPopupTrabalho("Alternando conta no Google Flow…")
        garantirAppAberto(google, google, 25_000L) { lista ->
            RotacaoContasFlow.ehTelaLogin(lista) || lista.any {
                ehPerfilFlow(it) ||
                    it.contentDesc.equals("Fechar", true) ||
                    it.contentDesc.equals("Close", true) ||
                    it.contentDesc.equals("Voltar", true) ||
                    it.contentDesc.equals("Back", true)
            }
        }
        for (tentativa in 0 until 8) {
            val lista = nos()
            if (lista.any(::ehPerfilFlow) || RotacaoContasFlow.ehTelaLogin(lista)) break
            val dispensar = lista.firstOrNull {
                it.clickable && (it.contentDesc.equals("Dispensar", true) || it.contentDesc.equals("Dismiss", true))
            }
            if (dispensar != null) { tocar(dispensar); continue }
            val fechar = lista.firstOrNull {
                it.clickable && (
                    it.contentDesc.equals("Fechar", true) ||
                        it.contentDesc.equals("Close", true) ||
                        it.contentDesc.equals("Voltar", true) ||
                        it.contentDesc.equals("Back", true)
                    )
            }
            if (fechar != null) tocar(fechar) else voltar()
        }
        var chaveAnterior: String? = null
        val perfil = nos().firstOrNull(::ehPerfilFlow)
        if (perfil != null) {
            tocar(perfil)
            esperar("Tela de conta do Flow não abriu.", 15_000, teste = ::ehTelaContaFlow)
            val contaAnterior = RotacaoContasFlow.emailContaAtiva(nos())
                ?: error("Não foi possível identificar a conta atual do Flow. Troca interrompida antes de sair.")
            chaveAnterior = RotacaoContasFlow.chave(contaAnterior)
            val contaAtualSemCreditos = marcarSemCreditos || RecusaGeracao.ehLimiteCota(textoVisivelNaoEditavel(todosNos()))
            if (!contaAtualSemCreditos && !emailAlvo.isNullOrBlank() && chaveAnterior == RotacaoContasFlow.chave(emailAlvo)) {
                ContasFlow.registrarUso(c, contaAnterior)
                voltar()
                FabricaLog.i("ContasFlow", "Google Flow já está na conta alvo (chave=$chaveAnterior); troca dispensada.")
                return true
            }
            val permitidasPrevias = ContasFlow.chavesPermitidas(c)
            val ignoradasPrevias = ContasFlow.esgotadasHoje(c) + chaveAnterior
            if (!RotacaoContasFlow.temOutraDisponivel(permitidasPrevias, ignoradasPrevias, chaveAnterior)) {
                if (contaAtualSemCreditos) ContasFlow.marcarEsgotadaHoje(c, contaAnterior)
                voltar()
                FabricaLog.w("ContasFlow", "Nenhuma outra conta Flow disponível além da atual (chave=$chaveAnterior); mantendo sessão logada.")
                return false
            }
            if (contaAtualSemCreditos) ContasFlow.marcarEsgotadaHoje(c, contaAnterior)
            var sair = nos().firstOrNull(::ehBotaoSairFlow)
            var tentativasScroll = 0
            while (sair == null && tentativasScroll < 6) {
                rolarContainerVertical(google, paraFrente = true, duracaoMs = 380L)
                sair = nos().firstOrNull(::ehBotaoSairFlow)
                tentativasScroll++
            }
            tocar(requireNotNull(sair) { "Botão Sair não encontrado na tela Conta do Flow." })
            esperar("Tela de login do Flow não abriu após Sair.", 20_000) {
                ehCtaCriarFlow(it) || ehMenuContasFlow(it) || ehBotaoContinuarFlow(it)
            }
        }
        nos().firstOrNull { ehCtaCriarFlow(it) && it.clickable }?.let {
            tocar(it)
            esperar("Menu de contas do Flow não apareceu.", 15_000) { n ->
                ehMenuContasFlow(n) || ehBotaoContinuarFlow(n)
            }
        }
        val ignoradas = ContasFlow.esgotadasHoje(c) + listOfNotNull(chaveAnterior)
        val permitidas = ContasFlow.chavesPermitidas(c)
        var escolhida: OpcaoContaFlow? = null
        var jaSelecionadaSemAbrirMenu = false

        val menuFechado = nos().firstOrNull(::ehMenuContasFechado)
        if (menuFechado != null) {
            val preSelecionada = RotacaoContasFlow.escolherProxima(
                opcoes = RotacaoContasFlow.extrairOpcoes(listOf(menuFechado)),
                esgotadas = ignoradas,
                emailAlvo = emailAlvo,
                permitidas = permitidas,
            )
            val podeConfirmarDireto = preSelecionada != null && (
                (!emailAlvo.isNullOrBlank() && preSelecionada.chave == RotacaoContasFlow.chave(emailAlvo)) ||
                    (emailAlvo.isNullOrBlank() && preSelecionada.googleOne)
                )
            if (podeConfirmarDireto) {
                escolhida = preSelecionada
                jaSelecionadaSemAbrirMenu = true
            } else {
                tocar(menuFechado)
                esperar("Lista de contas do Flow não abriu.", 15_000) { n ->
                    n.contentDesc.startsWith("Usar ", true) ||
                        n.contentDesc.startsWith("Use ", true) ||
                        n.contentDesc.contains("Menu de contas aberto", true) ||
                        n.contentDesc.contains("Account menu open", true)
                }
            }
        }
        if (escolhida == null) {
            for (tentativaLista in 0 until 4) {
                val opcoes = RotacaoContasFlow.extrairOpcoes(nos())
                escolhida = RotacaoContasFlow.escolherProxima(
                    opcoes = opcoes,
                    esgotadas = ignoradas,
                    emailAlvo = emailAlvo,
                    permitidas = permitidas,
                )
                if (escolhida != null) break
                if (tentativaLista < 3) {
                    if (!rolarContainerVertical(google, paraFrente = true, duracaoMs = 360L)) break
                }
            }
        }
        val alvoConta = escolhida ?: return false
        if (!jaSelecionadaSemAbrirMenu) {
            val noConta = nos().firstOrNull { it.clickable && it.contentDesc == alvoConta.descricao } ?: return false
            tocar(noConta)
        }
        val continuar = esperar("Botão Continuar não apareceu no Flow.", 15_000, teste = ::ehBotaoContinuarFlow)
        tocar(continuar)
        val fim = SystemClock.elapsedRealtime() + 25_000L
        while (SystemClock.elapsedRealtime() < fim) {
            if (aceitarAvisoSePresente()) continue
            val atuais = nos()
            if (atuais.any {
                    it.contentDesc.contains("labs.google/fx", true) ||
                        it.contentDesc.contains("Conheça e molde ferramentas de IA", true)
                }
            ) {
                error("A próxima conta no Google Flow exige concluir pessoalmente o primeiro acesso (labs.google/fx). Abra o Flow nessa conta uma vez e retome.")
            }
            if (atuais.any(::ehBotaoNovo)) {
                val novoPerfil = atuais.firstOrNull(::ehPerfilFlow)
                    ?: error("Perfil do Flow não apareceu após a troca.")
                tocar(novoPerfil)
                esperar("Conta ativa não carregou após a troca.", 15_000, teste = ::ehTelaContaFlow)
                val emailConfirmado = RotacaoContasFlow.emailContaAtiva(nos())
                    ?: error("O Flow não expôs a identidade da conta selecionada.")
                check(RotacaoContasFlow.chave(emailConfirmado) == alvoConta.chave) {
                    "O Flow voltou a outra conta. Nenhuma geração autorizada nessa tela."
                }
                ContasFlow.registrarUso(c, emailConfirmado)
                voltar()
                FabricaLog.i("ContasFlow", "Conta Flow alternada e identidade confirmada (chave=${alvoConta.chave}, googleOne=${alvoConta.googleOne}).")
                return true
            }
            PausaAcao.aguardar(450L, 950L)
        }
        error("O Google Flow não concluiu o carregamento após trocar de conta.")
    }

    private fun ehBotaoBaixar(n: CandidatoNo): Boolean =
        n.clickable && (n.contentDesc.equals("Baixar", true) || n.contentDesc.equals("Download", true))

    private fun ehDialogoBaixarVideo(n: CandidatoNo): Boolean =
        n.contentDesc.equals("Baixar vídeo", true) || n.contentDesc.equals("Download video", true)

    suspend fun menuDownload(cena: CenaFlowAuto) {
        projeto(cena.projeto, criarSeAusente = false)
        videos()
        abrirRecurso(requireNotNull(cena.resultado))
        esperar("O recurso não foi confirmado como vídeo Veo.") {
            it.contentDesc.startsWith("${RecursosFlow.interpretar(cena.resultado.orEmpty())?.titulo ?: cena.resultado}\nVeo") ||
                it.contentDesc.contains("Veo", true) ||
                (it.clickable && (it.contentDesc.equals("Mais opções", true) || it.contentDesc.equals("More options", true)))
        }
        tocar(esperar("Controle 'Mais opções' indisponível no player do Flow.", 20_000) {
            it.clickable && (it.contentDesc.equals("Mais opções", true) || it.contentDesc.equals("More options", true))
        })
        esperar("O menu de download está indisponível.", teste = ::ehBotaoBaixar)
    }

    internal suspend fun menuDownloadImagem(projeto: String, identidade: String) {
        projeto(projeto, criarSeAusente = false)
        imagens()
        abrirRecurso(identidade)
        tocar(esperar("Menu da imagem do Storyboard indisponível.", 20_000) {
            it.clickable && (it.contentDesc.equals("Mais opções", true) || it.contentDesc.equals("More options", true))
        })
        esperar("Download da imagem indisponível.", teste = ::ehBotaoBaixar)
    }

    /** Confirma apenas o arquivo original: opções de aumento de resolução nunca são selecionadas. */
    internal suspend fun prepararConfirmacaoDownloadImagem(): CandidatoNo? {
        val fim = SystemClock.elapsedRealtime() + 4_500
        while (SystemClock.elapsedRealtime() < fim) {
            val lista = nos()
            if (lista.any { it.contentDesc.equals("Baixar imagem", true) || it.contentDesc.equals("Download image", true) || it.texto.equals("Baixar imagem", true) || it.texto.equals("Download image", true) }) {
                val original = lista.firstOrNull {
                    val rotulo = it.contentDesc.ifBlank { it.texto }
                    it.clickable && (rotulo.startsWith("1K", true) || rotulo.contains("Tamanho original", true) || rotulo.contains("Original size", true))
                } ?: error("O Flow não ofereceu o tamanho original da imagem.")
                if (!original.selected && !original.checked) tocar(original)
                return esperar("Confirmação de download da imagem indisponível.", teste = ::ehBotaoBaixar)
            }
            delay(250)
        }
        return null // Versões com download direto.
    }

    suspend fun baixar() = tocar(esperar("Botão 'Baixar' indisponível no Flow.", 20_000, teste = ::ehBotaoBaixar))

    /** Aguarda brevemente o diálogo de resolução após tocar em Baixar; retorna `false` se o Flow iniciou download direto. */
    suspend fun aguardarDialogoDownload(tempoMs: Long = 4_500L): Boolean {
        val fim = SystemClock.elapsedRealtime() + tempoMs
        while (SystemClock.elapsedRealtime() < fim) {
            if (nos().any(::ehDialogoBaixarVideo)) return true
            delay(250)
        }
        return false
    }

    suspend fun opcoesDownload(cena: CenaFlowAuto): Boolean {
        if (nos().none(::ehDialogoBaixarVideo)) {
            menuDownload(cena)
            baixar()
            if (!aguardarDialogoDownload(4_500L)) {
                FabricaLog.i("FlowAuto", "Google Flow iniciou download direto sem diálogo de resolução.")
                return false
            }
        }
        esperar("O diálogo de resolução não abriu.", teste = ::ehDialogoBaixarVideo)
        val original = esperar("A resolução original não está disponível.") {
            it.contentDesc == "720p\nTamanho original" ||
                it.contentDesc == "720p\nOriginal size" ||
                it.contentDesc.startsWith("720p\n", true)
        }
        val marcado = nos().any { it.checked && it.caixa.centerY in original.caixa.top..original.caixa.bottom }
        if (!marcado) tocar(original)
        esperar("A resolução original não foi confirmada.") { it.checked && it.caixa.centerY in original.caixa.top..original.caixa.bottom }
        return true
    }
}
