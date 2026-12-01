package br.fabricaafiliados.autonomo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

internal enum class FaseImagemStoryboard { PREPARAR, ENVIO_ARMADO, RESULTADO, OPCOES_DOWNLOAD, BAIXANDO, PRONTA, FALHOU_CONFIRMADO }

internal data class ImagemStoryboard(
    val versao: Long,
    val plano: PlanoStoryboard,
    val fase: FaseImagemStoryboard = FaseImagemStoryboard.PREPARAR,
    val referencias: Set<String> = emptySet(),
    val envioEm: Long? = null,
    val resultado: String? = null,
    val downloadEm: Long? = null,
    val imagensAntes: Set<Long> = emptySet(),
    val sha256: String? = null,
    val falha: String? = null,
) {
    fun armar(referencias: Set<String>, agora: Long): ImagemStoryboard {
        check(fase == FaseImagemStoryboard.PREPARAR)
        require(agora > 0 && referencias.isNotEmpty())
        return copy(fase = FaseImagemStoryboard.ENVIO_ARMADO, referencias = referencias, envioEm = agora)
    }
    fun receber(identidade: String): ImagemStoryboard {
        check(fase == FaseImagemStoryboard.ENVIO_ARMADO)
        require(identidade.isNotBlank() && identidade !in referencias)
        if (plano.imagem == GeradorStoryboard.FLOW) require(RecursosFlow.novo(identidade, referencias))
        return copy(fase = FaseImagemStoryboard.RESULTADO, resultado = identidade)
    }
    fun baixar(antes: Set<Long>, agora: Long): ImagemStoryboard {
        check(fase == FaseImagemStoryboard.RESULTADO)
        require(agora > 0)
        return copy(fase = FaseImagemStoryboard.BAIXANDO, imagensAntes = antes, downloadEm = agora)
    }
    fun abrirOpcoesDownload(antes: Set<Long>, agora: Long): ImagemStoryboard =
        baixar(antes, agora).copy(fase = FaseImagemStoryboard.OPCOES_DOWNLOAD)
    fun confirmarDownload(): ImagemStoryboard {
        check(fase == FaseImagemStoryboard.OPCOES_DOWNLOAD)
        return copy(fase = FaseImagemStoryboard.BAIXANDO)
    }
    fun concluir(hash: String): ImagemStoryboard {
        check(fase == FaseImagemStoryboard.BAIXANDO)
        require(hash.matches(Regex("[a-f0-9]{64}")))
        return copy(fase = FaseImagemStoryboard.PRONTA, sha256 = hash)
    }
    val permiteNovaImagem: Boolean get() = fase !in setOf(FaseImagemStoryboard.PREPARAR, FaseImagemStoryboard.ENVIO_ARMADO)
    fun confirmarFalha(motivo: String): ImagemStoryboard {
        check(fase == FaseImagemStoryboard.ENVIO_ARMADO)
        require(motivo.isNotBlank())
        return copy(fase = FaseImagemStoryboard.FALHOU_CONFIRMADO, falha = motivo)
    }
    fun validar() {
        require(versao > 0)
        if (fase != FaseImagemStoryboard.PREPARAR) require((envioEm ?: 0) > 0 && referencias.isNotEmpty())
        if (fase !in setOf(FaseImagemStoryboard.PREPARAR, FaseImagemStoryboard.ENVIO_ARMADO, FaseImagemStoryboard.FALHOU_CONFIRMADO)) require(!resultado.isNullOrBlank() && resultado !in referencias)
        if (resultado != null && plano.imagem == GeradorStoryboard.FLOW) require(RecursosFlow.novo(resultado!!, referencias))
        if (fase in setOf(FaseImagemStoryboard.OPCOES_DOWNLOAD, FaseImagemStoryboard.BAIXANDO, FaseImagemStoryboard.PRONTA)) require((downloadEm ?: 0) > 0)
        if (fase == FaseImagemStoryboard.PRONTA) require(sha256?.matches(Regex("[a-f0-9]{64}")) == true)
        if (fase == FaseImagemStoryboard.FALHOU_CONFIRMADO) require(!falha.isNullOrBlank() && resultado == null && downloadEm == null && sha256 == null)
        if (fase != FaseImagemStoryboard.FALHOU_CONFIRMADO) require(falha == null)
        if (fase == FaseImagemStoryboard.PREPARAR) require(envioEm == null && resultado == null && downloadEm == null && sha256 == null)
    }
}

/** O recibo pertence à versão e à combinação. Arquivo ausente/corrompido após download nunca causa novo envio. */
internal object StoryboardStore {
    private val trava = Any()
    private fun pasta(c: Context, p: PacoteFlow) = File(c.filesDir, "flow/${p.id}").apply { mkdirs() }
    private fun arquivo(c: Context, p: PacoteFlow) = AtomicFile(File(pasta(c, p), "storyboard-${p.versao}.json"))
    fun imagem(c: Context, p: PacoteFlow) = File(pasta(c, p), "storyboard-${p.versao}.jpg")
    fun obter(c: Context, p: PacoteFlow): ImagemStoryboard = synchronized(trava) {
        val f = arquivo(c, p)
        if (!f.baseFile.exists() && !File(f.baseFile.path + ".bak").exists() && !File(f.baseFile.path + ".new").exists()) {
            check(!imagem(c, p).exists()) { "Storyboard sem recibo. Confira a imagem antes de retomar." }
            return@synchronized ImagemStoryboard(p.versao, requireNotNull(p.storyboard))
        }
        try {
            decodificar(f.openRead().bufferedReader().use { it.readText() }).also {
                check(it.versao == p.versao && it.plano == p.storyboard)
            }
        } catch (e: Exception) { throw IllegalStateException("Recibo do Storyboard inválido; nenhum novo pedido será enviado.", e) }
    }
    fun salvar(c: Context, p: PacoteFlow, r: ImagemStoryboard) = synchronized(trava) {
        r.validar(); check(r.versao == p.versao && r.plano == p.storyboard)
        val f = arquivo(c, p); val out = f.startWrite()
        try { out.write(codificar(r).toByteArray()); f.finishWrite(out) }
        catch (e: Exception) { f.failWrite(out); throw e }
    }
    fun imagemPronta(c: Context, p: PacoteFlow): File {
        val r = obter(c, p); val f = imagem(c, p)
        check(r.fase == FaseImagemStoryboard.PRONTA && f.isFile && VideoRenderEngine(c).hash(f) == r.sha256) {
            "A imagem salva do Storyboard está indisponível ou mudou. Nenhum vídeo será solicitado."
        }
        return f
    }
    fun reaproveitar(c: Context, origem: PacoteFlow, destino: PacoteFlow) = synchronized(trava) {
        require(origem.id == destino.id && origem.versao != destino.versao)
        require(origem.storyboard?.imagem == requireNotNull(destino.storyboard).imagem)
        val foto = imagemPronta(c, origem)
        val recibo = obter(c, origem).copy(versao = destino.versao, plano = destino.storyboard)
        // Salva PRONTA antes da cópia: se faltar espaço, a retomada falha sem pedir outra imagem.
        salvar(c, destino, recibo)
        val f = AtomicFile(imagem(c, destino)); val out = f.startWrite()
        try { foto.inputStream().use { it.copyTo(out) }; f.finishWrite(out) }
        catch (e: Exception) { f.failWrite(out); throw e }
        imagemPronta(c, destino)
    }
    fun importar(c: Context, p: PacoteFlow, uri: Uri) = synchronized(trava) {
        check(FlowRepositorio.carregar(c, p.id)?.versao == p.versao)
        val r = obter(c, p); check(r.fase == FaseImagemStoryboard.BAIXANDO)
        val dados = c.contentResolver.openInputStream(uri)?.use { it.readBytesLimitado() } ?: error("Imagem indisponível.")
        val limites = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(dados, 0, dados.size, limites)
        require(limites.outWidth >= 300 && limites.outHeight >= 500 && limites.outWidth.toLong() * limites.outHeight <= 40_000_000) { "Imagem de Storyboard inválida ou pequena demais." }
        require(limites.outWidth.toDouble() / limites.outHeight in 0.48..0.68) { "O Storyboard precisa ser uma imagem vertical 9:16." }
        val bitmap = requireNotNull(BitmapFactory.decodeByteArray(dados, 0, dados.size))
        val f = AtomicFile(imagem(c, p)); val out = f.startWrite()
        try { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)); f.finishWrite(out) }
        catch (e: Exception) { f.failWrite(out); throw e } finally { bitmap.recycle() }
        salvar(c, p, r.concluir(VideoRenderEngine(c).hash(imagem(c, p))))
    }
    private fun java.io.InputStream.readBytesLimitado(): ByteArray {
        val out = java.io.ByteArrayOutputStream(); val buffer = ByteArray(65536)
        while (true) { val n = read(buffer); if (n < 0) break; require(out.size() + n <= 30 * 1024 * 1024) { "Imagem excede 30 MB." }; out.write(buffer, 0, n) }
        return out.toByteArray()
    }
    internal fun codificar(r: ImagemStoryboard): String = JSONObject().put("schema", 1).put("versao", r.versao)
        .put("plano", r.plano.json()).put("fase", r.fase.name).put("referencias", JSONArray(r.referencias.sorted()))
        .put("envioEm", r.envioEm).put("resultado", r.resultado).put("downloadEm", r.downloadEm)
        .put("imagensAntes", JSONArray(r.imagensAntes.sorted())).put("sha256", r.sha256).put("falha", r.falha).toString()
    internal fun decodificar(texto: String): ImagemStoryboard {
        val j = JSONObject(texto); require(j.getInt("schema") == 1)
        fun str(k: String) = if (j.isNull(k)) null else j.optString(k).takeIf(String::isNotBlank)
        fun tempo(k: String) = if (!j.has(k) || j.isNull(k)) null else j.getLong(k)
        val refs = j.getJSONArray("referencias"); val ids = j.getJSONArray("imagensAntes")
        return ImagemStoryboard(j.getLong("versao"), PlanoStoryboard.de(j.getJSONObject("plano")), FaseImagemStoryboard.valueOf(j.getString("fase")),
            (0 until refs.length()).map { refs.getString(it) }.toSet(), tempo("envioEm"), str("resultado"), tempo("downloadEm"),
            (0 until ids.length()).map { ids.getLong(it) }.toSet(), str("sha256"), str("falha")).also { it.validar() }
    }
}
