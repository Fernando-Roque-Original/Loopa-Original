package br.fabricaafiliados.autonomo

import android.content.Context
import androidx.work.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.util.concurrent.TimeUnit

internal object SincronizadorShopee {
    suspend fun sincronizar(c: Context, dias: Int = 30, banco: FabricaDb = FabricaDb.obter(c)): Int = withContext(Dispatchers.IO) {
        require(dias in 1..90)
        val api = requireNotNull(ConfigShopeeApi.cliente(c)) { "Ative Com API antes de sincronizar." }
        val fim = System.currentTimeMillis() / 1000L
        val inicio = fim - dias * 86400L
        var cursor: String? = null; var quantidade = 0
        val vistos = mutableSetOf<String>()
        // Intervalos de até uma semana evitam limites de janela do relatório.
        var janela = inicio
        while (janela < fim) {
            val ate = minOf(janela + 7 * 86400L, fim)
            cursor = null; vistos.clear()
            var paginas = 0
            do {
                check(ConfigShopeeApi.ativa(c)) { "Modo Com API desligado." }
                val pagina = api.conversoes(janela, ate, cursor)
                check(ConfigShopeeApi.ativa(c)) { "Sincronização cancelada ao desligar a API." }
                banco.dao().salvarConversoes(pagina.itens)
                quantidade += pagina.itens.size
                if (!pagina.temMais) break
                val proximo = requireNotNull(pagina.scrollId) { "Relatório informou outra página sem cursor." }
                check(vistos.add(proximo)) { "Relatório repetiu o cursor; sincronização interrompida." }
                cursor = proximo
                check(++paginas < 200) { "Relatório excedeu o limite desta sincronização; execute novamente." }
            } while (true)
            janela = ate + 1
        }
        check(c.getSharedPreferences("shopee_roi", Context.MODE_PRIVATE).edit().putLong("sincronizadoEm", System.currentTimeMillis()).commit())
        quantidade
    }
    fun periodico(c: Context) = c.getSharedPreferences("shopee_roi", Context.MODE_PRIVATE).getBoolean("periodico", false)
    fun definirPeriodico(c: Context, ativo: Boolean) {
        check(c.getSharedPreferences("shopee_roi", Context.MODE_PRIVATE).edit().putBoolean("periodico", ativo).commit())
        aplicarPeriodico(c)
    }
    fun aplicarPeriodico(c: Context) {
        val wm = WorkManager.getInstance(c)
        if (!periodico(c) || !ConfigShopeeApi.ativa(c)) { wm.cancelUniqueWork("roi-shopee-api"); return }
        val req = PeriodicWorkRequestBuilder<ConversoesShopeeWorker>(12, TimeUnit.HOURS)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).setRequiresBatteryNotLow(true).build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.MINUTES).build()
        wm.enqueueUniquePeriodicWork("roi-shopee-api", ExistingPeriodicWorkPolicy.KEEP, req)
    }
    suspend fun resumo(c: Context, dias: Int, banco: FabricaDb = FabricaDb.obter(c)): ResumoRoiShopee = withContext(Dispatchers.IO) {
        val fim = System.currentTimeMillis()/1000L + 1
        val conversoes = banco.dao().conversoes(fim - dias * 86400L, fim)
        val produtos = banco.dao().todosProdutos().associateBy { it.id }
        val postagens = banco.dao().todasPostagens().filter { it.estado == Estado.PUBLICADO.name && it.publicadaEm != null }.mapNotNull {
            val p = produtos[it.produtoId] ?: return@mapNotNull null
            val itemId = LinkShopee.identidade(p)?.second ?: return@mapNotNull null
            val motor = c.getSharedPreferences("shopee_roi_motores", Context.MODE_PRIVATE).getString(it.id.toString(), null)
                ?: FlowRepositorio.carregar(c, it.id)?.motor ?: it.metodoGeracao ?: "não registrado"
            val categorias = runCatching { ShopeeGraphql.strings(JSONArray(p.categoriasJson ?: "[]")) }.getOrDefault(emptyList())
            AtribuicaoShopee(it.id, itemId, requireNotNull(it.publicadaEm), motor, categorias)
        }
        RoiShopee.resumir(conversoes, postagens)
    }
}
class ConversoesShopeeWorker(c: Context, p: WorkerParameters) : CoroutineWorker(c, p) {
    override suspend fun doWork(): Result {
        if (!ConfigShopeeApi.ativa(applicationContext) || !SincronizadorShopee.periodico(applicationContext)) return Result.success()
        return try { SincronizadorShopee.sincronizar(applicationContext); Result.success()
        } catch (e: CancellationException) { throw e
        } catch (e: ErroShopeeApi) {
            FabricaLog.w("RoiShopee", "Relatório indisponível; dados anteriores preservados.")
            if (e.transitorio) Result.retry() else Result.failure()
        } catch (_: Exception) { Result.failure() }
    }
}
