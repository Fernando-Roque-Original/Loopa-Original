package br.fabricaafiliados.autonomo

import android.app.Activity
import android.content.Intent
import android.os.Bundle

class ShopeeShareReceiverActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        FabricaLog.i("ShopeeShare", "=== RECEBENDO SHARE SHOPEE === PID=${android.os.Process.myPid()}")
        val textoBruto = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty()
        FabricaLog.i("ShopeeShare", "Texto recebido: ${textoBruto.take(200)}")
        val origem = if (intent.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            LinkShopee.doTexto(textoBruto)
        } else null
        if (origem == null) {
            FabricaLog.w("ShopeeShare", "Origem Shopee nula ou inválida, encerrando receiver.")
            finish()
            return
        }
        val tituloCompartilhado = (textoBruto.replace(Regex("""https?://\S+"""), "")
            .replace(Regex("""[#*]+"""), "")
            .trim()
            .trim(':', '-', '!', '|', '·')
            .takeIf { it.length >= 3 && it.length <= 350 }) ?: origem.toString()

        FabricaLog.i("ShopeeShare", "Salvando na share_queue: url=$origem titulo=${tituloCompartilhado.take(80)}")
        val prefs = getSharedPreferences("share_queue", MODE_PRIVATE)
        prefs.edit()
            .putString("pending_url", origem.toString())
            .putString("pending_title", tituloCompartilhado)
            .commit()

        val silencioso = intent.getBooleanExtra("silencioso_teste", false)
        if (!silencioso) {
            val painelIntent = Intent(this, PainelActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            startActivity(painelIntent)
        }
        finish()
    }
}