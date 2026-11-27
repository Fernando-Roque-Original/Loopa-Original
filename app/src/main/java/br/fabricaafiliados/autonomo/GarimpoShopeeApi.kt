package br.fabricaafiliados.autonomo

import android.content.Context
import androidx.work.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.json.JSONArray

internal class EstadoFeedShopee(private val c: Context) {
    private val p = c.getSharedPreferences("cursor_shopee_api", Context.MODE_PRIVATE)
    fun cursor() = CursorFeed(p.getString("id", "").orEmpty(), p.getString("data", "").orEmpty(), p.getInt("offset", 0))
    fun salvar(cursor: CursorFeed) {
        check(p.edit().putString("id", cursor.datafeedId).putString("data", cursor.data).putInt("offset", cursor.offset).commit())
    }
    fun feeds(api: CatalogoShopee, agora: Long): List<FeedShopee> {
        val salvo = p.getString("feeds", null)
        if (salvo != null && agora - p.getLong("feedsEm", 0) in 0 until 24 * 60 * 60_000L)
            return ShopeeGraphql.feeds(JSONObject(salvo))
        val feeds = api.feeds()
        val json = JSONObject().put("listItemFeeds", JSONObject().put("feeds", JSONArray(feeds.map {
            JSONObject().put("datafeedId", it.id).put("datafeedName", it.nome).put("date", it.data)
                .put("feedMode", it.modo).put("totalCount", it.total)
        })))
        check(p.edit().putString("feeds", json.toString()).putLong("feedsEm", agora).commit())
        return feeds
    }
}
internal object GarimpoShopeeApi {
    fun enfileirar(c: Context, slot: Long) {
        val req = OneTimeWorkRequestBuilder<GarimpoShopeeApiWorker>()
            .setInputData(Data.Builder().putLong("slot", slot).build())
            .addTag("garimpo-shopee-api")
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(c).enqueueUniqueWork("garimpo-shopee-api-$slot", ExistingWorkPolicy.KEEP, req)
    }
}
class GarimpoShopeeApiWorker(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result = try {
        kotlinx.coroutines.withTimeout(6 * 60_000L) { executar() }
    } catch (_: kotlinx.coroutines.TimeoutCancellationException) {
        withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
            ModoNoturno.concluir(applicationContext, inputData.getLong("slot", 0), "ERRO", "Catálogo excedeu seis minutos; nenhum novo produto iniciado.")
        }
        Result.success()
    } catch (e: CancellationException) {
        withContext(kotlinx.coroutines.NonCancellable + Dispatchers.IO) {
            ModoNoturno.concluir(applicationContext, inputData.getLong("slot", 0), "INTERROMPIDO", "Garimpo API interrompido antes da produção.")
        }
        throw e
    }

    private suspend fun executar(): Result = withContext(Dispatchers.IO) {
        val c = applicationContext; val slot = inputData.getLong("slot", 0)
        val db = FabricaDb.obter(c); val dao = db.dao()
        if (dao.cicloNoturno(slot)?.resultado != "BUSCANDO") return@withContext Result.success()
        try {
            fun verificar() {
                check(!isStopped && ConfigShopeeApi.ativa(c) && ModoNoturno.config(c).ativo) { "Modo API/noturno desligado durante o garimpo." }
            }
            verificar()
            val fuso = ModoNoturno.fuso(c)
            check(AgendaNoturna.vigente(slot, System.currentTimeMillis(), fuso, ModoNoturno.config(c))) { "Janela noturna encerrada." }
            val api = requireNotNull(ConfigShopeeApi.cliente(c))
            val estado = EstadoFeedShopee(c)
            val feeds = try { estado.feeds(api, System.currentTimeMillis()) } catch (e: ErroShopeeApi) {
                if (!e.transitorio) throw e
                FabricaLog.w("GarimpoApi", "Feeds indisponíveis; consultando ofertas.")
                emptyList()
            }
            val convertido = dao.conversoes((System.currentTimeMillis()/1000) - 30*86400, System.currentTimeMillis()/1000)
                .filter { it.itemCommission > 0 && RoiShopee.aceita(it.conversionStatus) }.map { it.itemId }.toSet()
            val historico = dao.todosProdutos()
            val categorias = historico.filter { LinkShopee.identidade(it)?.second in convertido }.flatMap {
                runCatching { ShopeeGraphql.strings(JSONArray(it.categoriasJson ?: "[]")) }.getOrDefault(emptyList())
            }.toSet()
            val encontrado = GarimpoCatalogo.buscar(api, feeds, estado.cursor(), historico.mapNotNull { LinkShopee.identidade(it)?.second }.toSet(),
                System.currentTimeMillis(), ConfigShopeeApi.piso(c), categorias,
                verificar = { verificar(); check(AgendaNoturna.vigente(slot, System.currentTimeMillis(), fuso, ModoNoturno.config(c))) },
                persistir = estado::salvar, complementar = { p -> runCatching { ExtratorShopee.extrair(p) }.getOrDefault(p) },
                avisar = { FabricaLog.w("GarimpoApi", it) })
            verificar()
            if (encontrado == null) ModoNoturno.concluir(c, slot, "SEM_PRODUTO", "Catálogo consultado; nenhum anúncio novo com qualidade suficiente.")
            else {
                val item = db.receberNoturno(slot, encontrado.produto, ModoNoturno.config(c).metodo, encontrado.evidencia, System.currentTimeMillis())
                if (item == null) ModoNoturno.concluir(c, slot, "SEM_PRODUTO", "Produto já recebido.")
                else {
                    ModoNoturno.status(c, "Catálogo oficial: produto selecionado para produção e conferência humana.")
                    FilaLocal.avancar(c)
                }
            }
            Result.success()
        } catch (e: CancellationException) { throw e
        } catch (e: Exception) {
            ModoNoturno.concluir(c, slot, "ERRO", e.message ?: "Falha no catálogo oficial.")
            Result.success()
        }
    }
}
