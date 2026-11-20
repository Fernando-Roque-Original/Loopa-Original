package br.fabricaafiliados.autonomo

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.MediaPlayer
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.MediaController
import android.widget.VideoView
import kotlinx.coroutines.launch
import java.io.File

/**
 * Conferencia antes da automacao com UI moderna alinhada ao Taste-Skill.
 *
 * O operador compara o video com as fotografias que o originaram e decide:
 * aprovar (entra na grade de horarios), reprovar (descartar, regenerar ou trocar
 * a base) ou publicar agora, fora da grade.
 */
class ConferenciaActivity : Tela() {
    private lateinit var cardProduto: LinearLayout
    private lateinit var cardVideo: LinearLayout
    private lateinit var cardFotos: LinearLayout
    private lateinit var cardRoteiro: LinearLayout
    private lateinit var cardAcoes: LinearLayout

    private var id = 0L
    private var item: PostagemAgendada? = null
    private var produto: Produto? = null
    private var player: MediaPlayer? = null
    private var video: VideoView? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        id = intent.getLongExtra("id", 0L)
        val raiz = layout("Conferência de Vídeo", "Valide o vídeo UGC e as imagens antes da publicação automatizada.")

        cardProduto = raiz.card()
        cardVideo = raiz.card()
        cardFotos = raiz.card()
        cardRoteiro = raiz.card()
        cardAcoes = raiz.card()
    }

    override fun onResume() {
        super.onResume()
        tarefas.launch {
            val dao = db.dao()
            val atual = dao.postagem(id)
            if (atual == null) { aviso("Postagem não encontrada."); finish(); return@launch }
            item = atual
            produto = dao.produto(atual.produtoId)
            desenhar(atual)
        }
    }

    private fun desenhar(atual: PostagemAgendada) {
        val p = produto

        // --- Card 1: Produto & Status ---
        cardProduto.removeAllViews()
        cardProduto.tituloSecao("1. Anúncio na Shopee")
        cardProduto.texto(p?.titulo ?: "Anúncio sem título", cor = COR_TEXTO_TITULO, tamanhoSp = 16f)
        if (!p?.origem.isNullOrBlank()) {
            cardProduto.textoMuted(p.origem)
        }

        val (badgeTxt, badgeCor, badgeBg) = when (atual.estado) {
            Estado.PRONTO.name -> Triple("PRONTO PARA CONFERÊNCIA", COR_EMERALD_TEXTO, COR_EMERALD_FUNDO)
            Estado.AGENDADO.name -> Triple("AGENDADO NA GRADE", COR_AZUL_TEXTO, COR_AZUL_FUNDO)
            Estado.APROVADO.name -> Triple("APROVADO", COR_EMERALD_TEXTO, COR_EMERALD_FUNDO)
            Estado.CONFERIR_PUBLICACAO.name -> Triple("CONFERIR NA SHOPEE", COR_AMBER_TEXTO, COR_AMBER_FUNDO)
            Estado.PUBLICADO.name -> Triple("PUBLICADO", COR_EMERALD_TEXTO, COR_EMERALD_FUNDO)
            Estado.ERRO.name -> Triple("ERRO NA PRODUÇÃO", Color.parseColor("#FCA5A5"), Color.parseColor("#7F1D1D"))
            else -> Triple(atual.estado, COR_TEXTO_PADRAO, COR_SUBCARD)
        }
        cardProduto.badge(badgeTxt, corTexto = badgeCor, corFundo = badgeBg)

        // --- Card 2: Vídeo Player ---
        cardVideo.removeAllViews()
        cardVideo.tituloSecao("2. Vídeo Vertical UGC (9:16)")
        val uriVideo = atual.videoUri?.let(Uri::parse)
        val existeVideo = uriVideo?.let { uri ->
            runCatching {
                contentResolver.openAssetFileDescriptor(uri, "r")?.use { true } ?: false
            }.getOrDefault(false)
        } ?: false

        if (existeVideo && uriVideo != null) {
            val vv = VideoView(this).apply {
                setVideoURI(uriVideo)
                setMediaController(MediaController(this@ConferenciaActivity).also { it.setAnchorView(this) })
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(280)
                ).apply {
                    bottomMargin = dp(8)
                }
                background = GradientDrawable().apply {
                    setColor(Color.BLACK)
                    cornerRadius = dp(12).toFloat()
                }
            }
            video = vv
            cardVideo.addView(vv)
            vv.setOnPreparedListener { mp ->
                player = mp
                mp.isLooping = true
            }
            vv.start()
            cardVideo.textoMuted("Vídeo com gancho nos 2 primeiros segundos, zoom cinético e locução em PT-BR.")
        } else {
            cardVideo.texto("O arquivo de vídeo não está disponível neste dispositivo.", cor = COR_AMBER_TEXTO)
        }

        // --- Card 3: Fotos de Base ---
        cardFotos.removeAllViews()
        cardFotos.tituloSecao("3. Fotos de Base Utilizadas")
        val base = FotosBase.Conjunto.de(atual.fotosBase)
        if (base.usadas.isEmpty()) {
            cardFotos.textoMuted("As fotos desta produção foram extraídas em versão anterior.")
        } else {
            val scrollFotos = HorizontalScrollView(this).apply {
                isFillViewport = false
            }
            val linhaFotos = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            for (caminho in base.usadas) {
                val f = File(caminho)
                if (!f.isFile) continue
                linhaFotos.addView(ImageView(this).apply {
                    val bmp = BitmapFactory.decodeFile(caminho)
                    setImageBitmap(bmp)
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    layoutParams = LinearLayout.LayoutParams(dp(110), dp(160)).apply {
                        marginEnd = dp(10)
                    }
                    background = GradientDrawable().apply {
                        cornerRadius = dp(8).toFloat()
                        setStroke(dp(1), COR_BORDA)
                    }
                    clipToOutline = true
                    setOnClickListener { ampliar(caminho) }
                })
            }
            scrollFotos.addView(linhaFotos)
            cardFotos.addView(scrollFotos)
            cardFotos.textoMuted("Toque em qualquer foto para ampliar.")
        }

        // --- Card 4: Roteiro & Legenda ---
        cardRoteiro.removeAllViews()
        cardRoteiro.tituloSecao("4. Roteiro & Legenda")

        if (!atual.roteiro.isNullOrBlank()) {
            val scRoteiro = cardRoteiro.subcard()
            scRoteiro.texto("Locução do Vídeo:", cor = COR_TEXTO_MUTED, tamanhoSp = 12f)
            scRoteiro.texto("\"${atual.roteiro}\"", cor = COR_TEXTO_PADRAO, tamanhoSp = 14f)
        }

        val scLegenda = cardRoteiro.subcard()
        val tamLegenda = atual.legenda?.length ?: 0
        scLegenda.texto("Legenda SEO ($tamLegenda / 149 caracteres - 0 emojis):", cor = COR_TEXTO_MUTED, tamanhoSp = 12f)
        scLegenda.texto(atual.legenda.orEmpty(), cor = COR_TEXTO_TITULO, tamanhoSp = 14f)

        cardRoteiro.botaoSecundario("Copiar Legenda") {
            getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("Legenda Shopee", atual.legenda.orEmpty()))
            aviso("Legenda copiada.")
        }

        // --- Card 5: Ações Decisórias ---
        cardAcoes.removeAllViews()
        cardAcoes.tituloSecao("5. Ações do Operador")
        val aprovavel = atual.estado == Estado.PRONTO.name
        if (aprovavel) {
            cardAcoes.botaoPrimario("Aprovar Vídeo (Agendar na Grade)") { aprovar() }
            cardAcoes.botaoSecundario("Reprovar (Regenerar ou Trocar Foto)") { reprovar(base) }
        } else {
            cardAcoes.textoMuted("Esta postagem já foi processada. Estado: ${atual.estado}.")
        }

        if (atual.estado in listOf(Estado.PRONTO.name, Estado.APROVADO.name, Estado.AGENDADO.name, Estado.CONFERIR_PUBLICACAO.name)) {
            cardAcoes.botaoSecundario("Publicar Imediatamente (Executar Macro Agora)") { publicarAgora() }
        }

        if (atual.estado == Estado.CONFERIR_PUBLICACAO.name) {
            cardAcoes.botaoPrimario("Confirmar Publicação Concluída") { confirmarPublicacao(atual) }
        }
    }

    private fun ampliar(caminho: String) {
        val img = ImageView(this).apply {
            setImageBitmap(BitmapFactory.decodeFile(caminho))
            adjustViewBounds = true
        }
        AlertDialog.Builder(this)
            .setTitle("Foto do Anúncio")
            .setView(img)
            .setPositiveButton("Fechar", null)
            .show()
    }

    private fun aprovar() {
        tarefas.launch {
            val dao = db.dao()
            if (dao.aprovar(id, System.currentTimeMillis()) == 1) {
                FilaLocal.distribuir(this@ConferenciaActivity)
                aviso("Aprovado! O vídeo foi inserido na grade de postagens da Shopee.")
                finish()
            } else aviso("A postagem mudou de estado. Abra novamente.")
        }
    }

    private fun reprovar(base: FotosBase.Conjunto) {
        val outras = base.aprovadas.filter { it !in base.usadas && FotosBase.existe(it) }
        val opcoes = mutableListOf("Gerar outro vídeo com as mesmas fotos")
        if (outras.isNotEmpty()) opcoes += "Usar outra foto como base (${outras.size} disponíveis)"
        opcoes += "Descartar o vídeo e o anúncio"
        AlertDialog.Builder(this).setTitle("Reprovar Vídeo").setItems(opcoes.toTypedArray()) { _, i ->
            when (opcoes[i]) {
                "Descartar o vídeo e o anúncio" -> descartar()
                "Gerar outro vídeo com as mesmas fotos" -> regenerar(base.aprovadas)
                else -> escolherOutraBase(base, outras)
            }
        }.show()
    }

    private fun escolherOutraBase(base: FotosBase.Conjunto, outras: List<String>) {
        val nomes = outras.map { File(it).name }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Escolha a nova foto de base").setItems(nomes) { _, i ->
            val nova = outras[i]
            val reordenadas = listOf(nova) + base.usadas.filter { it != nova }
            tarefas.launch {
                db.dao().trocarFotosBase(id, FotosBase.Conjunto(base.aprovadas, reordenadas).toJson(),
                    System.currentTimeMillis())
                regenerar(base.aprovadas)
            }
        }.show()
    }

    private fun regenerar(aprovadas: List<String>) {
        tarefas.launch {
            val dao = db.dao()
            val motivo = "Regeneração solicitada pelo operador."
            if (dao.descartar(id, motivo, System.currentTimeMillis()) != 1) {
                aviso("A postagem mudou de estado. Abra novamente."); return@launch
            }
            val recebida = db.receber(requireNotNull(produto).origem)
            FilaLocal.preparar(this@ConferenciaActivity, recebida.id)
            aviso("Gerando novo vídeo para o anúncio...")
            finish()
        }
    }

    private fun descartar() {
        AlertDialog.Builder(this).setTitle("Descartar Postagem")
            .setMessage("O vídeo e o agendamento serão descartados da fila.")
            .setNegativeButton("Voltar", null)
            .setPositiveButton("Descartar") { _, _ ->
                tarefas.launch {
                    val dao = db.dao()
                    if (dao.descartar(id, "Descartado na conferência.", System.currentTimeMillis()) == 1) {
                        FotosBase.limpar(this@ConferenciaActivity, id)
                        ResumoAgenda.atualizar(this@ConferenciaActivity)
                        aviso("Postagem descartada.")
                        finish()
                    } else aviso("A postagem mudou de estado.")
                }
            }.show()
    }

    private fun publicarAgora() {
        val servico = ShopeeAutoPosterService.instancia
        val macro = Configuracoes.macroDePublicacao(this)
        if (servico == null || macro == null) {
            AlertDialog.Builder(this).setTitle("Publicação Automática")
                .setMessage(if (macro == null)
                    "Nenhuma macro de publicação configurada. No painel, selecione a macro da Shopee."
                else "O serviço de acessibilidade está desativado. Ative 'Fábrica Shopee' nas configurações do Android.")
                .setPositiveButton("Entendi", null).show()
            return
        }
        if (servico.estaOcupado()) { aviso("O celular está executando outra tarefa. Aguarde terminar."); return }
        AlertDialog.Builder(this).setTitle("Executar Publicação Agora")
            .setMessage("Ao confirmar, você aprova este vídeo para execução imediata, fora da grade. A macro da Shopee vai abrir o app, isolar este vídeo na galeria e executar os passos automaticamente.")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Aprovar e Iniciar Agora") { _, _ ->
                tarefas.launch {
                    when (Publicacao.executar(this@ConferenciaActivity, id, System.currentTimeMillis(), aprovarNaConferencia = true)) {
                        Publicacao.Resultado.EXECUTADA -> { aviso("Automação da Shopee iniciada!"); finish() }
                        Publicacao.Resultado.SEM_MACRO -> aviso("Macro ou acessibilidade indisponível.")
                        Publicacao.Resultado.FALHOU -> {
                            val atual = db.dao().postagem(id)
                            val motivo = when {
                                servico.estaOcupado() -> "O celular já está executando outra tarefa. Aguarde terminar."
                                !servico.telaLivre() -> "Desbloqueie o celular para iniciar a automação."
                                atual?.estado == Estado.CANCELADO.name -> "A postagem foi removida da fila."
                                else -> atual?.detalhe ?: "A postagem mudou de estado. Abra novamente para conferir."
                            }
                            aviso(motivo)
                        }
                    }
                }
            }.show()
    }

    private fun confirmarPublicacao(atual: PostagemAgendada) {
        AlertDialog.Builder(this).setTitle("Confirmar Publicação na Shopee")
            .setMessage("Confirme se o vídeo foi postado com sucesso e o produto vinculado ao carrinho laranja.")
            .setNegativeButton("Ainda não postei") { _, _ ->
                tarefas.launch {
                    db.dao().registrarPublicacao(id, false, "Operador indicou que ainda não foi postado.",
                        System.currentTimeMillis())
                    aviso("Marcado como pendente.")
                    finish()
                }
            }
            .setPositiveButton("Sim, foi postado!") { _, _ ->
                tarefas.launch {
                    db.dao().registrarPublicacao(id, true, "Confirmado manualmente pelo operador.", System.currentTimeMillis())
                    FilaLocal.atualizarAlarme(this@ConferenciaActivity)
                    ResumoAgenda.atualizar(this@ConferenciaActivity)
                    aviso("Publicação confirmada com sucesso!")
                    finish()
                }
            }.show()
    }

    override fun onPause() {
        super.onPause()
        video?.stopPlayback()
        player?.release()
        player = null
        video = null
    }
}
