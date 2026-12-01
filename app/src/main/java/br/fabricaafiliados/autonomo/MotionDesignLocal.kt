package br.fabricaafiliados.autonomo

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import java.io.File
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Gerador de legendas ASS estilo "vídeos de cortes":
 * palavras maiores, centralizadas na faixa superior da tela,
 * contorno espesso e micro-animação de entrada para máxima leitura sem cobrir o fechamento ou a UI.
 */
internal object LegendasAss {
    const val TAMANHO_FONTE = 94
    const val TAMANHO_FECHAMENTO = 96
    const val ALINHAMENTO = 8
    /** Topo central, 200px abaixo da borda em 1920px; libera a região central do produto. */
    const val MARGEM_VERTICAL = 200
    const val MARGEM_LATERAL = 64

    fun agruparPalavras(roteiro: String): List<String> {
        val termos = roteiro.replace(Regex("[{}\\\\]"), "")
            .split(Regex("\\s+"))
            .filter(String::isNotBlank)
        if (termos.isEmpty()) return emptyList()
        val blocos = mutableListOf<String>()
        val atual = mutableListOf<String>()
        var chars = 0
        for (palavra in termos) {
            val proximoChars = if (atual.isEmpty()) palavra.length else chars + 1 + palavra.length
            val excede = atual.size >= 3 || (atual.size >= 2 && proximoChars > 18) || (atual.isNotEmpty() && proximoChars > 22)
            if (excede) {
                blocos += atual.joinToString(" ")
                atual.clear()
                chars = 0
            }
            atual += palavra
            chars = if (atual.size == 1) palavra.length else chars + 1 + palavra.length
        }
        if (atual.isNotEmpty()) blocos += atual.joinToString(" ")
        return blocos
    }

    fun gerar(
        roteiro: String,
        centesimosLegenda: Int = 965,
        fechamento: Boolean = false,
        centesimosVideo: Int = centesimosLegenda,
        tempoAudio: Double = 1.0,
    ): String {
        val blocos = agruparPalavras(roteiro)
        val totalCentesimosLegenda = centesimosLegenda.coerceAtLeast(100)
        val totalCentesimosVideo = centesimosVideo.coerceAtLeast(totalCentesimosLegenda)
        val cues = SincronizadorLegendaVoz.distribuirBlocosNaJanela(
            blocos = blocos,
            inicioSeg = 0.0,
            fimSeg = totalCentesimosLegenda / 100.0,
            maxCentVideo = totalCentesimosVideo,
        )
        return montarAss(ajustarTempo(cues, tempoAudio), fechamento, totalCentesimosVideo)
    }

    /**
     * Gera legendas ASS ancoradas cena-a-cena nos tempos reais de fala medidos nos WAVs
     * do narrador (zero deriva acumulada e texto 100% fiel ao que foi efetivamente falado).
     */
    fun gerarSincronizado(
        trechos: List<TrechoSincronizado>,
        fechamento: Boolean = false,
        centesimosVideo: Int,
        tempoAudio: Double = 1.0,
    ): String {
        val totalCentesimosVideo = centesimosVideo.coerceAtLeast(100)
        val cues = SincronizadorLegendaVoz.planejarCuesPorTrechos(trechos, totalCentesimosVideo)
        return montarAss(ajustarTempo(cues, tempoAudio), fechamento, totalCentesimosVideo)
    }

    /**
     * Gera legendas ASS dinâmicas cravadas diretamente nos timestamps palavra-por-palavra
     * retornados pelo Groq Whisper (ajustando o deslocamento do corte de silêncio inicial).
     */
    fun gerarPorPalavras(
        palavras: List<PalavraWhisper>,
        deslocamentoCorteSeg: Double = 0.0,
        fechamento: Boolean = false,
        centesimosVideo: Int,
        tempoAudio: Double = 1.0,
    ): String {
        val totalCentesimosVideo = centesimosVideo.coerceAtLeast(100)
        val cues = LegendasWhisper.gerarCuesPorPalavras(palavras, deslocamentoCorteSeg, totalCentesimosVideo)
        return montarAss(ajustarTempo(cues, tempoAudio), fechamento, totalCentesimosVideo)
    }

    internal fun ajustarTempo(cues: List<CueLegenda>, tempo: Double): List<CueLegenda> {
        require(tempo.isFinite() && tempo > 0)
        return cues.map { it.copy(inicioCent = (it.inicioCent / tempo).roundToInt(), fimCent = (it.fimCent / tempo).roundToInt()) }
    }

    internal fun montarAss(cues: List<CueLegenda>, fechamento: Boolean, totalCentesimosVideo: Int): String =
        buildString {
            appendLine("[Script Info]\nScriptType: v4.00+\nPlayResX: 1080\nPlayResY: 1920\nWrapStyle: 0")
            appendLine("[V4+ Styles]")
            appendLine("Format: Name, Fontname, Fontsize, PrimaryColour, SecondaryColour, OutlineColour, BackColour, Bold, Italic, Underline, StrikeOut, ScaleX, ScaleY, Spacing, Angle, BorderStyle, Outline, Shadow, Alignment, MarginL, MarginR, MarginV, Encoding")
            appendLine("Style: Default,Roboto,$TAMANHO_FONTE,&H00FFFFFF,&H0000FFFF,&H00000000,&H90000000,-1,0,0,0,100,100,0,0,1,7,4,$ALINHAMENTO,$MARGEM_LATERAL,$MARGEM_LATERAL,$MARGEM_VERTICAL,1")
            appendLine("[Events]\nFormat: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text")
            val ultimoFimFala = cues.lastOrNull()?.fimCent ?: 0
            val inicioFechamento = maxOf(totalCentesimosVideo * 7 / 10, (ultimoFimFala - 90).coerceAtLeast(totalCentesimosVideo * 7 / 10))
                .coerceAtMost((totalCentesimosVideo - 40).coerceAtLeast(0))
            for (cue in cues) {
                // O fechamento substitui o último bloco na mesma faixa; não sobrepõe dois textos.
                val fim = if (fechamento) minOf(cue.fimCent, inicioFechamento) else cue.fimCent
                if (fim <= cue.inicioCent) continue
                val textoEstilizado = SincronizadorLegendaVoz.estilizarBlocoAss(cue.texto)
                appendLine(
                    "Dialogue: 0,${assTempo(cue.inicioCent)},${assTempo(fim)},Default,,0,0,0,," +
                        "{\\fscx90\\fscy90\\t(0,65,\\fscx104\\fscy104)\\t(65,130,\\fscx100\\fscy100)\\fad(35,35)}$textoEstilizado"
                )
            }
            if (fechamento) {
                val inicio = inicioFechamento
                val fim = (totalCentesimosVideo - 22).coerceAtLeast(inicio + 30)
                appendLine("Dialogue: 1,${assTempo(inicio)},${assTempo(fim)},Default,,0,0,0,,{\\an5\\pos(540,960)\\fs$TAMANHO_FECHAMENTO\\b1\\bord7\\shad4\\fscx92\\fscy92\\t(0,90,\\fscx104\\fscy104)\\t(90,170,\\fscx100\\fscy100)\\fad(80,80)}CONFIRA JÁ")
            }
        }

    internal fun assTempo(cent: Int): String {
        val total = cent.coerceAtLeast(0)
        val minutos = total / 6000
        val segundos = (total % 6000) / 100
        val resto = total % 100
        return String.format(Locale.ROOT, "0:%02d:%02d.%02d", minutos, segundos, resto)
    }
}

/** Comercial de 11 a 12s: preserva palavras, limita ajuste de cadência e recusa fala longa. */
internal object PlanejamentoAudioLocal {
    const val DURACAO_PADRAO_SEG = DuracaoVideo.PADRAO_SEG
    internal data class Plano(val duracaoTotalSeg: Double, val tempoAudio: Double, val duracaoFalaFinalSeg: Double)
    fun calcular(duracaoAudioSeg: Double, alvoSeg: Double = DURACAO_PADRAO_SEG): Plano {
        require(duracaoAudioSeg.isFinite() && duracaoAudioSeg > 0.0) { "A voz não produziu áudio utilizável." }
        require(alvoSeg in DuracaoVideo.MIN_SEG..DuracaoVideo.MAX_SEG) { "A duração deve ficar entre 11 e 12 segundos." }
        val tempo = maxOf(1.0, duracaoAudioSeg / (alvoSeg - .3))
        require(tempo <= 1.15) { "Narração longa para o comercial de 11 a 12s. Encurte o roteiro e remonte; nenhuma palavra foi cortada." }
        return Plano(alvoSeg, tempo, duracaoAudioSeg / tempo)
    }
}

/**
 * Prepara camadas de motion design para a montagem local a partir de fotos paradas:
 * - Fundo 9:16 preenchido com blur bokeh suave + vinheta + luz de estúdio (sem bordas pretas)
 * - Card flutuante do produto com cantos arredondados, borda de vidro e sombra realista
 * - Faixa diagonal de brilho (light sweep) para animação sobre o produto
 */
internal object MotionDesignLocal {
    const val BG_LARGURA = 1620
    const val BG_ALTURA = 2880
    private const val BG_PAN_MAX_X = BG_LARGURA - 1080
    private const val BG_PAN_MAX_Y = BG_ALTURA - 1920
    private const val CARD_MAX_LARGURA = 876
    private const val CARD_MAX_ALTURA = 1020
    private const val CARD_PADDING = 72
    private const val CARD_RAIO = 46f

    internal data class CamadaSlide(val fundo: File, val card: File)
    internal data class PacoteCamadas(val slides: List<CamadaSlide>, val brilho: File)

    /**
     * Calcula a trajetória contínua (estilo Ken Burns / pan de câmera) percorrendo a foto
     * meio borrada do anúncio no fundo: diagonais e varreduras horizontais alternadas por cena,
     * sempre dentro dos limites de [BG_LARGURA]x[BG_ALTURA] (sem bordas pretas nem zoompan trêmulo).
     */
    internal fun expressaoPanFundo(indiceCena: Int, duracaoSeg: Double): Pair<String, String> {
        val d = String.format(Locale.ROOT, "%.5f", duracaoSeg.coerceAtLeast(0.2))
        val p = "min(t/$d,1)"
        val mx = BG_PAN_MAX_X // 540px de curso horizontal
        val yMargem = 120
        val yCurso = (BG_PAN_MAX_Y - yMargem * 2).coerceAtLeast(120) // 720px de curso vertical
        val yFim = yMargem + yCurso
        val yCentro = BG_PAN_MAX_Y / 2
        return when (indiceCena.coerceAtLeast(0) % 6) {
            0 -> "$mx*$p" to "$yMargem+$yCurso*$p"                 // Diagonal ↘ (topo-esq → baixo-dir)
            1 -> "$mx*$p" to "$yCentro"                            // Horizontal → (esquerda → direita)
            2 -> "$mx*(1-$p)" to "$yMargem+$yCurso*$p"             // Diagonal ↙ (topo-dir → baixo-esq)
            3 -> "$mx*(1-$p)" to "${yCentro - 40}"                 // Horizontal ← (direita → esquerda)
            4 -> "$mx*$p" to "$yFim-$yCurso*$p"                    // Diagonal ↗ (baixo-esq → topo-dir)
            else -> "$mx*(1-$p)" to "$yFim-$yCurso*$p"             // Diagonal ↖ (baixo-dir → topo-esq)
        }
    }

    fun prepararCamadas(imagens: List<File>, pasta: File): PacoteCamadas {
        val slides = imagens.mapIndexed { idx, foto ->
            val src = decodificarSeguro(foto, 1600)
            try {
                val fundoFile = File(pasta, "motion-bg-$idx.jpg")
                val cardFile = File(pasta, "motion-card-$idx.png")
                gerarFundoBlur(src, fundoFile)
                gerarCardFlutuante(src, cardFile)
                CamadaSlide(fundoFile, cardFile)
            } finally {
                src.recycle()
            }
        }
        val brilhoFile = File(pasta, "motion-sheen.png")
        gerarFaixaBrilho(brilhoFile)
        return PacoteCamadas(slides, brilhoFile)
    }

    /** Cortes secos entre fotos completas, com a primeira já visível no quadro zero. */
    fun montarFiltroGrafico(
        quantidadeSlides: Int,
        caminhoAss: String,
        tempoAudio: Double,
        duracaoTotalSeg: Double = PlanejamentoAudioLocal.DURACAO_PADRAO_SEG,
    ): String {
        fun num(v: Double) = String.format(Locale.ROOT, "%.5f", v)
        val n = quantidadeSlides
        val idxBrilho = n * 2
        val idxAudio = n * 2 + 1
        val partes = mutableListOf<String>()

        if (n > 1) {
            val saidasBrilho = (0 until n).joinToString("") { "[sh$it]" }
            partes += "[$idxBrilho:v]split=$n$saidasBrilho"
        }

        val durSlideMedia = (duracaoTotalSeg / n.coerceAtLeast(1)).coerceAtLeast(1.5)
        for (i in 0 until n) {
            val bgIn = i * 2
            val cardIn = i * 2 + 1
            val shIn = if (n > 1) "[sh$i]" else "[$idxBrilho:v]"
            val dir = if (i % 2 == 0) "1" else "-1"
            val (panX, panY) = expressaoPanFundo(i, durSlideMedia)

            // 1. Fundo meio borrado percorrendo a foto do anúncio (diagonal / horizontal, sem zoompan trêmulo)
            partes += "[$bgIn:v]crop=1080:1920:x='$panX':y='$panY',setsar=1[bg$i]"

            // 2. Foto completa já na posição final desde t=0; apenas deslocamento sutil sem zoom.
            partes += "[bg$i][$cardIn:v]overlay=" +
                "x='(W-w)/2+$dir*16*sin(2*PI*t/3.6)':" +
                "y='(H-h)/2+115+14*sin(2*PI*t/2.6)':" +
                "shortest=1[c$i]"

            // 3. Passagem de brilho diagonal suave sobre o produto
            partes += "[c$i]${shIn}overlay=" +
                "x='if(between(t,0.55,1.65),-w+(W+w)*(t-0.55)/1.10,-w-100)':" +
                "y='(H-h)/2+110':" +
                "shortest=1,fps=30,format=yuv420p,setpts=PTS-STARTPTS[v$i]"
        }

        val plano = RitmoCenas.planejar(n, duracaoTotalSeg)
        for (foto in 0 until n) {
            val indices = plano.indices.filter { plano[it].foto == foto }
            if (indices.isEmpty()) {
                partes += "[v$foto]nullsink"
            } else if (indices.size == 1) {
                partes += "[v$foto]null[fonte${indices.single()}]"
            } else {
                partes += "[v$foto]split=${indices.size}" + indices.joinToString("") { "[fonte$it]" }
            }
        }
        plano.forEachIndexed { i, cena ->
            partes += "[fonte$i]trim=duration=${num(cena.duracaoSeg)},setpts=PTS-STARTPTS[cena$i]"
        }
        partes += plano.indices.joinToString("") { "[cena$it]" } +
            "concat=n=${plano.size}:v=1:a=0[junto]"
        val streamJunto = "[junto]"

        val fadeOutSt = (duracaoTotalSeg - 0.22).coerceAtLeast(0.5)
        partes += "${streamJunto}ass=filename=$caminhoAss:fontsdir=/system/fonts,fade=t=out:st=${num(fadeOutSt)}:d=0.22[v]"
        partes += "[$idxAudio:a]atempo=${num(tempoAudio)},loudnorm=I=-16:TP=-1.5:LRA=11,aresample=48000,alimiter=limit=0.84:level=false,apad,atrim=duration=${num(duracaoTotalSeg)}[a]"
        return partes.joinToString(";")
    }

    const val DURACAO_TRANSICAO_SEG = 0.30
    val TRANSICOES_DINAMICAS = listOf("smoothleft", "slideleft", "wipeleft", "smoothright", "dissolve")

    fun escolherTransicao(indiceTransicao: Int): String =
        TRANSICOES_DINAMICAS[indiceTransicao.coerceAtLeast(0) % TRANSICOES_DINAMICAS.size]

    /**
     * Filtro de cena isolada (3 entradas: 0=fundo, 1=card, 2=brilho), sem `split` nem `concat`.
     *
     * O grafo completo com `split` + `concat` força o FFmpeg a enfileirar centenas de quadros
     * 1080x1920 descomprimidos em RAM enquanto o `concat` consome as cenas anteriores — causando
     * SIGKILL pelo lowmemorykiller (~1,9 GB) em aparelhos de 4 GB. Renderizar cada cena curta
     * isoladamente e depois encadear em pares reduz o pico de memória para ~80–120 MB.
     *
     * O fundo percorre a foto meio borrada do anúncio (diagonal / esquerda→direita / direita→esquerda),
     * enquanto o card do produto permanece inteiro e nítido em destaque desde t=0.
     */
    fun montarFiltroCena(indiceFoto: Int, duracaoSeg: Double, indiceCena: Int = indiceFoto): String {
        require(indiceFoto >= 0 && duracaoSeg.isFinite() && duracaoSeg > 0.0)
        fun num(v: Double) = String.format(Locale.ROOT, "%.5f", v)
        val (panX, panY) = expressaoPanFundo(indiceCena, duracaoSeg)
        val dir = if (indiceCena % 2 == 0) "1" else "-1"
        val (exprX, exprY) = when (indiceCena % 3) {
            0 -> "(W-w)/2+$dir*24*sin(2*PI*t/2.9)" to "(H-h)/2+112+16*sin(2*PI*t/2.2)"
            1 -> "(W-w)/2+$dir*28*cos(2*PI*t/3.2)" to "(H-h)/2+118-18*sin(2*PI*t/2.5)"
            else -> "(W-w)/2+$dir*20*sin(2*PI*t/2.4)" to "(H-h)/2+108+20*cos(2*PI*t/2.8)"
        }
        val sweepInicio = if (duracaoSeg <= 1.2) "0.18" else "0.35"
        val sweepFim = if (duracaoSeg <= 1.2) "0.95" else "1.35"
        val sweepDur = if (duracaoSeg <= 1.2) "0.77" else "1.00"
        return listOf(
            "[0:v]crop=1080:1920:x='$panX':y='$panY',setsar=1[bg]",
            "[bg][1:v]overlay=x='$exprX':y='$exprY':shortest=1[c]",
            "[c][2:v]overlay=x='if(between(t,$sweepInicio,$sweepFim),-w+(W+w)*(t-$sweepInicio)/$sweepDur,-w-100)':y='(H-h)/2+110':shortest=1," +
                "hue=s=1.06,fps=30,format=yuv420p,trim=duration=${num(duracaoSeg)},setpts=PTS-STARTPTS[v]",
        ).joinToString(";")
    }

    /**
     * Filtro de transição `xfade` entre apenas 2 clipes pré-renderizados (máximo 2 decodificadores
     * simultâneos em RAM). Normaliza `fps=30` e `settb=AVTB` para evitar erro de timebase.
     */
    fun montarFiltroTransicaoPar(
        duracaoPrimeiroSeg: Double,
        duracaoTransicaoSeg: Double = DURACAO_TRANSICAO_SEG,
        transicao: String = "smoothleft",
    ): String {
        require(duracaoPrimeiroSeg.isFinite() && duracaoPrimeiroSeg > 0.2)
        require(duracaoTransicaoSeg.isFinite() && duracaoTransicaoSeg in 0.1..1.0)
        fun num(v: Double) = String.format(Locale.ROOT, "%.5f", v)
        val d = minOf(duracaoTransicaoSeg, duracaoPrimeiroSeg * 0.40)
        val offset = (duracaoPrimeiroSeg - d).coerceAtLeast(0.05)
        return "[0:v]fps=30,format=yuv420p,settb=AVTB,setpts=PTS-STARTPTS[v0];" +
            "[1:v]fps=30,format=yuv420p,settb=AVTB,setpts=PTS-STARTPTS[v1];" +
            "[v0][v1]xfade=transition=$transicao:duration=${num(d)}:offset=${num(offset)},format=yuv420p[v]"
    }

    private fun decodificarSeguro(arquivo: File, maxLado: Int): Bitmap {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(arquivo.path, opts)
        var sample = 1
        while (opts.outWidth / sample > maxLado * 2 || opts.outHeight / sample > maxLado * 2) {
            sample *= 2
        }
        val dec = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(arquivo.path, dec)
            ?: error("Não foi possível decodificar a imagem ${arquivo.name}.")
    }

    private fun gerarFundoBlur(src: Bitmap, destino: File) {
        // 1. Center-crop para 9:16 em resolução intermediária (405x720) para efeito "meio borrado"
        // reconhecível enquanto a câmera percorre a foto do anúncio no fundo.
        val miniW = 405
        val miniH = 720
        val mini = Bitmap.createBitmap(miniW, miniH, Bitmap.Config.ARGB_8888)
        val escala = maxOf(miniW.toFloat() / src.width, miniH.toFloat() / src.height)
        val dx = (miniW - src.width * escala) / 2f
        val dy = (miniH - src.height * escala) / 2f
        val matriz = Matrix().apply {
            setScale(escala, escala)
            postTranslate(dx, dy)
        }
        Canvas(mini).drawBitmap(src, matriz, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

        // 2. Desfoque médio suave: mantém formas e cores do produto reconhecíveis no fundo sem competir com o card
        aplicarBoxBlur(mini, raio = 6)
        aplicarBoxBlur(mini, raio = 4)

        // 3. Amplia suavemente para BG_LARGURA x BG_ALTURA (1620x2880, com folga de 540x960px para pan contínuo)
        val fundo = Bitmap.createBitmap(BG_LARGURA, BG_ALTURA, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(fundo)
            canvas.drawBitmap(
                mini,
                null,
                Rect(0, 0, BG_LARGURA, BG_ALTURA),
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
            )
            // Vinheta editorial moderada para dar contraste ao card sem apagar a foto que percorre o fundo
            val gradVinheta = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, 0f, BG_ALTURA.toFloat(),
                    intArrayOf(
                        Color.parseColor("#580A0F1A"),
                        Color.parseColor("#240A0F1A"),
                        Color.parseColor("#200A0F1A"),
                        Color.parseColor("#660A0F1A"),
                    ),
                    floatArrayOf(0f, 0.28f, 0.72f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, 0f, BG_LARGURA.toFloat(), BG_ALTURA.toFloat(), gradVinheta)

            // Halo luminoso sutil atrás do card central
            val luzCentro = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    BG_LARGURA / 2f, BG_ALTURA * 0.56f, BG_LARGURA * 0.58f,
                    intArrayOf(Color.parseColor("#24FFFFFF"), Color.TRANSPARENT),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, 0f, BG_LARGURA.toFloat(), BG_ALTURA.toFloat(), luzCentro)

            destino.outputStream().use { out ->
                fundo.compress(Bitmap.CompressFormat.JPEG, 88, out)
            }
        } finally {
            mini.recycle()
            fundo.recycle()
        }
    }

    private fun gerarCardFlutuante(src: Bitmap, destino: File) {
        val escala = min(CARD_MAX_LARGURA.toFloat() / src.width, CARD_MAX_ALTURA.toFloat() / src.height)
        val cardW = ((src.width * escala).roundToInt().coerceAtLeast(240) / 2) * 2
        val cardH = ((src.height * escala).roundToInt().coerceAtLeast(240) / 2) * 2
        val totalW = cardW + CARD_PADDING * 2
        val totalH = cardH + CARD_PADDING * 2

        val saida = Bitmap.createBitmap(totalW, totalH, Bitmap.Config.ARGB_8888)
        val sombraMiniW = (totalW / 4).coerceAtLeast(32)
        val sombraMiniH = (totalH / 4).coerceAtLeast(32)
        val sombraMini = Bitmap.createBitmap(sombraMiniW, sombraMiniH, Bitmap.Config.ARGB_8888)
        try {
            // 1. Sombra suave realista renderizada por box blur (independente de aceleração de hardware)
            val cSombra = Canvas(sombraMini)
            val rectMini = RectF(
                CARD_PADDING / 4f,
                (CARD_PADDING + 22f) / 4f,
                (CARD_PADDING + cardW) / 4f,
                (CARD_PADDING + cardH + 22f) / 4f,
            )
            cSombra.drawRoundRect(
                rectMini, CARD_RAIO / 4f, CARD_RAIO / 4f,
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(175, 0, 0, 0) },
            )
            aplicarBoxBlur(sombraMini, raio = 7)
            aplicarBoxBlur(sombraMini, raio = 5)

            val canvas = Canvas(saida)
            canvas.drawBitmap(
                sombraMini,
                null,
                Rect(0, 0, totalW, totalH),
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
            )

            // 2. Foto nítida recortada com cantos arredondados suaves
            val cardRect = RectF(
                CARD_PADDING.toFloat(),
                CARD_PADDING.toFloat(),
                (CARD_PADDING + cardW).toFloat(),
                (CARD_PADDING + cardH).toFloat(),
            )
            val clip = Path().apply { addRoundRect(cardRect, CARD_RAIO, CARD_RAIO, Path.Direction.CW) }
            canvas.save()
            canvas.clipPath(clip)
            canvas.drawBitmap(
                src,
                null,
                cardRect,
                Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG),
            )
            // Brilho sutil superior para sensação de vidro/estúdio
            val brilhoTopo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    cardRect.left, cardRect.top, cardRect.left, cardRect.top + cardH * 0.24f,
                    intArrayOf(Color.parseColor("#24FFFFFF"), Color.TRANSPARENT),
                    floatArrayOf(0f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(cardRect, brilhoTopo)
            canvas.restore()

            // 3. Borda fina translúcida de vidro ao redor do card
            val paintBorda = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3f
                shader = LinearGradient(
                    cardRect.left, cardRect.top, cardRect.right, cardRect.bottom,
                    intArrayOf(Color.parseColor("#66FFFFFF"), Color.parseColor("#22FFFFFF"), Color.parseColor("#44FFFFFF")),
                    floatArrayOf(0f, 0.5f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRoundRect(cardRect, CARD_RAIO, CARD_RAIO, paintBorda)

            destino.outputStream().use { out ->
                saida.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        } finally {
            sombraMini.recycle()
            saida.recycle()
        }
    }

    private fun gerarFaixaBrilho(destino: File) {
        val w = 440
        val h = 1120
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bmp)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, w.toFloat(), h * 0.35f,
                    intArrayOf(
                        Color.TRANSPARENT,
                        Color.parseColor("#18FFFFFF"),
                        Color.parseColor("#34FFFFFF"),
                        Color.parseColor("#18FFFFFF"),
                        Color.TRANSPARENT,
                    ),
                    floatArrayOf(0f, 0.34f, 0.50f, 0.66f, 1f),
                    Shader.TileMode.CLAMP,
                )
            }
            val caminho = Path().apply {
                moveTo(w * 0.24f, 0f)
                lineTo(w.toFloat(), 0f)
                lineTo(w * 0.76f, h.toFloat())
                lineTo(0f, h.toFloat())
                close()
            }
            canvas.drawPath(caminho, paint)
            destino.outputStream().use { out ->
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        } finally {
            bmp.recycle()
        }
    }

    /** Box blur separável em memória (O(W*H) independente do raio), incluindo canal alfa. */
    private fun aplicarBoxBlur(bmp: Bitmap, raio: Int) {
        if (raio < 1) return
        val w = bmp.width
        val h = bmp.height
        val pix = IntArray(w * h)
        val tmp = IntArray(w * h)
        bmp.getPixels(pix, 0, w, 0, 0, w, h)
        val div = raio * 2 + 1

        // Horizontal
        for (y in 0 until h) {
            val base = y * w
            var sa = 0; var sr = 0; var sg = 0; var sb = 0
            for (i in -raio..raio) {
                val p = pix[base + i.coerceIn(0, w - 1)]
                sa += (p ushr 24) and 255; sr += (p ushr 16) and 255
                sg += (p ushr 8) and 255; sb += p and 255
            }
            for (x in 0 until w) {
                tmp[base + x] = ((sa / div) shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                val pOut = pix[base + (x - raio).coerceIn(0, w - 1)]
                val pIn = pix[base + (x + raio + 1).coerceIn(0, w - 1)]
                sa += ((pIn ushr 24) and 255) - ((pOut ushr 24) and 255)
                sr += ((pIn ushr 16) and 255) - ((pOut ushr 16) and 255)
                sg += ((pIn ushr 8) and 255) - ((pOut ushr 8) and 255)
                sb += (pIn and 255) - (pOut and 255)
            }
        }

        // Vertical
        for (x in 0 until w) {
            var sa = 0; var sr = 0; var sg = 0; var sb = 0
            for (i in -raio..raio) {
                val p = tmp[i.coerceIn(0, h - 1) * w + x]
                sa += (p ushr 24) and 255; sr += (p ushr 16) and 255
                sg += (p ushr 8) and 255; sb += p and 255
            }
            for (y in 0 until h) {
                pix[y * w + x] = ((sa / div) shl 24) or ((sr / div) shl 16) or ((sg / div) shl 8) or (sb / div)
                val pOut = tmp[(y - raio).coerceIn(0, h - 1) * w + x]
                val pIn = tmp[(y + raio + 1).coerceIn(0, h - 1) * w + x]
                sa += ((pIn ushr 24) and 255) - ((pOut ushr 24) and 255)
                sr += ((pIn ushr 16) and 255) - ((pOut ushr 16) and 255)
                sg += ((pIn ushr 8) and 255) - ((pOut ushr 8) and 255)
                sb += (pIn and 255) - (pOut and 255)
            }
        }
        bmp.setPixels(pix, 0, w, 0, 0, w, h)
    }
}
