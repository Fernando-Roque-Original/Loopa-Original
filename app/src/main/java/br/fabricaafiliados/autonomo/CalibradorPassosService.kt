package br.fabricaafiliados.autonomo

import android.app.Service
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Calibração visual de Bounding Boxes passo a passo, no próprio celular.
 *
 * Usa [CalibracaoOverlayView] sobre o app alvo:
 * - O usuário escolhe o passo na barra flutuante e toca em "Calibrar Box".
 * - Um toque simples captura automaticamente o box `(x, y, w, h)` e todos os
 *   metadados (`resource-id`, `texto`, `content-desc`, `classe`) do elemento sob o dedo.
 * - Um arraste desenha um box visual personalizado (ideal para botões Canvas/laranja).
 * - Um recorte PNG do template visual é salvo junto com o box em [BoxRepositorio].
 */
class CalibradorPassosService : Service() {

    private val escopo = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val principal = Handler(Looper.getMainLooper())
    private val expirar = Runnable { fecharMira() }

    private var barra: LinearLayout? = null
    private var mira: View? = null
    private var dica: TextView? = null

    private var pacote = ""
    private var macroId = 0L
    private var macro: Macro? = null
    private var passos = listOf<PassoMacro>()
    private var indice = 0
    private var gravandoToque = false
    /** Trabalho de montagem da barra; stopSelf() nao cancela corrotina. */
    private var trabalho: kotlinx.coroutines.Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(i: Intent?, flags: Int, startId: Int): Int {
        if (barra != null) return START_NOT_STICKY
        pacote = i?.getStringExtra("pacote").orEmpty()
        macroId = i?.getLongExtra("macroId", 0L) ?: 0L
        if (pacote.isBlank()) { stopSelf(); return START_NOT_STICKY }
        if (!Settings.canDrawOverlays(this)) {
            FilaLocal.notificar(this, "Autorize a janela flutuante para calibrar os boxes.")
            stopSelf(); return START_NOT_STICKY
        }
        if (ShopeeAutoPosterService.instancia == null) {
            FilaLocal.notificar(this, "Ative a acessibilidade para calibrar os boxes.")
            stopSelf(); return START_NOT_STICKY
        }
        // `stopSelf()` NAO cancela uma corrotina ja lancada. A versao anterior
        // chamava stopSelf() dentro deste bloco e continuava montando a barra
        // depois do servico encerrado: `passos` ficava vazio, `indice` = 0 e
        // `passos[indice]` estourava IndexOutOfBoundsException, derrubando o
        // calibrador em vez de avisar o operador.
        if (trabalho?.isActive == true) return START_NOT_STICKY
        trabalho = escopo.launch {
            val dao = runCatching { FabricaDb.obter(this@CalibradorPassosService).dao() }.getOrNull()
            macro = dao?.macro(macroId)
            passos = dao?.passos(macroId).orEmpty()
            if (macro == null || passos.isEmpty()) {
                FilaLocal.notificar(this@CalibradorPassosService, "Esta macro não tem passos para calibrar.")
                stopSelf(); return@launch
            }
            indice = 0
            montarBarra()
            ShopeeAutoPosterService.instancia?.abrirAplicativo(pacote)
        }
        return START_NOT_STICKY
    }

    private fun montarBarra() {
        val coluna = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#F21F2937"))
            setPadding(18, 14, 18, 14)
        }

        dica = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 12f
            text = "${macro?.nome} · Toque em “Calibrar Box” e selecione ou desenhe o elemento na tela."
        }.also(coluna::addView)

        val trilha = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val rolagem = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(trilha)
        }.also(coluna::addView)

        val botoes = mutableListOf<Button>()
        for (i in passos.indices) {
            val b = Button(this).apply {
                text = "${i + 1}"
                textSize = 12f
                minWidth = 0
                minimumWidth = 0
                setPadding(26, 6, 26, 6)
                setOnClickListener { selecionar(i, botoes) }
            }
            botoes += b
            trilha.addView(b)
        }

        val linha = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }.also(coluna::addView)
        linha.addView(Button(this).apply {
            text = "Calibrar Box"
            setOnClickListener { armarMira() }
        })
        linha.addView(Button(this).apply {
            text = "Trocar tipo"
            setOnClickListener { escolherTipo() }
        })
        linha.addView(Button(this).apply {
            text = "Fechar"
            setOnClickListener { stopSelf() }
        })

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP
            y = 0
        }
        getSystemService(WindowManager::class.java).addView(coluna, params)
        barra = coluna
        selecionar(0, botoes)
    }

    /**
     * Indice valido para [passos].
     *
     * Com a lista vazia `lastIndex` e -1 e qualquer acesso direto estoura
     * IndexOutOfBoundsException. Todos os pontos que indexam passam por aqui.
     */
    private fun indiceValido(): Boolean = passos.isNotEmpty() && indice in passos.indices

    private fun nomeBoxAtual(): String {
        if (!indiceValido()) return "passo_${indice + 1}"
        val p = passos[indice]
        val limpo = p.seletor.removePrefix("box:").trim()
        return if (limpo.isNotBlank() && !limpo.contains(":id/")) limpo
        else "passo_${indice + 1}"
    }

    private fun selecionar(i: Int, botoes: List<Button>) {
        // Sem passos nao ha o que selecionar; sair antes de indexar evita o crash.
        if (passos.isEmpty()) {
            dica?.text = "Esta macro não tem passos para calibrar."
            return
        }
        indice = i.coerceIn(0, passos.lastIndex)
        for ((j, b) in botoes.withIndex()) {
            val ativo = j == indice
            b.backgroundTintList = ColorStateList.valueOf(
                if (ativo) Color.parseColor("#EE4D2D") else Color.parseColor("#374151")
            )
            b.setTextColor(if (ativo) Color.WHITE else Color.parseColor("#D1D5DB"))
        }
        val p = passos[indice]
        val box = BoxRepositorio.obter(this, nomeBoxAtual(), macroId)
        val infoBox = if (box != null) {
            "box=(${"%.3f".format(box.x)},${"%.3f".format(box.y)} ${"%.3f".format(box.w)}x${"%.3f".format(box.h)})"
        } else {
            "atual: x=${"%.3f".format(p.x)} y=${"%.3f".format(p.y)}"
        }
        dica?.text = "Passo ${indice + 1}/${passos.size} · ${p.tipo} · ${nomeBoxAtual()}\n" +
            "${p.texto.ifBlank { p.seletor }.take(44)}\n$infoBox"
        botoes.getOrNull(indice)?.requestRectangleOnScreen(android.graphics.Rect(0, 0, 0, 0))
    }

    private fun escolherTipo() {
        if (!indiceValido()) { FilaLocal.notificar(this, "Nenhum passo selecionado para calibrar."); return }
        val tipos = TipoPasso.entries.map { it.name }
        android.app.AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Tipo do passo ${indice + 1}")
            .setItems(tipos.toTypedArray()) { _, qual ->
                val escolhido = tipos[qual]
                if (!indiceValido()) return@setItems
                passos = passos.toMutableList().also {
                    it[indice] = it[indice].copy(tipo = escolhido)
                }
                selecionar(indice, botoesAtuais())
                gravarPasso()
            }
            .show()
    }

    private fun botoesAtuais(): List<Button> {
        val trilha = (barra?.getChildAt(1) as? HorizontalScrollView)?.getChildAt(0) as? LinearLayout
            ?: return emptyList()
        return (0 until trilha.childCount).mapNotNull { trilha.getChildAt(it) as? Button }
    }

    private fun armarMira() {
        if (mira != null) return
        val acess = ShopeeAutoPosterService.instancia ?: return
        if (acess.raizAlvo(pacote) == null) {
            FilaLocal.notificar(this, "Deixe o aplicativo alvo em primeiro plano para calibrar o box.")
            return
        }
        val tela = acess.tamanhoTela()
        val nomeBox = nomeBoxAtual()
        val boxSalvoPx = BoxRepositorio.obter(this, nomeBox, macroId)?.paraCaixaPx(tela.x, tela.y)
        val (candidatosVisiveis, _) = acess.coletarCandidatosComMapa(pacote)

        val overlay = CalibracaoOverlayView(
            context = this,
            nomeBox = nomeBox,
            larguraTela = tela.x,
            alturaTela = tela.y,
            boxSalvoAtual = boxSalvoPx,
            nosVisiveis = candidatosVisiveis,
            aoInspecionarPonto = { xPx, yPx ->
                BoxDetector.encontrarMenorCandidatoNoPonto(candidatosVisiveis, xPx, yPx)
            },
            aoBoxCapturado = { captura ->
                fecharMira()
                salvarBoxCalibrado(captura)
            },
            aoCancelar = { fecharMira() },
        )

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        getSystemService(WindowManager::class.java).addView(overlay, lp)
        mira = overlay
        gravandoToque = true
        principal.postDelayed(expirar, 20_000)
    }

    private fun fecharMira() {
        principal.removeCallbacks(expirar)
        gravandoToque = false
        mira?.let { runCatching { getSystemService(WindowManager::class.java).removeView(it) } }
        mira = null
    }

    private fun salvarBoxCalibrado(captura: CalibracaoOverlayView.CapturaBox) {
        val acess = ShopeeAutoPosterService.instancia ?: return
        if (!indiceValido()) { FilaLocal.notificar(this, "Nenhum passo selecionado para calibrar."); return }
        val tela = acess.tamanhoTela()
        val atual = passos[indice]
        val anterior = BoxRepositorio.obter(this, captura.nome, macroId)
        val cand = captura.candidato
        val caixa = captura.caixa

        escopo.launch {
            // Pequena pausa sem overlay para capturar template visual limpo do box
            delay(140L)
            val arquivoTemplate = withContext(Dispatchers.IO) {
                val bmp = acess.capturarTelaBitmap() ?: return@withContext anterior?.templateArquivo
                try {
                    val recorteX = caixa.left.coerceIn(0, (bmp.width - 2).coerceAtLeast(0))
                    val recorteY = caixa.top.coerceIn(0, (bmp.height - 2).coerceAtLeast(0))
                    val recorteW = caixa.width.coerceIn(2, (bmp.width - recorteX).coerceAtLeast(1))
                    val recorteH = caixa.height.coerceIn(2, (bmp.height - recorteY).coerceAtLeast(1))
                    val recorte = Bitmap.createBitmap(bmp, recorteX, recorteY, recorteW, recorteH)
                    try {
                        BoxRepositorio.salvarTemplateBitmap(this@CalibradorPassosService, captura.nome, recorte, macroId)
                    } finally {
                        recorte.recycle()
                    }
                } catch (e: Exception) {
                    FabricaLog.w("Calibrador", "Falha ao recortar template de '${captura.nome}': ${e.message}")
                    anterior?.templateArquivo
                } finally {
                    bmp.recycle()
                }
            }

            val ids = buildList {
                cand?.resourceId?.takeIf(String::isNotBlank)?.let(::add)
                anterior?.resourceIds?.forEach { if (it !in this) add(it) }
            }
            val textos = buildList {
                cand?.texto?.takeIf { it.isNotBlank() && !cand.editable }?.let(::add)
                anterior?.textos?.forEach { if (it !in this) add(it) }
            }
            val descs = buildList {
                cand?.contentDesc?.takeIf(String::isNotBlank)?.let(::add)
                anterior?.contentDescs?.forEach { if (it !in this) add(it) }
            }
            val classes = buildList {
                cand?.className?.takeIf(String::isNotBlank)?.let(::add)
                anterior?.classes?.forEach { if (it !in this) add(it) }
            }

            val boxNovo = BoxDefinicao(
                nome = captura.nome,
                pacote = pacote,
                x = (caixa.left.toFloat() / tela.x).coerceIn(0f, 1f),
                y = (caixa.top.toFloat() / tela.y).coerceIn(0f, 1f),
                w = (caixa.width.toFloat() / tela.x).coerceIn(0.01f, 1f),
                h = (caixa.height.toFloat() / tela.y).coerceIn(0.01f, 1f),
                textos = textos,
                resourceIds = ids,
                contentDescs = descs,
                classes = classes,
                usarGestoDireto = captura.desenhadoManual || (anterior?.usarGestoDireto == true),
                corAlvoRgb = anterior?.corAlvoRgb,
                templateArquivo = arquivoTemplate,
                atualizadoEm = System.currentTimeMillis(),
            )
            BoxRepositorio.salvar(this@CalibradorPassosService, boxNovo, macroId)

            val novoPasso = if (atual.tipo == TipoPasso.TYPE_TEXT.name) {
                atual.copy(
                    seletor = "box:${captura.nome}",
                    x = boxNovo.centroX,
                    y = boxNovo.centroY,
                    duracaoMs = captura.duracaoToqueMs.coerceIn(35, 900),
                )
            } else {
                atual.copy(
                    tipo = TipoPasso.CLICK_BOX.name,
                    seletor = captura.nome,
                    x = boxNovo.centroX,
                    y = boxNovo.centroY,
                    x2 = boxNovo.centroX,
                    y2 = boxNovo.centroY,
                    duracaoMs = captura.duracaoToqueMs.coerceIn(35, 900),
                )
            }
            passos = passos.toMutableList().also { it[indice] = novoPasso }
            selecionar(indice, botoesAtuais())
            gravarPasso()
            FabricaLog.i(
                "Calibrador",
                "Box '${captura.nome}' calibrado em (${caixa.left},${caixa.top}) size(${caixa.width},${caixa.height})"
            )
        }
    }

    private fun gravarPasso() {
        escopo.launch {
            try {
                val m = macro ?: return@launch
                if (!indiceValido()) return@launch
                FabricaDb.obter(this@CalibradorPassosService)
                    .salvarMacro(m.copy(atualizadoEm = System.currentTimeMillis()), passos)
                val p = passos[indice]
                FilaLocal.notificar(
                    this@CalibradorPassosService,
                    "Passo ${indice + 1} (${nomeBoxAtual()}) salvo: x=${"%.3f".format(p.x)} y=${"%.3f".format(p.y)}"
                )
            } catch (e: Exception) {
                FilaLocal.notificar(this@CalibradorPassosService, e.message ?: "Não foi possível salvar o passo.")
            }
        }
    }

    override fun onDestroy() {
        trabalho?.cancel()
        trabalho = null
        fecharMira()
        barra?.let { runCatching { getSystemService(WindowManager::class.java).removeView(it) } }
        barra = null
        escopo.cancel()
        super.onDestroy()
    }
}
