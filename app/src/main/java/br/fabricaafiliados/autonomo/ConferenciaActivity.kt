package br.fabricaafiliados.autonomo

import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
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
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Conferencia e analise completa de qualquer item da fila.
 *
 * O operador compara o video com as fotografias que o originaram, revisa roteiro,
 * legenda e horario agendado, e decide: aprovar (entra na grade de horarios),
 * reprovar (descartar, regenerar ou trocar a base) ou publicar agora, fora da grade.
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
    private var candidatoEmPreviaId: String? = null
    private var fusoAtual: ZoneId = ZoneId.of("America/Bahia")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        id = intent.getLongExtra("id", 0L)
        val raiz = layout("Análise e Conferência", "Revise o vídeo UGC, fotos, roteiro e status do anúncio na fila.")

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
            fusoAtual = ZoneId.of(dao.config()?.fuso ?: "America/Bahia")
            desenhar(atual, fusoAtual)
        }
    }

    private fun desenhar(atual: PostagemAgendada, fuso: ZoneId) {
        val p = produto
        val pacote = FlowRepositorio.carregar(this, id)

        // --- Card 1: Produto & Status ---
        cardProduto.removeAllViews()
        cardProduto.tituloSecao("1. Anúncio na Shopee")
        cardProduto.texto(p?.titulo ?: "Anúncio sem título", cor = COR_TEXTO_TITULO, tamanhoSp = 16f).setTextIsSelectable(true)
        p?.let { prod ->
            FiltroRelevanciaProduto.avaliar(prod).badges.forEach {
                cardProduto.badge(it, COR_AMBER_TEXTO, COR_AMBER_FUNDO)
            }
            if (ConfigShopeeApi.ativa(this)) {
                cardProduto.textoMuted(ResumoFinanceiroShopee.texto(prod))
                cardProduto.botaoSecundario("Gerar e copiar link rastreável") {
                    tarefas.launch {
                        try {
                            val curto = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                val motorAtual = getSharedPreferences("shopee_roi_motores", MODE_PRIVATE).getString(id.toString(), null)
                                    ?: pacote?.motor
                                    ?: atual.metodoGeracao
                                    ?: "local"
                                val subIds = ShopeeGraphql.subIdsRastreaveis(id, motorAtual)
                                requireNotNull(ConfigShopeeApi.cliente(this@ConferenciaActivity)).linkCurto(
                                    prod.urlCanonica ?: prod.origem, subIds)
                            }
                            copiar("Link rastreável", curto)
                        } catch (e: Exception) { aviso(e.message ?: "Link curto indisponível.") }
                    }
                }
            }
            cardProduto.botaoSecundario("Copiar título") { copiar("Título", prod.titulo.orEmpty()) }
            val link = prod.urlCanonica?.takeIf { LinkShopee.doTexto(it) != null } ?: prod.origem
            cardProduto.botaoSecundario("Copiar link do produto") { copiar("Link do produto", link) }
            cardProduto.botaoSecundario("Abrir produto na Shopee") {
                runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) }
                    .onFailure { aviso("Não foi possível abrir o produto.") }
            }
            cardProduto.botaoSecundario("Copiar todos os dados") {
                copiar("Dados do produto", listOf(prod.titulo.orEmpty(), link, atual.roteiro.orEmpty(), atual.legenda.orEmpty(), pacote?.direcaoVoz.orEmpty(), pacote?.prompts?.joinToString("\n\n").orEmpty()).filter(String::isNotBlank).joinToString("\n\n"))
            }
        }
        if (!p?.origem.isNullOrBlank()) {
            cardProduto.textoMuted(p.origem).setTextIsSelectable(true)
        }

        val (badgeTxt, badgeCor, badgeBg) = when (atual.estado) {
            Estado.PRONTO.name -> Triple("PRONTO PARA CONFERÊNCIA", COR_EMERALD_TEXTO, COR_EMERALD_FUNDO)
            Estado.AGENDADO.name -> Triple("AGENDADO NA GRADE", COR_AZUL_TEXTO, COR_AZUL_FUNDO)
            Estado.APROVADO.name -> Triple("APROVADO", COR_EMERALD_TEXTO, COR_EMERALD_FUNDO)
            Estado.CONFERIR_PUBLICACAO.name -> Triple("CONFERIR NA SHOPEE", COR_AMBER_TEXTO, COR_AMBER_FUNDO)
            Estado.AGUARDANDO_FLOW.name -> Triple("AGUARDANDO GERAÇÃO", COR_AMBER_TEXTO, COR_AMBER_FUNDO)
            Estado.MONTANDO_FLOW.name, Estado.IMPORTANDO_VIDEO.name -> Triple("MONTANDO VÍDEO", COR_AZUL_TEXTO, COR_AZUL_FUNDO)
            Estado.PUBLICADO.name -> Triple("PUBLICADO", COR_EMERALD_TEXTO, COR_EMERALD_FUNDO)
            Estado.ERRO.name -> Triple("ERRO NA PRODUÇÃO", Color.parseColor("#FCA5A5"), Color.parseColor("#7F1D1D"))
            else -> Triple(atual.estado, COR_TEXTO_PADRAO, COR_SUBCARD)
        }
        cardProduto.badge(badgeTxt, corTexto = badgeCor, corFundo = badgeBg)
        if (atual.modoNoturno) cardProduto.textoMuted("Preparado pelo modo noturno · aguardando sua revisão")
        atual.metodoGeracao?.let { cardProduto.textoMuted("Método específico: ${MetodoGeracao.nome(it)}") }
        atual.horario?.let { h ->
            val fmt = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
            cardProduto.texto("Horário agendado: ${fmt.format(Instant.ofEpochMilli(h).atZone(fuso))}", tamanhoSp = 14f)
        }
        pacote?.let { pac ->
            val ordemTxt = pac.ordem.takeIf { it.isNotEmpty() }?.joinToString(" → ", transform = OrdemGeracao::nome)
            cardProduto.textoMuted(
                "Gerador: ${OrdemGeracao.nome(pac.motor)}" + (ordemTxt?.let { " · Ordem: $it" } ?: "")
            )
        }
        if (!atual.detalhe.isNullOrBlank()) {
            cardProduto.textoMuted("Detalhe: ${atual.detalhe}").setTextIsSelectable(true)
        }

        // --- Card 2: Vídeo Player ---
        //
        // O defeito anterior: o VideoView usava MATCH_PARENT de largura e 280dp
        // fixos de altura. Num vídeo 9:16 com ajuste automático, o Surface recebia
        // 433x1540 px de conteúdo dentro de uma janela de 433x770 px, das quais
        // quase tudo sobrava em preto. A prévia ficava preta e cortada, apesar de
        // o MP4 existir.
        //
        // Agora o contêiner recebe exatamente a proporção do arquivo, medida pelo
        // MediaMetadataRetriever, e o vídeo é desenhado como CENTER_CROP — como o
        // próprio app da Shopee exibe o vídeo vertical.
        cardVideo.removeAllViews()
        video?.stopPlayback()
        player?.release()
        player = null
        video = null
        cardVideo.tituloSecao("2. Vídeo Vertical UGC (9:16)")
        val candidatos = CandidatosVideo.listar(this, id)
        val candidatoSelecionado = candidatos.firstOrNull { it.selecionado }
        val candidatoEmPrevia = candidatos.firstOrNull { it.id == candidatoEmPreviaId }
            ?: if (atual.videoUri.isNullOrBlank()) candidatos.lastOrNull() else null
        val uriVideo = candidatoEmPrevia?.let { Uri.fromFile(File(it.arquivo)) }
            ?: atual.videoUri?.let(Uri::parse)
        val metadados = uriVideo?.let(::medirVideo)
        val existeVideo = !atual.videoUri.isNullOrBlank() && atual.videoUri.let(Uri::parse).let(::medirVideo) != null

        if (candidatoEmPrevia != null) {
            val emUso = candidatoEmPrevia.selecionado && !atual.videoUri.isNullOrBlank()
            cardVideo.badge(
                if (emUso) "EM USO: ${candidatoEmPrevia.rotulo}" else "PRÉVIA: ${candidatoEmPrevia.rotulo}",
                if (emUso) COR_EMERALD_TEXTO else COR_AZUL_TEXTO,
                if (emUso) COR_EMERALD_FUNDO else COR_AZUL_FUNDO,
            )
        } else if (candidatoSelecionado != null && candidatos.size > 1) {
            cardVideo.badge("EM USO: ${candidatoSelecionado.rotulo}", COR_EMERALD_TEXTO, COR_EMERALD_FUNDO)
        }

        if (metadados != null && uriVideo != null) {
            val proporcao = proporcaoVideo(metadados)
            cardVideo.textoMuted(
                "${metadados.largura}x${metadados.altura} · " +
                    "${"%.1f".format(metadados.duracaoMs / 1000.0)}s · " +
                    "${if (metadados.temAudio) "com áudio PT-BR" else "sem áudio"} · " +
                    "${"%.2f".format(proporcao)}:1"
            )

            // A prévia é limitada pela altura útil da tela, senão um 9:16 ocuparia
            // mais que o visor inteiro e o operador não veria os botões de decisão.
            val larguraAlvo = resources.displayMetrics.widthPixels - dp(2 * 16 + 2 * 16 + 2)
            val alturaMax = (resources.displayMetrics.heightPixels * 0.62f).toInt()
            val (larguraCaixa, alturaCaixa) = PreviaVideo.moldura(larguraAlvo, alturaMax, proporcao)

            val moldura = android.widget.FrameLayout(this).apply {
                layoutParams = LinearLayout.LayoutParams(larguraCaixa, alturaCaixa).apply {
                    bottomMargin = dp(8)
                    gravity = android.view.Gravity.CENTER_HORIZONTAL
                }
                background = GradientDrawable().apply {
                    setColor(Color.BLACK)
                    cornerRadius = dp(12).toFloat()
                }
                clipToOutline = true
            }

            val vv = VideoView(this).apply {
                setVideoURI(uriVideo)
                setMediaController(MediaController(this@ConferenciaActivity).also { it.setAnchorView(this) })
                layoutParams = android.widget.FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
                )
                // O MediaController da plataforma troca o layout para WRAP_CONTENT
                // em onPrepared e o vídeo voltava a encolher. O contentor externo
                // fixa o tamanho; aqui o vídeo preenche a moldura.
                setOnPreparedListener { mp ->
                    player = mp
                    mp.isLooping = true
                    mp.setVideoScalingMode(MediaPlayer.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING)
                    val lp = layoutParams
                    lp.width = ViewGroup.LayoutParams.MATCH_PARENT
                    lp.height = ViewGroup.LayoutParams.MATCH_PARENT
                    layoutParams = lp
                    start()
                }
                setOnErrorListener { _, oQue, extra ->
                    // Sem retorno true o Android mostra o diálogo "Não é possível
                    // reproduzir o vídeo"; aqui a falha vira mensagem do próprio app.
                    cardVideo.texto(
                        "O Android não conseguiu reproduzir este vídeo (erro $oQue/$extra). Abra pelo botão abaixo.",
                        cor = COR_AMBER_TEXTO
                    )
                    true
                }
            }
            video = vv
            moldura.addView(vv)
            cardVideo.addView(moldura)

            if (candidatoEmPrevia != null && (!candidatoEmPrevia.selecionado || atual.videoUri.isNullOrBlank())) {
                cardVideo.botaoPrimario("✓ Usar este vídeo (${candidatoEmPrevia.rotulo}) para postar") {
                    selecionarCandidato(atual, candidatoEmPrevia)
                }
            }

            if (uriVideo.scheme == "content") {
                cardVideo.botaoSecundario("▶ Abrir no player do sistema") {
                    runCatching {
                        startActivity(
                            android.content.Intent(android.content.Intent.ACTION_VIEW)
                                .setDataAndType(uriVideo, "video/mp4")
                                .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        )
                    }.onFailure { aviso("Nenhum player disponível para abrir o vídeo.") }
                }
            }
            val seloAtual = VerificadorVideoProduto.carregarSelo(this, atual.id, atual.produtoId, atual.videoSha256)
            if (seloAtual != null) {
                if (seloAtual.aprovado) {
                    cardVideo.badge("✓ Produto × Vídeo conferido (${seloAtual.metodo})", COR_EMERALD_TEXTO, COR_EMERALD_FUNDO)
                } else {
                    cardVideo.badge("⚠ Alerta Produto × Vídeo (${seloAtual.metodo})", COR_AMBER_TEXTO, COR_AMBER_FUNDO)
                }
                if (seloAtual.motivo.isNotBlank()) cardVideo.textoMuted(seloAtual.motivo)
            }
            cardVideo.botaoSecundario("🔍 Conferir se vídeo bate com o produto (Local + IA)") {
                aviso("Conferindo vídeo × produto (assinatura local + IA)…")
                tarefas.launch {
                    val res = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        val prod = FabricaDb.obter(this@ConferenciaActivity).dao().produto(atual.produtoId)
                        if (prod == null) {
                            ResultadoVerificacaoVideoProduto(false, "ERRO", "Produto não encontrado.")
                        } else {
                            VerificadorVideoProduto.conferirPostagemAntesDePublicar(this@ConferenciaActivity, atual, prod, permitirIa = true)
                        }
                    }
                    aviso(if (res.aprovado) "✓ Conferência OK (${res.metodo}): ${res.motivo}" else "⚠ Divergência (${res.metodo}): ${res.motivo}")
                    desenhar(atual, fuso)
                }
            }
            cardVideo.textoMuted("Produto inteiro, transições suaves, trilha animada CC0 e legendas sincronizadas com a voz PT-BR.")
        } else {
            val aguardandoVideo = atual.estado in listOf(
                Estado.AGUARDANDO_INICIO.name, Estado.PENDENTE.name, Estado.PREPARANDO.name, Estado.AGUARDANDO_FLOW.name, Estado.MONTANDO_FLOW.name, Estado.ERRO.name
            )
            cardVideo.texto(
                if (aguardandoVideo) "O vídeo ainda não foi concluído (estado: ${atual.estado})."
                else "O arquivo de vídeo não está disponível neste dispositivo.",
                cor = COR_AMBER_TEXTO,
            )
            if (atual.estado in listOf(Estado.AGUARDANDO_FLOW.name, Estado.MONTANDO_FLOW.name)) {
                cardVideo.botaoPrimario("🎥 Abrir geração do vídeo") {
                    startActivity(Intent(this, FlowActivity::class.java).putExtra("id", id))
                }
            }
        }

        if (!atual.videoUri.isNullOrBlank() && atual.estado in setOf(Estado.PRONTO.name, Estado.APROVADO.name, Estado.AGENDADO.name, Estado.PUBLICADO.name)) {
            cardVideo.botaoSecundario("📦 Preparar outra postagem deste vídeo") {
                AlertDialog.Builder(this).setTitle("Criar outro post com este vídeo?")
                    .setMessage("Você está aprovando uma nova postagem do mesmo vídeo. O histórico do post atual será preservado. Depois escolha o lote, a quantidade e os intervalos.")
                    .setNegativeButton("Voltar", null).setPositiveButton("Preparar novo post") { _, _ ->
                        tarefas.launch {
                            try {
                                PostsDerivados.prepararAtual(this@ConferenciaActivity, id)
                                startActivity(Intent(this@ConferenciaActivity, PostagemMassaActivity::class.java))
                            } catch (e: Exception) { aviso(e.message.orEmpty()) }
                        }
                    }.show()
            }
        }
        val origemVersoes = atual.origemPostagemId ?: id
        if (CandidatosVideo.listar(this, origemVersoes).size > 1) {
            cardVideo.botaoPrimario("📦 Postar duas ou mais versões separadamente") {
                startActivity(Intent(this, VersoesPostagemActivity::class.java).putExtra("id", origemVersoes))
            }
        }
        if (atual.origemPostagemId != null) {
            cardVideo.textoMuted(atual.rotuloVersao ?: "Post separado do mesmo produto")
            cardVideo.botaoSecundario("Assistir às outras versões do produto") {
                startActivity(Intent(this, ConferenciaActivity::class.java).putExtra("id", atual.origemPostagemId))
            }
        }

        if (candidatos.size > 1 || (candidatos.isNotEmpty() && atual.videoUri.isNullOrBlank())) {
            cardVideo.texto("🎬 Vídeos gerados — escolha qual usar (${candidatos.size})", cor = COR_TEXTO_TITULO, tamanhoSp = 15f)
            cardVideo.textoMuted("Mesmo quando a IA reprova um vídeo do Gemini ou Flow e segue para outro método, todas as versões ficam salvas aqui para você assistir e escolher.")
            val ativoNaPreviaId = candidatoEmPrevia?.id ?: candidatoSelecionado?.id
            for (cand in candidatos) {
                val sc = cardVideo.subcard()
                val emUso = cand.selecionado && !atual.videoUri.isNullOrBlank()
                val naPrevia = cand.id == ativoNaPreviaId
                sc.texto(cand.rotulo, cor = COR_TEXTO_TITULO, tamanhoSp = 14f)
                if (emUso) sc.badge("✓ SELECIONADO PARA POSTAR", COR_EMERALD_TEXTO, COR_EMERALD_FUNDO)
                if (naPrevia && !emUso) sc.badge("▶ ASSISTINDO AGORA", COR_AZUL_TEXTO, COR_AZUL_FUNDO)
                when (cand.aprovadoIa) {
                    true -> sc.badge("IA aprovou", COR_EMERALD_TEXTO, COR_EMERALD_FUNDO)
                    false -> sc.badge("IA reprovou (salvo para sua escolha)", COR_AMBER_TEXTO, COR_AMBER_FUNDO)
                    null -> Unit
                }
                if (!cand.motivoIa.isNullOrBlank()) {
                    sc.textoMuted("Análise IA: ${cand.motivoIa}")
                }
                if (!naPrevia) {
                    sc.botaoSecundario("▶ Assistir na prévia") {
                        candidatoEmPreviaId = cand.id
                        desenhar(atual, fuso)
                    }
                }
                if (!emUso) {
                    sc.botaoPrimario("✓ Escolher este vídeo para postar") {
                        selecionarCandidato(atual, cand)
                    }
                }
            }
        }

        if (atual.estado in RemontagemVoz.estadosPermitidos && RemontagemVoz.fonteAudioGemini(this, atual.id) != null) {
            cardVideo.botaoSecundario("🎙️ Montagem local com a voz deste Gemini (sem legenda)") {
                tarefas.launch {
                    runCatching { RemontagemVoz.iniciarComVozGemini(this@ConferenciaActivity, atual.id) }
                        .onSuccess {
                            aviso("Montagem local com a voz do Gemini iniciada (sem legenda). Aguarde o aviso.")
                            finish()
                        }
                        .onFailure { aviso(it.message ?: "Não foi possível montar com a voz do Gemini.") }
                }
            }
        }

        if (atual.estado in ImportacaoVideo.estadosPermitidos && !atual.roteiro.isNullOrBlank()) {
            cardVideo.botaoSecundario("📁 Usar um vídeo do celular no lugar") {
                if (ShopeeAutoPosterService.instancia?.estaOcupado() == true) {
                    aviso("Pare a macro em andamento antes de importar o vídeo.")
                } else startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).setType("video/*")
                    .addCategory(Intent.CATEGORY_OPENABLE)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION), 71)
            }
        }

        // --- Card 3: Fotos de Base ---
        cardFotos.removeAllViews()
        cardFotos.tituloSecao("3. Fotos de Base Utilizadas")
        val base = FotosBase.Conjunto.de(atual.fotosBase)
        if (base.usadas.isEmpty()) {
            cardFotos.textoMuted("As fotos desta produção ainda não foram extraídas ou são de versão anterior.")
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
        val arquivoStoryboard = FlowRepositorio.arquivoStoryboard(this, id)
        if (arquivoStoryboard.isFile && arquivoStoryboard.length() > 0L) {
            cardFotos.botaoSecundario("🧩 Fatiar Storyboard 2×3 em 6 quadros para Montagem Local") {
                tarefas.launch {
                    try {
                        val quadros: List<String> = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            val pastaQuadros = File(filesDir, "videos/$id/storyboard-quadros")
                            StoryboardFatiador.fatiarParaArquivos(arquivoStoryboard, pastaQuadros)
                                .map { it.absolutePath }
                        }
                        val novaBase = FotosBase.Conjunto(
                            aprovadas = (quadros + base.aprovadas).distinct(),
                            usadas = quadros,
                        )
                        regenerar(novaBase, "local")
                        aviso("Storyboard 2×3 fatiado em ${quadros.size} quadros editoriais! Montando vídeo local…")
                    } catch (e: Exception) {
                        aviso("Falha ao fatiar storyboard: ${e.message}")
                    }
                }
            }
        }

        // --- Card 4: Roteiro & Legenda ---
        cardRoteiro.removeAllViews()
        cardRoteiro.tituloSecao("4. Roteiro & Legenda")
        pacote?.direcaoVoz?.takeIf { it.isNotBlank() }?.let {
            cardRoteiro.textoMuted("Direção de voz: $it").setTextIsSelectable(true)
        }

        pacote?.prompts?.forEachIndexed { i, prompt ->
            cardRoteiro.botaoSecundario("Copiar prompt da cena ${i+1}") { copiar("Prompt", prompt) }
        }
        if (!atual.roteiro.isNullOrBlank()) {
            val scRoteiro = cardRoteiro.subcard()
            scRoteiro.texto("Locução do Vídeo:", cor = COR_TEXTO_MUTED, tamanhoSp = 12f)
            scRoteiro.texto("\"${atual.roteiro}\"", cor = COR_TEXTO_PADRAO, tamanhoSp = 14f).setTextIsSelectable(true)
            cardRoteiro.botaoSecundario("Copiar Roteiro") {
                getSystemService(ClipboardManager::class.java)
                    .setPrimaryClip(ClipData.newPlainText("Roteiro Shopee", atual.roteiro))
                aviso("Roteiro copiado.")
            }
            cardRoteiro.botaoSecundario("Configurar e ouvir vozes offline") {
                startActivity(Intent(this, VozActivity::class.java))
            }
            if (atual.estado in RemontagemVoz.estadosPermitidos) {
                cardRoteiro.botaoSecundario("Editar clima por cena e remontar com fotos reais") {
                    editarClimas(atual)
                }
            }
        }

        val scLegenda = cardRoteiro.subcard()
        val tamLegenda = atual.legenda?.length ?: 0
        scLegenda.texto("Legenda SEO ($tamLegenda / 149 caracteres - 0 emojis):", cor = COR_TEXTO_MUTED, tamanhoSp = 12f)
        scLegenda.texto(atual.legenda.orEmpty(), cor = COR_TEXTO_TITULO, tamanhoSp = 14f).setTextIsSelectable(true)

        cardRoteiro.botaoSecundario("Copiar Legenda") {
            getSystemService(ClipboardManager::class.java)
                .setPrimaryClip(ClipData.newPlainText("Legenda Shopee", atual.legenda.orEmpty()))
            aviso("Legenda copiada.")
        }

        // --- Card 5: Ações Decisórias ---
        cardAcoes.removeAllViews()
        cardAcoes.tituloSecao("5. Ações do Operador")
        val aprovavel = atual.estado == Estado.PRONTO.name
        val reprovavel = atual.estado in listOf(
            Estado.PRONTO.name, Estado.APROVADO.name, Estado.AGENDADO.name, Estado.AGUARDA_DESBLOQUEIO.name, Estado.ERRO.name
        )
        if (aprovavel) {
            cardAcoes.botaoPrimario(if (atual.somenteLote) "Aprovar para postagem em massa" else "Aprovar Vídeo (Agendar na Grade)") { aprovar() }
        } else {
            cardAcoes.textoMuted("Estado atual na fila: ${atual.estado}.")
        }
        if (reprovavel) {
            cardAcoes.botaoSecundario("Reprovar (Regenerar ou Trocar Foto)") { reprovar(base) }
        }

        if (atual.estado in listOf(Estado.PRONTO.name, Estado.APROVADO.name, Estado.AGENDADO.name, Estado.AGUARDA_DESBLOQUEIO.name, Estado.CONFERIR_PUBLICACAO.name) && existeVideo) {
            cardAcoes.botaoSecundario("Publicar Imediatamente (Executar Macro Agora)") { publicarAgora() }
            cardAcoes.botaoSecundario("Preparar na Shopee sem clicar em Publicar") { publicarAgora(semPublicar = true) }
        }

        if (atual.estado == Estado.AGUARDANDO_INICIO.name) {
            cardAcoes.botaoPrimario("▶ Começar") {
                if (!exigirModoTrabalho()) return@botaoPrimario
                tarefas.launch { FilaLocal.preparar(this@ConferenciaActivity, id); aviso("Anúncio na fila para produção."); finish() }
            }
        }
        if (atual.estado == Estado.PREPARANDO.name) {
            cardAcoes.botaoSecundario("🔄 Reiniciar preparação agora") {
                if (!exigirModoTrabalho()) return@botaoSecundario
                tarefas.launch {
                    FilaLocal.avancar(this@ConferenciaActivity, substituir = true)
                    aviso("Preparação reiniciada agora.")
                }
            }
        }
        if (atual.estado == Estado.ERRO.name) {
            val temGeracaoSalva = FlowRepositorio.carregar(this, id) != null
            cardAcoes.botaoPrimario(if (temGeracaoSalva) "Continuar geração existente" else "Tentar preparar novamente") {
                if (!exigirModoTrabalho()) return@botaoPrimario
                if (temGeracaoSalva) {
                    startActivity(Intent(this, FlowActivity::class.java).putExtra("id", id))
                    return@botaoPrimario
                }
                tarefas.launch {
                    val mudado = db.dao().mudarEstado(id, Estado.ERRO.name, Estado.PENDENTE.name, null, System.currentTimeMillis())
                    if (mudado == 1) {
                        FilaLocal.preparar(this@ConferenciaActivity, id, substituir = true)
                        aviso("Preparação reiniciada.")
                        finish()
                    } else aviso("A postagem mudou de estado.")
                }
            }
        }

        if (atual.estado == Estado.CONFERIR_PUBLICACAO.name) {
            cardAcoes.botaoPrimario("Confirmar Publicação Concluída") { confirmarPublicacao(atual) }
        }

        if (atual.estado !in listOf(Estado.EXECUTANDO.name, Estado.CANCELADO.name)) {
            cardAcoes.botaoSecundario("🗑️ Remover da fila") {
                AlertDialog.Builder(this)
                    .setTitle("Remover da fila")
                    .setMessage("Remover este anúncio da fila de postagens? Você poderá compartilhá-lo novamente depois.")
                    .setNegativeButton("Cancelar", null)
                    .setPositiveButton("Remover") { _, _ ->
                        tarefas.launch {
                            if (FilaLocal.remover(this@ConferenciaActivity, id)) {
                                aviso("Removido da fila.")
                                finish()
                            } else aviso("Não foi possível remover no estado atual.")
                        }
                    }.show()
            }
        }
    }

    private fun selecionarCandidato(atual: PostagemAgendada, cand: CandidatoVideo) {
        if (ShopeeAutoPosterService.instancia?.estaOcupado() == true) {
            aviso("Aguarde a automação terminar antes de trocar o vídeo.")
            return
        }
        tarefas.launch {
            var novoUri: Uri? = null
            var atualizado = false
            try {
                val uriAnterior = atual.videoUri
                val escolhido = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val arquivo = File(cand.arquivo)
                    check(arquivo.isFile && arquivo.length() > 0L) { "Arquivo do vídeo escolhido não está mais disponível." }
                    val render = VideoRenderEngine(this@ConferenciaActivity)
                    val sha = cand.sha256.ifBlank { render.hash(arquivo) }
                    val dao = db.dao()
                    check(dao.duplicados(sha, id) == 0) { "Este vídeo já está em outra postagem da fila." }
                    val exportado = render.exportar(arquivo, "FAB-$id.mp4")
                    novoUri = exportado
                    val detalhe = "Vídeo escolhido na conferência: ${cand.rotulo}."
                    val alterou = dao.atualizarVideoEscolhido(id, exportado.toString(), sha, detalhe, System.currentTimeMillis())
                    check(alterou == 1) { "A postagem mudou de estado e não pôde trocar o vídeo." }
                    atualizado = true
                    CandidatosVideo.marcarSelecionado(this@ConferenciaActivity, id, cand.id)
                    if (!uriAnterior.isNullOrBlank() && uriAnterior != exportado.toString() && dao.outrasReferenciasVideo(uriAnterior, id) == 0) {
                        runCatching { contentResolver.delete(Uri.parse(uriAnterior), null, null) }
                    }
                    dao.postagem(id)
                }
                if (escolhido != null) {
                    item = escolhido
                    candidatoEmPreviaId = cand.id
                    desenhar(escolhido, fusoAtual)
                    aviso("Vídeo escolhido: ${cand.rotulo}.")
                }
            } catch (e: Exception) {
                if (!atualizado) novoUri?.let { runCatching { contentResolver.delete(it, null, null) } }
                aviso(e.message ?: "Não foi possível selecionar este vídeo.")
            }
        }
    }

    /**
     * Lê largura, altura, duração e trilha de áudio do MP4 exportado.
     *
     * Devolve `null` quando o arquivo não existe ou está ilegível, para a tela
     * cair na mensagem de indisponibilidade em vez de mostrar uma moldura preta.
     */
    private fun editarClimas(atual: PostagemAgendada) {
        val roteiro = atual.roteiro.orEmpty()
        val cenas = runCatching { NarracaoRepositorio.carregar(this, id, roteiro) }.getOrElse {
            aviso(it.message ?: "Não foi possível ler as cenas."); return
        }
        val campos = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(16), dp(8), dp(16), dp(8)); setBackgroundColor(COR_CARD)
        }
        campos.texto("Refaz o vídeo com as fotos reais do anúncio, a voz configurada e os climas abaixo, inteiramente no celular. O texto permanece igual. Depois, confira e aprove a nova versão.")
        val seletores = cenas.mapIndexed { i, cena ->
            campos.texto("Cena ${i + 1}: ${cena.texto}")
            campos.seletor(listOf("Automático · ${ClimaCena.resolver(cena.copy(clima = null), i, cenas.size).rotulo}") + ClimaCena.entries.map { it.rotulo },
                ClimaCena.ler(cena.clima)?.let { ClimaCena.entries.indexOf(it) + 1 } ?: 0)
        }
        val scroll = android.widget.ScrollView(this).apply { addView(campos) }
        AlertDialog.Builder(this).setTitle("Clima da narração por cena").setView(scroll)
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Aplicar às fotos reais") { _, _ ->
                val editadas = cenas.mapIndexed { i, cena -> cena.copy(clima = seletores[i].selectedItemPosition
                    .takeIf { it > 0 }?.let { ClimaCena.entries[it - 1].codigo }) }
                tarefas.launch {
                    runCatching { RemontagemVoz.iniciar(this@ConferenciaActivity, id, roteiro, editadas) }
                        .onSuccess { aviso("Montagem local iniciada. A nova versão aguardará conferência."); finish() }
                        .onFailure { aviso(it.message ?: "Falha ao iniciar a montagem.") }
                }
            }.show()
    }

    internal fun medirVideo(uri: Uri): MetadadosVideo? {
        return try {
            val extrator = android.media.MediaExtractor()
            try {
                if (uri.scheme == "file") {
                    val caminho = uri.path ?: return null
                    if (!File(caminho).isFile) return null
                    extrator.setDataSource(caminho)
                } else {
                    val afd = contentResolver.openAssetFileDescriptor(uri, "r") ?: return null
                    afd.use { extrator.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
                }
                val formatos = (0 until extrator.trackCount).map(extrator::getTrackFormat)
                val faixa = formatos.firstOrNull {
                    it.getString(android.media.MediaFormat.KEY_MIME)?.startsWith("video/") == true
                }
                faixa?.let {
                    MetadadosVideo(
                        largura = it.getInteger(android.media.MediaFormat.KEY_WIDTH),
                        altura = it.getInteger(android.media.MediaFormat.KEY_HEIGHT),
                        duracaoMs = it.getLong(android.media.MediaFormat.KEY_DURATION) / 1000L,
                        temAudio = formatos.any { f ->
                            f.getString(android.media.MediaFormat.KEY_MIME)?.startsWith("audio/") == true
                        },
                    )
                }
            } finally {
                extrator.release()
            }
        } catch (e: Exception) {
            FabricaLog.w("Conferencia", "Não foi possível medir o vídeo $uri: ${e.message}")
            null
        }
    }

    private fun copiar(rotulo: String, texto: String) {
        getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(rotulo, texto))
        aviso("$rotulo copiado.")
    }

    @Deprecated("Compatibilidade com o seletor de documentos")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 71 || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            .onFailure { aviso("O seletor não concedeu acesso persistente ao vídeo."); return }
        val opcoes = booleanArrayOf(false, false)
        AlertDialog.Builder(this).setTitle("O que já está pronto neste vídeo?")
            .setMultiChoiceItems(arrayOf("Já tem locução (manter áudio)", "Já tem legendas (não adicionar outras)"), opcoes) { _, i, marcado -> opcoes[i] = marcado }
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Usar este vídeo") { _, _ ->
                tarefas.launch {
                    runCatching { ImportacaoVideo.iniciar(this@ConferenciaActivity, id, uri, opcoes[0], opcoes[1]) }
                        .onSuccess { aviso("Vídeo recebido. A montagem aparecerá aqui para nova conferência."); finish() }
                        .onFailure { aviso(it.message ?: "Não foi possível importar o vídeo.") }
                }
            }.show()
    }

    private fun ampliar(caminho: String) {        val img = ImageView(this).apply {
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
                if (dao.postagem(id)?.somenteLote == true) {
                    aviso("Versão aprovada! Escolha o lote e os intervalos para postar.")
                    startActivity(Intent(this@ConferenciaActivity, PostagemMassaActivity::class.java))
                } else {
                    FilaLocal.distribuir(this@ConferenciaActivity)
                    aviso("Aprovado! O vídeo foi inserido na grade de postagens da Shopee.")
                }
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
                "Gerar outro vídeo com as mesmas fotos" -> escolherMetodoParaRefazer(base)
                else -> escolherOutraBase(base, outras)
            }
        }.show()
    }

    private fun escolherOutraBase(base: FotosBase.Conjunto, outras: List<String>) {
        val nomes = outras.map { File(it).name }.toTypedArray()
        AlertDialog.Builder(this).setTitle("Escolha a nova foto de base").setItems(nomes) { _, i ->
            val nova = outras[i]
            val reordenadas = listOf(nova) + base.usadas.filter { it != nova }
            escolherMetodoParaRefazer(FotosBase.Conjunto(base.aprovadas, reordenadas))
        }.show()
    }

    private fun escolherMetodoParaRefazer(base: FotosBase.Conjunto) {
        val opcoes = MetodoGeracao.opcoesAtivas(FlowRepositorio.desativados(this))
        AlertDialog.Builder(this).setTitle("Método para refazer este vídeo")
            .setItems(opcoes.map(MetodoGeracao::nome).toTypedArray()) { _, indice ->
                regenerar(base, opcoes[indice])
            }.setNegativeButton("Cancelar", null).show()
    }

    private fun regenerar(base: FotosBase.Conjunto, metodo: String) {
        if (!exigirModoTrabalho()) return
        tarefas.launch {
            val dao = db.dao()
            if (dao.refazerVideo(id, MetodoGeracao.especifico(metodo), base.toJson(), System.currentTimeMillis()) != 1) {
                aviso("A postagem mudou de estado. Abra novamente."); return@launch
            }
            FlowRepositorio.limpar(this@ConferenciaActivity, id)
            FilaLocal.preparar(this@ConferenciaActivity, id)
            FilaLocal.atualizarAlarme(this@ConferenciaActivity)
            ResumoAgenda.atualizar(this@ConferenciaActivity)
            aviso("Novo vídeo na fila: ${MetodoGeracao.nome(metodo)}.")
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
                        produto?.id?.let { dao.liberarParProduto(it) }
                        FotosBase.limpar(this@ConferenciaActivity, id)
                        FilaLocal.atualizarAlarme(this@ConferenciaActivity)
                        ResumoAgenda.atualizar(this@ConferenciaActivity)
                        aviso("Postagem descartada.")
                        finish()
                    } else aviso("A postagem mudou de estado.")
                }
            }.show()
    }

    private fun publicarAgora(semPublicar: Boolean = false) {
        if (!exigirModoTrabalho()) return
        val servico = ShopeeAutoPosterService.instancia
        val macro = Configuracoes.macroDePublicacao(this)
        if (servico == null || macro == null) {
            AlertDialog.Builder(this).setTitle("Publicação Automática")
                .setMessage(if (macro == null)
                    "Nenhuma macro de publicação configurada. No painel, selecione a macro da Shopee."
                else "O serviço de acessibilidade está desativado. Ative 'Loopa' nas configurações do Android.")
                .setPositiveButton("Entendi", null).show()
            return
        }
        if (servico.estaOcupado()) { aviso("O celular está executando outra tarefa. Aguarde terminar."); return }
        AlertDialog.Builder(this).setTitle("Executar Publicação Agora")
            .setMessage(if (semPublicar) "A macro prepara o vídeo e a legenda e tenta vincular o produto. Para antes de Publicar, com a tela disponível para você revisar ou escolher outro produto manualmente." else "Ao confirmar, você aprova este vídeo para execução imediata, fora da grade (funciona mesmo após o limite diário). A macro da Shopee vai abrir o app, isolar este vídeo na galeria e executar os passos automaticamente.")
            .setNegativeButton("Cancelar", null)
            .setPositiveButton("Aprovar e Iniciar Agora") { _, _ ->
                if (!exigirModoTrabalho()) return@setPositiveButton
                tarefas.launch {
                    when (Publicacao.executar(this@ConferenciaActivity, id, System.currentTimeMillis(), aprovarNaConferencia = true, semPublicar = semPublicar)) {
                        Publicacao.Resultado.EXECUTADA -> { aviso("Automação da Shopee iniciada!"); finish() }
                        Publicacao.Resultado.SEM_MACRO -> aviso("Macro ou acessibilidade indisponível.")
                        Publicacao.Resultado.SEM_INTERNET -> aviso("Sem conexão com a internet. Conecte-se para publicar na Shopee.")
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
                    // Antes isto chamava registrarPublicacao(id, false, ...), que
                    // grava estado PUBLICADO e publicadaEm: a negativa do operador
                    // consumia horario da grade e inflava a contagem diaria.
                    val alterou = db.dao().marcarAindaNaoPostei(id,
                        "Operador indicou que ainda não foi postado. Confirme na Shopee.", System.currentTimeMillis())
                    if (alterou == 1) {
                        aviso("Continua pendente de confirmação na Shopee.")
                        ResumoAgenda.atualizar(this@ConferenciaActivity)
                    } else {
                        aviso("A postagem mudou de estado. Abra novamente.")
                    }
                    finish()
                }
            }
            .setPositiveButton("Sim, foi postado!") { _, _ ->
                tarefas.launch {
                    val confirmou = db.dao().registrarPublicacao(id, true,
                        "Confirmado manualmente pelo operador.", System.currentTimeMillis())
                    if (confirmou != 1) {
                        aviso("A postagem mudou de estado. Abra novamente para conferir.")
                    } else {
                        FilaLocal.atualizarAlarme(this@ConferenciaActivity)
                        ResumoAgenda.atualizar(this@ConferenciaActivity)
                        aviso("Publicação confirmada com sucesso!")
                    }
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

    internal data class MetadadosVideo(
        val largura: Int,
        val altura: Int,
        val duracaoMs: Long,
        val temAudio: Boolean,
    )

    internal companion object {
        /**
         * Proporção (largura / altura) usada para dimensionar o contentor do
         * vídeo. Delega para [PreviaVideo] para o cálculo ser verificável na JVM,
         * sem carregar a Activity nem as cores do tema.
         */
        fun proporcaoVideo(m: MetadadosVideo): Float =
            PreviaVideo.proporcao(m.largura, m.altura)
    }
}

/**
 * Geometria da prévia de vídeo da conferência.
 *
 * Fica fora da Activity porque a classe base [Tela] resolve cores no bloco
 * estático: qualquer teste JVM que tocasse na Activity falhava com
 * `ExceptionInInitializerError` antes mesmo de medir a proporção.
 */
internal object PreviaVideo {
    const val PROPORCAO_PADRAO = 9f / 16f

    /** Proporção largura/altura; sem metadados válidos usa o 9:16 do pipeline. */
    fun proporcao(largura: Int, altura: Int): Float =
        if (largura > 0 && altura > 0) largura.toFloat() / altura.toFloat() else PROPORCAO_PADRAO

    /**
     * Tamanho exato do contentor do vídeo.
     *
     * A largura é a variável independente; a altura vem da proporção real do
     * arquivo e é limitada por [alturaMaxima] para a prévia não engolir os
     * botões de decisão do operador.
     */
    fun moldura(larguraDisponivel: Int, alturaMaxima: Int, proporcao: Float): Pair<Int, Int> {
        val p = if (proporcao > 0f) proporcao else PROPORCAO_PADRAO
        val larguraMax = larguraDisponivel.coerceAtLeast(1)
        val alturaMax = alturaMaxima.coerceAtLeast(1)
        // Quando a altura bate no limite, a largura encolhe junto: a moldura mantém
        // a proporção do arquivo e o vídeo preenche tudo, sem faixa preta lateral.
        if (larguraMax / p <= alturaMax) return larguraMax to (larguraMax / p).toInt().coerceAtLeast(1)
        return (alturaMax * p).toInt().coerceIn(1, larguraMax) to alturaMax
    }
}
