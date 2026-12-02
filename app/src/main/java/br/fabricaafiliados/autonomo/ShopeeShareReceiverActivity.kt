package br.fabricaafiliados.autonomo

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
            encerrarSemAnimacao()
            return
        }
        val tituloCompartilhado = (textoBruto.replace(Regex("""https?://\S+"""), "")
            .replace(Regex("""[#*]+"""), "")
            .trim()
            .trim(':', '-', '!', '|', '·')
            .takeIf { it.length >= 3 && it.length <= 350 }) ?: origem.toString()

        val silencioso = intent.getBooleanExtra("silencioso_teste", false)
        if (LinkShopee.ehLinkLoja(origem) && !silencioso) {
            FabricaLog.i("ShopeeShare", "Link de loja detectado; encaminhando para importação de loja: $origem")
            val painelIntent = Intent(this, PainelActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                putExtra("link_loja", origem.toString())
            }
            startActivity(painelIntent)
            encerrarSemAnimacao()
            return
        }

        FabricaLog.i("ShopeeShare", "Salvando na share_queue em segundo plano (sem sair da Shopee): url=$origem titulo=${tituloCompartilhado.take(80)}")
        // Fila FIFO: compartilhar outro anuncio antes de o painel consumir nao
        // pode mais sobrescrever o primeiro (era `pending_url`, campo unico).
        FilaCompartilhamento.enfileirar(this, origem.toString(), tituloCompartilhado)

        if (!silencioso) {
            val appCtx = applicationContext
            CoroutineScope(Dispatchers.IO).launch {
                val mensagem = runCatching {
                    PainelActivity.processarCompartilhamentosEmSegundoPlano(appCtx)
                    val emEspera = FabricaDb.obter(appCtx).dao().aguardandoInicio().size
                    if (emEspera > 0) "✓ Produto salvo na fila da Loopa ($emEspera em espera)"
                    else "✓ Produto enviado para a Loopa"
                }.getOrElse { e ->
                    FabricaLog.w("ShopeeShare", "Processamento imediato em background adiado: ${e.message}")
                    "✓ Produto na fila da Loopa"
                }
                withContext(Dispatchers.Main) {
                    Toast.makeText(appCtx, mensagem, Toast.LENGTH_SHORT).show()
                }
            }
        }
        encerrarSemAnimacao()
    }

    private fun encerrarSemAnimacao() {
        finishAndRemoveTask()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}