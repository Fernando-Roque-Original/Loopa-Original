package br.fabricaafiliados.autonomo

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.util.AtomicFile
import androidx.work.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

internal data class PacoteFlow(
    val id: Long,
    val versao: Long,
    val prompts: List<String>,
    val automatico: Boolean = false,
    val motor: String = "flow",
    val ordem: List<String> = emptyList(),
    val visual: String = "",
    val indisponiveis: List<String> = emptyList(),
    val direcaoVoz: String = "",
    val contasGeminiTentadas: List<String> = emptyList(),
    val correcoesVisuais: List<String> = emptyList(),
    val vozNoGemini: Boolean = false,
    val referenciasMultiplas: Boolean = false,
    val motoresReprovados: List<String> = emptyList(),
    val modoComercialStoryboard: Boolean = false,
    val promptStoryboard: String = "",
    val storyboard: PlanoStoryboard? = null,
    val nivelCriatividade: NivelCriatividade = NivelCriatividade.PADRAO,
    val roupaComModelo: Boolean = false,
)

internal object FlowRepositorio {
    const val PACOTE_GOOGLE = "com.google.android.apps.labs.whisk"
    private val trava = Any()
    fun desativados(c: Context): Set<String> {
        val prefs = c.getSharedPreferences("geracao_video", Context.MODE_PRIVATE)
        val salvos = prefs.getString("desativados", null)
            ?.split(",")
            ?.map(String::trim)
            ?.filter { it in OrdemGeracao.motores }
            ?.toSet()
            ?: emptySet()
        return if (OrdemGeracao.motores.all { it in salvos }) salvos - "local" else salvos
    }
    fun ativo(c: Context, motor: String): Boolean =
        motor == OrdemGeracao.MOTOR_STORYBOARD || (motor in OrdemGeracao.motores && motor !in desativados(c))
    fun definirDesativados(c: Context, novosDesativados: Set<String>) {
        val filtrados = novosDesativados.filter { it in OrdemGeracao.motores }.toSet()
        require(OrdemGeracao.motores.any { it !in filtrados }) {
            "Mantenha pelo menos um método de geração ativo."
        }
        val novaOrdemAtiva = OrdemGeracao.normalizar(ordemCompleta(c), desativados = filtrados)
        check(
            c.getSharedPreferences("geracao_video", Context.MODE_PRIVATE).edit()
                .putString("desativados", filtrados.joinToString(","))
                .putString("motor", novaOrdemAtiva.first())
                .commit()
        )
    }
    fun ordemCompleta(c: Context): List<String> {
        val prefs = c.getSharedPreferences("geracao_video", Context.MODE_PRIVATE)
        val antiga = prefs.getString("motor", null) ?: if (prefs.getBoolean("usar_flow", true)) "flow" else "local"
        return OrdemGeracao.normalizar(prefs.getString("ordem", null)?.split(",") ?: emptyList(), antiga)
    }
    fun ordem(c: Context): List<String> =
        OrdemGeracao.normalizar(ordemCompleta(c), desativados = desativados(c))
    fun salvarOrdem(c: Context, ordem: List<String>) {
        val desat = desativados(c)
        val ativosEsperados = OrdemGeracao.motores.filter { it !in desat }.toSet()
        val completa = if (ordem.size == OrdemGeracao.motores.size && ordem.toSet() == OrdemGeracao.motores.toSet()) {
            ordem
        } else {
            require(ordem.size == ativosEsperados.size && ordem.toSet() == ativosEsperados) {
                "Ordem de geração inválida."
            }
            ordem + ordemCompleta(c).filter { it !in ordem }
        }
        val primeiroAtivo = OrdemGeracao.normalizar(completa, desativados = desat).first()
        c.getSharedPreferences("geracao_video", Context.MODE_PRIVATE).edit()
            .putString("ordem", completa.joinToString(","))
            .putString("motor", primeiroAtivo)
            .apply()
    }
    fun motor(c: Context) = ordem(c).first()
    fun escolherMotor(c: Context, motor: String) {
        require(motor in OrdemGeracao.motores)
        if (!ativo(c, motor)) definirDesativados(c, desativados(c) - motor)
        salvarOrdem(c, OrdemGeracao.normalizar(listOf(motor), desativados = desativados(c)))
    }
    fun usarFlow(c: Context) = motor(c) != "local"
    fun escolher(c: Context, flow: Boolean) { escolherMotor(c, if (flow) "flow" else "local") }
    private fun pasta(c: Context, id: Long): File {
        require(id > 0)
        return File(c.filesDir, "flow/$id").apply { mkdirs() }
    }
    fun clipe(c: Context, id: Long, cena: Int): File {
        require(cena in 0..2)
        return File(pasta(c, id), "cena-${cena + 1}.mp4")
    }
    fun arquivoStoryboard(c: Context, id: Long): File =
        carregar(c, id)?.takeIf { it.storyboard != null }?.let { StoryboardStore.imagem(c, it) }
            ?: File(pasta(c, id), "storyboard-2x3.jpg")
    fun carregar(c: Context, id: Long): PacoteFlow? = synchronized(trava) {
        val f = File(pasta(c, id), "pacote.json")
        if (!f.isFile) return@synchronized null
        runCatching { decodificar(id, f.readText()) }.getOrNull()
    }
    internal fun decodificar(id: Long, texto: String): PacoteFlow {
        val o = JSONObject(texto); val a = o.getJSONArray("prompts")
        val motorCarregado = o.optString("motor", "flow")
        val modoComercial = o.optBoolean("modo_comercial_storyboard", false)
        val storyboard = o.optJSONObject("storyboard")?.let(PlanoStoryboard::de)
        require(motorCarregado != OrdemGeracao.MOTOR_STORYBOARD || storyboard != null)
        require(storyboard == null || motorCarregado == OrdemGeracao.MOTOR_STORYBOARD ||
            (motorCarregado == "flow" && modoComercial && storyboard == PlanoStoryboard(GeradorStoryboard.FLOW, GeradorStoryboard.FLOW)))
        require(
            when {
                storyboard?.video == GeradorStoryboard.FLOW -> a.length() in listOf(1, 3) // Compatibilidade com pedidos antigos.
                storyboard != null || OrdemGeracao.usaGemini(motorCarregado) -> a.length() == 1
                modoComercial -> a.length() == 1
                else -> a.length() in 2..3
            }
        )
        return PacoteFlow(
            id = id,
            versao = o.getLong("versao"),
            prompts = (0 until a.length()).map(a::getString),
            automatico = o.optBoolean("automatico", false),
            motor = motorCarregado,
            ordem = o.lista("ordem"),
            visual = o.optString("visual", ""),
            indisponiveis = o.lista("indisponiveis"),
            direcaoVoz = o.optString("direcao_voz", ""),
            contasGeminiTentadas = o.lista("contas_gemini_tentadas"),
            correcoesVisuais = o.lista("correcoes_visuais"),
            vozNoGemini = o.optBoolean("voz_no_gemini", false),
            referenciasMultiplas = o.optBoolean("referencias_multiplas", false),
            motoresReprovados = o.lista("motores_reprovados"),
            modoComercialStoryboard = modoComercial,
            promptStoryboard = o.optString("prompt_storyboard", ""),
            storyboard = storyboard,
            nivelCriatividade = NivelCriatividade.deNome(o.optString("nivel_criatividade", "")),
            roupaComModelo = o.optBoolean("roupa_com_modelo", false),
        )
    }
    private fun JSONObject.lista(chave: String): List<String> = optJSONArray(chave)?.let { a -> (0 until a.length()).map(a::getString) } ?: emptyList()
    fun preparar(
        c: Context,
        id: Long,
        produto: String,
        conteudo: ConteudoUgc,
        motor: String = motor(c),
        ordem: List<String> = ordem(c),
        indisponiveis: List<String> = emptyList(),
        contasGeminiTentadas: List<String> = emptyList(),
        correcoesVisuais: List<String> = emptyList(),
        motoresReprovados: List<String> = emptyList(),
        aplicarCorrecoesNoPrompt: Boolean = true,
        quantidadeCenasFlow: Int = 2,
        forcarModoComercial: Boolean? = null,
        planoStoryboard: PlanoStoryboard? = null,
        nivelCriatividade: NivelCriatividade = Configuracoes.nivelCriatividade(c),
        roupaComModelo: Boolean = motor == OrdemGeracao.MOTOR_STORYBOARD && DirecaoComercial.roupa(produto),
    ): PacoteFlow = synchronized(trava) {
        val comercialStoryboard = motor == "flow" && (forcarModoComercial ?: Configuracoes.flowComercialStoryboard(c))
        val plano = when {
            motor == OrdemGeracao.MOTOR_STORYBOARD -> planoStoryboard ?: PlanoStoryboard.configurado(c)
            comercialStoryboard -> PlanoStoryboard(GeradorStoryboard.FLOW, GeradorStoryboard.FLOW)
            else -> null
        }
        val gemini = OrdemGeracao.usaGemini(motor) || plano?.video == GeradorStoryboard.GEMINI
        val correcoesPrompt = if (aplicarCorrecoesNoPrompt) correcoesVisuais else emptyList()
        // Retomadas podem reconstruir ConteudoUgc sem cenas; recupere o plano do mesmo texto.
        val cenasStoryboard = if (comercialStoryboard || plano != null) conteudo.cenas.ifEmpty {
            NarracaoRepositorio.carregar(c, id, conteudo.roteiro)
        } else emptyList()
        // Novas produções usam o painel; tentativas seguintes recebem o nível salvo no pacote.
        val nivel = nivelCriatividade
        val promptStoryboard = if (comercialStoryboard || plano != null) {
            PromptFlow.corrigir(PromptFlow.storyboardComercial(produto, conteudo.promptVisual, conteudo.roteiro, cenasStoryboard, nivel, roupaComModelo), correcoesPrompt, nivel)
        } else ""
        val promptsBase = when {
            plano?.video == GeradorStoryboard.FLOW -> PromptFlow.videosStoryboardFlow(produto, conteudo.promptVisual, conteudo.roteiro, cenasStoryboard, nivel, roupaComModelo)
            plano != null -> listOf(PromptFlow.videoStoryboard(produto, conteudo.promptVisual, conteudo.roteiro, conteudo.direcaoVoz, plano.video, cenasStoryboard, nivel, roupaComModelo))
            gemini -> listOf(PromptFlow.gemini(produto, conteudo.promptVisual, conteudo.roteiro, conteudo.direcaoVoz, nivel))
            else -> PromptFlow.cenas(produto, conteudo.promptVisual, conteudo.roteiro, quantidadeCenas = quantidadeCenasFlow, nivel = nivel)
        }
        if (nivel != NivelCriatividade.FIEL) FabricaLog.i("FlowRepositorio", "Pacote $id com nível de criatividade ${nivel.name}.")
        val promptsCorrigidos = promptsBase.map { PromptFlow.corrigir(it, correcoesPrompt, nivel) }
        val pacote = PacoteFlow(
            id = id,
            versao = maxOf(System.currentTimeMillis(), (carregar(c, id)?.versao ?: 0) + 1),
            prompts = promptsCorrigidos,
            automatico = true,
            motor = motor,
            ordem = ordem,
            visual = conteudo.promptVisual,
            indisponiveis = indisponiveis,
            direcaoVoz = conteudo.direcaoVoz,
            contasGeminiTentadas = contasGeminiTentadas.distinct(),
            correcoesVisuais = correcoesVisuais,
            vozNoGemini = gemini,
            referenciasMultiplas = motor == "flow",
            motoresReprovados = motoresReprovados.distinct(),
            modoComercialStoryboard = comercialStoryboard,
            promptStoryboard = promptStoryboard,
            storyboard = plano,
            nivelCriatividade = nivel,
            roupaComModelo = roupaComModelo,
        )
        (0..2).forEach { clipe(c, id, it).delete() }
        val atomico = AtomicFile(File(pasta(c, id), "pacote.json"))
        val stream = atomico.startWrite()
        try { stream.write(codificar(pacote).toByteArray()); atomico.finishWrite(stream) }
        catch (e: Exception) { atomico.failWrite(stream); throw e }
        pacote
    }
    internal fun codificar(pacote: PacoteFlow): String {
        val o = JSONObject()
            .put("versao", pacote.versao)
            .put("prompts", JSONArray(pacote.prompts))
            .put("automatico", pacote.automatico)
            .put("motor", pacote.motor)
            .put("ordem", JSONArray(pacote.ordem))
            .put("visual", pacote.visual)
            .put("indisponiveis", JSONArray(pacote.indisponiveis))
            .put("direcao_voz", pacote.direcaoVoz)
            .put("contas_gemini_tentadas", JSONArray(pacote.contasGeminiTentadas))
            .put("correcoes_visuais", JSONArray(pacote.correcoesVisuais))
            .put("voz_no_gemini", pacote.vozNoGemini)
            .put("referencias_multiplas", pacote.referenciasMultiplas)
            .put("motores_reprovados", JSONArray(pacote.motoresReprovados))
            .put("modo_comercial_storyboard", pacote.modoComercialStoryboard)
            .put("prompt_storyboard", pacote.promptStoryboard)
            .put("nivel_criatividade", pacote.nivelCriatividade.name)
            .put("roupa_com_modelo", pacote.roupaComModelo)
        pacote.storyboard?.let { o.put("storyboard", it.json()) }
        return o.toString()
    }
    fun arquivarTentativa(c: Context, pacote: PacoteFlow) = synchronized(trava) {
        val destino = File(pasta(c, pacote.id), "historico-${pacote.versao}").apply { mkdirs() }
        for (nome in listOf("pacote.json", "cena-1.mp4", "cena-2.mp4", "cena-3.mp4", "storyboard-2x3.jpg")) {
            val origem = File(pasta(c, pacote.id), nome)
            if (origem.isFile) origem.copyTo(File(destino, nome), overwrite = true)
        }
    }
    /** Nova imagem autorizada: muda só a versão, preservando texto, direção e plano. */
    internal fun renovarImagemStoryboard(c: Context, anterior: PacoteFlow): PacoteFlow = synchronized(trava) {
        require(anterior.storyboard != null)
        check(carregar(c, anterior.id)?.versao == anterior.versao) { "O pedido mudou. Abra novamente." }
        check(StoryboardStore.obter(c, anterior).fase >= FaseImagemStoryboard.RESULTADO) {
            "A imagem anterior ainda não foi confirmada. Acompanhe o mesmo pedido."
        }
        val sessao = FlowAutoStore.obter(c, anterior.id)
        check(sessao == null || (sessao.versaoPacote == anterior.versao && !sessao.cancelada && OrdemGeracao.podeAlternar(sessao.cenas))) {
            "Há um pedido de vídeo pendente. Confira o resultado antes de pedir outra imagem."
        }
        arquivarTentativa(c, anterior)
        val novo = anterior.copy(versao = maxOf(System.currentTimeMillis(), anterior.versao + 1))
        val atomico = AtomicFile(File(pasta(c, anterior.id), "pacote.json"))
        val out = atomico.startWrite()
        try { out.write(codificar(novo).toByteArray()); atomico.finishWrite(out) }
        catch (e: Exception) { atomico.failWrite(out); throw e }
        FlowAutoStore.iniciar(c, novo)
        novo
    }
    fun completos(c: Context, id: Long) = (0 until (carregar(c, id)?.prompts?.size ?: 2)).all { clipe(c, id, it).isFile && clipe(c, id, it).length() > 0 }
    fun limpar(c: Context, id: Long) { synchronized(trava) { pasta(c, id).deleteRecursively() } }

    suspend fun importar(c: Context, pacote: PacoteFlow, cena: Int, uri: Uri) = withContext(Dispatchers.IO) {
        require(uri.scheme == "content") { "Escolha um vídeo pelo seletor de arquivos do Android." }
        val dao = FabricaDb.obter(c).dao()
        check(dao.postagem(pacote.id)?.estado == Estado.AGUARDANDO_FLOW.name) { "A postagem não está aguardando clipes do Flow." }
        check(carregar(c, pacote.id)?.versao == pacote.versao) { "Este pacote foi substituído. Abra novamente." }
        val destino = clipe(c, pacote.id, cena)
        val tmp = File(destino.parentFile, "importando-$cena.tmp")
        try {
            c.contentResolver.openInputStream(uri)?.use { entrada ->
                tmp.outputStream().use { saida ->
                    val buffer = ByteArray(64 * 1024); var total = 0L
                    while (true) {
                        val n = entrada.read(buffer); if (n < 0) break
                        total += n; require(total <= 250L * 1024 * 1024) { "O clipe excede 250 MB." }
                        saida.write(buffer, 0, n)
                    }
                }
            } ?: error("Não foi possível ler o vídeo escolhido.")
            VideoRenderEngine.validarClipeFlow(tmp, duracaoMinUs = 4_000_000L, duracaoMaxUs = 12_500_000L)
            val hashTmp = VideoRenderEngine(c).hash(tmp)
            for (outroIdx in (0 until pacote.prompts.size)) {
                if (outroIdx == cena) continue
                val outra = clipe(c, pacote.id, outroIdx)
                if (outra.isFile) {
                    check(hashTmp != VideoRenderEngine(c).hash(outra)) {
                        "Este clipe já foi usado em outra cena. Escolha o resultado correspondente."
                    }
                }
            }
            synchronized(trava) {
                check(carregar(c, pacote.id)?.versao == pacote.versao) { "Pacote substituído durante a importação." }
                check(tmp.renameTo(destino)) { "Não foi possível guardar o clipe." }
            }
            // Uma remoção durante a cópia não pode iniciar montagem nem ressuscitar o item.
            check(dao.postagem(pacote.id)?.estado == Estado.AGUARDANDO_FLOW.name) { "A postagem foi removida ou já começou a montagem." }
        } finally { tmp.delete() }
    }

    fun montar(c: Context, id: Long) {
        require(carregar(c, id)?.motor == "local" || completos(c, id)) { "Importe as duas cenas antes de montar." }
        val req = OneTimeWorkRequestBuilder<MontagemFlowWorker>()
            .setInputData(workDataOf("id" to id))
            .setBackoffCriteria(BackoffPolicy.LINEAR, 15L, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        WorkManager.getInstance(c).enqueueUniqueWork("montagem-flow-$id", ExistingWorkPolicy.REPLACE, req)
    }

    /**
     * Álbum e nome com hash permitem ao executor escolher a referência exata no seletor nativo.
     * Quando [forcarTopo] está ativo, reexporta com timestamp novo para que a foto apareça no topo
     * do seletor e limpa álbuns `FAB-FLOW-*` obsoletos de outros anúncios.
     */
    @Synchronized fun exportarFoto(
        c: Context,
        id: Long,
        foto: File,
        preservarOutras: Boolean = false,
        forcarTopo: Boolean = !preservarOutras,
    ): Uri {
        require(foto.isFile)
        val cr = c.contentResolver
        val colecao = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val hash = VideoRenderEngine(c).hash(foto).take(12)
        val nome = "FAB-FLOW-$id-$hash.${foto.extension}"
        val rel = "Pictures/FAB-FLOW-$id/"
        val antigasMesmoAlbum = mutableListOf<Uri>()
        val antigasOutrosAlbuns = mutableListOf<Uri>()
        cr.query(
            colecao,
            arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.RELATIVE_PATH,
            ),
            "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ? AND ${MediaStore.MediaColumns.OWNER_PACKAGE_NAME}=?",
            arrayOf("Pictures/FAB-FLOW-%", c.packageName),
            null,
        )?.use { cur ->
            while (cur.moveToNext()) {
                val u = android.content.ContentUris.withAppendedId(colecao, cur.getLong(0))
                val disp = cur.getString(1).orEmpty()
                val path = cur.getString(2).orEmpty()
                if (path == rel) {
                    if (!forcarTopo && disp == nome) return u
                    antigasMesmoAlbum.add(u)
                } else if (!preservarOutras) {
                    antigasOutrosAlbuns.add(u)
                }
            }
        }
        if (forcarTopo) {
            antigasMesmoAlbum.forEach { runCatching { cr.delete(it, null, null) } }
            antigasMesmoAlbum.clear()
        }
        val mime = when (foto.extension.lowercase()) { "png" -> "image/png"; "webp" -> "image/webp"; else -> "image/jpeg" }
        val uri = cr.insert(colecao, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, nome)
            put(MediaStore.MediaColumns.RELATIVE_PATH, rel)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }) ?: error("Não foi possível criar o álbum de referência.")
        try {
            foto.inputStream().use { entrada -> cr.openOutputStream(uri)!!.use { entrada.copyTo(it) } }
            check(cr.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null) == 1)
            if (!preservarOutras) {
                antigasMesmoAlbum.forEach { runCatching { cr.delete(it, null, null) } }
                antigasOutrosAlbuns.forEach { runCatching { cr.delete(it, null, null) } }
            }
            return uri
        } catch (e: Exception) {
            runCatching { cr.delete(uri, null, null) }
            throw e
        }
    }

    @Synchronized fun limparFotoReferencia(c: Context, id: Long): Int {
        val cr = c.contentResolver
        val colecao = MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val rel = "Pictures/FAB-FLOW-$id/"
        var removidas = 0
        runCatching {
            cr.query(
                colecao,
                arrayOf(MediaStore.MediaColumns._ID),
                "${MediaStore.MediaColumns.RELATIVE_PATH}=? AND ${MediaStore.MediaColumns.OWNER_PACKAGE_NAME}=?",
                arrayOf(rel, c.packageName),
                null,
            )?.use { cur ->
                while (cur.moveToNext()) {
                    val u = android.content.ContentUris.withAppendedId(colecao, cur.getLong(0))
                    if (runCatching { cr.delete(u, null, null) > 0 }.getOrDefault(false)) removidas++
                }
            }
        }
        return removidas
    }
}
