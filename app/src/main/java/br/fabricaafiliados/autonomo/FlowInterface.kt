package br.fabricaafiliados.autonomo

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Point
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** Controles nativos do Flow. Cada ação exige uma pós-condição; nenhuma coordenada fixa. */
internal class FlowInterface(private val svc: ShopeeAutoPosterService, private val google: String = FlowRepositorio.PACOTE_GOOGLE) {
    suspend fun nos(pkg: String = google): List<CandidatoNo> {
        if (!svc.telaLivre()) throw kotlinx.coroutines.CancellationException("Flow aguardando celular desbloqueado.")
        return svc.coletarCandidatosComMapa(pkg).first.filter { it.visible && it.enabled && it.caixa.valida }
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
        val (atuais, mapa) = svc.coletarCandidatosComMapa(pkg)
        val identidade = atuais.filter { it.visible && it.enabled && it.resourceId == c.resourceId && it.contentDesc == c.contentDesc && it.texto == c.texto && it.className == c.className }
        val atual = identidade.minByOrNull { kotlin.math.abs(it.caixa.centerX - c.caixa.centerX) + kotlin.math.abs(it.caixa.centerY - c.caixa.centerY) }
            ?: error("Controle do Flow mudou antes do toque.")
        if (c.contentDesc.isBlank() && c.texto.isBlank()) check(atual.caixa == c.caixa) { "O controle sem rótulo mudou de posição." }
        val n = mapa[atual.indice] ?: error("Controle do Flow indisponível.")
        check(n.refresh() && n.isVisibleToUser && n.isEnabled)
        check(n.viewIdResourceName.orEmpty() == c.resourceId && n.contentDescription?.toString().orEmpty() == c.contentDesc && n.text?.toString().orEmpty() == c.texto) { "Controle do Flow mudou; aguarde a interface." }
        var alvo: AccessibilityNodeInfo? = n
        repeat(3) {
            val a = alvo
            if (a != null && a.isClickable && a.isEnabled && a.performAction(AccessibilityNodeInfo.ACTION_CLICK)) { delay(700); return }
            alvo = a?.parent
        }
        gesto(c.caixa.centerX.toFloat(), c.caixa.centerY.toFloat(), pkg)
    }
    suspend fun botao(desc: String) = tocar(esperar("Controle '$desc' indisponível no Flow.") { it.contentDesc == desc && it.clickable })
    suspend fun preencher(c: CandidatoNo, texto: String, pkg: String = google) {
        val (_, mapa) = svc.coletarCandidatosComMapa(pkg)
        val n = mapa[c.indice] ?: error("Campo indisponível.")
        check(n.refresh() && n.isEditable)
        check(n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, texto)
        })) { "O campo não aceitou o texto." }
        esperar("O texto não foi confirmado.", pkg = pkg) { it.editable && it.texto == texto }
    }
    suspend fun enter(pkg: String = google) {
        val (c, m) = svc.coletarCandidatosComMapa(pkg)
        val n = c.firstOrNull { it.visible && it.editable }?.let { m[it.indice] } ?: error("Campo de confirmação indisponível.")
        check(n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)) { "O teclado não confirmou o campo." }
        delay(800)
    }
    suspend fun voltar() { check(svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)); delay(700) }
    private suspend fun gesto(x: Float, y: Float, pkg: String) {
        check(svc.rootInActiveWindow?.packageName?.toString() == pkg) { "O app alvo saiu da tela antes do gesto." }
        val tamanho = Point().also { @Suppress("DEPRECATION") svc.getSystemService(WindowManager::class.java).defaultDisplay.getRealSize(it) }
        check(x > 0 && y > 0 && x < tamanho.x && y < tamanho.y) { "O controle está fora da tela atual." }
        FabricaLog.i("FlowAuto", "Gesto em $pkg: $x,$y; tela ${tamanho.x}x${tamanho.y}.")
        val ok = withTimeoutOrNull(4_000) { suspendCancellableCoroutine<Boolean> { cont ->
            val gesto = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(Path().apply { moveTo(x, y) }, 0, 90)).build()
            val enviado = svc.dispatchGesture(gesto, object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(g: GestureDescription) { if (cont.isActive) cont.resume(true) }
                override fun onCancelled(g: GestureDescription) { if (cont.isActive) cont.resume(false) }
            }, null)
            if (!enviado && cont.isActive) cont.resume(false)
        } }
        check(ok == true) { "A interface não confirmou o gesto." }
        delay(700)
    }
    suspend fun videos() {
        val aba = esperar("Filtro de vídeos indisponível no projeto.") { it.contentDesc == "Vídeos" }
        if (!aba.selected) tocar(aba)
        esperar("O Flow não confirmou o filtro de vídeos.") { it.contentDesc == "Vídeos" && it.selected }
    }
    suspend fun projeto(nome: String, criarSeAusente: Boolean = true) {
        svc.abrirAplicativo(google); delay(1_000)
        repeat(7) {
            val lista = nos()
            if (lista.any { it.editable && it.texto == nome }) {
                confirmarNome(nome)
                return
            }
            if (lista.any { it.contentDesc == nome && !it.editable }) return
            val cartao = lista.firstOrNull { it.contentDesc.startsWith("O título do projeto é $nome,") || it.contentDesc == "O título do projeto é $nome" }
            if (cartao != null) {
                tocar(cartao)
                esperar("O projeto não abriu.") { it.contentDesc == nome && !it.editable }
                return
            }
            if (lista.any { it.contentDesc == "Novo" && it.clickable }) {
                delay(1_500)
                val existente = procurarNaLista(nome)
                if (existente != null) tocar(existente) else {
                    check(criarSeAusente) { "O projeto $nome não foi localizado. A geração existente será preservada, sem criar outro projeto." }
                    repetirScroll(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)
                    botao("Novo")
                    esperar("Novo projeto não ficou pronto.", 45_000) { it.contentDesc == "Criar" }
                    botao("Mais opções")
                    botao("Renomear")
                    preencher(esperar("Campo de nome do projeto indisponível.") { it.editable }, nome)
                    confirmarNome(nome)
                }
                esperar("O nome do projeto não foi confirmado.") { it.contentDesc == nome && !it.editable }
                return
            }
            voltar()
        }
        error("Não foi possível localizar o projeto $nome no Flow.")
    }
    private suspend fun procurarNaLista(nome: String): CandidatoNo? {
        // A parada por "nomes visiveis iguais ao ciclo anterior" era falsa: numa
        // lista com carregamento tardio, o conjunto visivel pode ficar identico
        // por um ciclo enquanto o conteudo abaixo ainda nao renderizou. A busca
        // desistia, `projeto()` criava um projeto novo e o resultado era um
        // PROJETO DUPLICADO para a mesma cena (o codigo ja tem
        // "nenhum projeto duplicado foi criado" logo abaixo, provando a intencao).
        //
        // Agora a parada exige dois sinais juntos: nenhum progresso no conteudo
        // E nenhuma rolagem aceita pelo Flow.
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
            val nomes = todos.filter { it.visible && it.contentDesc.startsWith("O título do projeto é ") }
                .map { it.contentDesc }
            ciclosSemProgresso = if (nomes == anteriores) ciclosSemProgresso + 1 else 0
            anteriores = nomes
            val rolou = mapa.values.any {
                it.isScrollable && it.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
            }
            if (!rolou && ciclosSemProgresso >= 1) return null
            if (ciclosSemProgresso >= 3) {
                FabricaLog.w("FlowInterface",
                    "A lista de projetos parou de mudar em '$nome' após $ciclosSemProgresso ciclos.")
                return null
            }
            delay(900)
        }
        error("A lista de projetos é muito longa ou mudou durante a busca; nenhum projeto duplicado foi criado.")
    }
    private suspend fun repetirScroll(acao: Int) {
        repeat(40) {
            val (_, mapa) = svc.coletarCandidatosComMapa(google)
            if (mapa.values.none { it.isScrollable && it.performAction(acao) }) return
            delay(350)
            if (nos().any { n -> n.contentDesc == "Novo" && n.clickable }) return
        }
        error("Não foi possível voltar ao início da lista de projetos.")
    }
    private suspend fun confirmarNome(nome: String) {
        val campo = esperar("Nome do projeto não foi preenchido.") { it.editable && it.texto == nome }
        val controles = nos().filter { it.clickable && it.className == "android.widget.Button" && it.contentDesc.isBlank() && it.texto.isBlank() && it.caixa.top == campo.caixa.top && it.caixa.bottom == campo.caixa.bottom }.sortedBy { it.caixa.left }
        check(controles.size == 2) { "Os controles de salvar/cancelar nome mudaram no Flow." }
        // Neste editor, o primeiro botão é ✓ e o segundo é ×. A seleção se ancora no campo de nome.
        delay(800)
        val confirmar = controles.first().caixa
        gesto(confirmar.centerX.toFloat(), confirmar.centerY.toFloat(), google)
        esperar("O nome do projeto não foi salvo.") { it.contentDesc == nome && !it.editable }
    }
    suspend fun anexar(nomeArquivo: String) {
        botao("Enviar"); botao("Imagens")
        val picker = "com.google.android.documentsui"
        val prazo = SystemClock.elapsedRealtime() + 30_000
        while (nos(picker).isEmpty() && SystemClock.elapsedRealtime() < prazo) delay(350)
        fun exato(n: CandidatoNo) = n.texto == nomeArquivo || n.contentDesc.startsWith("$nomeArquivo,")
        if (nos(picker).none(::exato)) {
            tocar(esperar("Pesquisa de arquivos indisponível.", pkg = picker) { it.resourceId.endsWith(":id/searchbar_title") }, picker)
            preencher(esperar("Campo de pesquisa indisponível.", pkg = picker) { it.editable }, nomeArquivo, picker)
            enter(picker)
            esperar("A foto exata do anúncio não apareceu no seletor.", pkg = picker, teste = ::exato)
        }
        // Revele o arquivo inteiro antes do ACTION_CLICK: parcialmente visível ele pode não aceitar
        // seleção. O gesto de contingência fica à esquerda do botão que só abre a prévia.
        repeat(3) {
            delay(800)
            val (atuais, mapa) = svc.coletarCandidatosComMapa(picker)
            val atual = atuais.singleOrNull { it.visible && exato(it) } ?: return@repeat
            mapa[atual.indice]?.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SHOW_ON_SCREEN.id)
            delay(700)
            val (seletor, novoMapa) = svc.coletarCandidatosComMapa(picker)
            val visivel = seletor.singleOrNull { it.visible && exato(it) } ?: return@repeat
            val caixa = visivel.caixa
            check(svc.rootInActiveWindow?.packageName?.toString() == picker) { "O seletor saiu da tela antes de escolher a referência." }
            val nativo = novoMapa[visivel.indice]?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true
            FabricaLog.i("FlowAuto", "Seleção nativa da referência: $nativo; limites $caixa.")
            if (!nativo) gesto(caixa.left + caixa.width / 3f, caixa.centerY.toFloat(), picker)
            delay(1_500)
            if (svc.rootInActiveWindow?.packageName?.toString() == google) {
                esperar("O Flow não confirmou o envio da referência.", 90_000) { n -> n.clickable && n.contentDesc.endsWith(", 1 item") }
                return
            }
        }
        esperar("O Flow não confirmou o envio da referência.", 90_000) { it.clickable && it.contentDesc.endsWith(", 1 item") }
    }
    suspend fun prepararGeracao(prompt: String) {
        val imagem = esperar("A referência não apareceu no projeto.") { it.clickable && it.contentDesc.endsWith(", 1 item") }
        tocar(imagem); botao("Animar")
        val campo = esperar("O Flow não abriu a animação da referência.") { it.editable }
        preencher(campo, prompt)
        tocar(esperar("Configurações de vídeo indisponíveis.") { it.clickable && it.contentDesc.startsWith("Veo 3.1 - Lite\n") })
        for (opcao in listOf("9:16\nGuia 2 de 2", "x1\nGuia 1 de 4")) {
            val n = esperar("Configuração $opcao indisponível.") { it.contentDesc == opcao }
            if (!n.selected) tocar(n)
            esperar("O Flow não confirmou $opcao.") { it.contentDesc == opcao && it.selected }
        }
        tocar(esperar("Controle para fechar configurações indisponível.") { it.clickable && it.contentDesc.startsWith("Veo 3.1 - Lite\n") })
        delay(700)
        check(nos().none { it.contentDesc.startsWith("9:16\nGuia") }) { "As configurações do Flow continuam abertas." }
        esperar("O Flow não habilitou a geração.") { it.contentDesc == "Gerar" && it.clickable }
    }
    suspend fun gerar() = botao("Gerar")
    suspend fun menuDownload(cena: CenaFlowAuto) {
        projeto(cena.projeto, criarSeAusente = false)
        videos()
        tocar(esperar("O resultado desta cena não apareceu no projeto.") { it.clickable && it.contentDesc == "${cena.resultado}, 1 item" })
        esperar("O recurso não foi confirmado como vídeo Veo.") { it.contentDesc.startsWith("${cena.resultado}\nVeo 3.1 - Lite\n") }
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
