package br.fabricaafiliados.autonomo

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Registro de intenção/recibo separado do pacote: não recria uma sessão corrompida como se nunca tivesse gerado. */
internal object FlowAutoStore {
    private val trava = Any()
    private fun arquivo(c: Context, id: Long): AtomicFile {
        require(id > 0)
        val pasta = File(c.filesDir, "flow/$id").apply { mkdirs() }
        return AtomicFile(File(pasta, "sessao-auto.json"))
    }
    fun obter(c: Context, id: Long): SessaoFlowAuto? = synchronized(trava) {
        val f = arquivo(c, id)
        if (!f.baseFile.exists() && !File(f.baseFile.path + ".bak").exists() && !File(f.baseFile.path + ".new").exists()) return@synchronized null
        try { decodificar(f.openRead().bufferedReader().use { it.readText() }).also { check(it.postagemId == id) } }
        catch (e: Exception) { throw IllegalStateException("Registro do Flow inválido. Não será iniciada outra geração sem recuperar a sessão.", e) }
    }
    fun iniciar(c: Context, pacote: PacoteFlow): SessaoFlowAuto = synchronized(trava) {
        val anterior = obter(c, pacote.id)
        if (anterior?.versaoPacote == pacote.versao) return@synchronized anterior
        if (anterior != null) {
            val historico = AtomicFile(File(arquivo(c, pacote.id).baseFile.parentFile, "sessao-auto-${anterior.versaoPacote}.json"))
            escrever(historico, anterior)
        }
        SessaoFlowAuto.criar(pacote.id, pacote.versao, pacote.prompts.size).also { escrever(arquivo(c, pacote.id), it) }
    }
    fun alterar(c: Context, id: Long, versao: Long, bloco: (SessaoFlowAuto) -> SessaoFlowAuto): SessaoFlowAuto = synchronized(trava) {
        val atual = obter(c, id) ?: error("Sessão do Flow não iniciada.")
        atual.conferirVersao(versao)
        check(!atual.cancelada) { "A postagem foi removida da fila." }
        val nova = bloco(atual)
        check(nova.postagemId == id && nova.versaoPacote == versao)
        escrever(arquivo(c, id), nova)
        nova
    }
    /** Limpa o erro sem apagar recibos: ENVIO_ARMADO/GERANDO/download nunca voltam a PREPARAR. */
    fun retomar(c: Context, pacote: PacoteFlow): SessaoFlowAuto {
        val atual = iniciar(c, pacote)
        check(!atual.cancelada) { "A sessão foi cancelada. Abra o item para conferir o pedido anterior antes de gerar novamente." }
        return alterar(c, pacote.id, pacote.versao) { it.paraRetomada() }
    }

    fun cancelar(c: Context, id: Long) = synchronized(trava) {
        obter(c, id)?.let { escrever(arquivo(c, id), it.cancelar()) }
    }

    /** Retorna MediaStore IDs já importados em outras cenas da mesma sessão para evitar clipe duplicado. */
    fun mediaIdsJaImportados(c: Context, id: Long, ignorarCena: Int = -1): Set<Long> = synchronized(trava) {
        val sessao = runCatching { obter(c, id) }.getOrNull() ?: return@synchronized emptySet()
        sessao.cenas.filter { it.indice != ignorarCena }
            .mapNotNull { cena ->
                cena.videoUri?.let { uriStr ->
                    runCatching { android.content.ContentUris.parseId(android.net.Uri.parse(uriStr)) }.getOrNull()
                }
            }
            .filter { it > 0L }
            .toSet()
    }
    private fun escrever(arquivo: AtomicFile, sessao: SessaoFlowAuto) {
        val stream = arquivo.startWrite()
        try { stream.write(codificar(sessao).toByteArray(Charsets.UTF_8)); arquivo.finishWrite(stream) }
        catch (e: Exception) { arquivo.failWrite(stream); throw e }
    }
    internal fun codificar(s: SessaoFlowAuto): String = JSONObject().apply {
        put("schema", 1); put("postagemId", s.postagemId); put("versaoPacote", s.versaoPacote)
        put("referenciaUri", s.referenciaUri); put("referenciaSha256", s.referenciaSha256); put("cancelada", s.cancelada)
        put("ultimoErro", s.ultimoErro)
        put("cenas", JSONArray(s.cenas.map { c -> JSONObject().apply {
            put("indice", c.indice); put("projeto", c.projeto); put("fase", c.fase.name)
            put("envioArmadoEm", c.envioArmadoEm); put("envioObservadoEm", c.envioObservadoEm)
            put("envioPorCompartilhamento", c.envioPorCompartilhamento)
            put("resultado", c.resultado); put("downloadIniciadoEm", c.downloadIniciadoEm)
            put("videosAntesDownload", JSONArray(c.videosAntesDownload.sorted()))
            put("videoUri", c.videoUri); put("sha256", c.sha256); put("ultimoErro", c.ultimoErro)
            fun falha(f: FalhaTentativaFlow) = JSONObject().put("projeto", f.projeto).put("envioArmadoEm", f.envioArmadoEm).put("confirmadaEm", f.confirmadaEm).put("motivo", f.motivo)
            put("falhas", JSONArray(c.falhas.map(::falha)))
            c.falhaConfirmada?.let { put("falhaConfirmada", falha(it)) }
        } }))
    }.toString(2)
    internal fun decodificar(texto: String): SessaoFlowAuto {
        val o = JSONObject(texto)
        require(o.getInt("schema") == 1)
        fun JSONObject.str(k: String) = optString(k).takeIf { has(k) && !isNull(k) && it.isNotBlank() }
        fun JSONObject.tempo(k: String): Long? = if (has(k) && !isNull(k)) getLong(k) else null
        val id = o.getLong("postagemId"); val versao = o.getLong("versaoPacote")
        val lista = o.getJSONArray("cenas")
        val modelo = SessaoFlowAuto.criar(id, versao, lista.length())
        val cenas = (0 until lista.length()).map { i ->
            val c = lista.getJSONObject(i)
            fun falha(f: JSONObject) = FalhaTentativaFlow(f.getString("projeto"), f.getLong("envioArmadoEm"), f.getLong("confirmadaEm"), f.getString("motivo"))
            val historico = c.optJSONArray("falhas") ?: JSONArray()
            require(historico.length() in 0..100)
            val falhas = (0 until historico.length()).map { falha(historico.getJSONObject(it)) }
            val base = modelo.cenas[i].projeto
            require(falhas.withIndex().all { (indice, f) ->
                f.projeto == base + (if (indice == 0) "" else "-T${indice + 1}") &&
                    f.envioArmadoEm > 0 && f.confirmadaEm > 0 && f.motivo.isNotBlank()
            })
            val esperado = base + if (falhas.isEmpty()) "" else "-T${falhas.size + 1}"
            require(c.getInt("indice") == i && c.getString("projeto") == esperado)
            val ids = c.getJSONArray("videosAntesDownload")
            CenaFlowAuto(i, c.getString("projeto"), FaseCenaFlow.valueOf(c.getString("fase")),
                c.tempo("envioArmadoEm"), c.tempo("envioObservadoEm"), c.str("resultado"), c.tempo("downloadIniciadoEm"),
                (0 until ids.length()).map { ids.getLong(it) }.toSet(), c.str("videoUri"), c.str("sha256"), c.str("ultimoErro"), falhas,
                c.optJSONObject("falhaConfirmada")?.let(::falha), c.optBoolean("envioPorCompartilhamento", false))
        }
        val cancelada = o.getBoolean("cancelada")
        require(cenas.all { (it.fase == FaseCenaFlow.CANCELADA) == cancelada })
        cenas.forEach { c ->
            if (c.fase == FaseCenaFlow.PREPARAR) require(c.envioArmadoEm == null && c.resultado == null && c.downloadIniciadoEm == null && c.videoUri == null)
            if (c.fase !in setOf(FaseCenaFlow.PREPARAR, FaseCenaFlow.CANCELADA)) require((c.envioArmadoEm ?: 0) > 0)
            if (c.fase == FaseCenaFlow.GERANDO) require((c.envioObservadoEm ?: 0) > 0)
            if (c.fase == FaseCenaFlow.FALHOU_CONFIRMADO) require(c.falhaConfirmada?.let { it.projeto == c.projeto && it.envioArmadoEm == c.envioArmadoEm && it.confirmadaEm > 0 && it.motivo.isNotBlank() } == true)
            if (c.fase in setOf(FaseCenaFlow.RESULTADO, FaseCenaFlow.OPCOES_DOWNLOAD, FaseCenaFlow.BAIXANDO, FaseCenaFlow.IMPORTANDO, FaseCenaFlow.CONCLUIDA)) require(!c.resultado.isNullOrBlank())
            if (c.fase in setOf(FaseCenaFlow.BAIXANDO, FaseCenaFlow.IMPORTANDO, FaseCenaFlow.CONCLUIDA)) require((c.downloadIniciadoEm ?: 0) > 0)
            if (c.fase in setOf(FaseCenaFlow.IMPORTANDO, FaseCenaFlow.CONCLUIDA)) require(c.videoUri?.startsWith("content://media/") == true)
            if (c.fase == FaseCenaFlow.CONCLUIDA) require(c.sha256?.matches(Regex("[a-f0-9]{64}")) == true)
        }
        return modelo.copy(cenas = cenas, referenciaUri = o.str("referenciaUri"), referenciaSha256 = o.str("referenciaSha256"), cancelada = cancelada, ultimoErro = o.str("ultimoErro"))
    }
}
