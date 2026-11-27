package br.fabricaafiliados.autonomo

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

internal data class OfertaExterna(
    val shop: String,
    val item: String,
    val title: String,
) {
    val url: String get() = "https://shopee.com.br/product/$shop/$item"

    companion object {
        private val numericId = Regex("""^\d{3,20}$""")

        fun parse(shop: String, item: String, title: String): OfertaExterna {
            val s = shop.trim()
            val i = item.trim()
            val t = title.trim().take(240)
            require(numericId.matches(s) && numericId.matches(i)) {
                "shop e item devem ser identificadores numéricos válidos da Shopee."
            }
            require(t.length >= 3) { "title deve ter pelo menos 3 caracteres." }
            return OfertaExterna(s, i, t)
        }
    }
}

/**
 * Ponte opcional para alimentar a fila do app a partir de qualquer lista local no PC via USB/ADB
 * (`tools/offer_feeder/enviar_ofertas_adb.py`).
 *
 * Protegida por `android.permission.DUMP`: só aceita comandos enviados via shell ADB local.
 * O app continua 100% funcional de forma autônoma sem nenhum script externo.
 */
class ExternalOfferReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_ENFILEIRAR) return
        val pending = goAsync()
        val appCtx = context.applicationContext
        val shop = intent.getStringExtra("shop").orEmpty()
        val item = intent.getStringExtra("item").orEmpty()
        val title = intent.getStringExtra("title").orEmpty()
        val autoStart = intent.getBooleanExtra("auto_start", false)

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val oferta = OfertaExterna.parse(shop, item, title)
                val db = FabricaDb.obter(appCtx)
                val existente = db.dao().produtoPeloPar(oferta.shop, oferta.item)
                if (existente != null) {
                    val postExistente = db.dao().postagemDoProduto(existente.id)
                    if (postExistente != null && postExistente.estado !in setOf(Estado.CANCELADO.name, Estado.DESCARTADO.name)) {
                        FabricaLog.i("ExternalOffer", "Oferta ${oferta.shop}/${oferta.item} já está na fila (#${postExistente.id}, ${postExistente.estado}).")
                        return@launch
                    }
                }
                val row = db.receber(oferta.url, titulo = oferta.title, aguardarInicio = !autoStart)
                FabricaLog.i("ExternalOffer", "Oferta externa enfileirada: #${row.id} (${oferta.title.take(60)}) estado=${row.estado}")
                if (autoStart) {
                    FilaLocal.avancar(appCtx)
                }
            } catch (e: Exception) {
                FabricaLog.w("ExternalOffer", "Falha ao enfileirar oferta externa: ${e.message}")
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_ENFILEIRAR = "br.fabricaafiliados.autonomo.OFERTA_EXTERNA_ENFILEIRAR"
    }
}
