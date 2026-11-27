package br.fabricaafiliados.autonomo

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** HTTP sem logs do payload autenticado, credenciais ou respostas da conta. */
internal class ClienteShopeeApi(
    private val appId: String, private val secret: String,
    private val http: OkHttpClient = HTTP,
    private val relogio: () -> Long = System::currentTimeMillis,
) : CatalogoShopee {
    private data class EntradaCache(val json: String, val expira: Long)
    private val cache = linkedMapOf<String, EntradaCache>()
    @Synchronized private fun consultar(query: String, ttl: Long = 0): JSONObject {
        val agora = relogio()
        if (ttl > 0) cache[query]?.takeIf { it.expira > agora }?.let { return JSONObject(it.json) }
        val payload = ShopeeGraphql.payload(query)
        val json = synchronized(LIMITE) {
            val espera = (proximaChamada - System.nanoTime()) / 1_000_000L
            if (espera > 0) Thread.sleep(espera.coerceAtMost(1500))
            val timestamp = relogio() / 1000L
            val request = Request.Builder().url(ShopeeGraphql.ENDPOINT)
                .header("Authorization", ShopeeGraphql.autorizacao(appId, timestamp, payload, secret))
                .post(payload.toRequestBody("application/json".toMediaType())).build()
            try {
                http.newCall(request).execute().use { r ->
                    if (!r.isSuccessful) throw ErroShopeeApi(r.code == 429 || r.code >= 500,
                        if (r.code in setOf(401, 403)) "Credenciais ou permissão da API Shopee recusadas." else "API Shopee HTTP ${r.code}.")
                    ShopeeGraphql.dados(requireNotNull(r.body).lerAte(8 * 1024 * 1024).decodeToString())
                }
            } catch (_: IOException) { throw ErroShopeeApi(true, "Rede ou timeout na API Shopee.")
            } finally { proximaChamada = System.nanoTime() + 600_000_000L }
        }
        if (ttl > 0) {
            if (cache.size >= 48) cache.remove(cache.keys.first())
            cache[query] = EntradaCache(json.toString(), agora + ttl)
        }
        return json
    }
    override fun ofertas(itemId: String?, shopId: String?, keyword: String?, page: Int, limit: Int, fresco: Boolean) =
        ShopeeGraphql.ofertas(consultar(ShopeeGraphql.queryOfertas(itemId, shopId, keyword, page, limit), if (fresco) 0 else 60_000))
    override fun feeds(modo: String) = ShopeeGraphql.feeds(consultar(ShopeeGraphql.queryFeeds(modo), 24 * 60 * 60_000L))
    override fun dadosFeed(id: String, offset: Int, limit: Int) = ShopeeGraphql.paginaFeed(consultar(ShopeeGraphql.queryDadosFeed(id, offset, limit)))
    override fun lojas(keyword: String?, page: Int) = ShopeeGraphql.lojas(consultar(ShopeeGraphql.queryLojas(keyword, page), 60_000))
    override fun conversoes(inicio: Long, fim: Long, scrollId: String?) = ShopeeGraphql.conversoes(consultar(ShopeeGraphql.queryConversoes(inicio, fim, scrollId)), relogio())
    override fun linkCurto(origem: String, subIds: List<String>) = ShopeeGraphql.link(consultar(ShopeeGraphql.mutationLink(origem, subIds)))
    companion object {
        private val HTTP = OkHttpClient.Builder().followRedirects(false).connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS).callTimeout(25, TimeUnit.SECONDS).build()
        private val LIMITE = Any()
        private var proximaChamada = 0L
    }
}
