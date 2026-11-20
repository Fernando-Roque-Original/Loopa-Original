package br.fabricaafiliados.autonomo

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import android.graphics.Bitmap
import android.graphics.Point
import android.graphics.Rect
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.view.Display
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import org.json.JSONArray
import org.json.JSONObject

class ShopeeAutoPosterService : AccessibilityService() {
    private val escopo = CoroutineScope(Dispatchers.Main.immediate + SupervisorJob())
    private var tarefa: Job? = null
    private var flowId: Long? = null
    private var filaFlow: Job? = null
    private var gravando: Gravação? = null
    private var preparacaoPublicacao: ReservaTelaPublicacao? = null
    private var telaDaMacro: ReservaTelaPublicacao? = null
    private val desbloqueioReceiver = DesbloqueioReceiver()
    private var desbloqueioRegistrado = false
    private var popupTrabalho: PopupTrabalhoOverlay? = null
    @Volatile private var popupExternoAtivo = false

    @Volatile internal var ultimoResultadoCarrinho: ResultadoValidacaoCarrinho? = null
        private set

    override fun onServiceConnected() {
        instancia = this
        if (popupTrabalho == null) popupTrabalho = PopupTrabalhoOverlay(this)
        if (!desbloqueioRegistrado) {
            ContextCompat.registerReceiver(this, desbloqueioReceiver,
                IntentFilter(Intent.ACTION_USER_PRESENT), ContextCompat.RECEIVER_EXPORTED)
            desbloqueioRegistrado = true
        }
        FabricaLog.i("ShopeeAutoPoster", "Serviço de Acessibilidade conectado (BoxDetector + Screenshot ativos).")
        // Isolar o video da postagem marca as outras midias do album como
        // IS_PENDING=1. Se o processo morrer entre o isolamento e o fim da macro,
        // esses videos ficam invisiveis para sempre na galeria. Aqui e no boot e
        // o ponto mais cedo em que da para recupera-los.
        escopo.launch {
            withContext(Dispatchers.IO) {
                runCatching { GaleriaHelper.restaurarTodos(this@ShopeeAutoPosterService) }
                if (telaLivre()) runCatching {
                    if (FilaLocal.retomarAguardandoDesbloqueio(this@ShopeeAutoPosterService) > 0) {
                        FilaLocal.atualizarAlarme(this@ShopeeAutoPosterService)
                        ResumoAgenda.atualizar(this@ShopeeAutoPosterService)
                    }
                }.onFailure { FabricaLog.w("FilaLocal", "Falha ao retomar apos conectar o servico: ${it.message}") }
            }
        }
        filaFlow?.cancel()
        filaFlow = escopo.launch {
            while (true) {
                delay(3_000)
                if (estaOcupado() || !telaLivre()) continue
                try {
                    val pendentes = FabricaDb.obter(this@ShopeeAutoPosterService).dao().geracoesFlowPendentes()
                    for (item in pendentes) {
                      try {
                        val pacote = FlowRepositorio.carregar(this@ShopeeAutoPosterService, item.id) ?: continue
                        val sessao = if (pacote.automatico) FlowAutoStore.iniciar(this@ShopeeAutoPosterService, pacote)
                            else FlowAutoStore.obter(this@ShopeeAutoPosterService, item.id)
                        // Pacotes do modo guiado anterior só entram quando o usuário solicita Retomar.
                        if (!pacote.automatico && sessao == null) continue
                        if (sessao?.cancelada == true || sessao?.ultimoErro != null || sessao?.proximaCena?.ultimoErro != null) continue
                        if (sessao?.concluida == true || pacote.motor == "local") {
                            val trabalhos = withContext(Dispatchers.IO) {
                                androidx.work.WorkManager.getInstance(this@ShopeeAutoPosterService).getWorkInfosForUniqueWork("montagem-flow-${item.id}").get()
                            }
                            if (trabalhos.any { !it.state.isFinished || it.state == androidx.work.WorkInfo.State.FAILED || it.state == androidx.work.WorkInfo.State.CANCELLED }) continue
                        }
                        if (iniciarFlow(item.id)) break
                      } catch (e: CancellationException) { throw e }
                      catch (e: Exception) { FabricaLog.w("FlowAuto", "Sessão ${item.id} preservada: ${e.message}") }
                    }
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { FabricaLog.w("FlowAuto", "Fila preservada: ${e.message}"); delay(12_000) }
            }
        }
    }

    /**
     * O Android chama isto em situacoes rotineiras, nao so quando o servico
     * morre. Antes a tarefa era cancelada aqui, o que matava a macro no meio de
     * um delay sem registrar nada: o sintoma era a macro simplesmente parar no
     * primeiro passo. Quem encerra o trabalho e onDestroy, que e definitivo.
     */
    override fun onInterrupt() {
        FabricaLog.w("ShopeeAutoPoster", "onInterrupt recebido (macro segue ativa=${tarefa?.isActive})")
    }

    override fun onDestroy() {
        preparacaoPublicacao?.liberar()
        preparacaoPublicacao = null
        telaDaMacro?.liberar()
        telaDaMacro = null
        popupTrabalho?.ocultar()
        popupTrabalho = null
        popupExternoAtivo = false
        if (desbloqueioRegistrado) {
            unregisterReceiver(desbloqueioReceiver)
            desbloqueioRegistrado = false
        }
        if (instancia === this) instancia = null
        gravando = null
        escopo.cancel()
        FabricaLog.i("ShopeeAutoPoster", "Serviço de Acessibilidade encerrado.")
        super.onDestroy()
    }

    internal fun mostrarPopupTrabalho(
        titulo: String,
        subtitulo: String,
        modo: PopupTrabalhoOverlay.Modo = PopupTrabalhoOverlay.Modo.AUTOMACAO,
    ) {
        popupExternoAtivo = false
        (popupTrabalho ?: PopupTrabalhoOverlay(this).also { popupTrabalho = it })
            .mostrar(titulo, subtitulo, modo)
    }

    internal fun atualizarPopupTrabalho(subtitulo: String, titulo: String? = null) {
        popupTrabalho?.atualizar(titulo, subtitulo)
    }

    internal fun ocultarPopupTrabalho() {
        popupExternoAtivo = false
        popupTrabalho?.ocultar()
    }

    internal fun mostrarMontagemSeLivre(subtitulo: String) {
        if (estaOcupado() || !telaLivre()) return
        popupExternoAtivo = true
        (popupTrabalho ?: PopupTrabalhoOverlay(this).also { popupTrabalho = it })
            .mostrar("Montando vídeo…", subtitulo, PopupTrabalhoOverlay.Modo.MONTAGEM)
    }

    internal fun ocultarMontagemSeLivre() {
        if (popupExternoAtivo && !estaOcupado()) {
            popupExternoAtivo = false
            popupTrabalho?.ocultar()
        }
    }

    internal fun estaOcupado(): Boolean = tarefa?.isActive == true || gravando != null || preparacaoPublicacao != null

    internal suspend fun reservarTelaPublicacao(): ReservaTelaPublicacao? = withContext(Dispatchers.Main.immediate) {
        if (instancia !== this@ShopeeAutoPosterService || estaOcupado()) null
        else ReservaTelaPublicacao(this@ShopeeAutoPosterService).also { preparacaoPublicacao = it }
    }

    internal suspend fun prepararTelaPublicacao(reserva: ReservaTelaPublicacao): DespertarAgenda.Resultado =
        withContext(Dispatchers.Main.immediate) {
            check(preparacaoPublicacao === reserva) { "A reserva da tela não está mais disponível." }
            try {
                reserva.manterTelaLigada()
                DespertarAgenda.preparar(this@ShopeeAutoPosterService).also {
                    if (it.pronta) FabricaLog.i("DespertarAgenda", it.motivo)
                    else FabricaLog.w("DespertarAgenda", it.motivo)
                }
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                val motivo = "Não foi possível preparar a tela: ${e.message}"
                FabricaLog.w("DespertarAgenda", motivo)
                DespertarAgenda.Resultado(false, motivo)
            }
        }

    internal suspend fun liberarTelaPublicacao(reserva: ReservaTelaPublicacao) = withContext(Dispatchers.Main.immediate) {
        // Depois da transferência, só o finally da macro libera a energia. A liberação
        // da preparação não pode apagar a tela enquanto os toques ainda estão rodando.
        if (preparacaoPublicacao === reserva) {
            preparacaoPublicacao = null
            reserva.liberar()
        }
    }

    internal fun iniciarFlow(id: Long): Boolean {
        if (estaOcupado() || !telaLivre() || id <= 0) return false
        flowId = id
        tarefa = escopo.launch {
            @Suppress("DEPRECATION")
            val energia = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK, "$packageName:flow")
            mostrarPopupTrabalho("NÃO MEXA · Gerando vídeo", "Preparando anúncio #$id…")
            try {
                energia.acquire(35 * 60_000L)
                OrdemGeracao.executar(this@ShopeeAutoPosterService, id)
            }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                FabricaLog.w("FlowAuto", "Anúncio $id: ${e.message}")
                FilaLocal.notificar(this@ShopeeAutoPosterService, "Flow #$id: ${e.message}")
            } finally {
                ocultarPopupTrabalho()
                if (energia.isHeld) energia.release()
                flowId = null
            }
        }
        return true
    }

    /** Ao terminar a montagem, devolve a tela do gerador para a conferência. */
    internal fun mostrarConferenciaPronta(id: Long) = escopo.launch {
        val item = withContext(Dispatchers.IO) { FabricaDb.obter(this@ShopeeAutoPosterService).dao().postagem(id) }
        if (ConclusaoVideo.podeAbrir(item?.estado, item?.videoUri, item?.aprovadaEm,
                telaLivre(), estaOcupado(), rootInActiveWindow?.packageName?.toString())) {
            runCatching { startActivity(ConclusaoVideo.intent(this@ShopeeAutoPosterService, id)) }
                .onSuccess { FabricaLog.i("Geracao", "Conferência do vídeo #$id aberta após a montagem.") }
                .onFailure { FabricaLog.w("Geracao", "Vídeo #$id pronto; abra pela notificação: ${it.message}") }
        }
    }

    /** Diagnóstico ADB: só abre biblioteca, procura álbum e marca um vídeo. Nunca publica. */
    internal fun testarSelecaoGaleria(id: Long, apenasLista: Boolean = false): Boolean {
        if (estaOcupado() || !telaLivre()) return false
        tarefa = escopo.launch {
            var isolado = false
            mostrarPopupTrabalho("NÃO MEXA · Testando Galeria", "Abrindo biblioteca da Shopee…")
            try {
                val item = withContext(Dispatchers.IO) { FabricaDb.obter(this@ShopeeAutoPosterService).dao().postagem(id) }
                    ?: error("Postagem ausente.")
                check(item.estado in setOf(Estado.APROVADO.name, Estado.AGENDADO.name, Estado.CONFERIR_PUBLICACAO.name)) {
                    "Conﬁra e aprove o vídeo antes do teste de seleção."
                }
                GaleriaHelper.isolarParaPostagem(this@ShopeeAutoPosterService, item.videoUri)
                isolado = true
                val passos = MacroPadraoShopee.obterPassos().take(6)
                check(passos.map { it.seletor.removePrefix("box:") } ==
                    listOf("live_video", "criar", "biblioteca", "seletor_album", "album_fabrica", "selecionar_video"))
                val engine = MacroEngine(this@ShopeeAutoPosterService, modoTesteSeguro = true)
                if (!apenasLista) {
                    reiniciarAplicativo(MacroPadraoShopee.PACOTE_SHOPEE)
                }
                for (passo in if (apenasLista) passos.drop(4) else passos) {
                    engine.executar(MacroPadraoShopee.PACOTE_SHOPEE, passo, mapOf("VIDEO" to item.videoUri.orEmpty()))
                    delay(passo.esperaMs)
                }
                FabricaLog.i("GaleriaTeste", "OK: vídeo #$id selecionado; teste encerrado sem avançar ou publicar.")
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) { FabricaLog.w("GaleriaTeste", "Falha: ${e.message}")
            } finally {
                ocultarPopupTrabalho()
                if (isolado) GaleriaHelper.restaurarTodos(this@ShopeeAutoPosterService)
            }
        }
        return true
    }

    internal fun flowEmExecucao(id: Long) = flowId == id && tarefa?.isActive == true

    internal suspend fun cancelarFlow(id: Long) {
        if (flowId == id) tarefa?.cancelAndJoin()
    }

    internal fun telaLivre() = getSystemService(PowerManager::class.java).isInteractive &&
        !getSystemService(KeyguardManager::class.java).isKeyguardLocked

    internal fun raizAlvo(pacote: String): AccessibilityNodeInfo? {
        if (!telaLivre()) return null
        val root = rootInActiveWindow
        if (root != null && root.packageName?.toString() == pacote) return root
        return windows.firstNotNullOfOrNull { win ->
            win.root?.takeIf { it.packageName?.toString() == pacote }
        }
    }

    internal suspend fun fecharShopeeEVoltar() {
        performGlobalAction(GLOBAL_ACTION_HOME)
        delay(600)
        val intent = Intent(this, PainelActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(intent)
    }

    /**
     * Tamanho real da tela em pixels, **sempre na orientação vertical**.
     *
     * `defaultDisplay.getRealSize()` devolve as dimensões no referencial rotacionado
     * do display: com o aparelho deitado ele retorna `2340x1080` num Redmi Note 8.
     * Como todas as coordenadas da macro são frações de tela (0..1) e a Shopee é
     * usada em retrato, aceitar o valor rotacionado transpunha silenciosamente cada
     * box — o toque caía a centenas de pixels do alvo e a macro "errava" sem log.
     *
     * Aqui a orientação é fixada em retrato: a maior dimensão é sempre a altura.
     */
    internal fun tamanhoTela(): Point {
        val bruto = Point().also {
            @Suppress("DEPRECATION")
            getSystemService(WindowManager::class.java).defaultDisplay.getRealSize(it)
        }
        if (bruto.x == 0 || bruto.y == 0) return Point(1080, 2340)
        // Retrato sempre: largura = menor lado, altura = maior lado.
        val largura = minOf(bruto.x, bruto.y)
        val altura = maxOf(bruto.x, bruto.y)
        return Point(largura, altura)
    }

    internal fun abrirAplicativo(pacote: String) {
        check(telaLivre()) { "Desbloqueie o aparelho." }
        val i = packageManager.getLaunchIntentForPackage(pacote) ?: error("O aplicativo alvo não tem uma tela inicial disponível.")
        startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED))
    }

    internal suspend fun reiniciarAplicativo(pacote: String, timeoutMs: Long = 45_000L) {
        require(pacote == MacroPadraoShopee.PACOTE_SHOPEE) { "Home ainda não homologada para $pacote." }
        require(timeoutMs > 0)
        check(telaLivre()) { "Desbloqueie o aparelho para preparar a Shopee." }
        atualizarPopupTrabalho("Conferindo tela inicial da Shopee…")
        val inicio = SystemClock.elapsedRealtime()
        var voltas = 0
        var relancou = false
        var voltouAoLauncher = false
        var assinaturaAnterior: List<String>? = null
        var desdeRelancamento = inicio
        if (rootInActiveWindow?.packageName?.toString() != pacote) abrirAplicativo(pacote)
        try {
            while (SystemClock.elapsedRealtime() - inicio < timeoutMs) {
                check(telaLivre()) { "A tela foi bloqueada; preparação da Shopee interrompida." }
                val ativo = rootInActiveWindow?.packageName?.toString()
                val (nos, _) = coletarCandidatosComMapa(pacote, apenasJanelaAtiva = true)
                val assinatura = listOf(ativo.orEmpty()) + nos.filter { it.visible }.map {
                    "${it.resourceId}|${it.texto}|${it.contentDesc}|${it.caixa}|${it.enabled}"
                }
                // Splash e transições não autorizam navegação: a árvore precisa permanecer
                // igual em duas leituras antes de cada decisão, inclusive depois de Voltar.
                if (assinatura != assinaturaAnterior) {
                    assinaturaAnterior = assinatura
                    delay(600)
                    continue
                }
                when (ReinicioShopee.decidir(ativo, nos, voltas, relancou)) {
                    ReinicioShopee.Acao.PRONTO -> {
                        FabricaLog.i("ReinicioShopee", "Home confirmada por metadado live_video; voltas=$voltas relancou=$relancou.")
                        return
                    }
                    ReinicioShopee.Acao.PRESERVAR -> error(
                        "Shopee com edição ou confirmação pendente. Salve ou descarte o rascunho manualmente e tente novamente; estado preservado.")
                    ReinicioShopee.Acao.AMBIGUO -> error("Home da Shopee ambígua: mais de uma aba Live e Vídeo; estado preservado.")
                    ReinicioShopee.Acao.VOLTAR -> {
                        check(rootInActiveWindow?.packageName?.toString() == pacote &&
                            performGlobalAction(GLOBAL_ACTION_BACK)) { "A Shopee não aceitou Voltar; estado preservado." }
                        voltas++
                        FabricaLog.i("ReinicioShopee", "Voltar $voltas/${ReinicioShopee.MAX_VOLTAS}; aguardando pós-condição.")
                        assinaturaAnterior = null
                        delay(1_000)
                    }
                    ReinicioShopee.Acao.RELANCAR -> {
                        val intent = packageManager.getLaunchIntentForPackage(pacote)
                            ?: error("A Shopee não oferece tela inicial para relançar.")
                        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                        startActivity(intent)
                        relancou = true
                        desdeRelancamento = SystemClock.elapsedRealtime()
                        assinaturaAnterior = null
                        FabricaLog.i("ReinicioShopee", "Teto de Voltar alcançado; relançamento limpo, aguardando home.")
                        delay(1_000)
                    }
                    ReinicioShopee.Acao.AGUARDAR -> {
                        if (!voltouAoLauncher && voltas > 0 && ativo != pacote &&
                            SystemClock.elapsedRealtime() - desdeRelancamento > 7_000) {
                            check(performGlobalAction(GLOBAL_ACTION_HOME)) { "Não foi possível abrir a tela inicial do Android." }
                            abrirAplicativo(pacote)
                            voltouAoLauncher = true
                            assinaturaAnterior = null
                            FabricaLog.i("ReinicioShopee", "Shopee fora do primeiro plano; HOME e reabertura com revalidação.")
                        }
                        delay(400)
                    }
                }
            }
            error("A home da Shopee (Live e Vídeo) não foi confirmada em ${timeoutMs / 1000}s. Nenhum passo da macro foi iniciado.")
        } catch (e: CancellationException) { throw e
        } catch (e: Exception) {
            FabricaLog.w("ReinicioShopee", e.message ?: "Falha ao preparar a home da Shopee.")
            throw e
        }
    }

    /**
     * Coleta todos os nós visíveis das janelas do pacote alvo e converte em [CandidatoNo]
     * preservando referência para os [AccessibilityNodeInfo] originais.
     */
    internal fun coletarCandidatosComMapa(pacote: String, apenasJanelaAtiva: Boolean = false): Pair<List<CandidatoNo>, Map<Int, AccessibilityNodeInfo>> {
        val raizes = buildList {
            if (apenasJanelaAtiva) {
                rootInActiveWindow?.takeIf { it.packageName?.toString() == pacote && it.refresh() }?.let { add(it) }
                return@buildList
            }
            raizAlvo(pacote)?.let { if (it.refresh()) add(it) }
            for (win in windows) {
                win.root?.let { r ->
                    if (r.packageName?.toString() == pacote && !contains(r) && r.refresh()) add(r)
                }
            }
        }
        if (raizes.isEmpty()) return emptyList<CandidatoNo>() to emptyMap()

        val fila = ArrayDeque<Triple<AccessibilityNodeInfo, List<String>, Int?>>().apply {
            raizes.forEach { add(Triple(it, emptyList(), null)) }
        }
        val candidatos = ArrayList<CandidatoNo>(128)
        val mapa = HashMap<Int, AccessibilityNodeInfo>(128)
        var idx = 0

        while (fila.isNotEmpty() && idx < 4000) {
            val (n, ancestrais, ancestralAcionavel) = fila.removeFirst()
            val acionavel = if (n.isClickable && n.isEnabled) idx else ancestralAcionavel
            val r = Rect().apply(n::getBoundsInScreen)
            val cand = CandidatoNo(
                indice = idx,
                resourceId = n.viewIdResourceName.orEmpty(),
                texto = n.text?.toString().orEmpty(),
                contentDesc = n.contentDescription?.toString().orEmpty(),
                hintText = n.hintText?.toString().orEmpty(),
                className = n.className?.toString().orEmpty(),
                caixa = CaixaPx.deRect(r),
                clickable = n.isClickable,
                editable = n.isEditable,
                visible = n.isVisibleToUser,
                enabled = n.isEnabled,
                password = n.isPassword,
                resourceIdsAncestrais = ancestrais,
                checkable = n.isCheckable,
                checked = n.isChecked,
                selected = n.isSelected,
                stateDescription = n.stateDescription?.toString().orEmpty(),
                indiceAcionavel = acionavel,
            )
            candidatos.add(cand)
            mapa[idx] = n
            idx++
            val ids = n.viewIdResourceName?.takeIf(String::isNotBlank)?.let { ancestrais + it } ?: ancestrais
            for (i in 0 until n.childCount) n.getChild(i)?.let { fila.addLast(Triple(it, ids, acionavel)) }
        }
        return candidatos to mapa
    }

    /**
     * Inspeciona qual elemento da árvore de acessibilidade está sob o toque `(xPx, yPx)`.
     * Usado pela calibração visual ([CalibracaoOverlayView]).
     */
    internal fun inspecionarElementoNoPonto(pacote: String, xPx: Float, yPx: Float): CandidatoNo? {
        val (candidatos, _) = coletarCandidatosComMapa(pacote)
        return BoxDetector.encontrarMenorCandidatoNoPonto(candidatos, xPx, yPx)
    }

    // ---------------------------------------------------------------------
    // Calibração remota (comandada por `adb shell am broadcast`)
    // ---------------------------------------------------------------------

    /** Registro acumulado das capturas remotas, gravado em calibracao_auto.json. */
    private val resultadosCalibracao = LinkedHashMap<String, JSONObject>()

    /**
     * Captura o box [nomeBox] da tela atual e persiste as coordenadas reais.
     *
     * Diferente da calibração por toque, aqui a busca é feita pelos metadados já
     * conhecidos do box (resource-id, textos, content-desc, classe) combinados com
     * a expectativa espacial derivada da calibração de referência. Isso permite
     * corrigir a posição de cada elemento sem intervenção humana.
     */
    internal fun calibrarBoxRemoto(nomeBox: String, pacote: String) {
        escopo.launch {
            val tela = tamanhoTela()
            val definicao = BoxRepositorio.obter(this@ShopeeAutoPosterService, nomeBox)
            if (definicao == null) {
                FabricaLog.w(CalibracaoRemotaReceiver.TAG, "Box '$nomeBox' não existe no catálogo padrão.")
                return@launch
            }

            val capturado = withContext(Dispatchers.Default) {
                capturarBoxPorMetadados(nomeBox, definicao, pacote, tela.x, tela.y)
            }

            if (capturado == null) {
                FabricaLog.w(
                    CalibracaoRemotaReceiver.TAG,
                    "Box '$nomeBox' NÃO encontrado na tela atual do pacote $pacote. " +
                        "Verifique se a tela correta está aberta."
                )
                registrarResultado(nomeBox, sucesso = false, detalhe = "elemento ausente na tela", caixaPx = null, tela = tela)
                return@launch
            }

            val (cand, caixa) = capturado
            val normX = caixa.left.toFloat() / tela.x
            val normY = caixa.top.toFloat() / tela.y
            val normW = caixa.width.toFloat() / tela.x
            val normH = caixa.height.toFloat() / tela.y

            // A calibração só pode corrigir GEOMETRIA e acrescentar metadados.
            // Os campos de segurança (exigirMetadado, pularSeIds, usarGestoDireto,
            // corAlvoRgb, templateArquivo) continuam vindo do catálogo: uma captura
            // feita na tela errada já gravou o id 'tv_media_hint' em live_video e
            // 'check' em proximo_galeria, envenenando a detecção seguinte.
            val atualizado = definicao.copy(
                pacote = pacote,
                x = normX.coerceIn(0f, 1f),
                y = normY.coerceIn(0f, 1f),
                w = normW.coerceIn(0.001f, 1f),
                h = normH.coerceIn(0.001f, 1f),
                // Só incorpora um id novo se ele for um id de verdade (contém ":id/").
                // Isso barra ids genéricos como "check" ou "title", que se repetem
                // dezenas de vezes na mesma tela e não identificam nada.
                resourceIds = (definicao.resourceIds + listOfNotNull(
                    cand.resourceId.takeIf { it.contains(":id/") }
                )).filter { it.isNotBlank() }.distinct(),
                // Texto/desc do elemento capturado entram como reforço, nunca como
                // substituição dos rótulos já validados do catálogo.
                textos = (definicao.textos + listOfNotNull(cand.texto.ifBlank { null }))
                    .filter { it.isNotBlank() }.distinct(),
                contentDescs = (definicao.contentDescs + listOfNotNull(cand.contentDesc.ifBlank { null }))
                    .filter { it.isNotBlank() }.distinct(),
                classes = (definicao.classes + cand.className)
                    .filter { it.isNotBlank() }.distinct(),
                atualizadoEm = System.currentTimeMillis(),
            )
            BoxRepositorio.salvar(this@ShopeeAutoPosterService, atualizado)

            // Template visual do recorte: dá ao detector uma segunda via independente
            // da árvore de acessibilidade, essencial em botões desenhados em Canvas.
            runCatching {
                val bmp = capturarTelaBitmap()
                if (bmp != null) {
                    val recorte = recortarBitmap(bmp, caixa)
                    bmp.recycle()
                    if (recorte != null) {
                        val arquivo = BoxRepositorio.salvarTemplateBitmap(
                            this@ShopeeAutoPosterService, nomeBox, recorte
                        )
                        recorte.recycle()
                        if (arquivo != null) {
                            BoxRepositorio.salvar(
                                this@ShopeeAutoPosterService,
                                BoxRepositorio.obter(this@ShopeeAutoPosterService, nomeBox)!!
                                    .copy(templateArquivo = arquivo)
                            )
                        }
                    }
                }
            }

            FabricaLog.i(
                CalibracaoRemotaReceiver.TAG,
                "✅ Box '$nomeBox' calibrado: px=(${caixa.left},${caixa.top} ${caixa.width}x${caixa.height}) " +
                    "norm=(${"%.4f".format(normX)},${"%.4f".format(normY)} ${"%.4f".format(normW)}x${"%.4f".format(normH)}) " +
                    "id='${cand.resourceId}' texto='${cand.texto.take(40)}' classe=${cand.className}"
            )
            registrarResultado(nomeBox, sucesso = true, detalhe = cand.resourceId.ifBlank { cand.texto }, caixaPx = caixa, tela = tela)
        }
    }

    /**
     * Registra um box a partir de coordenadas em pixels medidas no aparelho.
     *
     * É o caminho para controles que a Shopee desenha em Canvas e **não expõe**
     * na árvore de acessibilidade — caso do switch "Rótulo de conteúdo gerado
     * por IA". Sem isto, o passo não teria como ser ancorado por id/texto e
     * dependeria só da coordenada de fallback do catálogo.
     */
    internal fun calibrarBoxPorPixel(
        nomeBox: String,
        px: Int,
        py: Int,
        pw: Int,
        ph: Int,
        corRgb: Int?,
        usarGesto: Boolean,
    ) {
        escopo.launch {
            val tela = tamanhoTela()
            if (px < 0 || py < 0 || pw <= 0 || ph <= 0 || px + pw > tela.x || py + ph > tela.y) {
                FabricaLog.w(
                    CalibracaoRemotaReceiver.TAG,
                    "Coordenadas inválidas para '$nomeBox': ($px,$py ${pw}x$ph) na tela ${tela.x}x${tela.y}."
                )
                return@launch
            }
            val base = BoxRepositorio.obter(this@ShopeeAutoPosterService, nomeBox)
            if (base == null) {
                FabricaLog.w(CalibracaoRemotaReceiver.TAG, "Box '$nomeBox' não existe no catálogo.")
                return@launch
            }
            val atualizado = base.copy(
                x = px.toFloat() / tela.x,
                y = py.toFloat() / tela.y,
                w = pw.toFloat() / tela.x,
                h = ph.toFloat() / tela.y,
                // O catálogo decide as travas; aqui só corrigimos geometria e a
                // cor-alvo quando o chamador mediu uma cor de verdade.
                corAlvoRgb = corRgb ?: base.corAlvoRgb,
                usarGestoDireto = usarGesto || base.usarGestoDireto,
                atualizadoEm = System.currentTimeMillis(),
            )
            BoxRepositorio.salvar(this@ShopeeAutoPosterService, atualizado)
            FabricaLog.i(
                CalibracaoRemotaReceiver.TAG,
                "✅ Box '$nomeBox' registrado por pixel: ($px,$py ${pw}x$ph) " +
                    "norm=(${"%.4f".format(atualizado.x)},${"%.4f".format(atualizado.y)} " +
                    "${"%.4f".format(atualizado.w)}x${"%.4f".format(atualizado.h)})" +
                    (corRgb?.let { " cor=#${"%06X".format(it and 0xFFFFFF)}" } ?: "")
            )
            registrarResultado(nomeBox, sucesso = true, detalhe = "pixel-medido", caixaPx = CaixaPx(px, py, px + pw, py + ph), tela = tela)
        }
    }

    private fun capturarBoxPorMetadados(
        nomeBox: String,
        definicao: BoxDefinicao,
        pacote: String,
        larguraTela: Int,
        alturaTela: Int,
    ): Pair<CandidatoNo, CaixaPx>? {
        val (candidatos, _) = coletarCandidatosComMapa(pacote)
        if (candidatos.isEmpty()) {
            FabricaLog.w(CalibracaoRemotaReceiver.TAG, "Árvore vazia para '$pacote': nenhuma janela legível.")
            return null
        }

        // Reaproveita o mesmo motor de pontuação usado em tempo de execução:
        // o que for capturado aqui é exatamente o que a macro achará depois.
        val resultado = BoxDetector.detectarPorAcessibilidade(
            definicao = definicao,
            candidatos = candidatos,
            larguraTela = larguraTela,
            alturaTela = alturaTela,
            nosOriginais = emptyMap(),
            inicioMs = SystemClock.elapsedRealtime(),
        )
        if (resultado == null) {
            // Diagnóstico: mostra quem estava na tela para o usuário perceber que
            // abriu o lugar errado, em vez de um genérico "não encontrado".
            val amostra = candidatos.asSequence()
                .filter { it.visible && (it.resourceId.isNotBlank() || it.texto.isNotBlank()) }
                .take(6)
                .joinToString("; ") { "${it.resourceId.substringAfterLast('/').ifBlank { it.texto.take(18) }}" }
            FabricaLog.w(
                CalibracaoRemotaReceiver.TAG,
                "Box '$nomeBox' não casou em ${candidatos.size} nós. " +
                    "ids/textos vistos na tela: [$amostra]. " +
                    "Confira se a tela correta está aberta."
            )
            return null
        }

        val cand = candidatos.getOrNull(resultado.indiceCandidato) ?: return null
        if (!cand.caixa.valida) return null

        // Recusa calibração baseada apenas em "classe parecida + lugar parecido".
        // Foi assim que a grade da galeria entregou o TextView 'check' de uma
        // miniatura no lugar do botão "Próximo": o resultado parecia plausível e
        // era gravado como se fosse medição real. Só aceitamos capturas ancoradas
        // em id, texto ou content-desc.
        val ancorada = when (resultado.metodo) {
            MetodoDeteccao.ACCESSIBILITY_ID,
            MetodoDeteccao.ACCESSIBILITY_TEXT,
            MetodoDeteccao.ACCESSIBILITY_DESC -> true
            else -> false
        }
        if (!ancorada) {
            FabricaLog.w(
                CalibracaoRemotaReceiver.TAG,
                "Box '$nomeBox' recusado: casou só por ${resultado.metodo.name} " +
                    "(candidato id='${cand.resourceId}' texto='${cand.texto.take(30)}'). " +
                    "Abra a tela correta antes de calibrar."
            )
            return null
        }

        return cand to cand.caixa.recortarNaTela(larguraTela, alturaTela)
    }

    /** Despeja a árvore de acessibilidade atual em JSON para inspeção no host. */
    internal fun despejarArvoreRemota(pacote: String) {
        escopo.launch {
            val (candidatos, _) = withContext(Dispatchers.Default) { coletarCandidatosComMapa(pacote) }
            val tela = tamanhoTela()
            val arr = JSONArray()
            for (c in candidatos) {
                if (!c.visible) continue
                arr.put(
                    JSONObject().apply {
                        put("idx", c.indice)
                        put("id", c.resourceId)
                        put("texto", c.texto)
                        put("desc", c.contentDesc)
                        put("hint", c.hintText)
                        put("classe", c.className)
                        put("l", c.caixa.left); put("t", c.caixa.top)
                        put("r", c.caixa.right); put("b", c.caixa.bottom)
                        put("clicavel", c.clickable)
                        put("editavel", c.editable)
                        put("visivel", c.visible)
                        put("habilitado", c.enabled)
                        put("senha", c.password)
                        put("ancestrais", JSONArray(c.resourceIdsAncestrais))
                        put("marcavel", c.checkable)
                        put("marcado", c.checked)
                        put("selecionado", c.selected)
                        put("estado", c.stateDescription)
                    }
                )
            }
            val obj = JSONObject().apply {
                put("pacote", pacote)
                put("tela", JSONArray(listOf(tela.x, tela.y)))
                put("total", arr.length())
                put("nos", arr)
            }
            gravarArquivoCalibracao("arvore_${pacote.replace('.', '_')}.json", obj.toString(2))
            FabricaLog.i(
                CalibracaoRemotaReceiver.TAG,
                "Árvore de '$pacote' despejada: ${arr.length()} nós visíveis de ${candidatos.size} totais."
            )
        }
    }

    /** Grava o resumo consolidado da calibração vigente. */
    internal fun listarCalibracaoRemota() {
        escopo.launch {
            val tela = tamanhoTela()
            val todos = withContext(Dispatchers.Default) { BoxRepositorio.obterTodos(this@ShopeeAutoPosterService) }
            val arr = JSONArray()
            for ((nome, b) in todos) {
                arr.put(
                    JSONObject().apply {
                        put("nome", nome)
                        put("x", b.x.toDouble()); put("y", b.y.toDouble())
                        put("w", b.w.toDouble()); put("h", b.h.toDouble())
                        put("pxL", (b.x * tela.x).roundToInt())
                        put("pxT", (b.y * tela.y).roundToInt())
                        put("pxW", (b.w * tela.x).roundToInt())
                        put("pxH", (b.h * tela.y).roundToInt())
                        put("ids", JSONArray(b.resourceIds))
                        put("textos", JSONArray(b.textos))
                        put("classe", JSONArray(b.classes))
                        put("template", b.templateArquivo ?: "")
                        put("exigirMetadado", b.exigirMetadado)
                    }
                )
            }
            val calibradosUsuario = todos.keys.filter { nome ->
                BoxRepositorio.obter(this@ShopeeAutoPosterService, nome)?.atualizadoEm?.let { it > 0 } == true
            }
            val obj = JSONObject().apply {
                put("tela", JSONArray(listOf(tela.x, tela.y)))
                put("total", arr.length())
                put("boxes", arr)
                put("resultadosRemotos", JSONObject(resultadosCalibracao as Map<*, *>))
                put("calibrados", JSONArray(calibradosUsuario))
            }
            gravarArquivoCalibracao("calibracao_auto.json", obj.toString(2))
            FabricaLog.i(CalibracaoRemotaReceiver.TAG, "Resumo de calibração gravado: ${arr.length()} boxes.")
        }
    }

    private fun registrarResultado(
        nomeBox: String,
        sucesso: Boolean,
        detalhe: String,
        caixaPx: CaixaPx?,
        tela: android.graphics.Point,
    ) {
        resultadosCalibracao[nomeBox] = JSONObject().apply {
            put("sucesso", sucesso)
            put("detalhe", detalhe)
            put("tela", JSONArray(listOf(tela.x, tela.y)))
            if (caixaPx != null) {
                put("l", caixaPx.left); put("t", caixaPx.top)
                put("w", caixaPx.width); put("h", caixaPx.height)
                put("norm", JSONArray(listOf(
                    caixaPx.left.toDouble() / tela.x, caixaPx.top.toDouble() / tela.y,
                    caixaPx.width.toDouble() / tela.x, caixaPx.height.toDouble() / tela.y,
                )))
            }
            put("quando", System.currentTimeMillis())
        }
        listarCalibracaoRemota()
    }

    private fun gravarArquivoCalibracao(nome: String, conteudo: String) {
        runCatching {
            File(filesDir, nome).writeText(conteudo)
            FabricaLog.i(CalibracaoRemotaReceiver.TAG, "Arquivo gravado: ${File(filesDir, nome).absolutePath}")
        }.onFailure { e ->
            FabricaLog.w(CalibracaoRemotaReceiver.TAG, "Falha ao gravar $nome: ${e.message}")
        }
    }

    private fun recortarBitmap(origem: Bitmap, caixa: CaixaPx): Bitmap? {
        val c = caixa.recortarNaTela(origem.width, origem.height)
        if (!c.valida) return null
        return runCatching { Bitmap.createBitmap(origem, c.left, c.top, c.width, c.height) }.getOrNull()
    }

    /**
     * Detecta um box nomeado (carregado de [BoxRepositorio] / [MacroPadraoShopee.BOXES_PADRAO])
     * usando AccessibilityNodeInfo, Template Matching / Cor, Coordenadas Relativas e OCR.
     */
    internal suspend fun detectarBox(
        nomeBox: String,
        pacote: String = MacroPadraoShopee.PACOTE_SHOPEE,
        timeoutMs: Long = 3_500L,
        fallbackX: Float = 0f,
        fallbackY: Float = 0f,
    ): ResultadoBox? {
        val base = BoxRepositorio.obter(this, nomeBox) ?: BoxDefinicao(
            nome = nomeBox,
            pacote = pacote,
            x = (fallbackX - 0.05f).coerceIn(0f, 0.9f),
            y = (fallbackY - 0.025f).coerceIn(0f, 0.95f),
            w = if (fallbackX in 0.001f..0.999f) 0.10f else 0f,
            h = if (fallbackY in 0.001f..0.999f) 0.05f else 0f,
            textos = listOf(nomeBox),
        )
        val definicao = if (!base.temCoordenadaValida && fallbackX in 0.001f..0.999f && fallbackY in 0.001f..0.999f) {
            base.copy(
                pacote = pacote,
                x = (fallbackX - 0.05f).coerceIn(0f, 0.9f),
                y = (fallbackY - 0.025f).coerceIn(0f, 0.95f),
                w = 0.10f,
                h = 0.05f,
            )
        } else {
            base.copy(pacote = pacote)
        }
        return detectarBox(definicao, pacote, timeoutMs)
    }

    /**
     * Executa o pipeline completo de detecção por box com polling de acessibilidade
     * e cascata de fallbacks (Template/Cor -> Coordenadas Relativas -> OCR).
     */
    internal suspend fun detectarBox(
        definicao: BoxDefinicao,
        pacote: String = definicao.pacote,
        timeoutMs: Long = 3_500L,
    ): ResultadoBox? {
        val inicio = System.currentTimeMillis()
        val tela = tamanhoTela()
        val prazo = inicio + timeoutMs.coerceAtLeast(300L)

        // Fase 1: polling rápido da árvore de acessibilidade até timeoutMs
        var ultimosCandidatos: List<CandidatoNo> = emptyList()
        var ultimoMapa: Map<Int, AccessibilityNodeInfo> = emptyMap()
        while (System.currentTimeMillis() <= prazo) {
            val (cands, mapa) = coletarCandidatosComMapa(pacote)
            ultimosCandidatos = cands
            ultimoMapa = mapa
            val achado = BoxDetector.detectarPorAcessibilidade(
                definicao = definicao,
                candidatos = cands,
                larguraTela = tela.x,
                alturaTela = tela.y,
                nosOriginais = mapa,
                inicioMs = inicio,
            )
            if (achado != null) {
                FabricaLog.i("BoxDetector", achado.descricaoLog())
                FabricaLog.sessaoAtual.registrarDeteccaoBox(definicao.nome, true, achado.metodo.name)
                return achado
            }
            if (System.currentTimeMillis() + 200L > prazo) break
            delay(200L)
        }

        // Fase 2: screenshot + Template Matching / Cor Visual + Fallback Coordenadas / OCR
        val precisaImagem = definicao.templateArquivo != null || definicao.corAlvoRgb != null
        val screenshot = if (precisaImagem) capturarTelaBitmap() else null
        val template = if (screenshot != null && definicao.templateArquivo != null) {
            BoxRepositorio.carregarTemplateBitmap(this, definicao.templateArquivo)
        } else null

        val resultado = try {
            BoxDetector.detectar(
                definicao = definicao,
                candidatos = ultimosCandidatos,
                larguraTela = tela.x,
                alturaTela = tela.y,
                nosOriginais = ultimoMapa,
                templateBitmap = template,
                screenshotBitmap = screenshot,
                ocrTextoExtra = null,
                permitirFallbackCoordenada = definicao.temCoordenadaValida,
            ) ?: run {
                // Último recurso: OCR visual via IA caso screenshot esteja disponível
                val bmpOcr = screenshot ?: capturarTelaBitmap()
                val textoOcr = if (bmpOcr != null) executarOcrVisualOpcional(bmpOcr) else ""
                if (bmpOcr !== screenshot) bmpOcr?.recycle()
                BoxDetector.detectarPorOcrFallback(
                    definicao = definicao,
                    candidatos = ultimosCandidatos,
                    ocrTextoExtra = textoOcr,
                    larguraTela = tela.x,
                    alturaTela = tela.y,
                    nosOriginais = ultimoMapa,
                    inicioMs = inicio,
                )
            }
        } finally {
            template?.recycle()
            screenshot?.recycle()
        }

        FabricaLog.sessaoAtual.registrarDeteccaoBox(
            nomeBox = definicao.nome,
            encontrado = resultado != null,
            metodo = resultado?.metodo?.name,
        )
        if (resultado == null) {
            salvarScreenshotFalha("box_${definicao.nome}")
        }
        return resultado
    }

    /**
     * Captura a tela atual usando API oficial do AccessibilityService (Android 11+ / API 30+).
     * Retorna um Bitmap ARGB_8888 em software pronto para leitura de pixels e gravação PNG.
     */
    internal suspend fun capturarTelaBitmap(): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return withTimeoutOrNull(4_000L) {
            suspendCancellableCoroutine<Bitmap?> { cont ->
                try {
                    takeScreenshot(
                        Display.DEFAULT_DISPLAY,
                        mainExecutor,
                        object : TakeScreenshotCallback {
                            override fun onSuccess(screenshot: ScreenshotResult) {
                                val bmp = try {
                                    val hw = Bitmap.wrapHardwareBuffer(
                                        screenshot.hardwareBuffer,
                                        screenshot.colorSpace
                                    )
                                    val copia = hw?.copy(Bitmap.Config.ARGB_8888, false)
                                    hw?.recycle()
                                    copia
                                } catch (e: Exception) {
                                    FabricaLog.w("Screenshot", "Falha ao converter HardwareBuffer: ${e.message}")
                                    null
                                } finally {
                                    runCatching { screenshot.hardwareBuffer.close() }
                                }
                                if (cont.isActive) cont.resume(bmp) else bmp?.recycle()
                            }

                            override fun onFailure(errorCode: Int) {
                                FabricaLog.w("Screenshot", "takeScreenshot falhou com código $errorCode")
                                if (cont.isActive) cont.resume(null)
                            }
                        }
                    )
                } catch (e: Exception) {
                    FabricaLog.w("Screenshot", "Exceção ao solicitar takeScreenshot: ${e.message}")
                    if (cont.isActive) cont.resume(null)
                }
            }
        }
    }

    /**
     * Salva automaticamente um screenshot em PNG quando ocorre falha em alguma etapa.
     */
    internal suspend fun salvarScreenshotFalha(etapa: String): File? = salvarScreenshot(etapa, falha = true)

    internal suspend fun salvarScreenshotEvidencia(etapa: String): File? = salvarScreenshot(etapa, falha = false)

    private suspend fun salvarScreenshot(etapa: String, falha: Boolean): File? {
        val bmp = capturarTelaBitmap() ?: return null
        return withContext(Dispatchers.IO) {
            try {
                val pasta = File(getExternalFilesDir("screenshots") ?: File(filesDir, "screenshots"), "").apply { mkdirs() }
                val slug = etapa.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(40)
                val ts = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(Date())
                val arquivo = File(pasta, "${if (falha) "falha" else "evidencia"}_${slug}_$ts.png")
                FileOutputStream(arquivo).use { out ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 90, out)
                }
                if (falha) FabricaLog.sessaoAtual.registrarScreenshot(arquivo)
                else FabricaLog.i("Screenshot", "Evidência $etapa: ${arquivo.absolutePath}")
                arquivo
            } catch (e: Exception) {
                FabricaLog.w("Screenshot", "Erro ao gravar screenshot de falha ($etapa): ${e.message}")
                null
            } finally {
                bmp.recycle()
            }
        }
    }

    /**
     * Extrai todos os textos visíveis nas janelas do aplicativo alvo (para OCR/validação de carrinho).
     */
    internal fun extrairTextosVisiveis(pacote: String = MacroPadraoShopee.PACOTE_SHOPEE): List<String> {
        val (candidatos, _) = coletarCandidatosComMapa(pacote)
        return buildList {
            for (c in candidatos) {
                if (!c.visible || c.password) continue
                if (c.texto.isNotBlank()) add(c.texto.trim())
                if (c.contentDesc.isNotBlank()) add(c.contentDesc.trim())
            }
        }.distinct()
    }

    /**
     * Valida o carrinho laranja na tela da Shopee combinando textos visíveis,
     * verificação visual da cor laranja Shopee e OCR via IA caso necessário.
     */
    internal suspend fun validarCarrinhoLaranja(
        tituloProduto: String,
        pacote: String = MacroPadraoShopee.PACOTE_SHOPEE,
    ): ResultadoValidacaoCarrinho {
        val textos = extrairTextosVisiveis(pacote)
        val bmp = capturarTelaBitmap()
        return try {
            var resultado = BoxDetector.validarCarrinhoLaranja(
                tituloProduto = tituloProduto,
                textosVisiveis = textos,
                ocrTextoVisual = "",
                screenshot = bmp,
            )
            // Se o texto da árvore de acessibilidade não trouxe o nome do produto, tenta OCR visual via IA
            if (!resultado.valido && bmp != null) {
                val ocrExtra = executarOcrVisualOpcional(bmp)
                if (ocrExtra.isNotBlank()) {
                    resultado = BoxDetector.validarCarrinhoLaranja(
                        tituloProduto = tituloProduto,
                        textosVisiveis = textos,
                        ocrTextoVisual = ocrExtra,
                        screenshot = bmp,
                    )
                }
            }
            ultimoResultadoCarrinho = resultado
            if (!resultado.valido) {
                FabricaLog.sessaoAtual.registrarFalha("carrinho_laranja_divergente", resultado.motivo)
                salvarScreenshotFalha("carrinho_laranja")
            }
            resultado
        } finally {
            bmp?.recycle()
        }
    }

    private suspend fun executarOcrVisualOpcional(bmp: Bitmap): String = withContext(Dispatchers.IO) {
        try {
            val cfg = FabricaDb.obter(this@ShopeeAutoPosterService).dao().config() ?: return@withContext ""
            if (cfg.credencialAlias.isBlank() || cfg.modelo.isBlank()) return@withContext ""
            val chave = Segredos(this@ShopeeAutoPosterService).ler(cfg.credencialAlias)
            val reduzido = Bitmap.createScaledBitmap(bmp, 540, (bmp.height * 540 / bmp.width.coerceAtLeast(1)).coerceAtLeast(1), true)
            val bytes = ByteArrayOutputStream().use { baos ->
                reduzido.compress(Bitmap.CompressFormat.JPEG, 78, baos)
                baos.toByteArray()
            }
            if (reduzido !== bmp) reduzido.recycle()
            ClienteIa(Provedor.valueOf(cfg.provedor), cfg.modelo, cfg.endpoint, chave)
                .extrairTextoOcr(bytes, "image/jpeg")
        } catch (e: Exception) {
            FabricaLog.w("BoxDetector", "OCR visual opcional ignorado: ${e.message}")
            ""
        }
    }

    @Volatile private var sucessoObservado: Boolean = false

    internal fun executarMacro(id: Long, vars: Map<String, String> = emptyMap()): Boolean =
        executarMacro(id, vars, false, aoTerminar = null)

    internal suspend fun cancelarMacro() {
        tarefa?.cancelAndJoin()
    }

    /**
     * Executa a macro de publicacao e reporta o desfecho.
     *
     * [aoTerminar] recebe `Result.success(true)` se a Shopee confirmou o rascunho
     * ou publicacao via notificacao observada na tela (paridade com o desktop).
     */
    internal fun executarMacro(
        id: Long,
        vars: Map<String, String>,
        modoTesteSeguro: Boolean = false,
        reservaTela: ReservaTelaPublicacao? = null,
        aoTerminar: ((Result<Boolean>) -> Unit)?,
    ): Boolean {
        if (tarefa?.isActive == true || gravando != null) return false
        if (reservaTela != null && preparacaoPublicacao !== reservaTela) return false
        if (preparacaoPublicacao != null && preparacaoPublicacao !== reservaTela) return false
        if (reservaTela != null) {
            preparacaoPublicacao = null
            telaDaMacro = reservaTela
        }
        sucessoObservado = false
        ultimoResultadoCarrinho = null
        tarefa = escopo.launch {
            val inicioMacro = System.currentTimeMillis()
            mostrarPopupTrabalho("NÃO MEXA · Publicando", "Iniciando automação…")
            val desfecho: Result<Boolean> = try {
                val dao = FabricaDb.obter(this@ShopeeAutoPosterService).dao()
                val macro = dao.macro(id) ?: error("Macro não encontrada.")
                FabricaLog.i("ShopeeAutoPoster", "Iniciando macro '${macro.nome}' (id=$id) pacote=${macro.pacote}")
                atualizarPopupTrabalho("Abrindo ${macro.nome}…", "NÃO MEXA · ${macro.nome.take(18)}")
                MacroEngine(this@ShopeeAutoPosterService, modoTesteSeguro).reproduzir(macro, dao.passos(id), vars)
                val duracao = System.currentTimeMillis() - inicioMacro
                FabricaLog.sessaoAtual.registrarEtapa(
                    "macro_${macro.nome}",
                    duracao,
                    true,
                    "sucessoObservado=$sucessoObservado | boxes=${String.format(Locale.ROOT, "%.1f%%", FabricaLog.sessaoAtual.taxaSucessoBoxes())}"
                )
                FilaLocal.notificar(this@ShopeeAutoPosterService, "Macro concluída: ${macro.nome}.")
                Result.success(sucessoObservado)
            } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                val m = "O elemento ou a tela esperada não apareceu."
                FabricaLog.sessaoAtual.registrarFalha("timeout_macro", m)
                salvarScreenshotFalha("timeout_macro")
                FilaLocal.notificar(this@ShopeeAutoPosterService, m)
                Result.failure(IllegalStateException(m, e))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = e.message ?: "A macro foi interrompida."
                FabricaLog.sessaoAtual.registrarFalha("erro_macro", msg)
                salvarScreenshotFalha("erro_macro")
                FilaLocal.notificar(this@ShopeeAutoPosterService, msg)
                Result.failure(e)
            } finally {
                ocultarPopupTrabalho()
                reservaTela?.liberar()
                if (telaDaMacro === reservaTela) telaDaMacro = null
            }
            if (aoTerminar != null) withContext(Dispatchers.Main.immediate) { aoTerminar(desfecho) }
        }
        return true
    }

    internal fun testarPasso(pacote: String, passo: PassoMacro): Boolean {
        if (estaOcupado()) return false
        tarefa = escopo.launch {
            mostrarPopupTrabalho("NÃO MEXA · Testando passo", passo.seletor.ifBlank { passo.tipo })
            try {
                abrirAplicativo(pacote)
                MacroEngine(this@ShopeeAutoPosterService).executar(pacote, passo)
                FilaLocal.notificar(this@ShopeeAutoPosterService, "Passo executado.")
            } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                salvarScreenshotFalha("testar_passo_timeout")
                FilaLocal.notificar(this@ShopeeAutoPosterService, "O elemento ou a tela esperada não apareceu.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                salvarScreenshotFalha("testar_passo_erro")
                FilaLocal.notificar(this@ShopeeAutoPosterService, e.message ?: "O passo foi interrompido.")
            } finally {
                ocultarPopupTrabalho()
            }
        }
        return true
    }

    internal fun iniciarGravacao(pacote: String): Boolean {
        if (estaOcupado() || pacote == packageName || !telaLivre()) return false
        gravando = Gravação(pacote)
        return true
    }

    internal fun terminarGravacao(): List<PassoMacro> = (gravando?.passos?.toList() ?: emptyList()).also { gravando = null }

    override fun onAccessibilityEvent(evento: AccessibilityEvent) {
        if (evento.packageName?.toString() == "com.shopee.br") {
            if (evento.eventType == AccessibilityEvent.TYPE_NOTIFICATION_STATE_CHANGED ||
                evento.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                for (t in evento.text) {
                    val str = t.toString().lowercase()
                    if (str.contains("rascunho") || str.contains("salvo") ||
                        str.contains("publicado") || str.contains("postado") ||
                        str.contains("sucesso") || str.contains("enviado")) {
                        sucessoObservado = true
                        FabricaLog.i("ShopeeAutoPoster", "Confirmação da Shopee observada na tela/notificação: '$t'")
                    }
                }
            }
        }
        val g = gravando ?: return
        if (evento.packageName?.toString() != g.pacote || g.passos.size >= 100 || raizAlvo(g.pacote) == null) return
        val n = evento.source ?: return
        val agora = SystemClock.elapsedRealtime()
        if (agora < g.ignorarAte) return
        val tela = tamanhoTela()
        val r = Rect().apply(n::getBoundsInScreen)
        if (!r.intersect(0, 0, tela.x, tela.y) || n.isPassword) return
        val passo = when (evento.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED -> {
                val id = n.viewIdResourceName
                val texto = n.text?.toString()?.take(180)?.takeIf { !n.isEditable && it.isNotBlank() }
                    ?: n.contentDescription?.toString()?.take(180)?.takeIf(String::isNotBlank)
                when {
                    !id.isNullOrBlank() -> PassoMacro(tipo = TipoPasso.CLICK_NODE_ID.name, seletor = id)
                    texto != null -> PassoMacro(tipo = TipoPasso.CLICK_NODE_TEXT.name, seletor = texto)
                    else -> PassoMacro(tipo = TipoPasso.CLICK_COORD.name, x = r.exactCenterX() / tela.x,
                        y = r.exactCenterY() / tela.y, duracaoMs = 85)
                }
            }
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> {
                val dy = evento.scrollDeltaY
                if (abs(dy.toLong()) < 8 || agora - g.ultimaRolagem < 550) return
                g.ultimaRolagem = agora
                val cima = (r.top + r.height() * .25f) / tela.y
                val baixo = (r.top + r.height() * .75f) / tela.y
                val x = r.exactCenterX() / tela.x
                PassoMacro(tipo = TipoPasso.SWIPE.name, x = x, x2 = x, y = if (dy > 0) baixo else cima,
                    y2 = if (dy > 0) cima else baixo)
            }
            else -> return
        }
        registrar(g, passo, agora)
    }

    internal fun registrarGesto(passo: PassoMacro) {
        val g = gravando ?: return
        if (g.passos.size >= 100 || raizAlvo(g.pacote) == null) return
        escopo.launch {
            val agora = SystemClock.elapsedRealtime()
            g.ignorarAte = agora + passo.duracaoMs + 600
            try {
                MacroEngine(this@ShopeeAutoPosterService).executar(g.pacote, passo)
                if (gravando === g) registrar(g, passo, agora)
            } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                FilaLocal.notificar(this@ShopeeAutoPosterService, "O gesto não encontrou o app selecionado.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                FilaLocal.notificar(this@ShopeeAutoPosterService, "O Android não executou o gesto.")
            }
        }
    }

    private fun registrar(g: Gravação, passo: PassoMacro, agora: Long) {
        if (g.passos.isNotEmpty()) {
            val pausa = (agora - g.anterior - g.passos.last().duracaoMs).coerceIn(0, 120_000)
            g.passos[g.passos.lastIndex] = g.passos.last().copy(esperaMs = pausa)
        }
        g.passos.add(passo)
        g.anterior = agora
    }

    private class Gravação(
        val pacote: String,
        val passos: MutableList<PassoMacro> = mutableListOf(),
        var anterior: Long = 0,
        var ultimaRolagem: Long = 0,
        var ignorarAte: Long = 0,
    )

    companion object {
        @Volatile internal var instancia: ShopeeAutoPosterService? = null
            private set
    }
}
