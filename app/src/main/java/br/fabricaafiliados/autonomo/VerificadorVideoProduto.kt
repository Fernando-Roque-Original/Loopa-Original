package br.fabricaafiliados.autonomo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.Locale

internal enum class VereditoLocalVideoProduto {
    APROVADO_LOCAL,
    REPROVADO_LOCAL,
    INCONCLUSIVO_PRECISA_IA,
}

internal data class ResultadoVerificacaoVideoProduto(
    val aprovado: Boolean,
    val metodo: String,
    val motivo: String,
    val simMiniatura: Double = 0.0,
    val simQuadro: Double = 0.0,
    val usouIa: Boolean = false,
)

/**
 * Regras puras (sem dependência Android, 100% testáveis na JVM) para a camada
 * intermediária de conferência Produto ↔ Vídeo (determinística + gatilho de IA).
 */
internal object RegrasVinculoVideoProduto {
    private val REGEX_FAB_ID = Regex("""^FAB-(\d+)(?:-(?:IMPORTADO|VOZ))?(?: \(\d+\))?\.mp4$""", RegexOption.IGNORE_CASE)

    const val LIMIAR_MINIATURA_APROVAR = 0.72
    const val LIMIAR_MINIATURA_REPROVAR = 0.42
    const val LIMIAR_QUADRO_APROVAR = 0.68
    const val LIMIAR_QUADRO_REPROVAR = 0.46

    fun extrairPostagemIdDoNome(displayName: String?): Long? {
        val nome = displayName?.trim().orEmpty()
        return REGEX_FAB_ID.matchEntire(nome)?.groupValues?.getOrNull(1)?.toLongOrNull()
    }

    fun validarVinculoEstrutural(
        postagemId: Long,
        itemProdutoId: Long,
        produtoId: Long,
        shaEsperado: String?,
        shaObservado: String?,
        displayName: String? = null,
    ): String? {
        if (postagemId <= 0L) return "Identificador de postagem inválido."
        if (itemProdutoId != produtoId) {
            return "Postagem #$postagemId aponta para o produto #$itemProdutoId, mas foi associado o produto #$produtoId."
        }
        val idNoNome = extrairPostagemIdDoNome(displayName)
        if (idNoNome != null && idNoNome != postagemId) {
            return "O arquivo '$displayName' pertence à postagem #$idNoNome, não à postagem #$postagemId."
        }
        if (!shaEsperado.isNullOrBlank() && !shaObservado.isNullOrBlank() &&
            !shaEsperado.equals(shaObservado, ignoreCase = true)
        ) {
            return "O arquivo de vídeo na galeria não corresponde ao SHA-256 salvo para este produto (possível troca de mídia)."
        }
        return null
    }

    fun decidirCorrespondenciaVisualLocal(
        simMiniatura: Double,
        simQuadro: Double,
        temMiniaturaEmbutida: Boolean,
    ): VereditoLocalVideoProduto {
        if (temMiniaturaEmbutida && simMiniatura >= LIMIAR_MINIATURA_APROVAR) {
            return VereditoLocalVideoProduto.APROVADO_LOCAL
        }
        if (simQuadro >= LIMIAR_QUADRO_APROVAR) {
            return VereditoLocalVideoProduto.APROVADO_LOCAL
        }
        if (temMiniaturaEmbutida && simMiniatura < LIMIAR_MINIATURA_REPROVAR && simQuadro < LIMIAR_QUADRO_REPROVAR) {
            return VereditoLocalVideoProduto.REPROVADO_LOCAL
        }
        return VereditoLocalVideoProduto.INCONCLUSIVO_PRECISA_IA
    }
}

/**
 * Camada intermediária de conferência Produto ↔ Vídeo:
 * 1. Sem IA (determinística): valida integridade SHA-256, vínculo `FAB-<id>`, pasta de fotos
 *    e similaridade visual (NCC + histograma RGB) dos quadros do vídeo (e da miniatura embutida)
 *    contra as fotos reais do produto.
 * 2. Com IA (multimodal): chamada automaticamente quando a conferência local fica na zona
 *    cinzenta (ex.: vídeo externo/importado sem miniatura) ou em auditoria explícita, com selo
 *    persistido por `(postagemId, produtoId, videoSha256)` para evitar custo redundante.
 */
internal object VerificadorVideoProduto {
    private fun arquivoSelo(c: Context, postagemId: Long): File =
        File(File(c.filesDir, "videos/$postagemId").apply { mkdirs() }, "auditoria-video.json")

    fun carregarSelo(c: Context, postagemId: Long, produtoId: Long, sha256: String?): ResultadoVerificacaoVideoProduto? {
        if (sha256.isNullOrBlank()) return null
        val f = arquivoSelo(c, postagemId)
        if (!f.isFile) return null
        return runCatching {
            val o = JSONObject(f.readText())
            if (o.optLong("postagemId") != postagemId ||
                o.optLong("produtoId") != produtoId ||
                !o.optString("sha256").equals(sha256, ignoreCase = true)
            ) return null
            ResultadoVerificacaoVideoProduto(
                aprovado = o.getBoolean("aprovado"),
                metodo = o.optString("metodo", "CACHE"),
                motivo = o.optString("motivo", ""),
                simMiniatura = o.optDouble("simMiniatura", 0.0),
                simQuadro = o.optDouble("simQuadro", 0.0),
                usouIa = o.optBoolean("usouIa", false),
            )
        }.getOrNull()
    }

    private fun salvarSelo(
        c: Context,
        postagemId: Long,
        produtoId: Long,
        sha256: String,
        res: ResultadoVerificacaoVideoProduto,
    ) {
        runCatching {
            val f = arquivoSelo(c, postagemId)
            val tmp = File(f.parentFile, "${f.name}.tmp")
            val json = JSONObject()
                .put("postagemId", postagemId)
                .put("produtoId", produtoId)
                .put("sha256", sha256)
                .put("aprovado", res.aprovado)
                .put("metodo", res.metodo)
                .put("motivo", res.motivo)
                .put("simMiniatura", res.simMiniatura)
                .put("simQuadro", res.simQuadro)
                .put("usouIa", res.usouIa)
                .put("verificadoEm", System.currentTimeMillis())
                .toString(2)
            tmp.writeText(json)
            if (!tmp.renameTo(f)) {
                f.writeText(json)
                tmp.delete()
            }
        }
    }

    /**
     * Conferência completa de um arquivo local de vídeo contra o produto (usada em
     * MontagemFlowWorker, ImportacaoVideoWorker e ConferenciaActivity).
     */
    suspend fun conferirArquivo(
        c: Context,
        postagemId: Long,
        produto: Produto,
        arquivoVideo: File,
        fotosProduto: List<File>,
        shaEsperado: String? = null,
        permitirIa: Boolean = true,
        usarCache: Boolean = true,
    ): ResultadoVerificacaoVideoProduto {
        if (!arquivoVideo.isFile || arquivoVideo.length() <= 0L) {
            return ResultadoVerificacaoVideoProduto(false, "ESTRUTURAL", "Arquivo de vídeo ausente ou vazio.")
        }
        val shaAtual = sha256Arquivo(arquivoVideo)
        val erroEstrutural = RegrasVinculoVideoProduto.validarVinculoEstrutural(
            postagemId = postagemId,
            itemProdutoId = produto.id,
            produtoId = produto.id,
            shaEsperado = shaEsperado,
            shaObservado = shaAtual,
            displayName = arquivoVideo.name,
        )
        if (erroEstrutural != null) {
            return ResultadoVerificacaoVideoProduto(false, "ESTRUTURAL", erroEstrutural)
        }
        if (usarCache) {
            carregarSelo(c, postagemId, produto.id, shaAtual)?.let { return it }
        }
        val fotosValidas = fotosProduto.filter { it.isFile && it.length() > 0L }
        if (fotosValidas.isEmpty()) {
            return ResultadoVerificacaoVideoProduto(false, "ESTRUTURAL", "Fotos reais do produto indisponíveis para conferência.")
        }

        val metricas = extrairMetricasVisuaisLocais(arquivoVideo, fotosValidas)
        val vereditoLocal = RegrasVinculoVideoProduto.decidirCorrespondenciaVisualLocal(
            simMiniatura = metricas.simMiniatura,
            simQuadro = metricas.simQuadro,
            temMiniaturaEmbutida = metricas.temMiniaturaEmbutida,
        )
        val resumoSim = "miniatura=${"%.2f".format(Locale.ROOT, metricas.simMiniatura)}, quadro=${"%.2f".format(Locale.ROOT, metricas.simQuadro)}"

        when (vereditoLocal) {
            VereditoLocalVideoProduto.APROVADO_LOCAL -> {
                val res = ResultadoVerificacaoVideoProduto(
                    aprovado = true,
                    metodo = "LOCAL_SEM_IA",
                    motivo = "Produto confirmado no vídeo por assinatura visual local + SHA-256 ($resumoSim).",
                    simMiniatura = metricas.simMiniatura,
                    simQuadro = metricas.simQuadro,
                    usouIa = false,
                )
                salvarSelo(c, postagemId, produto.id, shaAtual, res)
                return res
            }
            VereditoLocalVideoProduto.REPROVADO_LOCAL -> {
                val res = ResultadoVerificacaoVideoProduto(
                    aprovado = false,
                    metodo = "LOCAL_SEM_IA",
                    motivo = "Vídeo divergente do produto detectado sem IA ($resumoSim). Confira se o vídeo pertence a outro item.",
                    simMiniatura = metricas.simMiniatura,
                    simQuadro = metricas.simQuadro,
                    usouIa = false,
                )
                salvarSelo(c, postagemId, produto.id, shaAtual, res)
                return res
            }
            VereditoLocalVideoProduto.INCONCLUSIVO_PRECISA_IA -> {
                if (!permitirIa) {
                    return ResultadoVerificacaoVideoProduto(
                        aprovado = false,
                        metodo = "LOCAL_INCONCLUSIVO",
                        motivo = "Conferência local inconclusiva ($resumoSim); exige validação por IA ou conferência manual.",
                        simMiniatura = metricas.simMiniatura,
                        simQuadro = metricas.simQuadro,
                        usouIa = false,
                    )
                }
                val parecerIa = AnaliseVideoProduto.conferir(c, arquivoVideo, fotosValidas, produto.titulo.orEmpty())
                if (!parecerIa.disponivel) {
                    // Se IA está offline e a similaridade local está razoável (ex.: vídeo externo legítimo),
                    // bloqueia apenas se estiver muito baixa; caso contrário sinaliza cautela.
                    val aceitavelSemIa = metricas.simMiniatura >= 0.55 || metricas.simQuadro >= 0.52
                    return ResultadoVerificacaoVideoProduto(
                        aprovado = aceitavelSemIa,
                        metodo = "LOCAL_FALLBACK_IA_OFF",
                        motivo = if (aceitavelSemIa) {
                            "Conferência visual local compatível ($resumoSim); IA temporariamente indisponível."
                        } else {
                            "Não foi possível confirmar se o vídeo corresponde ao produto ($resumoSim) e a IA está indisponível."
                        },
                        simMiniatura = metricas.simMiniatura,
                        simQuadro = metricas.simQuadro,
                        usouIa = false,
                    )
                }
                val res = ResultadoVerificacaoVideoProduto(
                    aprovado = parecerIa.aprovado,
                    metodo = "LOCAL+IA",
                    motivo = if (parecerIa.aprovado) {
                        "Produto confirmado no vídeo pela IA ($resumoSim). ${parecerIa.motivo}"
                    } else {
                        "IA detectou divergência entre o vídeo e o produto ($resumoSim): ${parecerIa.motivo}"
                    },
                    simMiniatura = metricas.simMiniatura,
                    simQuadro = metricas.simQuadro,
                    usouIa = true,
                )
                salvarSelo(c, postagemId, produto.id, shaAtual, res)
                return res
            }
        }
    }

    /**
     * Conferência pré-publicação (chamada pelo GuardaPublicacaoShopee antes de abrir a Shopee):
     * resolve a URI da galeria (MediaStore) ou arquivo local, confere nome `FAB-<id>`, SHA-256
     * e correspondência visual (determinística + IA se inconclusivo).
     */
    suspend fun conferirPostagemAntesDePublicar(
        c: Context,
        item: PostagemAgendada,
        produto: Produto,
        permitirIa: Boolean = true,
    ): ResultadoVerificacaoVideoProduto {
        val uriStr = item.videoUri?.trim().orEmpty()
        if (uriStr.isBlank()) {
            return ResultadoVerificacaoVideoProduto(false, "ESTRUTURAL", "Postagem sem vídeo associado.")
        }
        val uri = Uri.parse(uriStr)
        val displayName = consultarDisplayName(c, uri)
        val arquivoTmp = File(c.cacheDir, "verif-video-${item.id}.mp4")
        val arquivoParaConferir: File
        val apagarDepois: Boolean
        try {
            if (uri.scheme == "file") {
                arquivoParaConferir = File(uri.path.orEmpty())
                apagarDepois = false
            } else {
                c.contentResolver.openInputStream(uri)?.use { entrada ->
                    arquivoTmp.outputStream().use { saida -> entrada.copyTo(saida) }
                } ?: return ResultadoVerificacaoVideoProduto(false, "ESTRUTURAL", "Vídeo da galeria inacessível ($uriStr).")
                arquivoParaConferir = arquivoTmp
                apagarDepois = true
            }

            val shaAtual = sha256Arquivo(arquivoParaConferir)
            val erroEstrutural = RegrasVinculoVideoProduto.validarVinculoEstrutural(
                postagemId = item.id,
                itemProdutoId = item.produtoId,
                produtoId = produto.id,
                shaEsperado = item.videoSha256,
                shaObservado = shaAtual,
                displayName = displayName ?: arquivoParaConferir.name,
            )
            if (erroEstrutural != null) {
                return ResultadoVerificacaoVideoProduto(false, "ESTRUTURAL", erroEstrutural)
            }

            carregarSelo(c, item.id, produto.id, shaAtual)?.let { selo ->
                if (selo.aprovado) return selo
            }

            val base = FotosBase.Conjunto.de(item.fotosBase)
            val fotos = (base.usadas + base.aprovadas).distinct().map(::File).filter { it.isFile && it.length() > 0L }
            return conferirArquivo(
                c = c,
                postagemId = item.id,
                produto = produto,
                arquivoVideo = arquivoParaConferir,
                fotosProduto = fotos,
                shaEsperado = item.videoSha256,
                permitirIa = permitirIa,
                usarCache = false,
            )
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            FabricaLog.w("VerificadorVideo", "Falha ao conferir vídeo da postagem ${item.id}: ${e.message}")
            return ResultadoVerificacaoVideoProduto(false, "ERRO", "Não foi possível auditar o vídeo da postagem: ${e.message}")
        } finally {
            if (arquivoTmp.exists()) runCatching { arquivoTmp.delete() }
        }
    }

    private data class MetricasVisuaisVideo(
        val simMiniatura: Double,
        val simQuadro: Double,
        val temMiniaturaEmbutida: Boolean,
    )

    private fun extrairMetricasVisuaisLocais(video: File, fotos: List<File>): MetricasVisuaisVideo {
        val refs = fotos.take(3).mapNotNull { carregarPixelsReduzidos(it) }
        if (refs.isEmpty()) return MetricasVisuaisVideo(0.0, 0.0, false)
        val leitor = MediaMetadataRetriever()
        var melhorMiniatura = 0.0
        var melhorQuadro = 0.0
        var detectouMoldura = false
        try {
            leitor.setDataSource(video.path)
            val durMs = leitor.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val fracoes = listOf(0.20, 0.50, 0.80)
            for (frac in fracoes) {
                val tempoUs = (durMs * 1000.0 * frac).toLong().coerceAtLeast(0L)
                val frame = leitor.getFrameAtTime(tempoUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: leitor.getFrameAtTime(tempoUs, MediaMetadataRetriever.OPTION_CLOSEST)
                    ?: continue
                try {
                    val w = frame.width
                    val h = frame.height
                    if (w < 64 || h < 64) continue

                    // 1. Janela da foto embutida por VideoRenderEngine.incorporarProduto (40..360, 240..580 em 1080x1920)
                    val mx0 = (w * (40f / 1080f)).toInt().coerceIn(0, w - 16)
                    val my0 = (h * (240f / 1920f)).toInt().coerceIn(0, h - 16)
                    val mw = (w * (320f / 1080f)).toInt().coerceIn(16, w - mx0)
                    val mh = (h * (340f / 1920f)).toInt().coerceIn(16, h - my0)
                    if (temBordaBrancaMoldura(frame, mx0, my0, mw, mh)) {
                        detectouMoldura = true
                    }
                    // Recorta o miolo interno da miniatura (descontando a moldura branca de ~10px em 320px)
                    val padX = (mw * 0.06f).toInt()
                    val padY = (mh * 0.08f).toInt()
                    val miniBmp = Bitmap.createBitmap(
                        frame,
                        (mx0 + padX).coerceIn(0, w - 8),
                        (my0 + padY).coerceIn(0, h - 8),
                        (mw - padX * 2).coerceAtLeast(8),
                        (mh - padY * 2).coerceAtLeast(8),
                    )
                    try {
                        val miniPix = bitmapParaPixels(miniBmp, 96)
                        for (ref in refs) {
                            val s = MetricasVisuais.similaridade(miniPix.first, miniPix.second, miniPix.third, ref.first, ref.second, ref.third)
                            if (s > melhorMiniatura) melhorMiniatura = s
                        }
                    } finally {
                        miniBmp.recycle()
                    }

                    // 2. Região principal central do vídeo (onde o produto aparece no card local ou no Flow/Gemini)
                    val cx0 = (w * 0.12f).toInt().coerceIn(0, w - 16)
                    val cy0 = (h * 0.22f).toInt().coerceIn(0, h - 16)
                    val cw = (w * 0.76f).toInt().coerceIn(16, w - cx0)
                    val ch = (h * 0.58f).toInt().coerceIn(16, h - cy0)
                    val centroBmp = Bitmap.createBitmap(frame, cx0, cy0, cw, ch)
                    try {
                        val cenPix = bitmapParaPixels(centroBmp, 96)
                        for (ref in refs) {
                            val s = MetricasVisuais.similaridade(cenPix.first, cenPix.second, cenPix.third, ref.first, ref.second, ref.third)
                            if (s > melhorQuadro) melhorQuadro = s
                        }
                    } finally {
                        centroBmp.recycle()
                    }
                } finally {
                    frame.recycle()
                }
            }
        } catch (e: Exception) {
            FabricaLog.w("VerificadorVideo", "Falha ao extrair quadros para conferência local: ${e.message}")
        } finally {
            runCatching { leitor.release() }
        }
        return MetricasVisuaisVideo(melhorMiniatura, melhorQuadro, detectouMoldura)
    }

    private fun temBordaBrancaMoldura(frame: Bitmap, x0: Int, y0: Int, w: Int, h: Int): Boolean {
        val pontos = listOf(
            (x0 + 3) to (y0 + 3),
            (x0 + w - 4) to (y0 + 3),
            (x0 + 3) to (y0 + h - 4),
            (x0 + w - 4) to (y0 + h - 4),
            (x0 + w / 2) to (y0 + 3),
            (x0 + w / 2) to (y0 + h - 4),
        )
        var brancos = 0
        for ((px, py) in pontos) {
            if (px !in 0 until frame.width || py !in 0 until frame.height) continue
            val c = frame.getPixel(px, py)
            val r = (c ushr 16) and 0xFF
            val g = (c ushr 8) and 0xFF
            val b = c and 0xFF
            if (r >= 225 && g >= 225 && b >= 225) brancos++
        }
        return brancos >= 5
    }

    private fun carregarPixelsReduzidos(arquivo: File, lado: Int = 96): Triple<IntArray, Int, Int>? {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(arquivo.path, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
        var sample = 1
        while (opts.outWidth / sample > lado * 2 && opts.outHeight / sample > lado * 2) sample *= 2
        val bmp = BitmapFactory.decodeFile(arquivo.path, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        return try {
            bitmapParaPixels(bmp, lado)
        } finally {
            bmp.recycle()
        }
    }

    private fun bitmapParaPixels(src: Bitmap, lado: Int): Triple<IntArray, Int, Int> {
        val w = minOf(src.width, lado).coerceAtLeast(16)
        val h = minOf(src.height, lado).coerceAtLeast(16)
        val esc = if (src.width == w && src.height == h) src else Bitmap.createScaledBitmap(src, w, h, true)
        return try {
            val pixels = IntArray(w * h)
            esc.getPixels(pixels, 0, w, 0, 0, w, h)
            Triple(pixels, w, h)
        } finally {
            if (esc !== src) esc.recycle()
        }
    }

    private fun consultarDisplayName(c: Context, uri: Uri): String? {
        if (uri.scheme != "content") return uri.lastPathSegment
        return runCatching {
            c.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { cur ->
                if (cur.moveToFirst()) cur.getString(0) else null
            }
        }.getOrNull()
    }

    private fun sha256Arquivo(arquivo: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        arquivo.inputStream().use { entrada ->
            val buf = ByteArray(65_536)
            while (true) {
                val n = entrada.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(Locale.ROOT, it.toInt() and 255) }
    }
}
