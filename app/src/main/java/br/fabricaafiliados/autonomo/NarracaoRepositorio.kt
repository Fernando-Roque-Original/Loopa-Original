package br.fabricaafiliados.autonomo

import android.content.Context
import android.util.AtomicFile
import org.json.JSONObject
import java.io.File

/** Metadados locais, vinculados ao texto exato: nunca reutiliza climas de outro roteiro. */
internal object NarracaoRepositorio {
    private val trava = Any()
    private fun arquivo(c: Context, id: Long): File {
        require(id > 0)
        return File(c.filesDir, "narracao/$id.json")
    }
    fun carregar(c: Context, id: Long, roteiro: String): List<CenaNarracao> = synchronized(trava) {
        val f = arquivo(c, id)
        if (f.isFile) {
            val o = JSONObject(f.readText())
            if (o.getString("roteiro") == roteiro) {
                return@synchronized PlanoNarracao.resolver(roteiro, PlanoNarracao.deJson(o.optJSONArray("cenas")))
            }
        }
        PlanoNarracao.resolver(roteiro)
    }
    fun salvar(c: Context, id: Long, roteiro: String, cenas: List<CenaNarracao>) = synchronized(trava) {
        val resolvidas = PlanoNarracao.resolver(roteiro, cenas)
        val f = arquivo(c, id).apply { parentFile!!.mkdirs() }
        val a = AtomicFile(f)
        val stream = a.startWrite()
        try {
            stream.write(JSONObject().put("roteiro", roteiro).put("cenas", PlanoNarracao.json(resolvidas))
                .toString().toByteArray(Charsets.UTF_8))
            a.finishWrite(stream)
        } catch (e: Exception) { a.failWrite(stream); throw e }
    }
    fun limpar(c: Context, id: Long) = synchronized(trava) { AtomicFile(arquivo(c, id)).delete() }
}
