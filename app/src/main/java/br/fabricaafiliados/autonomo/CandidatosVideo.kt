package br.fabricaafiliados.autonomo

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

internal data class CandidatoVideo(
    val id: String,
    val motor: String,
    val tentativa: Int,
    val rotulo: String,
    val arquivo: String,
    val sha256: String,
    val aprovadoIa: Boolean? = null,
    val motivoIa: String? = null,
    val selecionado: Boolean = false,
    val criadoEm: Long = System.currentTimeMillis(),
)

/**
 * Preserva todos os vídeos gerados para uma postagem (inclusive os reprovados pela análise da IA
 * no Gemini ou no Flow antes de o pipeline seguir para o próximo método), permitindo que o operador
 * assista e escolha qual versão deseja publicar na tela de conferência.
 *
 * Os arquivos vivem em `filesDir/videos/<postagemId>/candidatos/` para não poluir o álbum da
 * galeria (`Movies/FabricaAfiliados/`) usado pela macro da Shopee e para serem limpos automaticamente
 * junto com `FotosBase.limpar` e `LimpezaArmazenamento`.
 */
internal object CandidatosVideo {
    private const val ARQUIVO_INDICE = "lista.json"
    private const val MAX_CANDIDATOS = 8
    private val trava = Any()

    fun pasta(c: Context, postagemId: Long): File =
        File(FotosBase.pasta(c, postagemId), "candidatos").apply { mkdirs() }

    fun registrar(
        c: Context,
        postagemId: Long,
        motor: String,
        arquivoOrigem: File,
        sha256: String,
        aprovadoIa: Boolean? = null,
        motivoIa: String? = null,
        selecionado: Boolean = false,
        agora: Long = System.currentTimeMillis(),
    ): CandidatoVideo = registrarEmPasta(
        pasta = pasta(c, postagemId),
        motor = motor,
        arquivoOrigem = arquivoOrigem,
        sha256 = sha256,
        aprovadoIa = aprovadoIa,
        motivoIa = motivoIa,
        selecionado = selecionado,
        agora = agora,
    )

    fun listar(c: Context, postagemId: Long): List<CandidatoVideo> =
        listarEmPasta(File(File(c.filesDir, "videos/$postagemId"), "candidatos"))

    fun marcarSelecionado(c: Context, postagemId: Long, candidatoId: String): CandidatoVideo? =
        marcarSelecionadoEmPasta(pasta(c, postagemId), candidatoId)

    fun selecionado(c: Context, postagemId: Long): CandidatoVideo? =
        listar(c, postagemId).firstOrNull { it.selecionado }

    fun limpar(c: Context, postagemId: Long) {
        synchronized(trava) {
            File(File(c.filesDir, "videos/$postagemId"), "candidatos").deleteRecursively()
        }
    }

    internal fun registrarEmPasta(
        pasta: File,
        motor: String,
        arquivoOrigem: File,
        sha256: String,
        aprovadoIa: Boolean? = null,
        motivoIa: String? = null,
        selecionado: Boolean = false,
        agora: Long = System.currentTimeMillis(),
    ): CandidatoVideo = synchronized(trava) {
        require(arquivoOrigem.isFile && arquivoOrigem.length() > 0L) {
            "Arquivo de vídeo candidato inválido."
        }
        pasta.mkdirs()
        val atuais = lerIndice(pasta).filter { File(it.arquivo).isFile }.toMutableList()

        val existente = atuais.firstOrNull { it.sha256 == sha256 }
        if (existente != null) {
            val atualizado = existente.copy(
                aprovadoIa = aprovadoIa ?: existente.aprovadoIa,
                motivoIa = motivoIa?.takeIf { it.isNotBlank() } ?: existente.motivoIa,
                selecionado = selecionado || existente.selecionado,
            )
            val listaFinal = atuais.map { item ->
                when {
                    item.id == existente.id -> atualizado
                    selecionado -> item.copy(selecionado = false)
                    else -> item
                }
            }
            gravarIndice(pasta, listaFinal)
            return@synchronized atualizado
        }

        val tentativa = (atuais.filter { it.motor == motor }.maxOfOrNull { it.tentativa } ?: 0) + 1
        val motorSeguro = motor.lowercase().replace(Regex("[^a-z0-9_-]"), "").ifBlank { "video" }
        val id = "cand-${agora}-${motorSeguro}-t$tentativa"
        val destino = File(pasta, "$id.mp4")
        arquivoOrigem.copyTo(destino, overwrite = true)

        val nomeMotor = OrdemGeracao.nome(motor)
        val rotulo = if (motor == "local" || motor == "importado" || motor == OrdemGeracao.MOTOR_LOCAL_GEMINI) {
            if (tentativa > 1) "$nomeMotor · Versão $tentativa" else nomeMotor
        } else {
            "$nomeMotor · Tentativa $tentativa"
        }
        val novo = CandidatoVideo(
            id = id,
            motor = motor,
            tentativa = tentativa,
            rotulo = rotulo,
            arquivo = destino.absolutePath,
            sha256 = sha256,
            aprovadoIa = aprovadoIa,
            motivoIa = motivoIa?.trim()?.take(220)?.takeIf { it.isNotBlank() },
            selecionado = selecionado,
            criadoEm = agora,
        )

        val lista = atuais.map { if (selecionado) it.copy(selecionado = false) else it } + novo
        val podada = podarExcedentes(lista)
        gravarIndice(pasta, podada)
        novo
    }

    internal fun listarEmPasta(pasta: File): List<CandidatoVideo> = synchronized(trava) {
        if (!pasta.isDirectory) return@synchronized emptyList()
        lerIndice(pasta).filter { File(it.arquivo).isFile && File(it.arquivo).length() > 0L }
    }

    internal fun marcarSelecionadoEmPasta(pasta: File, candidatoId: String): CandidatoVideo? = synchronized(trava) {
        val atuais = lerIndice(pasta).filter { File(it.arquivo).isFile }
        val alvo = atuais.firstOrNull { it.id == candidatoId } ?: return@synchronized null
        val atualizados = atuais.map { it.copy(selecionado = it.id == candidatoId) }
        gravarIndice(pasta, atualizados)
        alvo.copy(selecionado = true)
    }

    private fun podarExcedentes(lista: List<CandidatoVideo>): List<CandidatoVideo> {
        if (lista.size <= MAX_CANDIDATOS) return lista
        val mut = lista.toMutableList()
        while (mut.size > MAX_CANDIDATOS) {
            val idxRemover = mut.indexOfFirst { !it.selecionado }.takeIf { it >= 0 } ?: 0
            val removido = mut.removeAt(idxRemover)
            runCatching { File(removido.arquivo).delete() }
        }
        return mut
    }

    private fun lerIndice(pasta: File): List<CandidatoVideo> {
        val f = File(pasta, ARQUIVO_INDICE)
        if (!f.isFile) return emptyList()
        return runCatching {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val arquivo = o.optString("arquivo").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                CandidatoVideo(
                    id = id,
                    motor = o.optString("motor", "local"),
                    tentativa = o.optInt("tentativa", 1).coerceAtLeast(1),
                    rotulo = o.optString("rotulo", OrdemGeracao.nome(o.optString("motor", "local"))),
                    arquivo = arquivo,
                    sha256 = o.optString("sha256", ""),
                    aprovadoIa = if (o.has("aprovadoIa") && !o.isNull("aprovadoIa")) o.optBoolean("aprovadoIa") else null,
                    motivoIa = o.optString("motivoIa", "").takeIf { it.isNotBlank() },
                    selecionado = o.optBoolean("selecionado", false),
                    criadoEm = o.optLong("criadoEm", 0L),
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun gravarIndice(pasta: File, itens: List<CandidatoVideo>) {
        val arr = JSONArray()
        for (item in itens) {
            arr.put(JSONObject().apply {
                put("id", item.id)
                put("motor", item.motor)
                put("tentativa", item.tentativa)
                put("rotulo", item.rotulo)
                put("arquivo", item.arquivo)
                put("sha256", item.sha256)
                if (item.aprovadoIa != null) put("aprovadoIa", item.aprovadoIa) else put("aprovadoIa", JSONObject.NULL)
                put("motivoIa", item.motivoIa ?: "")
                put("selecionado", item.selecionado)
                put("criadoEm", item.criadoEm)
            })
        }
        val destino = File(pasta, ARQUIVO_INDICE)
        val tmp = File(pasta, "$ARQUIVO_INDICE.tmp")
        tmp.writeText(arr.toString())
        if (!tmp.renameTo(destino)) {
            destino.writeText(arr.toString())
            tmp.delete()
        }
    }
}
