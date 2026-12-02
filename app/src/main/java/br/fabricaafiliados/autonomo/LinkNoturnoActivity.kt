package br.fabricaafiliados.autonomo

import android.app.Activity
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout
import java.util.UUID

/** A leitura acontece com a Activity em foco, conforme a regra de clipboard do Android. */
internal object LeituraLinkNoturno {
    private var pedido: Pair<String, CompletableDeferred<String>>? = null
    fun vigente(chave: String?) = chave != null && pedido?.first == chave
    fun responder(chave: String?, texto: String) { if (vigente(chave)) pedido?.second?.complete(texto) }
    suspend fun ler(svc: ShopeeAutoPosterService): String {
        check(pedido == null)
        val atual = UUID.randomUUID().toString() to CompletableDeferred<String>()
        pedido = atual
        try {
            // MULTIPLE_TASK + taskAffinity="" garante que ler o clipboard nunca traga a
            // PainelActivity para frente nem tire o usuário do app da Shopee.
            svc.startActivity(Intent(svc, LinkNoturnoActivity::class.java).putExtra("chave", atual.first)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
            return withTimeout(8_000) { atual.second.await() }
        } finally { if (pedido === atual) pedido = null }
    }
}

class LinkNoturnoActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!LeituraLinkNoturno.vigente(intent.getStringExtra("chave"))) {
            encerrarSemAnimacao()
            return
        }
    }
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        val chave = intent.getStringExtra("chave")
        if (LeituraLinkNoturno.vigente(chave)) {
            val texto = getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.coerceToText(this)?.toString().orEmpty()
            LeituraLinkNoturno.responder(chave, texto)
        }
        encerrarSemAnimacao()
    }
    private fun encerrarSemAnimacao() {
        finishAndRemoveTask()
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}
