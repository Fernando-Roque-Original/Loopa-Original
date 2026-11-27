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
                delay(900)
                return
            }
            val agora = SystemClock.elapsedRealtime()
            if (svc.raizAlvo(pacoteAlvo) == null && agora - ultimoRelancamento >= 7_000L) {
                FabricaLog.i("FlowAuto", "Relançando $pacoteLancador durante abertura a frio.")
                svc.abrirAplicativo(pacoteLancador)
                ultimoRelancamento = agora
            }
            delay(400)
        }
        error(mensagem)
    }

    suspend fun esperar(mensagem: String, tempo: Long = 20_000, pkg: String = google, teste: (CandidatoNo) -> Boolean): CandidatoNo {
        val fim = SystemClock.elapsedRealtime() + tempo
        do {
            nos(pkg).firstOrNull(teste)?.let { return it }
            delay(350)
        } while (SystemClock.elapsedRealtime() < fim)
        error(mensagem)
    }

    suspend fun tocar(c: CandidatoNo, pkg: String = google) {
        var ultimoErro = "Controle indisponível antes do toque."
        repeat(3) { tentativa ->
            val (atuais, mapa) = svc.coletarCandidatosComMapa(pkg)
            val identidade = atuais.filter {
                it.visible && it.enabled &&
                    it.resourceId == c.resourceId &&
                    it.contentDesc == c.contentDesc &&
                    it.texto == c.texto &&
                    it.className == c.className
            }
            val atual = identidade.minByOrNull { abs(it.caixa.centerX - c.caixa.centerX) + abs(it.caixa.centerY - c.caixa.centerY) }
            if (atual == null) {
                ultimoErro = "Controle '${c.contentDesc.ifBlank { c.texto.ifBlank { c.resourceId } }}' mudou antes do toque."
                delay(350)
                return@repeat
            }
            if (c.contentDesc.isBlank() && c.texto.isBlank() && atual.caixa != c.caixa) {
                ultimoErro = "O controle sem rótulo mudou de posição."
                delay(350)
                return@repeat
            }
            val n = mapa[atual.indice]
            if (n == null || !n.refresh() || !n.isVisibleToUser || !n.isEnabled) {
                ultimoErro = "Controle mudou durante a atualização da tela (tentativa ${tentativa + 1})."
                delay(350)
                return@repeat
            }
            val idOk = n.viewIdResourceName.orEmpty() == c.resourceId &&
                n.contentDescription?.toString().orEmpty() == c.contentDesc &&
                n.text?.toString().orEmpty() == c.texto
            if (!idOk) {
                ultimoErro = "Controle mudou; aguarde a interface."
                delay(350)
                return@repeat
            }
            var alvo: AccessibilityNodeInfo? = n
            repeat(3) {
                val a = alvo
                if (a != null && a.isClickable && a.isEnabled && a.performAction(AccessibilityNodeInfo.ACTION_CLICK)) {
                    delay(700)
                    return
                }
                alvo = a?.parent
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
        repeat(3) { tentativa ->
            val (atuais, mapa) = svc.coletarCandidatosComMapa(pkg)
            val editaveis = atuais.filter { it.visible && it.enabled && it.editable && it.caixa.valida }
            val alvoCand = editaveis.filter {
                (c.resourceId.isNotBlank() && it.resourceId == c.resourceId) ||
                    (it.className == c.className && it.hintText == c.hintText)
            }.minByOrNull { abs(it.caixa.centerX - c.caixa.centerX) + abs(it.caixa.centerY - c.caixa.centerY) }
                ?: editaveis.minByOrNull { abs(it.caixa.centerX - c.caixa.centerX) + abs(it.caixa.centerY - c.caixa.centerY) }
            val n = alvoCand?.let { mapa[it.indice] }
            if (n == null || !n.refresh() || !n.isEditable || !n.isVisibleToUser) {
                ultimoErro = "Campo de texto mudou durante o carregamento (tentativa ${tentativa + 1})."
                delay(450)
                return@repeat
            }
            // Foca o campo primeiro: em apps Flutter (Flow) e Compose (Gemini), preencher sem foco
            // pode atualizar o nó sem disparar o listener que habilita o botão Gerar/Enviar.
            if (!n.isFocused) {
                n.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                if (n.isClickable) n.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                delay(300)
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
                val campos = nos(pkg).filter { it.editable }
                val confirmou = campos.any {
                    it.texto == texto || it.texto.trim() == esperadoTrim
                }
                if (confirmou) {
                    delay(350)
                    return
                }
                delay(250)
            }
            ultimoErro = "O texto não foi confirmado no campo (tentativa ${tentativa + 1})."
            delay(400)
        }
        error(ultimoErro)
    }

    suspend fun enter(pkg: String = google) {
        val (c, m) = svc.coletarCandidatosComMapa(pkg)
        val n = c.firstOrNull { it.visible && it.editable }?.let { m[it.indice] } ?: error("Campo de confirmação indisponível.")
        val ok = n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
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
                            delay(800)
                            return
                        }
                    }
                    for (i in 0 until item.childCount) item.getChild(i)?.let(fila::addLast)
                }
            }
            error("O teclado não confirmou o campo.")
        }
        delay(800)
    }

    suspend fun voltar() {
        check(svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)) { "Não foi possível voltar na tela." }
        delay(800)
    }

    internal fun tecladoAberto(): Boolean = svc.tecladoAberto()

    /** Fecha somente o teclado virtual (IME) quando estiver cobrindo a barra inferior do Flow. */
    suspend fun fecharTecladoSeAberto() {
        if (!tecladoAberto()) return
        FabricaLog.i("FlowAuto", "Fechando teclado virtual para expor os controles do Flow.")
        svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
        val fim = SystemClock.elapsedRealtime() + 1_500L
        while (SystemClock.elapsedRealtime() < fim && tecladoAberto()) {
            delay(200)
        }
        delay(350)
    }

    /** Aceita o diálogo de política ("Aviso" -> "Concordo") caso apareça no Google Flow. */
    suspend fun aceitarAvisoSePresente(): Boolean {
        val lista = nos()
        val temAviso = lista.any { n ->
            n.contentDesc.equals("Aviso", true) ||
                n.texto.equals("Aviso", true) ||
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
        delay(600)
        return true
    }

    private suspend fun gesto(x: Float, y: Float, pkg: String) {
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
        delay(700)
    }

    private suspend fun arrastar(x1Frac: Float, y1Frac: Float, x2Frac: Float, y2Frac: Float, duracaoMs: Long = 380L, pkg: String = google) {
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
        delay(550)
    }

    suspend fun videos() {
        val aba = esperar("Filtro de vídeos indisponível no projeto.") { it.contentDesc == "Vídeos" }
        if (!aba.selected) tocar(aba)
        esperar("O Flow não confirmou o filtro de vídeos.") { it.contentDesc == "Vídeos" && it.selected }
    }

    private fun interfaceFlowCarregada(lista: List<CandidatoNo>, nome: String): Boolean =
        lista.any {
            it.contentDesc == "Novo" ||
                it.contentDesc == "Criar" ||
                it.contentDesc == "Enviar" ||
                it.contentDesc == "Animar" ||
                it.contentDesc == "Vídeos" ||
                it.contentDesc == "Gerar" ||
                it.contentDesc == "Editar" ||
                it.contentDesc == "Fechar" ||
                it.contentDesc == "Mais opções" ||
                it.contentDesc == "Concordo" ||
                it.contentDesc == "Aviso" ||
                it.contentDesc == nome ||
                it.contentDesc.startsWith("O título do projeto é ") ||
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
            if (lista.any { it.editable && it.texto == nome }) {
                confirmarNome(nome)
                return
            }
            if (lista.any { it.contentDesc == nome && !it.editable }) return
            val cartao = lista.firstOrNull {
                it.contentDesc.startsWith("O título do projeto é $nome,") || it.contentDesc == "O título do projeto é $nome"
            }
            if (cartao != null) {
                tocar(cartao)
                esperar("O projeto $nome não abriu.", 25_000) { it.contentDesc == nome && !it.editable }
                return
            }
            if (lista.any { it.contentDesc == "Novo" && it.clickable }) {
                // Na abertura a frio, o botão "+ Novo" aparece antes de os cartões dos projetos
                // terminarem de baixar da rede. Aguardamos brevemente a lista popular.
                val fimCarga = SystemClock.elapsedRealtime() + 4_000L
                while (SystemClock.elapsedRealtime() < fimCarga) {
                    val atual = nos()
                    if (atual.any {
                            it.contentDesc.startsWith("O título do projeto é ") ||
                                it.contentDesc.contains("Nenhum projeto foi encontrado", true) ||
                                it.texto.contains("Nenhum projeto foi encontrado", true)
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
                    botao("Novo", 25_000)
                    esperar("Novo projeto não ficou pronto.", 45_000) {
                        it.contentDesc == "Criar" || it.contentDesc == "Enviar"
                    }
                    botao("Mais opções")
                    botao("Renomear")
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
                    it.texto.equals("Projetos", true)
            }
            if (naHome) {
                FabricaLog.i("FlowInterface", "Tela inicial do Flow ainda carregando (tentativa ${tentativa + 1}); aguardando.")
                delay(1_500)
                return@repeat
            }
            // Em telas internas (player, animar, diálogo), prefira o botão nativo Fechar/Voltar
            val fechar = lista.firstOrNull {
                it.clickable && (it.contentDesc == "Fechar" || it.contentDesc == "Voltar" || it.contentDesc == "Navegar para cima")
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
            val alvo = todos.firstOrNull {
                it.contentDesc.startsWith("O título do projeto é $nome,") || it.contentDesc == "O título do projeto é $nome"
            }
            if (alvo != null) {
                mapa[alvo.indice]?.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.id)
                return esperar("O projeto foi localizado mas não ficou visível.") { n -> n.contentDesc == alvo.contentDesc }
            }
            if (todos.any {
                    it.visible && (it.contentDesc.contains("Nenhum projeto foi encontrado", true) ||
                        it.texto.contains("Nenhum projeto foi encontrado", true))
                }
            ) return null
            val nomes = todos.filter { it.visible && it.contentDesc.startsWith("O título do projeto é ") }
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
        if (nos().any { n -> n.contentDesc == "Novo" && n.clickable }) return
        repeat(25) {
            if (!rolarVerticalmente(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) return@repeat
            delay(350)
            if (nos().any { n -> n.contentDesc == "Novo" && n.clickable }) return
        }
        // Fallback por gesto suave para baixo caso o CustomScrollView do Flutter pare antes do topo
        repeat(6) {
            if (nos().any { n -> n.contentDesc == "Novo" && n.clickable }) return
            arrastar(0.5f, 0.28f, 0.5f, 0.80f, 350L, google)
            if (nos().any { n -> n.contentDesc == "Novo" && n.clickable }) return
        }
        if (nos().none { n -> n.contentDesc == "Novo" && n.clickable }) {
            error("Não foi possível voltar ao topo da lista de projetos para acessar '+ Novo'.")
        }
    }

    private suspend fun confirmarNome(nome: String) {
        val campo = esperar("Nome do projeto não foi preenchido.") { it.editable && it.texto == nome }
        val toleranciaY = maxOf(48, campo.caixa.height / 2)
        val controles = nos().filter {
            it.clickable &&
                it.className == "android.widget.Button" &&
                it.contentDesc.isBlank() &&
                it.texto.isBlank() &&
                abs(it.caixa.centerY - campo.caixa.centerY) <= toleranciaY
        }.sortedBy { it.caixa.left }
        check(controles.size == 2) { "Os controles de salvar/cancelar nome mudaram no Flow (${controles.size} encontrados)." }
        // Neste editor, o primeiro botão é ✓ e o segundo é ×. A seleção se ancora no campo de nome.
        delay(600)
        val confirmar = controles.first().caixa
        gesto(confirmar.centerX.toFloat(), confirmar.centerY.toFloat(), google)
        esperar("O nome do projeto não foi salvo.", 20_000) { it.contentDesc == nome && !it.editable }
    }

    private fun detectarPacotePicker(): String? {
        val candidatosPicker = listOf("com.google.android.documentsui", "com.android.documentsui")
        return candidatosPicker.firstOrNull { svc.raizAlvo(it) != null }
    }

    suspend fun anexar(nomeArquivo: String) {
        svc.atualizarPopupTrabalho("Anexando foto de referência…")
        var picker: String? = null
        for (tentativaAbrir in 1..2) {
            if (nos().none { it.contentDesc == "Imagens" && it.clickable }) {
                botao("Enviar")
            }
            botao("Imagens")
            val prazoAbrir = SystemClock.elapsedRealtime() + if (tentativaAbrir == 1) 8_000L else 22_000L
            while (SystemClock.elapsedRealtime() < prazoAbrir) {
                val achou = detectarPacotePicker()
                if (achou != null && nos(achou).isNotEmpty()) {
                    picker = achou
                    break
                }
                delay(350)
            }
            if (picker != null) break
            FabricaLog.w("FlowAuto", "Seletor de arquivos não abriu na tentativa $tentativaAbrir; tentando novamente.")
        }
        val pkgPicker = picker ?: error("O seletor de arquivos do Android não abriu após tocar em Imagens.")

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
                aguardarReferenciaNoProjeto()
                return
            }
        }
        aguardarReferenciaNoProjeto()
    }

    private suspend fun aguardarReferenciaNoProjeto() {
        val fim = SystemClock.elapsedRealtime() + 90_000L
        while (SystemClock.elapsedRealtime() < fim) {
            if (aceitarAvisoSePresente()) continue
            if (nos().any { n -> n.clickable && n.contentDesc.endsWith(", 1 item") }) return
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

    suspend fun prepararGeracao(prompt: String) {
        svc.atualizarPopupTrabalho("Configurando cena no Flow…")
        aceitarAvisoSePresente()
        val imagem = esperar("A referência não apareceu no projeto.", 25_000) { it.clickable && it.contentDesc.endsWith(", 1 item") }
        tocar(imagem)
        aceitarAvisoSePresente()
        botao("Animar", 20_000)
        val campo = esperar("O Flow não abriu a animação da referência.", 20_000) { it.editable }
        preencher(campo, prompt)
        // Fecha o teclado virtual após colar o prompt para que a barra inferior (Veo / Gerar) fique visível.
        fecharTecladoSeAberto()

        val seletorModelo = esperarSeletorModelo("Configurações de vídeo indisponíveis.", 20_000)
        tocar(seletorModelo)

        val opcoes = listOf(
            "9:16" to { n: CandidatoNo -> n.contentDesc == "9:16\nGuia 2 de 2" || n.contentDesc.startsWith("9:16\n") },
            "x1" to { n: CandidatoNo -> n.contentDesc == "x1\nGuia 1 de 4" || n.contentDesc.startsWith("x1\n") },
        )
        for ((rotulo, predicado) in opcoes) {
            val n = esperar("Configuração $rotulo indisponível.", 15_000, teste = predicado)
            if (!n.selected) tocar(n)
            esperar("O Flow não confirmou $rotulo.", 15_000) { predicado(it) && it.selected }
        }
        val fecharCfg = esperarSeletorModelo("Controle para fechar configurações indisponível.", 15_000)
        tocar(fecharCfg)
        delay(700)
        if (nos().any { it.contentDesc.startsWith("9:16\nGuia") }) {
            // Tenta fechar novamente se o toque anterior apenas absorveu o foco
            nos().firstOrNull(::ehSeletorModeloFlow)?.let { tocar(it) }
            delay(700)
        }
        check(nos().none { it.contentDesc.startsWith("9:16\nGuia") }) { "As configurações do Flow continuam abertas." }

        // Verifica explicitamente se o Flow avisou falta de créditos antes de esperar "Gerar"
        val textosTela = todosNos().flatMap { listOf(it.texto, it.contentDesc) }.filter(String::isNotBlank).joinToString("\n")
        if (RecusaGeracao.confirmada(textosTela)) {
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
                delay(600)
            }
            if (!aguardarBotaoGerar(10_000L)) {
                val resumo = todosNos().mapNotNull { n ->
                    val lbl = n.contentDesc.ifBlank { n.texto }.replace('\n', ' ').take(40)
                    if (lbl.isBlank()) null else "$lbl(en=${n.enabled},clk=${n.clickable})"
                }.take(12).joinToString("; ")
                FabricaLog.w("FlowAuto", "Gerar não habilitou. Nós visíveis: [$resumo]")
                val textosFinais = todosNos().flatMap { listOf(it.texto, it.contentDesc) }.filter(String::isNotBlank).joinToString("\n")
                if (RecusaGeracao.confirmada(textosFinais)) {
                    error("Google Flow sem créditos disponíveis.")
                }
                error("O Flow não habilitou a geração. Verifique créditos ou se o prompt foi aceito.")
            }
        }
    }

    private suspend fun aguardarBotaoGerar(tempoMs: Long): Boolean {
        val fim = SystemClock.elapsedRealtime() + tempoMs
        while (SystemClock.elapsedRealtime() < fim) {
            if (aceitarAvisoSePresente()) continue
            if (ControlesFlow.botaoGerar(nos()) != null) return true
            if (tecladoAberto()) fecharTecladoSeAberto()
            delay(350)
        }
        return false
    }

    suspend fun gerar(prompt: String) {
        val alvo = ControlesFlow.botaoGerar(nos()) ?: error("Botão Gerar indisponível. Nenhum pedido foi enviado.")
        tocar(alvo)
        val fim = SystemClock.elapsedRealtime() + 20_000
        while (SystemClock.elapsedRealtime() < fim) {
            val atuais = todosNos()
            val texto = atuais.filterNot { it.editable }.flatMap { listOf(it.texto, it.contentDesc) }.joinToString("\n")
            check(!RecusaGeracao.confirmada(texto)) { "O Flow recusou a geração: ${texto.take(240)}" }
            if (atuais.any { it.contentDesc.contains("Gerando", true) || it.contentDesc.contains("Generating", true) } ||
                atuais.none { it.editable && it.texto.trim() == prompt.trim() }) return
            delay(400)
        }
        error("O Flow manteve o prompt no campo após Gerar. A sessão foi preservada; confira a tela antes de retomar.")
    }

    suspend fun menuDownload(cena: CenaFlowAuto) {
        projeto(cena.projeto, criarSeAusente = false)
        videos()
        tocar(esperar("O resultado desta cena não apareceu no projeto.") { it.clickable && it.contentDesc == "${cena.resultado}, 1 item" })
        esperar("O recurso não foi confirmado como vídeo Veo.") {
            it.contentDesc.startsWith("${cena.resultado}\nVeo")
        }
        botao("Mais opções")
        esperar("O menu de download está indisponível.") { it.clickable && it.contentDesc == "Baixar" }
    }

    suspend fun baixar() = botao("Baixar")

    suspend fun opcoesDownload(cena: CenaFlowAuto) {
        if (nos().none { it.contentDesc == "Baixar vídeo" }) {
            menuDownload(cena)
            baixar()
        }
        esperar("O diálogo de resolução não abriu.") { it.contentDesc == "Baixar vídeo" }
        val original = esperar("A resolução original não está disponível.") { it.contentDesc == "720p\nTamanho original" }
        val marcado = nos().any { it.checked && it.caixa.centerY in original.caixa.top..original.caixa.bottom }
        if (!marcado) tocar(original)
        esperar("A resolução original não foi confirmada.") { it.checked && it.caixa.centerY in original.caixa.top..original.caixa.bottom }
    }
}
