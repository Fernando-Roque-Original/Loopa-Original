package br.fabricaafiliados.autonomo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Estratégia que resolveu a posição de um box na tela.
 */
enum class MetodoDeteccao {
    ACCESSIBILITY_ID,
    ACCESSIBILITY_TEXT,
    ACCESSIBILITY_DESC,
    ACCESSIBILITY_CLASS,
    TEMPLATE_MATCHING,
    COR_REGIAO,
    COORDENADA_RELATIVA,
    OCR_FALLBACK,
}

/**
 * Retângulo em pixels independente de framework Android (testável em JVM).
 */
data class CaixaPx(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2
    val area: Long get() = width.toLong() * height.toLong()
    val valida: Boolean get() = width > 0 && height > 0

    fun contem(x: Float, y: Float): Boolean = x >= left && x <= right && y >= top && y <= bottom

    fun paraRect(): Rect = Rect(left, top, right, bottom)

    fun recortarNaTela(larguraTela: Int, alturaTela: Int): CaixaPx {
        val l = left.coerceIn(0, larguraTela)
        val t = top.coerceIn(0, alturaTela)
        val r = right.coerceIn(l, larguraTela)
        val b = bottom.coerceIn(t, alturaTela)
        return CaixaPx(l, t, r, b)
    }

    fun iou(outro: CaixaPx): Float {
        val interL = max(left, outro.left)
        val interT = max(top, outro.top)
        val interR = min(right, outro.right)
        val interB = min(bottom, outro.bottom)
        val interW = (interR - interL).coerceAtLeast(0)
        val interH = (interB - interT).coerceAtLeast(0)
        val interArea = interW.toDouble() * interH.toDouble()
        if (interArea <= 0.0) return 0f
        val uniao = area.toDouble() + outro.area.toDouble() - interArea
        return if (uniao <= 0.0) 0f else (interArea / uniao).toFloat()
    }

    companion object {
        fun deRect(r: Rect): CaixaPx = CaixaPx(r.left, r.top, r.right, r.bottom)
    }
}

/**
 * Definição persistível de um elemento de interface identificado por bounding box
 * normalizado (0..1) + metadados de acessibilidade e aparência visual.
 */
data class BoxDefinicao(
    val nome: String,
    val pacote: String = MacroPadraoShopee.PACOTE_SHOPEE,
    /** Coordenadas normalizadas (0f..1f): origem (x, y) e dimensões (w, h). */
    val x: Float,
    val y: Float,
    val w: Float,
    val h: Float,
    val textos: List<String> = emptyList(),
    val resourceIds: List<String> = emptyList(),
    val contentDescs: List<String> = emptyList(),
    val classes: List<String> = emptyList(),
    /** Quando verdadeiro, o toque deve usar dispatchGesture no centro do box (ex: HollowOutRobotoTextView). */
    val usarGestoDireto: Boolean = false,
    /** Cor RGB predominante opcional para detecção visual (ex: 0xEE4D2D para laranja Shopee). */
    val corAlvoRgb: Int? = null,
    /** Nome do arquivo PNG de template salvo em filesDir/box_templates/. */
    val templateArquivo: String? = null,
    /** Exige casar por id/texto/desc: desliga casamento só por classe e o fallback de coordenada. */
    val exigirMetadado: Boolean = false,
    /** Restringe candidatos ao texto/descrição exatos, mesmo quando compartilham um ID. */
    val exigirTextoExato: Boolean = false,
    /** Se algum destes resource-ids estiver visível, o passo é pulado (tela já avançou). */
    val pularSeIds: List<String> = emptyList(),
    val atualizadoEm: Long = System.currentTimeMillis(),
) {
    val centroX: Float get() = (x + w / 2f).coerceIn(0f, 1f)
    val centroY: Float get() = (y + h / 2f).coerceIn(0f, 1f)
    val temCoordenadaValida: Boolean get() = w > 0.002f && h > 0.002f && x in 0f..1f && y in 0f..1f

    fun paraCaixaPx(larguraTela: Int, alturaTela: Int): CaixaPx {
        val l = (x * larguraTela).roundToInt().coerceIn(0, larguraTela)
        val t = (y * alturaTela).roundToInt().coerceIn(0, alturaTela)
        val r = ((x + w) * larguraTela).roundToInt().coerceIn(l + 1, larguraTela)
        val b = ((y + h) * alturaTela).roundToInt().coerceIn(t + 1, alturaTela)
        return CaixaPx(l, t, r, b)
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("nome", nome)
        put("pacote", pacote)
        put("x", x.toDouble())
        put("y", y.toDouble())
        put("w", w.toDouble())
        put("h", h.toDouble())
        put("textos", JSONArray(textos))
        put("resourceIds", JSONArray(resourceIds))
        put("contentDescs", JSONArray(contentDescs))
        put("classes", JSONArray(classes))
        put("usarGestoDireto", usarGestoDireto)
        if (corAlvoRgb != null) put("corAlvoRgb", corAlvoRgb)
        if (!templateArquivo.isNullOrBlank()) put("templateArquivo", templateArquivo)
        put("exigirMetadado", exigirMetadado)
        put("exigirTextoExato", exigirTextoExato)
        put("pularSeIds", JSONArray(pularSeIds))
        put("atualizadoEm", atualizadoEm)
    }

    companion object {
        /** Constrói uma [BoxDefinicao] a partir de limites normalizados [x1, y1, x2, y2]. */
        fun deLimitesNorm(
            nome: String,
            x1: Float,
            y1: Float,
            x2: Float,
            y2: Float,
            pacote: String = MacroPadraoShopee.PACOTE_SHOPEE,
            textos: List<String> = emptyList(),
            resourceIds: List<String> = emptyList(),
            contentDescs: List<String> = emptyList(),
            classes: List<String> = emptyList(),
            usarGestoDireto: Boolean = false,
            corAlvoRgb: Int? = null,
            templateArquivo: String? = null,
            exigirMetadado: Boolean = false,
            exigirTextoExato: Boolean = false,
            pularSeIds: List<String> = emptyList(),
        ): BoxDefinicao {
            val l = min(x1, x2).coerceIn(0f, 1f)
            val t = min(y1, y2).coerceIn(0f, 1f)
            val r = max(x1, x2).coerceIn(l, 1f)
            val b = max(y1, y2).coerceIn(t, 1f)
            return BoxDefinicao(
                nome = nome,
                pacote = pacote,
                x = l,
                y = t,
                w = (r - l).coerceAtLeast(0.01f),
                h = (b - t).coerceAtLeast(0.01f),
                textos = textos,
                resourceIds = resourceIds,
                contentDescs = contentDescs,
                classes = classes,
                usarGestoDireto = usarGestoDireto,
                corAlvoRgb = corAlvoRgb,
                templateArquivo = templateArquivo,
                exigirMetadado = exigirMetadado,
                exigirTextoExato = exigirTextoExato,
                pularSeIds = pularSeIds,
            )
        }

        fun fromJson(o: JSONObject): BoxDefinicao {
            fun lerLista(chave: String): List<String> {
                val arr = o.optJSONArray(chave) ?: return emptyList()
                return (0 until arr.length()).mapNotNull { arr.optString(it).takeIf(String::isNotBlank) }
            }
            return BoxDefinicao(
                nome = o.getString("nome"),
                pacote = o.optString("pacote", MacroPadraoShopee.PACOTE_SHOPEE),
                x = o.optDouble("x", 0.0).toFloat(),
                y = o.optDouble("y", 0.0).toFloat(),
                w = o.optDouble("w", 0.0).toFloat(),
                h = o.optDouble("h", 0.0).toFloat(),
                textos = lerLista("textos"),
                resourceIds = lerLista("resourceIds"),
                contentDescs = lerLista("contentDescs"),
                classes = lerLista("classes"),
                usarGestoDireto = o.optBoolean("usarGestoDireto", false),
                corAlvoRgb = if (o.has("corAlvoRgb") && !o.isNull("corAlvoRgb")) o.optInt("corAlvoRgb") else null,
                templateArquivo = o.optString("templateArquivo").takeIf(String::isNotBlank),
                exigirMetadado = o.optBoolean("exigirMetadado", false),
                exigirTextoExato = o.optBoolean("exigirTextoExato", false),
                pularSeIds = lerLista("pularSeIds"),
                atualizadoEm = o.optLong("atualizadoEm", System.currentTimeMillis()),
            )
        }
    }
}

/**
 * Representação pura de um nó da árvore de acessibilidade para pontuação e testes JVM.
 */
data class CandidatoNo(
    val indice: Int,
    val resourceId: String,
    val texto: String,
    val contentDesc: String,
    val hintText: String,
    val className: String,
    val caixa: CaixaPx,
    val clickable: Boolean,
    val editable: Boolean,
    val visible: Boolean,
    val enabled: Boolean,
    val password: Boolean = false,
    val resourceIdsAncestrais: List<String> = emptyList(),
    val checkable: Boolean = false,
    val checked: Boolean = false,
    val selected: Boolean = false,
    val stateDescription: String = "",
    /** Mesmo alvo de clique pode expor ícone e texto em nós separados da aba. */
    val indiceAcionavel: Int? = null,
    val focused: Boolean = false,
)

/**
 * Resultado completo da detecção de um box na tela.
 */
data class ResultadoBox(
    val nome: String,
    val caixa: CaixaPx,
    val centroX: Float,
    val centroY: Float,
    val metodo: MetodoDeteccao,
    val confianca: Float,
    val no: AccessibilityNodeInfo? = null,
    val textoDetectado: String? = null,
    val duracaoMs: Long = 0L,
    val usarGestoDireto: Boolean = false,
    /** Índice do [CandidatoNo] que originou o resultado, quando veio da árvore de acessibilidade. */
    val indiceCandidato: Int = -1,
) {
    fun descricaoLog(): String =
        "Box '$nome' encontrado em (${caixa.left},${caixa.top}) size(${caixa.width},${caixa.height}) " +
            "metodo=${metodo.name} conf=${String.format(Locale.ROOT, "%.2f", confianca)} tempo=${duracaoMs}ms"
}

/**
 * Resultado da validação visual + OCR do carrinho laranja na tela de publicação da Shopee.
 */
data class ResultadoValidacaoCarrinho(
    val valido: Boolean,
    val encontrouLaranjaVisual: Boolean,
    val textoAnalisado: String,
    val validacaoUgc: ValidacaoCarrinhoUgc,
    val motivo: String,
)

/**
 * Persistência local dos boxes calibrados pelo usuário e templates PNG recortados.
 */
internal object BoxRepositorio {
    private const val ARQUIVO_JSON = "boxes_calibrados.json"
    private const val PASTA_TEMPLATES = "box_templates"
    private val lock = Any()

    private val cacheUsuario = mutableMapOf<String, MutableMap<String, BoxDefinicao>>()

    private fun pastaPerfil(c: Context, macroId: Long?): File =
        if (macroId != null && macroId > 0) File(c.filesDir, "perfis_macro/$macroId").apply { mkdirs() } else c.filesDir

    fun pastaTemplates(c: Context, macroId: Long? = Configuracoes.macroDePublicacao(c)): File =
        File(pastaPerfil(c, macroId), PASTA_TEMPLATES).apply { mkdirs() }

    fun obterTodos(c: Context, macroId: Long? = Configuracoes.macroDePublicacao(c)): Map<String, BoxDefinicao> {
        val combinados = LinkedHashMap<String, BoxDefinicao>()
        combinados.putAll(MacroPadraoShopee.BOXES_PADRAO)
        combinados.putAll(carregarUsuario(c, macroId))
        return combinados.mapValues { (_, box) -> aplicarProtecoesGaleria(box) }
    }

    fun obter(c: Context, nome: String, macroId: Long? = Configuracoes.macroDePublicacao(c)): BoxDefinicao? =
        (carregarUsuario(c, macroId)[nome] ?: MacroPadraoShopee.BOXES_PADRAO[nome])?.let(::aplicarProtecoesGaleria)

    /** Calibrações antigas podem guardar IDs/classes genéricos; mantenha a geometria sem perder a identidade. */
    internal fun aplicarProtecoesGaleria(box: BoxDefinicao): BoxDefinicao = when (box.nome) {
        "album_fabrica" -> box.copy(
            textos = listOf("FabricaAfiliados"), contentDescs = listOf("FabricaAfiliados"),
            resourceIds = emptyList(), exigirMetadado = true, exigirTextoExato = true,
        )
        "selecionar_video" -> box.copy(
            resourceIds = listOf("com.shopee.br:id/ll_check"), exigirMetadado = true,
        )
        "legenda_ok" -> box.copy(
            resourceIds = emptyList(), textos = listOf("OK", "Concluir", "Salvar", "Pronto"),
            contentDescs = listOf("OK", "Concluir", "Salvar", "Pronto"), classes = emptyList(),
            exigirMetadado = true, exigirTextoExato = true,
        )
        "btn_post" -> box.copy(
            resourceIds = listOf("com.shopee.br:id/btn_post"),
            textos = listOf("Postar", "Publicar"),
            contentDescs = listOf("Postar", "Publicar"),
            classes = emptyList(),
        )
        "btn_post_final" -> box.copy(
            resourceIds = listOf("com.shopee.br:id/btn_post"),
            textos = listOf("Postar", "Publicar"),
            contentDescs = listOf("Postar", "Publicar"),
            classes = listOf("HollowOutRobotoTextView"),
            usarGestoDireto = true,
            exigirMetadado = true,
        )
        else -> box
    }

    fun salvar(c: Context, box: BoxDefinicao, macroId: Long? = Configuracoes.macroDePublicacao(c)) {
        synchronized(lock) {
            val mapa = LinkedHashMap(carregarUsuario(c, macroId))
            mapa[box.nome] = box.copy(atualizadoEm = System.currentTimeMillis())
            persistir(c, mapa, macroId)
            cacheUsuario[pastaPerfil(c, macroId).absolutePath] = mapa
        }
        FabricaLog.i(
            "BoxRepositorio",
            "Box calibrado salvo: '${box.nome}' norm=(${fmt(box.x)},${fmt(box.y)} ${fmt(box.w)}x${fmt(box.h)}) " +
                "ids=${box.resourceIds} textos=${box.textos} classe=${box.classes}"
        )
    }

    fun salvarTemplateBitmap(c: Context, nomeBox: String, bitmap: Bitmap, macroId: Long? = Configuracoes.macroDePublicacao(c)): String? {
        return try {
            val seguro = nomeBox.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(64)
            val nomeArquivo = "$seguro.png"
            val destino = File(pastaTemplates(c, macroId), nomeArquivo)
            FileOutputStream(destino).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 92, out)
            }
            FabricaLog.i("BoxRepositorio", "Template visual salvo para '$nomeBox': ${destino.absolutePath} (${bitmap.width}x${bitmap.height})")
            destino.relativeTo(c.filesDir).invariantSeparatorsPath
        } catch (e: Exception) {
            FabricaLog.w("BoxRepositorio", "Falha ao salvar template visual de '$nomeBox': ${e.message}")
            null
        }
    }

    fun carregarTemplateBitmap(c: Context, arquivo: String?): Bitmap? {
        if (arquivo.isNullOrBlank()) return null
        val f = if ('/' in arquivo) File(c.filesDir, arquivo) else File(c.filesDir, "$PASTA_TEMPLATES/$arquivo")
        if (!f.canonicalPath.startsWith(c.filesDir.canonicalPath + File.separator)) return null
        if (!f.isFile) return null
        return runCatching { BitmapFactory.decodeFile(f.absolutePath) }.getOrNull()
    }

    fun restaurarPadroes(c: Context, macroId: Long? = Configuracoes.macroDePublicacao(c)) {
        synchronized(lock) {
            val pasta = pastaPerfil(c, macroId)
            AtomicFile(File(pasta, ARQUIVO_JSON)).delete()
            cacheUsuario.remove(pasta.absolutePath)
        }
        FabricaLog.i("BoxRepositorio", "Boxes do perfil $macroId restaurados para os padrões da Shopee.")
    }

    fun quantidadeCalibrados(c: Context, macroId: Long): Int = synchronized(lock) {
        carregarUsuario(c, macroId).size
    }

    /** Uma única migração: preserva os boxes e templates legados no perfil que já estava em uso. */
    fun migrarLegado(c: Context, macroId: Long) = synchronized(lock) {
        val prefs = c.getSharedPreferences("perfis_macro", Context.MODE_PRIVATE)
        if (prefs.contains("donoLegado")) return@synchronized
        val antigo = File(c.filesDir, ARQUIVO_JSON)
        val destino = File(pastaPerfil(c, macroId), ARQUIVO_JSON)
        if (antigo.isFile && !destino.isFile) {
            val mapa = LinkedHashMap(carregarUsuario(c, null).mapValues { (_, box) ->
                box.copy(templateArquivo = box.templateArquivo?.let { if ('/' in it) it else "$PASTA_TEMPLATES/$it" })
            })
            persistir(c, mapa, macroId)
            cacheUsuario[pastaPerfil(c, macroId).absolutePath] = mapa
        }
        check(prefs.edit().putLong("donoLegado", macroId).commit())
    }

    /** Semeia boxes pré-calibrados de um asset embutido somente se o perfil ainda não tiver calibração própria. */
    fun semearDeAssetSeVazio(c: Context, macroId: Long, assetPath: String) = synchronized(lock) {
        val pasta = pastaPerfil(c, macroId)
        val destino = File(pasta, ARQUIVO_JSON)
        if (destino.isFile || File(destino.path + ".bak").isFile) return@synchronized
        runCatching {
            val bruto = c.assets.open(assetPath).bufferedReader().use { it.readText() }
            val arr = JSONArray(bruto)
            val mapa = LinkedHashMap<String, BoxDefinicao>()
            for (i in 0 until arr.length()) {
                val b = BoxDefinicao.fromJson(arr.getJSONObject(i)).copy(templateArquivo = null)
                mapa[b.nome] = b
            }
            if (mapa.isNotEmpty()) {
                persistir(c, mapa, macroId)
                cacheUsuario[pasta.absolutePath] = mapa
                FabricaLog.i("BoxRepositorio", "Perfil $macroId semeado com ${mapa.size} boxes pré-calibrados de $assetPath.")
            }
        }.onFailure { e ->
            FabricaLog.w("BoxRepositorio", "Falha ao semear $assetPath no perfil $macroId: ${e.message}")
        }
    }

    private fun carregarUsuario(c: Context, macroId: Long?): MutableMap<String, BoxDefinicao> = synchronized(lock) {
        val pasta = pastaPerfil(c, macroId)
        cacheUsuario[pasta.absolutePath]?.let { return@synchronized it }
        val mapa = LinkedHashMap<String, BoxDefinicao>()
        val f = AtomicFile(File(pasta, ARQUIVO_JSON))
        if (f.baseFile.isFile || File(f.baseFile.path + ".bak").isFile) {
            runCatching {
                val arr = JSONArray(f.openRead().bufferedReader().use { it.readText() })
                for (i in 0 until arr.length()) {
                    val b = BoxDefinicao.fromJson(arr.getJSONObject(i))
                    mapa[b.nome] = b
                }
            }.onFailure { e ->
                FabricaLog.w("BoxRepositorio", "JSON de boxes do perfil $macroId corrompido, usando padrões: ${e.message}")
            }
        }
        cacheUsuario[pasta.absolutePath] = mapa
        mapa
    }

    private fun persistir(c: Context, mapa: Map<String, BoxDefinicao>, macroId: Long?) {
        val arr = JSONArray()
        for (b in mapa.values) arr.put(b.toJson())
        val f = AtomicFile(File(pastaPerfil(c, macroId), ARQUIVO_JSON))
        val stream = f.startWrite()
        try { stream.write(arr.toString(2).toByteArray()); f.finishWrite(stream) }
        catch (e: Exception) { f.failWrite(stream); throw e }
    }

    private fun fmt(v: Float) = String.format(Locale.ROOT, "%.3f", v)
}

/**
 * Motor de detecção por Bounding Boxes com cascata de resiliência:
 *
 * 1. **AccessibilityNodeInfo**: casa por resource-id, texto, content-desc e classe,
 *    desempatando duplicatas (ex.: vários botões "Adicionar" ou miniaturas `ll_check`)
 *    pela proximidade espacial / IoU em relação ao box calibrado.
 * 2. **Template Matching / Cor Visual**: busca o recorte PNG calibrado via NCC
 *    (Normalized Cross-Correlation) ou cluster de cor alvo (ex.: laranja Shopee `#EE4D2D`).
 * 3. **Fallback de Coordenadas Relativas**: projeta o box calibrado `(x, y, w, h)` para
 *    a resolução real do dispositivo.
 * 4. **Fallback de OCR**: pesquisa nos textos extraídos da tela (árvore de acessibilidade
 *    normalizada sem acentos + OCR via visão quando disponível).
 */
internal object BoxDetector {

    private fun textoExatoBate(definicao: BoxDefinicao, c: CandidatoNo): Boolean =
        definicao.textos.any { it.isNotBlank() && normalizar(it) == normalizar(c.texto) } ||
            definicao.contentDescs.any { it.isNotBlank() && normalizar(it) == normalizar(c.contentDesc) }

    /**
     * Pipeline completo de detecção para uma definição de box.
     */
    fun detectar(
        definicao: BoxDefinicao,
        candidatos: List<CandidatoNo>,
        larguraTela: Int,
        alturaTela: Int,
        nosOriginais: Map<Int, AccessibilityNodeInfo> = emptyMap(),
        templateBitmap: Bitmap? = null,
        screenshotBitmap: Bitmap? = null,
        ocrTextoExtra: String? = null,
        permitirFallbackCoordenada: Boolean = true,
    ): ResultadoBox? {
        val inicio = System.currentTimeMillis()
        require(larguraTela > 0 && alturaTela > 0) { "Dimensões de tela inválidas." }

        // 1. Detecção via AccessibilityNodeInfo (ID, texto, content-desc, classe + proximidade do box)
        val porAcess = detectarPorAcessibilidade(definicao, candidatos, larguraTela, alturaTela, nosOriginais, inicio)
        if (porAcess != null) {
            FabricaLog.i("BoxDetector", porAcess.descricaoLog())
            return porAcess
        }

        // 2. Detecção visual por Template Matching (PNG calibrado) ou Região de Cor (ex: laranja Shopee)
        if (!definicao.exigirMetadado && screenshotBitmap != null) {
            if (templateBitmap != null) {
                val porTemplate = detectarPorTemplateBitmap(definicao, screenshotBitmap, templateBitmap, larguraTela, alturaTela, inicio)
                if (porTemplate != null) {
                    FabricaLog.i("BoxDetector", porTemplate.descricaoLog())
                    return porTemplate
                }
            }
            if (definicao.corAlvoRgb != null) {
                val porCor = detectarPorCorBitmap(definicao, screenshotBitmap, larguraTela, alturaTela, inicio)
                if (porCor != null) {
                    FabricaLog.i("BoxDetector", porCor.descricaoLog())
                    return porCor
                }
            }
        }

        // 3. Fallback: coordenadas relativas calibradas
        if (permitirFallbackCoordenada && !definicao.exigirMetadado && definicao.temCoordenadaValida) {
            val caixa = definicao.paraCaixaPx(larguraTela, alturaTela)
            val res = ResultadoBox(
                nome = definicao.nome,
                caixa = caixa,
                centroX = definicao.centroX,
                centroY = definicao.centroY,
                metodo = MetodoDeteccao.COORDENADA_RELATIVA,
                confianca = 0.65f,
                no = null,
                duracaoMs = (System.currentTimeMillis() - inicio).coerceAtLeast(1L),
                usarGestoDireto = true,
            )
            FabricaLog.i("BoxDetector", "${res.descricaoLog()} (fallback coordenada relativa)")
            return res
        }

        // 4. Fallback: OCR / busca difusa de texto nos nós (e OCR visual se metadado não for obrigatório)
        val porOcr = detectarPorOcrFallback(
            definicao = definicao,
            candidatos = candidatos,
            ocrTextoExtra = if (definicao.exigirMetadado) null else ocrTextoExtra,
            larguraTela = larguraTela,
            alturaTela = alturaTela,
            nosOriginais = nosOriginais,
            inicioMs = inicio,
        )
        if (porOcr != null) {
            FabricaLog.i("BoxDetector", "${porOcr.descricaoLog()} (fallback OCR)")
            return porOcr
        }

        FabricaLog.w(
            "BoxDetector",
            "Box '${definicao.nome}' NÃO encontrado após todas as estratégias " +
                "(candidatos=${candidatos.size}, ids=${definicao.resourceIds}, textos=${definicao.textos})"
        )
        return null
    }

    /**
     * Localiza o melhor nó de acessibilidade combinando correspondência de metadados
     * e proximidade geométrica ao box calibrado.
     */
    fun detectarPorAcessibilidade(
        definicao: BoxDefinicao,
        candidatos: List<CandidatoNo>,
        larguraTela: Int,
        alturaTela: Int,
        nosOriginais: Map<Int, AccessibilityNodeInfo> = emptyMap(),
        inicioMs: Long = System.currentTimeMillis(),
    ): ResultadoBox? {
        if (candidatos.isEmpty()) return null
        val caixaEsperada = if (definicao.temCoordenadaValida) definicao.paraCaixaPx(larguraTela, alturaTela) else null
        val diagTela = hypot(larguraTela.toDouble(), alturaTela.toDouble()).coerceAtLeast(1.0)

        var melhorScore = 0f
        var melhorCand: CandidatoNo? = null
        var melhorMetodo: MetodoDeteccao? = null

        for (c in candidatos) {
            if (!c.visible || c.password) continue
            if (definicao.exigirTextoExato && !textoExatoBate(definicao, c)) continue
            // Sobre `enabled`: a Shopee marca botões ativos com isEnabled=false.
            // O "Próximo" da galeria (tv_pick_next) medido no Redmi Note 8 vinha
            // com clicavel=true e habilitado=false — descartá-lo fazia o passo
            // cair no TextView "check" de uma miniatura, que ficava a ~200px de
            // distância e casava pela classe. Um nó visível e clicável é alvo
            // legítimo mesmo que o app não o reporte como habilitado.
            if (!c.enabled && !c.clickable) continue
            // Trava de segurança: nunca devolver o botão Postar para um box que não seja de publicação.
            if (c.resourceId.endsWith("btn_post") && definicao.resourceIds.none { it.endsWith("btn_post") }) continue
            if (definicao.resourceIds.none { it.endsWith("btn_post") } && !definicao.nome.startsWith("btn_post") &&
                normalizar(c.texto) in setOf("postar", "publicar")) continue
            val caixaRec = c.caixa.recortarNaTela(larguraTela, alturaTela)
            if (!caixaRec.valida) continue

            var baseScore = 0f
            var metodo: MetodoDeteccao? = null

            // a) Resource-ID
            if (definicao.resourceIds.isNotEmpty() && definicao.resourceIds.any { idBate(c.resourceId, it) }) {
                baseScore = 0.75f
                metodo = MetodoDeteccao.ACCESSIBILITY_ID
            }

            // b) Texto exato ou parcial (normalizado sem acentos)
            if (definicao.textos.isNotEmpty()) {
                val txtNorm = normalizar(c.texto)
                val hintNorm = normalizar(c.hintText)
                val bateExato = definicao.textos.any { t ->
                    val tn = normalizar(t)
                    tn.isNotBlank() && (txtNorm == tn || hintNorm == tn)
                }
                // O parcial só vale quando o termo esperado representa uma fatia
                // significativa do texto do nó. Sem esta proporção, o rótulo curto
                // "Vídeo" casava dentro de "Você pode selecionar até 15 vídeo(s) ou
                // 15 foto(s)" na tela da galeria e o passo clicava no rodapé.
                val bateParcial = !bateExato && definicao.textos.any { t ->
                    val tn = normalizar(t)
                    if (tn.isBlank()) return@any false
                    val alvo = when {
                        txtNorm.contains(tn) -> txtNorm
                        hintNorm.contains(tn) -> hintNorm
                        else -> return@any false
                    }
                    tn.length.toFloat() / alvo.length.toFloat() >= 0.5f
                }
                val scoreTexto = when {
                    bateExato -> 0.72f
                    bateParcial -> 0.66f
                    else -> 0f
                }
                if (scoreTexto > baseScore) {
                    baseScore = scoreTexto
                    metodo = MetodoDeteccao.ACCESSIBILITY_TEXT
                }
            }

            // c) Content Description
            if (definicao.contentDescs.isNotEmpty() && c.contentDesc.isNotBlank()) {
                val descNorm = normalizar(c.contentDesc)
                val bateDesc = definicao.contentDescs.any { d ->
                    val dn = normalizar(d)
                    dn.isNotBlank() && descNorm.contains(dn)
                }
                if (bateDesc && 0.70f > baseScore) {
                    baseScore = 0.70f
                    metodo = MetodoDeteccao.ACCESSIBILITY_DESC
                }
            }

            // d) Classe + sobreposição espacial forte com o box calibrado
            if (baseScore == 0f && !definicao.exigirMetadado && definicao.classes.isNotEmpty() && caixaEsperada != null) {
                val bateClasse = definicao.classes.any { cls ->
                    c.className.equals(cls, ignoreCase = true) || c.className.endsWith(".$cls", ignoreCase = true)
                }
                if (bateClasse) {
                    val iou = caixaRec.iou(caixaEsperada)
                    val dist = distanciaNorm(caixaRec, caixaEsperada, diagTela)
                    if (iou >= 0.15f || dist <= 0.12f) {
                        baseScore = 0.60f
                        metodo = MetodoDeteccao.ACCESSIBILITY_CLASS
                    }
                }
            }

            if (baseScore <= 0f || metodo == null) continue

            // Refinamento espacial sem saturação (teto teórico 0.99f):
            // garante desempate exato em listas com múltiplos botões iguais (ex.: "Adicionar", "ll_check").
            val ajusteEspacial = if (caixaEsperada != null) {
                val iou = caixaRec.iou(caixaEsperada)
                val dist = distanciaNorm(caixaRec, caixaEsperada, diagTela)
                val bonusProximidade = (1f - dist.coerceIn(0f, 1f)) * 0.14f + iou * 0.08f
                val penalidadeDistante = if (dist > 0.35f) -0.10f else 0f
                bonusProximidade + penalidadeDistante
            } else 0.10f

            val bonusInterativo = if (c.clickable || c.editable) 0.02f else 0f
            val scoreTotal = (baseScore + ajusteEspacial + bonusInterativo).coerceIn(0f, 0.995f)

            if (scoreTotal > melhorScore) {
                melhorScore = scoreTotal
                melhorCand = c.copy(caixa = caixaRec)
                melhorMetodo = metodo
            }
        }

        val escolhido = melhorCand ?: return null
        val metodoFinal = melhorMetodo ?: return null
        val cx = (escolhido.caixa.centerX.toFloat() / larguraTela).coerceIn(0f, 1f)
        val cy = (escolhido.caixa.centerY.toFloat() / alturaTela).coerceIn(0f, 1f)
        val texto = escolhido.texto.ifBlank { escolhido.contentDesc.ifBlank { escolhido.hintText } }.takeIf(String::isNotBlank)

        return ResultadoBox(
            nome = definicao.nome,
            caixa = escolhido.caixa,
            centroX = cx,
            centroY = cy,
            metodo = metodoFinal,
            confianca = melhorScore,
            no = nosOriginais[escolhido.indice],
            textoDetectado = texto,
            duracaoMs = (System.currentTimeMillis() - inicioMs).coerceAtLeast(1L),
            usarGestoDireto = definicao.usarGestoDireto,
            indiceCandidato = escolhido.indice,
        )
    }

    /**
     * Template matching visual baseado em Correlação Cruzada Normalizada (NCC) em escala de cinza.
     * Reduz a imagem em 4x para executar em < 60ms no Redmi Note 8 sem dependências nativas externas.
     */
    fun detectarPorTemplateBitmap(
        definicao: BoxDefinicao,
        screenshot: Bitmap,
        template: Bitmap,
        larguraTela: Int,
        alturaTela: Int,
        inicioMs: Long = System.currentTimeMillis(),
        limiarNcc: Float = 0.72f,
    ): ResultadoBox? {
        val fator = 4
        val imgW = (screenshot.width / fator).coerceAtLeast(8)
        val imgH = (screenshot.height / fator).coerceAtLeast(8)
        val tplW = (template.width / fator).coerceAtLeast(4)
        val tplH = (template.height / fator).coerceAtLeast(4)
        if (tplW >= imgW || tplH >= imgH) return null

        val imgLuma = extrairLumaReduzida(screenshot, imgW, imgH)
        val tplLuma = extrairLumaReduzida(template, tplW, tplH)

        // Primeiro procura em uma janela expandida ao redor do box esperado (mais rápido e preciso)
        val roi = if (definicao.temCoordenadaValida) {
            val expX = ((definicao.x - 0.18f).coerceAtLeast(0f) * imgW).roundToInt()
            val expY = ((definicao.y - 0.18f).coerceAtLeast(0f) * imgH).roundToInt()
            val expR = ((definicao.x + definicao.w + 0.18f).coerceAtMost(1f) * imgW).roundToInt()
            val expB = ((definicao.y + definicao.h + 0.18f).coerceAtMost(1f) * imgH).roundToInt()
            CaixaPx(expX, expY, expR, expB)
        } else null

        val match = compararTemplateMatriz(imgW, imgH, imgLuma, tplW, tplH, tplLuma, roi, passo = 2)
            ?: if (roi != null) compararTemplateMatriz(imgW, imgH, imgLuma, tplW, tplH, tplLuma, null, passo = 3) else null

        if (match == null || match.second < limiarNcc) return null
        val escalaX = larguraTela.toFloat() / imgW.toFloat()
        val escalaY = alturaTela.toFloat() / imgH.toFloat()
        val caixa = CaixaPx(
            left = (match.first.left * escalaX).roundToInt().coerceIn(0, larguraTela),
            top = (match.first.top * escalaY).roundToInt().coerceIn(0, alturaTela),
            right = (match.first.right * escalaX).roundToInt().coerceIn(0, larguraTela),
            bottom = (match.first.bottom * escalaY).roundToInt().coerceIn(0, alturaTela),
        )
        return ResultadoBox(
            nome = definicao.nome,
            caixa = caixa,
            centroX = (caixa.centerX.toFloat() / larguraTela).coerceIn(0f, 1f),
            centroY = (caixa.centerY.toFloat() / alturaTela).coerceIn(0f, 1f),
            metodo = MetodoDeteccao.TEMPLATE_MATCHING,
            confianca = match.second.coerceIn(0f, 1f),
            duracaoMs = (System.currentTimeMillis() - inicioMs).coerceAtLeast(1L),
            usarGestoDireto = true,
        )
    }

    /**
     * Núcleo puro (testável em JVM) de template matching via Correlação Cruzada Normalizada (NCC).
     * Retorna Pair(CaixaPx no espaço da matriz, score NCC em -1..1).
     */
    fun compararTemplateMatriz(
        imgW: Int,
        imgH: Int,
        imgLuma: FloatArray,
        tplW: Int,
        tplH: Int,
        tplLuma: FloatArray,
        roi: CaixaPx? = null,
        passo: Int = 1,
    ): Pair<CaixaPx, Float>? {
        if (tplW <= 0 || tplH <= 0 || tplW > imgW || tplH > imgH) return null
        val n = tplW * tplH
        var mediaTpl = 0.0
        for (v in tplLuma) mediaTpl += v
        mediaTpl /= n
        var varTpl = 0.0
        val tplCent = FloatArray(n)
        for (i in 0 until n) {
            val d = tplLuma[i] - mediaTpl.toFloat()
            tplCent[i] = d
            varTpl += d * d
        }
        if (varTpl < 1e-4) return null

        val minX = (roi?.left ?: 0).coerceIn(0, imgW - tplW)
        val maxX = ((roi?.right ?: imgW) - tplW).coerceIn(minX, imgW - tplW)
        val minY = (roi?.top ?: 0).coerceIn(0, imgH - tplH)
        val maxY = ((roi?.bottom ?: imgH) - tplH).coerceIn(minY, imgH - tplH)

        var melhorNcc = -1f
        var melhorX = -1
        var melhorY = -1
        val step = passo.coerceAtLeast(1)

        var y = minY
        while (y <= maxY) {
            var x = minX
            while (x <= maxX) {
                var somaImg = 0.0
                for (ty in 0 until tplH) {
                    val rowOff = (y + ty) * imgW + x
                    for (tx in 0 until tplW) {
                        somaImg += imgLuma[rowOff + tx]
                    }
                }
                val mediaImg = (somaImg / n).toFloat()
                var num = 0.0
                var varImg = 0.0
                var idxTpl = 0
                for (ty in 0 until tplH) {
                    val rowOff = (y + ty) * imgW + x
                    for (tx in 0 until tplW) {
                        val di = imgLuma[rowOff + tx] - mediaImg
                        num += di * tplCent[idxTpl++]
                        varImg += di * di
                    }
                }
                val denom = sqrt(varImg * varTpl)
                if (denom > 1e-4) {
                    val ncc = (num / denom).toFloat()
                    if (ncc > melhorNcc) {
                        melhorNcc = ncc
                        melhorX = x
                        melhorY = y
                    }
                }
                x += step
            }
            y += step
        }

        if (melhorX < 0) return null
        return CaixaPx(melhorX, melhorY, melhorX + tplW, melhorY + tplH) to melhorNcc
    }

    /**
     * Detecta um elemento pela sua cor predominante (ex.: botão coral/laranja Shopee `#EE4D2D`
     * ou ícone do carrinho laranja) dentro de uma região expandida em volta do box calibrado.
     */
    fun detectarPorCorBitmap(
        definicao: BoxDefinicao,
        screenshot: Bitmap,
        larguraTela: Int,
        alturaTela: Int,
        inicioMs: Long = System.currentTimeMillis(),
    ): ResultadoBox? {
        val corAlvo = definicao.corAlvoRgb ?: return null
        val fator = 4
        val w = (screenshot.width / fator).coerceAtLeast(16)
        val h = (screenshot.height / fator).coerceAtLeast(16)
        val pixels = extrairRgbReduzido(screenshot, w, h)
        val roi = if (definicao.temCoordenadaValida) {
            CaixaPx(
                left = ((definicao.x - 0.12f).coerceAtLeast(0f) * w).roundToInt(),
                top = ((definicao.y - 0.12f).coerceAtLeast(0f) * h).roundToInt(),
                right = ((definicao.x + definicao.w + 0.12f).coerceAtMost(1f) * w).roundToInt(),
                bottom = ((definicao.y + definicao.h + 0.12f).coerceAtMost(1f) * h).roundToInt(),
            )
        } else CaixaPx(0, 0, w, h)

        val encontrado = encontrarRegiaoCorMatriz(w, h, pixels, roi, corAlvo) ?: return null
        val escalaX = larguraTela.toFloat() / w.toFloat()
        val escalaY = alturaTela.toFloat() / h.toFloat()
        val caixa = CaixaPx(
            left = (encontrado.first.left * escalaX).roundToInt().coerceIn(0, larguraTela),
            top = (encontrado.first.top * escalaY).roundToInt().coerceIn(0, alturaTela),
            right = (encontrado.first.right * escalaX).roundToInt().coerceIn(0, larguraTela),
            bottom = (encontrado.first.bottom * escalaY).roundToInt().coerceIn(0, alturaTela),
        )
        return ResultadoBox(
            nome = definicao.nome,
            caixa = caixa,
            centroX = (caixa.centerX.toFloat() / larguraTela).coerceIn(0f, 1f),
            centroY = (caixa.centerY.toFloat() / alturaTela).coerceIn(0f, 1f),
            metodo = MetodoDeteccao.COR_REGIAO,
            confianca = encontrado.second,
            duracaoMs = (System.currentTimeMillis() - inicioMs).coerceAtLeast(1L),
            usarGestoDireto = true,
        )
    }

    /**
     * Núcleo puro (testável em JVM) que localiza o bounding box de pixels próximos a [corAlvoRgb]
     * dentro da região [roi].
     */
    fun encontrarRegiaoCorMatriz(
        w: Int,
        h: Int,
        pixelsArgb: IntArray,
        roi: CaixaPx,
        corAlvoRgb: Int,
        toleranciaRgb: Int = 78,
        minPixels: Int = 18,
    ): Pair<CaixaPx, Float>? {
        val alvoR = (corAlvoRgb shr 16) and 0xFF
        val alvoG = (corAlvoRgb shr 8) and 0xFF
        val alvoB = corAlvoRgb and 0xFF

        val x0 = roi.left.coerceIn(0, w - 1)
        val x1 = roi.right.coerceIn(x0 + 1, w)
        val y0 = roi.top.coerceIn(0, h - 1)
        val y1 = roi.bottom.coerceIn(y0 + 1, h)

        var minX = Int.MAX_VALUE
        var minY = Int.MAX_VALUE
        var maxX = -1
        var maxY = -1
        var hits = 0
        val total = ((x1 - x0) * (y1 - y0)).coerceAtLeast(1)

        for (y in y0 until y1) {
            val off = y * w
            for (x in x0 until x1) {
                val p = pixelsArgb[off + x]
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                val dist = abs(r - alvoR) + abs(g - alvoG) + abs(b - alvoB)
                if (dist <= toleranciaRgb) {
                    hits++
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        if (hits < minPixels || maxX <= minX || maxY <= minY) return null
        val densidade = (hits.toFloat() / total.toFloat()).coerceIn(0.05f, 1f)
        val conf = (0.72f + densidade * 0.25f).coerceIn(0.72f, 0.97f)
        return CaixaPx(minX, minY, maxX + 1, maxY + 1) to conf
    }

    /**
     * Fallback por OCR / varredura difusa nos textos visíveis (sem acentos, por tokens)
     * e no texto extraído via OCR visual quando fornecido.
     */
    fun detectarPorOcrFallback(
        definicao: BoxDefinicao,
        candidatos: List<CandidatoNo>,
        ocrTextoExtra: String?,
        larguraTela: Int,
        alturaTela: Int,
        nosOriginais: Map<Int, AccessibilityNodeInfo> = emptyMap(),
        inicioMs: Long = System.currentTimeMillis(),
    ): ResultadoBox? {
        if (definicao.exigirMetadado) return null
        val termosAlvo = (definicao.textos + definicao.contentDescs)
            .map(::normalizar)
            .filter { it.length >= 2 }
            .distinct()
        if (termosAlvo.isEmpty()) return null

        // Busca por tokens parciais nos candidatos visíveis (inclui nós desabilitados/pais com texto)
        for (c in candidatos) {
            if (!c.visible || c.password) continue
            if (definicao.exigirTextoExato && (!c.visible || !textoExatoBate(definicao, c))) continue
            val textoCand = normalizar("${c.texto} ${c.contentDesc} ${c.hintText}")
            if (textoCand.isBlank()) continue
            val bate = termosAlvo.any { termo ->
                val tokens = termo.split(' ').filter { it.length >= 3 }
                if (tokens.isEmpty()) Regex("(?<![\\p{L}\\p{N}])${Regex.escape(termo)}(?![\\p{L}\\p{N}])").containsMatchIn(textoCand)
                else tokens.all { textoCand.contains(it) }
            }
            if (bate) {
                val caixa = c.caixa.recortarNaTela(larguraTela, alturaTela)
                if (caixa.valida) {
                    return ResultadoBox(
                        nome = definicao.nome,
                        caixa = caixa,
                        centroX = (caixa.centerX.toFloat() / larguraTela).coerceIn(0f, 1f),
                        centroY = (caixa.centerY.toFloat() / alturaTela).coerceIn(0f, 1f),
                        metodo = MetodoDeteccao.OCR_FALLBACK,
                        confianca = 0.70f,
                        no = nosOriginais[c.indice],
                        textoDetectado = c.texto.ifBlank { c.contentDesc },
                        duracaoMs = (System.currentTimeMillis() - inicioMs).coerceAtLeast(1L),
                        usarGestoDireto = definicao.usarGestoDireto,
                    )
                }
            }
        }

        // Se o OCR visual confirmou presença do texto na tela e há box de referência, retorna a região
        if (!definicao.exigirTextoExato && !ocrTextoExtra.isNullOrBlank() && definicao.temCoordenadaValida) {
            val ocrNorm = normalizar(ocrTextoExtra)
            if (termosAlvo.any { ocrNorm.contains(it) }) {
                val caixa = definicao.paraCaixaPx(larguraTela, alturaTela)
                return ResultadoBox(
                    nome = definicao.nome,
                    caixa = caixa,
                    centroX = definicao.centroX,
                    centroY = definicao.centroY,
                    metodo = MetodoDeteccao.OCR_FALLBACK,
                    confianca = 0.68f,
                    textoDetectado = termosAlvo.first(),
                    duracaoMs = (System.currentTimeMillis() - inicioMs).coerceAtLeast(1L),
                    usarGestoDireto = true,
                )
            }
        }
        return null
    }

    /**
     * Valida se o carrinho laranja (produto vinculado) corresponde ao produto anunciado,
     * combinando:
     * 1. Validação textual/OCR via [ConteudoUgc.validarCarrinho]
     * 2. Confirmação visual de pixels coral/laranja Shopee (`#EE4D2D`) na tela quando disponível
     */
    fun validarCarrinhoLaranja(
        tituloProduto: String,
        textosVisiveis: List<String>,
        ocrTextoVisual: String = "",
        screenshot: Bitmap? = null,
    ): ResultadoValidacaoCarrinho {
        val combinado = buildString {
            for (t in textosVisiveis) {
                if (t.isNotBlank()) appendLine(t.trim())
            }
            if (ocrTextoVisual.isNotBlank()) appendLine(ocrTextoVisual.trim())
        }.trim()

        val ugc = ConteudoUgc.validarCarrinho(combinado, tituloProduto)
        val laranjaVisual = if (screenshot != null) {
            val w = (screenshot.width / 4).coerceAtLeast(16)
            val h = (screenshot.height / 4).coerceAtLeast(16)
            val rgb = extrairRgbReduzido(screenshot, w, h)
            // Área de vínculo de produto / carrinho laranja e barra de postagem na Shopee Vídeo
            val roi = CaixaPx(0, (h * 0.22f).roundToInt(), w, (h * 0.98f).roundToInt())
            encontrarRegiaoCorMatriz(w, h, rgb, roi, COR_LARANJA_SHOPEE, toleranciaRgb = 88, minPixels = 12) != null
        } else {
            // Sem screenshot disponível, verifica pistas textuais do vínculo de produto
            val norm = normalizar(combinado)
            norm.contains("produto") || norm.contains("carrinho") || ugc.valido
        }

        val valido = ugc.valido
        val motivo = buildString {
            append(ugc.motivo)
            append(" | Laranja visual=${if (laranjaVisual) "SIM" else "NAO"}")
        }
        FabricaLog.i(
            "BoxDetector",
            "Validação Carrinho Laranja: valido=$valido | $motivo"
        )
        return ResultadoValidacaoCarrinho(
            valido = valido,
            encontrouLaranjaVisual = laranjaVisual,
            textoAnalisado = combinado.take(500),
            validacaoUgc = ugc,
            motivo = motivo,
        )
    }

    /**
     * Encontra o menor candidato visível que contém o ponto tocado (xPx, yPx).
     * Usado pelo [CalibracaoOverlayView] na calibração visual por toque.
     */
    fun encontrarMenorCandidatoNoPonto(candidatos: List<CandidatoNo>, xPx: Float, yPx: Float): CandidatoNo? {
        return candidatos
            .filter { it.visible && !it.password && it.caixa.valida && it.caixa.contem(xPx, yPx) }
            .minByOrNull { cand ->
                // Prefere elementos menores e clicáveis/com metadados úteis
                val penalidadeSemMeta = if (cand.resourceId.isBlank() && cand.texto.isBlank() && cand.contentDesc.isBlank()) 4L else 1L
                cand.caixa.area * penalidadeSemMeta
            }
    }

    internal fun idBate(viewId: String?, seletor: String): Boolean {
        if (viewId.isNullOrBlank() || seletor.isBlank()) return false
        if (viewId.equals(seletor, ignoreCase = true)) return true
        val id1 = if (viewId.contains(":id/")) viewId.substringAfter(":id/") else viewId
        val id2 = if (seletor.contains(":id/")) seletor.substringAfter(":id/") else seletor
        return id1.equals(id2, ignoreCase = true)
    }

    private fun distanciaNorm(a: CaixaPx, b: CaixaPx, diagTela: Double): Float {
        val d = hypot((a.centerX - b.centerX).toDouble(), (a.centerY - b.centerY).toDouble())
        return (d / diagTela).toFloat()
    }

    internal fun normalizar(s: String): String =
        RegrasUgc.removerAcentos(s).lowercase(Locale.ROOT).trim()

    private fun extrairLumaReduzida(bmp: Bitmap, w: Int, h: Int): FloatArray {
        val reduzido = Bitmap.createScaledBitmap(bmp, w, h, true)
        val pixels = IntArray(w * h)
        reduzido.getPixels(pixels, 0, w, 0, 0, w, h)
        if (reduzido !== bmp) reduzido.recycle()
        return FloatArray(w * h) { i ->
            val p = pixels[i]
            val r = Color.red(p)
            val g = Color.green(p)
            val b = Color.blue(p)
            0.299f * r + 0.587f * g + 0.114f * b
        }
    }

    private fun extrairRgbReduzido(bmp: Bitmap, w: Int, h: Int): IntArray {
        val reduzido = Bitmap.createScaledBitmap(bmp, w, h, true)
        val pixels = IntArray(w * h)
        reduzido.getPixels(pixels, 0, w, 0, 0, w, h)
        if (reduzido !== bmp) reduzido.recycle()
        return pixels
    }

    const val COR_LARANJA_SHOPEE: Int = 0xEE4D2D
}
