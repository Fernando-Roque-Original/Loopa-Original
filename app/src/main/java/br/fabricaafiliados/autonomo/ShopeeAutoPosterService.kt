package br.fabricaafiliados.autonomo

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.ActivityManager
import android.app.KeyguardManager
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import android.graphics.Bitmap
import android.graphics.Path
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
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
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
    private var recuperandoPublicacoes = true
    private var buscaNoturna = false
    private var buscaFarmacao = false
    private val capturaMutex = Mutex()
    private var ultimaCapturaMs = 0L
    private data class CapturaTela(val bitmap: Bitmap?, val erro: Int? = null)
    private var flowId: Long? = null
    private var filaFlow: Job? = null
    private var gravando: Gravação? = null
    private var preparacaoPublicacao: ReservaTelaPublicacao? = null
    private var telaDaMacro: ReservaTelaPublicacao? = null
    private val desbloqueioReceiver = DesbloqueioReceiver()
    private var desbloqueioRegistrado = false
    private var popupTrabalho: PopupTrabalhoOverlay? = null
    private val bolhaShopee by lazy { BolhaShopee(this) { enviarPaginaAbertaParaLoopa() } }
    @Volatile private var enviandoDaBolha = false

    /** Envios da bolha no dia, para o contador "+ Loopa · N". */
    private fun enviadosHojePelaBolha(somar: Int = 0): Int {
        val prefs = getSharedPreferences("bolha_shopee", MODE_PRIVATE)
        val hoje = java.time.LocalDate.now().toString()
        val atual = if (prefs.getString("dia", null) == hoje) prefs.getInt("enviados", 0) else 0
        if (somar != 0) prefs.edit().putString("dia", hoje).putInt("enviados", atual + somar).apply()
        return atual + somar
    }
    @Volatile private var popupExternoAtivo = false

    @Volatile internal var ultimoResultadoCarrinho: ResultadoValidacaoCarrinho? = null
        private set

    override fun onServiceConnected() {
        instancia = this
        // Sem isto a MIUI mata o processo em segundo plano e a acessibilidade cai junto.
        GuardiaoServico.manterVivo(this)
        if (popupTrabalho == null) popupTrabalho = PopupTrabalhoOverlay(this, aoCancelarFila = { cancelarFilaInteira() }) { pararAutomacao() }
        // O MIUI reinicia o serviço com a Shopee já aberta; sem novo evento de janela a bolha não voltaria.
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            atualizarBolhaShopee(runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull())
        }, 1_500L)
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
          try {
            withContext(Dispatchers.IO) {
                MacroPadraoShopee.garantirMacroPadrao(this@ShopeeAutoPosterService)
                FabricaDb.obter(this@ShopeeAutoPosterService).dao().recuperarExecucoesInterrompidas(
                    "Execução interrompida. Confira na Shopee antes de repetir a publicação.")
                ModoNoturno.agendar(this@ShopeeAutoPosterService)
                PostagemEmMassa.garantirAgendado(this@ShopeeAutoPosterService)
                FabricaDb.obter(this@ShopeeAutoPosterService).dao().recuperarBuscasNoturnas(System.currentTimeMillis())
                runCatching { GaleriaHelper.restaurarTodos(this@ShopeeAutoPosterService) }
                if (telaLivre()) runCatching {
                    if (FilaLocal.retomarAguardandoDesbloqueio(this@ShopeeAutoPosterService) > 0) {
                        FilaLocal.atualizarAlarme(this@ShopeeAutoPosterService)
                        ResumoAgenda.atualizar(this@ShopeeAutoPosterService)
                    }
                }.onFailure { FabricaLog.w("FilaLocal", "Falha ao retomar apos conectar o servico: ${it.message}") }
            }
          } finally { recuperandoPublicacoes = false }
        }
        filaFlow?.cancel()
        filaFlow = escopo.launch {
            while (true) {
                delay(3_000)
                try {
                    withContext(Dispatchers.IO) { FilaLocal.avancar(this@ShopeeAutoPosterService) }
                    if (estaOcupado()) continue
                    val pendentes = listOfNotNull(FabricaDb.obter(this@ShopeeAutoPosterService).dao().producaoAtual()
                        ?.takeIf { it.estado == Estado.AGUARDANDO_FLOW.name })
                    for (item in pendentes) {
                      try {
                        val pacote = FlowRepositorio.carregar(this@ShopeeAutoPosterService, item.id) ?: continue
                        val sessao = if (pacote.automatico) FlowAutoStore.iniciar(this@ShopeeAutoPosterService, pacote)
                            else FlowAutoStore.obter(this@ShopeeAutoPosterService, item.id)
                        // Pacotes do modo guiado anterior só entram quando o usuário solicita Retomar.
                        if (!pacote.automatico && sessao == null) continue
                        if (sessao?.cancelada == true || sessao?.ultimoErro != null || sessao?.proximaCena?.ultimoErro != null) continue
                        // Montagem de clipe já concluído ou motor local roda em segundo plano via FilaLocal.avancar (sem precisar desbloquear tela).
                        if (sessao?.concluida == true || pacote.motor == "local") continue
                        if (!telaLivre() && !item.modoNoturno) continue
                        if (iniciarFlow(item.id, despertar = item.modoNoturno)) break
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
        GuardiaoServico.liberar(this)
        preparacaoPublicacao?.liberar()
        preparacaoPublicacao = null
        telaDaMacro?.liberar()
        telaDaMacro = null
        wakeLockCalibracao?.let { if (it.isHeld) runCatching { it.release() } }
        wakeLockCalibracao = null
        popupTrabalho?.ocultar()
        popupTrabalho = null
        bolhaShopee.ocultar()
        PopupFarmacaoOverlay.ocultar()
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
        (popupTrabalho ?: PopupTrabalhoOverlay(this, aoCancelarFila = { cancelarFilaInteira() }) { pararAutomacao() }.also { popupTrabalho = it })
            .mostrar(titulo, subtitulo, modo)
    }

    /**
     * Mostra a bolha "+ Loopa" só com a Shopee em primeiro plano e sem automação
     * rodando. Janelas do sistema, do teclado e da própria Loopa não mudam o estado.
     */
    private fun atualizarBolhaShopee(pacote: String?) {
        if (pacote.isNullOrBlank() || pacote == packageName || pacote == "com.android.systemui" ||
            tecladoAberto()) return
        if (pacote == MacroPadraoShopee.PACOTE_SHOPEE && !estaOcupado()) {
            bolhaShopee.mostrar()
            bolhaShopee.contador(enviadosHojePelaBolha())
        } else if (!enviandoDaBolha) {
            bolhaShopee.ocultar()
        }
    }

    /** Toque na bolha: produto vai para a fila em espera; loja abre seu catálogo para importação. */
    private fun enviarPaginaAbertaParaLoopa() {
        if (enviandoDaBolha || estaOcupado()) return
        enviandoDaBolha = true
        bolhaShopee.estado("Pegando link…")
        escopo.launch {
            val pacote = MacroPadraoShopee.PACOTE_SHOPEE
            var sucesso = false
            val mensagem = try {
                val ui = FlowInterface(this@ShopeeAutoPosterService, pacote)
                // Produto normal/afiliado ou vitrine de loja, com destino definido antes de copiar o link.
                val limite = SystemClock.elapsedRealtime() + 6_000
                var pagina = PaginaBolhaShopee.identificar(ui.nos(pacote), tamanhoTela().x)
                    ?: error("Abra a página de um produto ou de uma loja na Shopee e toque de novo.")
                while (pagina.compartilhar == null && pagina.menu == null && SystemClock.elapsedRealtime() < limite) {
                    delay(300)
                    pagina = PaginaBolhaShopee.identificar(ui.nos(pacote), tamanhoTela().x) ?: pagina
                }
                val nome = pagina
                val compartilhar = pagina.compartilhar ?: run {
                    ui.tocar(checkNotNull(pagina.menu) { "Não achei o botão Compartilhar desta página." }, pacote)
                    ui.esperar("A Shopee não mostrou Compartilhar no menu da loja.", 6_000, pacote, PaginaLojaShopee::ehCompartilhar)
                }
                ui.tocar(compartilhar, pacote)
                val copiar = ui.esperar("A Shopee não mostrou Copiar Link.", 10_000, pacote) {
                    it.texto.equals("Copiar Link", true) || it.contentDesc.equals("Copiar Link", true)
                }
                ui.tocar(copiar, pacote)
                val link = LinkShopee.doTexto(LeituraLinkNoturno.ler(this@ShopeeAutoPosterService))
                    ?: error("A Shopee não copiou um link válido.")
                PaginaBolhaShopee.validarLink(nome.tipo, link)
                // Fecha a sheet de compartilhar se ela ainda estiver aberta, mantendo o usuário na Shopee.
                delay(250)
                val rotulos = ui.nos(pacote).flatMap { listOf(it.texto, it.contentDesc) }
                if (PoliticaBolhaShopee.sheetCompartilharAberta(rotulos)) {
                    performGlobalAction(GLOBAL_ACTION_BACK)
                }
                if (nome.tipo == PaginaBolhaShopee.Tipo.LOJA) {
                    bolhaShopee.ocultar()
                    startActivity(Intent(this@ShopeeAutoPosterService, PainelActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        putExtra("link_loja", link.toString())
                        putExtra(PaginaBolhaShopee.EXTRA_BUSCAR_LOJA_DIRETO, true)
                    })
                    val total = enviadosHojePelaBolha(somar = 1)
                    bolhaShopee.contador(total)
                    sucesso = true
                    FabricaLog.i("BolhaShopee", "Loja enviada para importação pela bolha.")
                    "🏪 Loja enviada para importação."
                } else {
                    // Apenas adiciona na fila em espera; nunca autoriza nem dispara produção.
                    FilaCompartilhamento.enfileirar(this@ShopeeAutoPosterService, link.toString(), nome.titulo)
                    val item = PainelActivity.processarFilaCompartilhamentoSincrono(this@ShopeeAutoPosterService)
                    val total = enviadosHojePelaBolha(somar = 1)
                    bolhaShopee.contador(total)
                    sucesso = true
                    FabricaLog.i("BolhaShopee", "Produto adicionado à fila em espera pela bolha: $link (postagem ${item?.id})")
                    PoliticaBolhaShopee.mensagemConfirmacao(total)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                FabricaLog.w("BolhaShopee", "Falha ao enviar pela bolha: ${e.message}")
                e.message ?: "Não foi possível pegar o link."
            } finally {
                enviandoDaBolha = false
                bolhaShopee.estado(null)
            }
            withContext(Dispatchers.Main) {
                val duracao = if (sucesso) android.widget.Toast.LENGTH_SHORT else android.widget.Toast.LENGTH_LONG
                android.widget.Toast.makeText(this@ShopeeAutoPosterService, mensagem, duracao).show()
            }
        }
    }

    /** Botão Parar do controle flutuante: cancela a automação em andamento. */
    internal fun pararAutomacao() {
        FabricaLog.i("ShopeeAutoPoster", "Automação interrompida pelo operador.")
        escopo.launch { tarefa?.cancelAndJoin() }
        ocultarPopupTrabalho()
        // A fila reinicia a próxima automação em segundos; ela nasce pausada e
        // espera o operador tocar em Continuar (ocultar() libera a pausa, por isso
        // a pausa é reaplicada depois dele, na mesma fila da thread principal).
        android.os.Handler(android.os.Looper.getMainLooper()).post { PausaAutomacao.pausar() }
    }

    /** Botão Cancelar: interrompe a automação e devolve a fila inteira para "em espera". */
    internal fun cancelarFilaInteira() {
        FabricaLog.i("ShopeeAutoPoster", "Fila cancelada pelo operador.")
        ocultarPopupTrabalho()
        escopo.launch {
            // Marca a fila antes de cancelar a tarefa: ao terminar ela não acha o que retomar.
            val total = runCatching { FilaLocal.cancelarFila(this@ShopeeAutoPosterService) }.getOrDefault(0)
            tarefa?.cancelAndJoin()
            PausaAutomacao.continuar()
            ocultarPopupTrabalho()
            android.widget.Toast.makeText(this@ShopeeAutoPosterService,
                "Fila cancelada: $total vídeo(s) em espera. Toque em Começar na Loopa para retomar.",
                android.widget.Toast.LENGTH_LONG).show()
        }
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
        (popupTrabalho ?: PopupTrabalhoOverlay(this, aoCancelarFila = { cancelarFilaInteira() }) { pararAutomacao() }.also { popupTrabalho = it })
            .mostrar("Montando vídeo…", subtitulo, PopupTrabalhoOverlay.Modo.MONTAGEM)
    }

    internal fun ocultarMontagemSeLivre() {
        if (popupExternoAtivo && !estaOcupado()) {
            popupExternoAtivo = false
            popupTrabalho?.ocultar()
        }
    }

    internal fun estaOcupado(): Boolean = recuperandoPublicacoes || buscaNoturna || buscaFarmacao || tarefa?.isActive == true || gravando != null || preparacaoPublicacao != null

    internal fun prontoParaMacros(): Boolean = instancia === this && escopo.isActive &&
        runCatching {
            // Sem tela livre, o fluxo agendado ainda precisa poder despertar o aparelho.
            serviceInfo != null && (!telaLivre() || rootInActiveWindow?.refresh() == true)
        }.getOrDefault(false)

    internal suspend fun reservarTelaPublicacao(): ReservaTelaPublicacao? = withContext(Dispatchers.Main.immediate) {
        if (!prontoParaMacros() || estaOcupado()) null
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

    internal fun iniciarFlow(id: Long, despertar: Boolean = false): Boolean {
        if (!prontoParaMacros()) return false
        if (estaOcupado() || (!telaLivre() && !despertar) || id <= 0) return false
        val apagarAoFinal = despertar && !telaLivre()
        flowId = id
        tarefa = escopo.launch {
            @Suppress("DEPRECATION")
            val energia = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK, "$packageName:flow")
            mostrarPopupTrabalho("NÃO MEXA · Gerando vídeo", "Preparando anúncio #$id…")
            try {
                energia.acquire(35 * 60_000L)
                VolumeAutomacao.zerar(this@ShopeeAutoPosterService)
                if (despertar) {
                    val tela = DespertarAgenda.preparar(this@ShopeeAutoPosterService)
                    if (!tela.pronta) {
                        val pacote = requireNotNull(FlowRepositorio.carregar(this@ShopeeAutoPosterService, id))
                        FlowAutoStore.iniciar(this@ShopeeAutoPosterService, pacote)
                        FlowAutoStore.alterar(this@ShopeeAutoPosterService, id, pacote.versao) { it.copy(ultimoErro = tela.motivo) }
                        error(tela.motivo)
                    }
                }
                OrdemGeracao.executar(this@ShopeeAutoPosterService, id)
            }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                FabricaLog.w("FlowAuto", "Anúncio $id: ${e.message}")
                if (despertar) ModoNoturno.status(this@ShopeeAutoPosterService, "Vídeo #$id: ${e.message}")
                else FilaLocal.notificar(this@ShopeeAutoPosterService, "Flow #$id: ${e.message}")
            } finally {
                ocultarPopupTrabalho()
                if (energia.isHeld) energia.release()
                flowId = null
                if (apagarAoFinal) desligarTela()
                escopo.launch(Dispatchers.IO) { runCatching { FilaLocal.avancar(this@ShopeeAutoPosterService) } }
            }
        }
        return true
    }

    internal fun iniciarLimpezaFlow(todasContas: Boolean = false): Boolean {
        if (!prontoParaMacros()) return false
        if (estaOcupado() || !telaLivre()) return false
        if (packageManager.getLaunchIntentForPackage(FlowRepositorio.PACOTE_GOOGLE) == null) return false
        tarefa = escopo.launch {
            @Suppress("DEPRECATION")
            val energia = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK, "$packageName:limpeza-flow")
            mostrarPopupTrabalho(
                "NÃO MEXA · Limpando Flow",
                if (todasContas) "Limpando todas as contas do Google Flow…" else "Limpando conta atual do Google Flow…",
            )
            try {
                energia.acquire(20 * 60_000L)
                VolumeAutomacao.zerar(this@ShopeeAutoPosterService)
                val res = LimpezaFlow.executar(this@ShopeeAutoPosterService, todasContas = todasContas)
                val resumo = "Google Flow limpo: ${res.projetosExcluidos} projeto(s) excluído(s) em ${res.contasLimpas} conta(s)." +
                    if (res.sessoesLocaisLimpas > 0) " ${res.sessoesLocaisLimpas} cache(s) local(is) removido(s)." else ""
                FilaLocal.notificar(this@ShopeeAutoPosterService, resumo)
                runCatching {
                    val voltar = Intent(this@ShopeeAutoPosterService, PainelActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    startActivity(voltar)
                }
            } catch (e: CancellationException) {
                FilaLocal.notificar(this@ShopeeAutoPosterService, "Limpeza do Google Flow interrompida.")
                throw e
            } catch (e: Exception) {
                FabricaLog.w("LimpezaFlow", "Falha na limpeza do Flow: ${e.message}")
                FilaLocal.notificar(this@ShopeeAutoPosterService, "Limpeza do Flow: ${e.message.orEmpty().take(180)}")
            } finally {
                ocultarPopupTrabalho()
                if (energia.isHeld) energia.release()
            }
        }
        return true
    }

    /** Ao terminar a montagem, devolve a tela do gerador para a conferência. */
    internal fun mostrarConferenciaPronta(id: Long) = escopo.launch {
        val item = withContext(Dispatchers.IO) { FabricaDb.obter(this@ShopeeAutoPosterService).dao().postagem(id) }
        if (item?.modoNoturno == true) return@launch
        if (ConclusaoVideo.podeAbrir(item?.estado, item?.videoUri, item?.aprovadaEm,
                telaLivre(), estaOcupado(), rootInActiveWindow?.packageName?.toString())) {
            runCatching { startActivity(ConclusaoVideo.intent(this@ShopeeAutoPosterService, id)) }
                .onSuccess { FabricaLog.i("Geracao", "Conferência do vídeo #$id aberta após a montagem.") }
                .onFailure { FabricaLog.w("Geracao", "Vídeo #$id pronto; abra pela notificação: ${it.message}") }
        }
    }

    /** Diagnóstico ADB: só abre biblioteca, procura álbum e marca um vídeo. Nunca publica. */
    internal fun testarSelecaoGaleria(id: Long, apenasLista: Boolean = false): Boolean {
        if (!prontoParaMacros()) return false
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
                VolumeAutomacao.zerar(this@ShopeeAutoPosterService)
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

    internal fun iniciarBuscaNoturna(slot: Long): Boolean {
        if (!prontoParaMacros()) return false
        if (estaOcupado()) return false
        val apagarAoFinal = !telaLivre()
        buscaNoturna = true
        tarefa = escopo.launch {
            @Suppress("DEPRECATION")
            val energia = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK, "$packageName:garimpo-noturno")
            mostrarPopupTrabalho("Modo noturno", "Selecionando um produto para sua conferência…")
            try {
                energia.acquire(7 * 60_000L)
                VolumeAutomacao.zerar(this@ShopeeAutoPosterService)
                ModoNoturno.executar(this@ShopeeAutoPosterService, slot)
            } finally {
                buscaNoturna = false
                ocultarPopupTrabalho()
                if (energia.isHeld) energia.release()
                if (apagarAoFinal) desligarTela()
            }
        }
        return true
    }

    internal suspend fun cancelarBuscaNoturna() { if (buscaNoturna) tarefa?.cancelAndJoin() }

    internal suspend fun buscarFarmacao(sessao: Long, verificar: () -> Unit, aceitar: (Produto) -> Boolean): ProdutoGarimpado? =
        withContext(Dispatchers.Main.immediate) {
            check(prontoParaMacros() && !estaOcupado()) { "Celular ocupado ou acessibilidade indisponível." }
            buscaFarmacao = true
            val busca = escopo.async {
                @Suppress("DEPRECATION")
                val energia = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK, "$packageName:garimpo-farmacao")
                mostrarPopupTrabalho("Farmação", "Buscando um produto nas listas oficiais da Shopee…")
                try {
                    energia.acquire(7 * 60_000L)
                    verificar()
                    val tela = DespertarAgenda.preparar(this@ShopeeAutoPosterService)
                    check(tela.pronta) { tela.motivo }
                    withTimeout(6 * 60_000L) { GarimpoNoturno.buscar(this@ShopeeAutoPosterService, sessao + System.currentTimeMillis(), aceitar, verificar) }
                } finally {
                    buscaFarmacao = false
                    ocultarPopupTrabalho()
                    if (energia.isHeld) energia.release()
                }
            }
            tarefa = busca
            try { busca.await() } finally { if (busca.isActive) busca.cancelAndJoin() }
        }

    internal suspend fun cancelarBuscaFarmacao() { if (buscaFarmacao) tarefa?.cancelAndJoin() }

    internal suspend fun cancelarFlow(id: Long) {
        if (flowId == id) tarefa?.cancelAndJoin()
    }

    internal fun telaLivre() = getSystemService(PowerManager::class.java).isInteractive &&
        !getSystemService(KeyguardManager::class.java).isKeyguardLocked

    internal fun tecladoAberto(): Boolean =
        windows.any { it.type == android.view.accessibility.AccessibilityWindowInfo.TYPE_INPUT_METHOD }

    internal fun raizAlvo(pacote: String): AccessibilityNodeInfo? {
        if (!telaLivre()) return null
        val root = rootInActiveWindow
        if (root != null && root.packageName?.toString() == pacote) return root
        return windows.firstNotNullOfOrNull { win ->
            win.root?.takeIf { it.packageName?.toString() == pacote }
        }
    }

    internal suspend fun despacharGesto(
        x1: Float,
        y1: Float,
        x2: Float,
        y2: Float,
        duracaoMs: Long,
    ): Boolean {
        PausaAutomacao.aguardarLiberacao()
        if (listOf(x1, y1, x2, y2).any { it !in 0f..1f }) return false
        val tela = tamanhoTela()
        fun escalar(v: Float, limite: Int) = (v * (limite - 1)).roundToInt().toFloat()
        val path = Path().apply {
            moveTo(escalar(x1, tela.x), escalar(y1, tela.y))
            if (x1 != x2 || y1 != y2) lineTo(escalar(x2, tela.x), escalar(y2, tela.y))
        }
        val dur = duracaoMs.coerceIn(50L, 2_000L)
        val gesto = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, dur))
            .build()
        return withTimeoutOrNull(dur + 4_000L) {
            suspendCancellableCoroutine { c ->
                val callback = object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        if (c.isActive) c.resume(true)
                    }
                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        if (c.isActive) c.resume(false)
                    }
                }
                val despachado = dispatchGesture(gesto, callback, null)
                if (!despachado && c.isActive) c.resume(false)
            }
        } ?: true
    }

    private fun coletarCandidatosRecentes(): Pair<List<CandidatoNo>, Map<Int, AccessibilityNodeInfo>> {
        val raizes = buildList {
            rootInActiveWindow?.takeIf {
                it.packageName?.toString() != packageName && it.refresh()
            }?.let { add(it) }
            for (win in windows) {
                val r = win.root ?: continue
                val pkg = r.packageName?.toString()
                if (pkg != null && pkg != packageName && !contains(r) && r.refresh()) {
                    add(r)
                }
            }
        }
        if (raizes.isEmpty()) return emptyList<CandidatoNo>() to emptyMap()

        val fila = ArrayDeque<AccessibilityNodeInfo>().apply { raizes.forEach(::add) }
        val candidatos = ArrayList<CandidatoNo>(64)
        val mapa = HashMap<Int, AccessibilityNodeInfo>(64)
        var idx = 0
        while (fila.isNotEmpty() && idx < 1200) {
            val n = fila.removeFirst()
            val r = Rect().apply(n::getBoundsInScreen)
            candidatos += CandidatoNo(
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
            )
            mapa[idx] = n
            idx++
            for (i in 0 until n.childCount) n.getChild(i)?.let(fila::add)
        }
        return candidatos to mapa
    }

    private fun dispensarNoRecentes(no: AccessibilityNodeInfo?): Boolean {
        var atual: AccessibilityNodeInfo? = no
        repeat(5) {
            val alvo = atual ?: return false
            if (!alvo.refresh()) return false
            val acaoFechar = alvo.actionList.firstOrNull { acao ->
                acao.id == AccessibilityNodeInfo.ACTION_DISMISS || RecentesShopee.ehAcaoFechar(acao.label)
            }
            if (acaoFechar != null && alvo.performAction(acaoFechar.id)) {
                return true
            }
            atual = alvo.parent
        }
        return false
    }

    /**
     * Fecha a Shopee se ela estiver aberta (primeiro plano ou nos aplicativos recentes)
     * para garantir abertura limpa antes da macro e saída limpa após a navegação final.
     */
    internal suspend fun fecharShopeeSeAberta(pacote: String = MacroPadraoShopee.PACOTE_SHOPEE): Boolean {
        if (!telaLivre()) return false
        var fechouCard = false
        try {
            if (rootInActiveWindow?.packageName?.toString() == pacote) {
                performGlobalAction(GLOBAL_ACTION_HOME)
                delay(650)
            }
            if (performGlobalAction(GLOBAL_ACTION_RECENTS)) {
                delay(900)
                val tela = tamanhoTela()
                var assinaturaAnterior: String? = null
                for (tentativa in 0 until 5) {
                    if (!telaLivre()) break
                    val (nos, mapa) = coletarCandidatosRecentes()
                    var card = RecentesShopee.encontrarCardShopee(nos, tela.x, tela.y)
                    if (card != null) {
                        val noCard = mapa[card.indice]
                        val dispensouPorAcao = dispensarNoRecentes(noCard)
                        if (dispensouPorAcao) {
                            delay(550)
                            val (aposAcao, _) = coletarCandidatosRecentes()
                            if (RecentesShopee.encontrarCardShopee(aposAcao, tela.x, tela.y) == null) {
                                fechouCard = true
                                FabricaLog.i("ReinicioShopee", "Shopee fechada nos recentes via ação de acessibilidade.")
                                break
                            }
                        }
                        if (RecentesShopee.cardPrecisaCentralizar(card.caixa, tela.x)) {
                            val centrar = RecentesShopee.gestoCentralizarCard(card.caixa, tela.x)
                            despacharGesto(centrar.x1, centrar.y1, centrar.x2, centrar.y2, centrar.duracaoMs)
                            delay(450)
                            val (centralizados, _) = coletarCandidatosRecentes()
                            card = RecentesShopee.encontrarCardShopee(centralizados, tela.x, tela.y) ?: card
                        }
                        val deslize = RecentesShopee.gestoFecharCard(card.caixa, tela.x, tela.y)
                        despacharGesto(deslize.x1, deslize.y1, deslize.x2, deslize.y2, deslize.duracaoMs)
                        delay(600)
                        fechouCard = true
                        FabricaLog.i("ReinicioShopee", "Shopee fechada nos recentes por deslize.")
                        break
                    }
                    val assinatura = nos.filter { it.visible && (it.texto.isNotBlank() || it.contentDesc.isNotBlank()) }
                        .joinToString("|") { "${it.texto}:${it.contentDesc}" }
                    if (tentativa > 0 && assinatura == assinaturaAnterior) break
                    assinaturaAnterior = assinatura
                    // No Pixel Launcher / AOSP os apps mais antigos ficam à esquerda: arrasta para a direita.
                    despacharGesto(0.20f, 0.48f, 0.84f, 0.48f, 260L)
                    delay(550)
                }
            }
            performGlobalAction(GLOBAL_ACTION_HOME)
            delay(450)
            runCatching {
                getSystemService(ActivityManager::class.java)?.killBackgroundProcesses(pacote)
            }
            delay(350)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            FabricaLog.w("ReinicioShopee", "Fechamento prévio da Shopee teve ressalva: ${e.message}")
            runCatching { performGlobalAction(GLOBAL_ACTION_HOME) }
            delay(350)
        }
        return fechouCard
    }

    internal suspend fun fecharShopeeEVoltar() {
        fecharShopeeSeAberta(MacroPadraoShopee.PACOTE_SHOPEE)
        val intent = Intent(this, PainelActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(intent)
    }

    internal fun desligarTela(): Boolean {
        val ok = runCatching { performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN) }.getOrDefault(false)
        FabricaLog.i("ShopeeAutoPoster", "Comando de desligar tela ao fim da macro: ok=$ok")
        return ok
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
        atualizarPopupTrabalho("Fechando a Shopee (se aberta)…")
        val fechou = fecharShopeeSeAberta(pacote)
        FabricaLog.i("ReinicioShopee", "Preparação pré-macro: fechouNosRecentes=$fechou; abrindo Shopee do zero.")
        atualizarPopupTrabalho("Abrindo a Shopee do zero…")
        val intentInicial = packageManager.getLaunchIntentForPackage(pacote)
            ?: error("O aplicativo alvo não tem uma tela inicial disponível.")
        intentInicial.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intentInicial)
        val inicio = SystemClock.elapsedRealtime()
        var voltas = 0
        var relancou = false
        var voltouAoLauncher = false
        var assinaturaAnterior: List<String>? = null
        var desdeRelancamento = inicio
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
                        if (!voltouAoLauncher && ativo != pacote &&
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
                focused = n.isFocused,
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
    internal fun calibrarBoxRemoto(nomeBox: String, pacote: String, macroId: Long? = Configuracoes.macroDePublicacao(this)) {
        escopo.launch {
            val tela = tamanhoTela()
            val definicao = BoxRepositorio.obter(this@ShopeeAutoPosterService, nomeBox, macroId)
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
            BoxRepositorio.salvar(this@ShopeeAutoPosterService, atualizado, macroId)

            // Template visual do recorte: dá ao detector uma segunda via independente
            // da árvore de acessibilidade, essencial em botões desenhados em Canvas.
            runCatching {
                val bmp = capturarTelaBitmap()
                if (bmp != null) {
                    val recorte = recortarBitmap(bmp, caixa)
                    bmp.recycle()
                    if (recorte != null) {
                        val arquivo = BoxRepositorio.salvarTemplateBitmap(
                            this@ShopeeAutoPosterService, nomeBox, recorte, macroId
                        )
                        recorte.recycle()
                        if (arquivo != null) {
                            BoxRepositorio.salvar(
                                this@ShopeeAutoPosterService,
                                BoxRepositorio.obter(this@ShopeeAutoPosterService, nomeBox, macroId)!!
                                    .copy(templateArquivo = arquivo), macroId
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
        macroId: Long? = Configuracoes.macroDePublicacao(this),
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
            val base = BoxRepositorio.obter(this@ShopeeAutoPosterService, nomeBox, macroId)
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
            BoxRepositorio.salvar(this@ShopeeAutoPosterService, atualizado, macroId)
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

    @Volatile private var wakeLockCalibracao: PowerManager.WakeLock? = null

    /** Mantém a tela acesa durante calibração assistida por ADB (somente debug). */
    @Suppress("DEPRECATION")
    internal fun manterTelaRemoto(minutos: Int) {
        val atual = wakeLockCalibracao
        if (atual?.isHeld == true) runCatching { atual.release() }
        wakeLockCalibracao = null
        if (minutos <= 0) {
            FabricaLog.i(CalibracaoRemotaReceiver.TAG, "WakeLock de calibração liberado.")
            return
        }
        val wl = getSystemService(PowerManager::class.java).newWakeLock(
            PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP,
            "$packageName:calibracao-remota",
        )
        wl.acquire(minutos.coerceIn(1, 30) * 60_000L)
        wakeLockCalibracao = wl
        FabricaLog.i(CalibracaoRemotaReceiver.TAG, "Tela mantida ligada por ${minutos.coerceIn(1, 30)} min para calibração.")
    }

    /** Despacha um toque em pixels pela acessibilidade (alternativa a `input tap` em MIUI/HyperOS). */
    internal fun tocarRemoto(px: Int, py: Int) {
        escopo.launch {
            val tela = tamanhoTela()
            if (px !in 0 until tela.x || py !in 0 until tela.y) {
                FabricaLog.w(CalibracaoRemotaReceiver.TAG, "Toque fora da tela: ($px,$py) em ${tela.x}x${tela.y}.")
                return@launch
            }
            val nx = px.toFloat() / (tela.x - 1).coerceAtLeast(1)
            val ny = py.toFloat() / (tela.y - 1).coerceAtLeast(1)
            val ok = despacharGesto(nx, ny, nx, ny, 80L)
            FabricaLog.i(CalibracaoRemotaReceiver.TAG, "Toque remoto ($px,$py) ok=$ok")
        }
    }

    /** Despacha um deslize em pixels pela acessibilidade. */
    internal fun deslizarRemoto(x1: Int, y1: Int, x2: Int, y2: Int, duracaoMs: Long = 350L) {
        escopo.launch {
            val tela = tamanhoTela()
            val maxX = (tela.x - 1).coerceAtLeast(1)
            val maxY = (tela.y - 1).coerceAtLeast(1)
            val ok = despacharGesto(
                x1.coerceIn(0, maxX).toFloat() / maxX,
                y1.coerceIn(0, maxY).toFloat() / maxY,
                x2.coerceIn(0, maxX).toFloat() / maxX,
                y2.coerceIn(0, maxY).toFloat() / maxY,
                duracaoMs,
            )
            FabricaLog.i(CalibracaoRemotaReceiver.TAG, "Deslize remoto ($x1,$y1)->($x2,$y2) ok=$ok")
        }
    }

    /** Executa Voltar pela acessibilidade. */
    internal fun voltarRemoto() {
        val ok = performGlobalAction(GLOBAL_ACTION_BACK)
        FabricaLog.i(CalibracaoRemotaReceiver.TAG, "Voltar remoto ok=$ok")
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
        macroId: Long? = Configuracoes.macroDePublicacao(this),
    ): ResultadoBox? {
        val base = BoxRepositorio.obter(this, nomeBox, macroId) ?: BoxDefinicao(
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
        val precisaImagem = !definicao.exigirMetadado && (definicao.templateArquivo != null || definicao.corAlvoRgb != null)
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
                // Último recurso: OCR visual via IA apenas quando não exige metadado estrito na árvore
                val textoOcr = if (!definicao.exigirMetadado) {
                    val bmpOcr = screenshot ?: capturarTelaBitmap()
                    val txt = if (bmpOcr != null) executarOcrVisualOpcional(bmpOcr) else ""
                    if (bmpOcr !== screenshot) bmpOcr?.recycle()
                    txt
                } else {
                    null
                }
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
     * Por padrão oculta temporariamente o overlay flutuante (pílula + botões Pausar/Parar/Cancelar)
     * para que nunca cubra miniaturas de produtos ou controles analisados visualmente.
     */
    internal suspend fun capturarTelaBitmap(ocultarOverlay: Boolean = true): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        return capturaMutex.withLock {
            val ocultouTrabalho = ocultarOverlay && popupTrabalho?.estaVisivel() == true
            val ocultouFarmacao = ocultarOverlay && PopupFarmacaoOverlay.estaVisivel()
            val ocultou = ocultouTrabalho || ocultouFarmacao
            if (ocultou) {
                withContext(Dispatchers.Main) {
                    if (ocultouTrabalho) popupTrabalho?.definirOcultoTemporariamente(true)
                    if (ocultouFarmacao) PopupFarmacaoOverlay.definirOcultoTemporariamente(true)
                }
                delay(120L)
            }
            try {
                repeat(3) {
                    val espera = (ultimaCapturaMs + 650L - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
                    if (espera > 0) delay(espera)
                    ultimaCapturaMs = SystemClock.elapsedRealtime()
                    val captura = capturarTelaUmaVez() ?: return@withLock null
                    captura.bitmap?.let { bitmap -> return@withLock bitmap }
                    if (captura.erro != ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT) return@withLock null
                    FabricaLog.i("Screenshot", "Android limitou o intervalo; aguardando para repetir a captura.")
                }
                null
            } finally {
                if (ocultou) {
                    withContext(NonCancellable + Dispatchers.Main) {
                        if (ocultouTrabalho) popupTrabalho?.definirOcultoTemporariamente(false)
                        if (ocultouFarmacao) PopupFarmacaoOverlay.definirOcultoTemporariamente(false)
                    }
                }
            }
        }
    }

    private suspend fun capturarTelaUmaVez(): CapturaTela? {
        return withTimeoutOrNull(4_000L) {
            suspendCancellableCoroutine<CapturaTela?> { cont ->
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
                                if (cont.isActive) cont.resume(CapturaTela(bmp)) else bmp?.recycle()
                            }

                            override fun onFailure(errorCode: Int) {
                                FabricaLog.w("Screenshot", "takeScreenshot falhou com código $errorCode")
                                if (cont.isActive) cont.resume(CapturaTela(null, errorCode))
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
            val reduzido = Bitmap.createScaledBitmap(bmp, 540, (bmp.height * 540 / bmp.width.coerceAtLeast(1)).coerceAtLeast(1), true)
            val bytes = ByteArrayOutputStream().use { baos ->
                reduzido.compress(Bitmap.CompressFormat.JPEG, 78, baos)
                baos.toByteArray()
            }
            if (reduzido !== bmp) reduzido.recycle()
            ClienteIa.deConfiguracao(this@ShopeeAutoPosterService, cfg)
                .extrairTextoOcr(bytes, "image/jpeg")
        } catch (e: Exception) {
            FabricaLog.w("BoxDetector", "OCR visual opcional ignorado: ${e.message}")
            ""
        }
    }

    /**
     * Compara os cards visíveis na busca da Shopee com as fotos de referência do anúncio:
     * 1. Comparação local rápida (NCC + histograma ponderado, <30ms).
     * 2. Se houver dúvida entre produtos similares, envia colagem numerada (foto alvo × miniaturas)
     *    para a visão da IA confirmar exatamente qual card corresponde ao anúncio.
     */
    internal suspend fun identificarProdutoVisualmente(
        tituloProduto: String,
        cards: List<BuscaProgressivaProduto.CardProdutoResultado>,
        candidatos: List<CandidatoNo>,
        fotosBase: List<File>,
    ): DecisaoVisualProduto {
        if (cards.isEmpty()) {
            return DecisaoVisualProduto(false, null, emptyList(), "VAZIO", "Nenhum card visível.")
        }
        val refsValidas = fotosBase.filter(File::isFile)
        if (refsValidas.isEmpty()) {
            val melhorTexto = cards.maxByOrNull { it.scoreTexto }
            val ok = melhorTexto != null && (melhorTexto.corresponde && melhorTexto.scoreTexto >= 0.55)
            val avaliados = cards.map { CardAvaliadoVisual(it, it.botao.caixa, 0.0, it.scoreTexto) }
            return DecisaoVisualProduto(
                confirmado = ok,
                escolhido = if (ok) avaliados.firstOrNull { it.card == melhorTexto } else null,
                avaliados = avaliados,
                metodo = "SOMENTE_TEXTO",
                motivo = if (ok) "Sem foto de referência; confirmado por título." else "Sem foto de referência e título insuficiente.",
            )
        }

        val tela = tamanhoTela()
        val bmp = capturarTelaBitmap() ?: run {
            val melhorTexto = cards.maxByOrNull { it.scoreTexto }
            val ok = melhorTexto != null && melhorTexto.corresponde && melhorTexto.scoreTexto >= 0.65
            val avaliados = cards.map { CardAvaliadoVisual(it, it.botao.caixa, 0.0, it.scoreTexto) }
            return DecisaoVisualProduto(
                confirmado = ok,
                escolhido = if (ok) avaliados.firstOrNull { it.card == melhorTexto } else null,
                avaliados = avaliados,
                metodo = "SEM_SCREENSHOT",
                motivo = "Captura indisponível; fallback por título.",
            )
        }

        return try {
            val avaliados = withContext(Dispatchers.Default) {
                ComparadorVisualProduto.avaliarCardsComScreenshot(
                    screenshot = bmp,
                    cards = cards,
                    candidatos = candidatos,
                    fotosReferencia = refsValidas,
                    larguraTela = tela.x,
                    alturaTela = tela.y,
                )
            }
            val resumoLog = avaliados.mapIndexed { i, av ->
                "#${i + 1}(vis=${"%.2f".format(Locale.ROOT, av.similaridadeVisual)},txt=${"%.2f".format(Locale.ROOT, av.card.scoreTexto)},'${av.card.textoCard.take(28)}')"
            }.joinToString(" ")
            FabricaLog.i("MacroEngine", "Comparação visual de ${avaliados.size} card(s): $resumoLog")

            val ordenados = avaliados.sortedByDescending { it.scoreCombinado }
            val melhor = ordenados.first()
            val segundo = ordenados.getOrNull(1)
            val margemVisual = melhor.similaridadeVisual - (segundo?.similaridadeVisual ?: 0.0)

            // Caminho rápido 1: foto praticamente idêntica (sem gastar chamada de IA)
            if (melhor.similaridadeVisual >= ComparadorVisualProduto.LIMIAR_VISUAL_EXATO) {
                return DecisaoVisualProduto(
                    confirmado = true,
                    escolhido = melhor,
                    avaliados = avaliados,
                    metodo = "VISUAL_EXATO",
                    motivo = "Foto praticamente idêntica (vis=${"%.2f".format(Locale.ROOT, melhor.similaridadeVisual)}).",
                )
            }

            // Caminho rápido 2: visual forte + texto compatível + vantagem clara sobre o 2º lugar
            if (melhor.similaridadeVisual >= ComparadorVisualProduto.LIMIAR_VISUAL_FORTE &&
                melhor.card.scoreTexto >= 0.35 &&
                (segundo == null || margemVisual >= 0.12)
            ) {
                return DecisaoVisualProduto(
                    confirmado = true,
                    escolhido = melhor,
                    avaliados = avaliados,
                    metodo = "VISUAL_E_TEXTO",
                    motivo = "Visual forte (vis=${"%.2f".format(Locale.ROOT, melhor.similaridadeVisual)}, txt=${"%.2f".format(Locale.ROOT, melhor.card.scoreTexto)}).",
                )
            }

            // Desempate / confirmação por Visão de IA com colagem (foto alvo à esquerda × miniaturas numeradas à direita)
            val respostaIa = withContext(Dispatchers.IO) {
                try {
                    val cfg = FabricaDb.obter(this@ShopeeAutoPosterService).dao().config() ?: return@withContext null
                    if (cfg.credencialAlias.isBlank() || cfg.modelo.isBlank()) return@withContext null
                    val colagem = ComparadorVisualProduto.montarColagemComparacao(
                        screenshot = bmp,
                        avaliados = avaliados,
                        fotoReferencia = refsValidas.first(),
                        larguraTela = tela.x,
                        alturaTela = tela.y,
                    ) ?: return@withContext null
                    ClienteIa.deConfiguracao(this@ShopeeAutoPosterService, cfg)
                        .identificarCardProduto(
                            colagemJpeg = colagem,
                            tituloProduto = tituloProduto,
                            cardsTexto = avaliados.take(6).map { it.card.textoCard },
                        )
                } catch (e: Exception) {
                    FabricaLog.w("MacroEngine", "Desempate visual via IA indisponível: ${e.message}")
                    null
                }
            }

            if (respostaIa != null) {
                FabricaLog.i(
                    "MacroEngine",
                    "Visão IA produtos: indice=${respostaIa.indice} conf=${"%.2f".format(Locale.ROOT, respostaIa.confianca)} motivo='${respostaIa.motivo}'"
                )
                if (respostaIa.indice in 1..avaliados.size && respostaIa.confianca >= ComparadorVisualProduto.LIMIAR_CONFIANCA_IA) {
                    return DecisaoVisualProduto(
                        confirmado = true,
                        escolhido = avaliados[respostaIa.indice - 1],
                        avaliados = avaliados,
                        metodo = "VISAO_IA",
                        motivo = respostaIa.motivo.ifBlank { "Confirmado visualmente pela IA (#${respostaIa.indice})." },
                    )
                }
                return DecisaoVisualProduto(
                    confirmado = false,
                    escolhido = null,
                    avaliados = avaliados,
                    metodo = "VISAO_IA_REJEITOU",
                    motivo = respostaIa.motivo.ifBlank { "Visão IA não confirmou correspondência entre os cards visíveis." },
                )
            }

            // Sem IA disponível: aceita apenas se visual + texto concordarem com folga.
            if (melhor.similaridadeVisual >= 0.66 && melhor.card.scoreTexto >= 0.45) {
                return DecisaoVisualProduto(
                    confirmado = true,
                    escolhido = melhor,
                    avaliados = avaliados,
                    metodo = "VISUAL_LOCAL_FALLBACK",
                    motivo = "Visual local compatível sem IA (vis=${"%.2f".format(Locale.ROOT, melhor.similaridadeVisual)}).",
                )
            }

            DecisaoVisualProduto(
                confirmado = false,
                escolhido = null,
                avaliados = avaliados,
                metodo = "NAO_CONFIRMADO",
                motivo = "Nenhum card atingiu correspondência visual suficiente (melhor vis=${"%.2f".format(Locale.ROOT, melhor.similaridadeVisual)}).",
            )
        } finally {
            bmp.recycle()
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
        if (!prontoParaMacros()) return false
        if (recuperandoPublicacoes || tarefa?.isActive == true || gravando != null) return false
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
            var desligarTelaAoFinal = false
            mostrarPopupTrabalho("NÃO MEXA · Publicando", "Iniciando automação…")
            val desfecho: Result<Boolean> = try {
                val dao = FabricaDb.obter(this@ShopeeAutoPosterService).dao()
                val macro = dao.macro(id) ?: error("Macro não encontrada.")
                val passos = dao.passos(id)
                FabricaLog.i("ShopeeAutoPoster", "Iniciando macro '${macro.nome}' (id=$id) pacote=${macro.pacote}")
                atualizarPopupTrabalho("Abrindo ${macro.nome}…", "NÃO MEXA · ${macro.nome.take(18)}")
                val engine = MacroEngine(this@ShopeeAutoPosterService, modoTesteSeguro)
                val fallbackShopee = macro.pacote == MacroPadraoShopee.PACOTE_SHOPEE && !modoTesteSeguro &&
                    passos.map { it.seletor.removePrefix("box:") } == MacroPadraoShopee.obterPassos().map { it.seletor.removePrefix("box:") }
                if (fallbackShopee) {
                    try {
                        TentativaShopee.executar(
                            podeRepetir = { !engine.publicacaoIniciada && !sucessoObservado },
                            aoRepetir = { erro ->
                                FabricaLog.w("ShopeeAutoPoster", "Macro falhou antes de publicar: ${erro.message}. Repetindo uma vez.")
                                atualizarPopupTrabalho("Reiniciando a postagem do mesmo produto (2/2)…")
                                salvarScreenshotFalha("macro_primeira_tentativa")
                                val uriAlvo = vars["VIDEO"] ?: vars["video"]
                                if (!uriAlvo.isNullOrBlank()) {
                                    runCatching {
                                        GaleriaHelper.garantirAlvoIsoladoParaPublicacao(this@ShopeeAutoPosterService, uriAlvo)
                                    }.onFailure {
                                        FabricaLog.w("ShopeeAutoPoster", "Falha ao re-isolar galeria antes da tentativa 2: ${it.message}")
                                    }
                                }
                            },
                        ) { engine.reproduzir(macro, passos, vars) }
                    } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
                        kotlin.coroutines.coroutineContext.ensureActive()
                        throw FalhaMacroShopee(engine.publicacaoIniciada || sucessoObservado, e)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        throw FalhaMacroShopee(engine.publicacaoIniciada || sucessoObservado, e)
                    }
                } else {
                    engine.reproduzir(macro, passos, vars)
                }
                desligarTelaAoFinal = vars["SEM_PUBLICAR"] != "true" && NavegacaoPosPostagem.deveExecutarPosPostagem(macro.pacote, passos, modoTesteSeguro)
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
                // O callback também precisa fechar a reserva quando o Android cancela o serviço.
                withContext(NonCancellable + Dispatchers.Main.immediate) {
                    aoTerminar?.invoke(Result.failure(e))
                }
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
            if (desligarTelaAoFinal) {
                // Aguarda PainelActivity estabilizar no primeiro plano e o WakeLock liberar antes de apagar a tela.
                delay(1_000L)
                desligarTela()
            } else if (desfecho.isSuccess || desfecho.exceptionOrNull()?.message?.contains("produto_exato_nao_encontrado", ignoreCase = true) == true) {
                withContext(Dispatchers.Main.immediate) { voltarParaTelaInicialApp() }
            }
        }
        return true
    }

    internal fun voltarParaTelaInicialApp() {
        runCatching {
            val intent = Intent(this, PainelActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP,
                )
            }
            startActivity(intent)
            FabricaLog.i("ShopeeAutoPoster", "Retornado à tela inicial do aplicativo (PainelActivity).")
        }.onFailure {
            FabricaLog.w("ShopeeAutoPoster", "Não foi possível retornar à tela inicial do app: ${it.message}")
        }
    }

    internal fun testarPasso(pacote: String, passo: PassoMacro, macroId: Long? = Configuracoes.macroDePublicacao(this)): Boolean {
        if (!prontoParaMacros()) return false
        if (estaOcupado()) return false
        tarefa = escopo.launch {
            mostrarPopupTrabalho("NÃO MEXA · Testando passo", passo.seletor.ifBlank { passo.tipo })
            try {
                VolumeAutomacao.zerar(this@ShopeeAutoPosterService)
                abrirAplicativo(pacote)
                MacroEngine(this@ShopeeAutoPosterService, perfilMacroId = macroId).executar(pacote, passo)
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
        if (!prontoParaMacros()) return false
        if (estaOcupado() || pacote == packageName || !telaLivre()) return false
        VolumeAutomacao.zerar(this)
        gravando = Gravação(pacote)
        return true
    }

    internal fun terminarGravacao(): List<PassoMacro> = (gravando?.passos?.toList() ?: emptyList()).also { gravando = null }

    override fun onAccessibilityEvent(evento: AccessibilityEvent) {
        if (evento.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            // O app em primeiro plano decide; diálogos e avisos do sistema não escondem a bolha.
            atualizarBolhaShopee(runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull()
                ?: evento.packageName?.toString())
        }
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
