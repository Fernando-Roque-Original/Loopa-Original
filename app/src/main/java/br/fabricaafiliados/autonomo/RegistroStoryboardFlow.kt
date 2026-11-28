package br.fabricaafiliados.autonomo

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A intenção precede o toque em Gerar; uma retomada só observa o pedido anterior. */
internal data class RegistroStoryboardFlow(val referenciasAntes: Set<String>, val envioArmadoEm: Long? = null, val resultado: String? = null) {
    fun armar(agora: Long): RegistroStoryboardFlow {
        check(envioArmadoEm == null && resultado == null) { "O Storyboard já foi solicitado. A geração não será repetida." }
        require(agora > 0)
        return copy(envioArmadoEm = agora)
    }
    fun concluir(descricao: String): RegistroStoryboardFlow {
        require(RecursosFlow.novo(descricao, referenciasAntes)) { "O Storyboard observado é a própria referência." }
        check(resultado == null || resultado == descricao) { "O resultado do Storyboard mudou de identidade." }
        return copy(resultado = descricao)
    }
}

internal object RegistroStoryboardStore {
    private fun arquivo(c: Context, projeto: String): AtomicFile {
        require(projeto.matches(Regex("[a-zA-Z0-9_-]{1,120}")))
        val id = Regex("^FAB([1-9][0-9]*)-").find(projeto)?.groupValues?.get(1) ?: error("Projeto Flow inválido.")
        return AtomicFile(File(c.filesDir, "flow/$id/storyboard-envio-$projeto.json"))
    }
    fun obter(c: Context, projeto: String): RegistroStoryboardFlow? {
        val f = arquivo(c, projeto)
        if (!f.baseFile.exists() && !File(f.baseFile.path + ".bak").exists() && !File(f.baseFile.path + ".new").exists()) return null
        return try { decodificar(f.openRead().bufferedReader().use { it.readText() }, projeto) }
        catch (e: Exception) { throw IllegalStateException("Registro do Storyboard inválido; não será enviada outra geração.", e) }
    }
    fun salvar(c: Context, projeto: String, registro: RegistroStoryboardFlow) {
        check(registro.envioArmadoEm != null || registro.resultado != null)
        val f = arquivo(c, projeto)
        val out = f.startWrite()
        try { out.write(codificar(registro, projeto).toByteArray(Charsets.UTF_8)); f.finishWrite(out) }
        catch (e: Exception) { f.failWrite(out); throw e }
    }
    internal fun codificar(r: RegistroStoryboardFlow, projeto: String): String = JSONObject()
        .put("schema", 1).put("projeto", projeto).put("referenciasAntes", JSONArray(r.referenciasAntes.sorted()))
        .put("envioArmadoEm", r.envioArmadoEm).put("resultado", r.resultado).toString()
    internal fun decodificar(texto: String, projeto: String): RegistroStoryboardFlow {
        val j = JSONObject(texto)
        require(j.getInt("schema") == 1 && j.getString("projeto") == projeto)
        val a = j.getJSONArray("referenciasAntes")
        val referencias = (0 until a.length()).map { a.getString(it) }.toSet()
        require(referencias.isNotEmpty() && referencias.all { RecursosFlow.interpretar(it) != null })
        val envio = if (j.has("envioArmadoEm") && !j.isNull("envioArmadoEm")) j.getLong("envioArmadoEm").also { require(it > 0) } else null
        val resultado = if (j.has("resultado") && !j.isNull("resultado")) j.getString("resultado") else null
        require(envio != null || resultado != null)
        if (resultado != null) require(RecursosFlow.novo(resultado, referencias))
        return RegistroStoryboardFlow(referencias, envio, resultado)
    }
}
