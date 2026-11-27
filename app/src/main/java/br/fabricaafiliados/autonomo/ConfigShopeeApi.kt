package br.fabricaafiliados.autonomo

import android.content.Context
import org.json.JSONObject

internal enum class ModoShopee { SEM_API, COM_API }
internal object ConfigShopeeApi {
    private fun prefs(c: Context) = c.getSharedPreferences("shopee_api", Context.MODE_PRIVATE)
    fun validadaEm(c: Context): Long? = prefs(c).getLong("validadaEm", 0).takeIf { it > 0 }
    fun modo(c: Context): ModoShopee = if (prefs(c).getString("modo", "SEM_API") == "COM_API" &&
        validadaEm(c) != null && !prefs(c).getString("alias", null).isNullOrBlank()) ModoShopee.COM_API else ModoShopee.SEM_API
    fun ativa(c: Context) = modo(c) == ModoShopee.COM_API
    fun appId(c: Context): String = runCatching { credenciais(c)?.getString("appId").orEmpty() }.getOrDefault("")
    private fun credenciais(c: Context): JSONObject? = prefs(c).getString("alias", null)?.let { JSONObject(Segredos(c).ler(it)) }
    fun testarESalvar(c: Context, appId: String, secret: String) {
        val id = appId.trim(); val senha = secret.trim()
        require(id.matches(Regex("[0-9]{1,30}")) && senha.isNotBlank()) { "Informe AppID numérico e Secret." }
        ClienteShopeeApi(id, senha).ofertas(limit = 1, fresco = true)
        synchronized(this) {
            val p = prefs(c); val segredos = Segredos(c)
            val anterior = p.getString("alias", "").orEmpty()
            val alias = segredos.salvar(JSONObject().put("appId", id).put("secret", senha).toString())
            if (!p.edit().putString("alias", alias).putLong("validadaEm", System.currentTimeMillis()).commit()) {
                segredos.remover(alias); error("Não foi possível salvar a conexão Shopee.")
            }
            clienteCache = null
            segredos.remover(anterior)
        }
    }
    @Synchronized fun definirModo(c: Context, modo: ModoShopee) {
        if (modo == ModoShopee.COM_API) require(validadaEm(c) != null && credenciais(c) != null) { "Teste e salve credenciais válidas antes de ativar Com API." }
        check(prefs(c).edit().putString("modo", modo.name).commit())
        clienteCache = null
        SincronizadorShopee.aplicarPeriodico(c)
        if (modo == ModoShopee.SEM_API) androidx.work.WorkManager.getInstance(c).cancelAllWorkByTag("garimpo-shopee-api")
    }
    private var clienteCache: Pair<String, ClienteShopeeApi>? = null
    @Synchronized fun cliente(c: Context): CatalogoShopee? {
        if (!ativa(c)) return null
        val alias = prefs(c).getString("alias", null) ?: return null
        clienteCache?.takeIf { it.first == alias }?.let { return it.second }
        return try {
            val dados = requireNotNull(credenciais(c))
            ClienteShopeeApi(dados.getString("appId"), dados.getString("secret")).also { clienteCache = alias to it }
        } catch (_: Exception) { throw ErroShopeeApi(false, "Credenciais Shopee indisponíveis. Teste novamente a conexão.") }
    }
    fun clienteParaTeste(c: Context): CatalogoShopee? = credenciais(c)?.let {
        ClienteShopeeApi(it.getString("appId"), it.getString("secret"))
    }
    fun revalidar(c: Context) { check(prefs(c).edit().putLong("validadaEm", System.currentTimeMillis()).commit()) }
    /** Piso em fração: 0.01 significa 1%. Zero ainda exige comissão positiva. */
    fun piso(c: Context): Double = prefs(c).getString("piso", "0")?.toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..1.0 } ?: 0.0
    fun definirPiso(c: Context, fracao: Double) {
        require(fracao.isFinite() && fracao in 0.0..1.0)
        check(prefs(c).edit().putString("piso", fracao.toString()).commit())
    }
}
