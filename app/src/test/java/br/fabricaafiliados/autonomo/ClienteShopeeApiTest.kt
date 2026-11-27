package br.fabricaafiliados.autonomo

import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class ClienteShopeeApiTest {
    @Test fun enviaPayloadAssinadoExatoCacheiaLeituraEPulaCacheNaGuarda() {
        val id = (100 + 7).toString(); val secret = UUID.randomUUID().toString()
        var chamadas = 0
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            chamadas++
            val request = chain.request()
            val buffer = Buffer(); request.body!!.writeTo(buffer)
            val corpo = buffer.readUtf8()
            assertEquals(ShopeeGraphql.autorizacao(id,123,corpo,secret),request.header("Authorization"))
            assertEquals("application/json; charset=utf-8",request.body!!.contentType().toString())
            Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body("""{"data":{"productOfferV2":{"nodes":[]}}}""".toResponseBody()).build()
        }.build()
        val api = ClienteShopeeApi(id,secret,http,{123_000})
        assertTrue(api.ofertas(limit=1).isEmpty())
        api.ofertas(limit=1); assertEquals(1,chamadas)
        api.ofertas(limit=1,fresco=true); assertEquals(2,chamadas)
    }
    @Test fun erroHttpNuncaViraOfertaVaziaENaoExpoeCorpoDaConta() {
        val http = OkHttpClient.Builder().addInterceptor { chain ->
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(429).message("Rate limit")
                .body("DADOS_PRIVADOS".toResponseBody()).build()
        }.build()
        val erro = assertThrows(ErroShopeeApi::class.java) {
            ClienteShopeeApi((100+8).toString(),UUID.randomUUID().toString(),http,{1000}).ofertas(limit=1)
        }
        assertTrue(erro.transitorio); assertFalse(erro.message!!.contains("DADOS_PRIVADOS"))
    }
}
