package br.fabricaafiliados.autonomo

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.Gravity
import android.view.WindowManager
import android.widget.TextView
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID

internal object RegraDespertarAgenda {
    enum class Acao { PRONTA, DESPERTAR, DESBLOQUEIO_MANUAL }

    fun decidir(interativa: Boolean, bloqueada: Boolean, segura: Boolean): Acao = when {
        interativa && !bloqueada -> Acao.PRONTA
        segura -> Acao.DESBLOQUEIO_MANUAL
        else -> Acao.DESPERTAR
    }
}

/** A Activity só prepara a tela. Não recebe postagem nem autorização para publicar. */
internal object DespertarAgenda {
    data class Resultado(val pronta: Boolean, val motivo: String)
    private data class Pedido(val chave: String, val resposta: CompletableDeferred<Resultado>)
    private var pedido: Pedido? = null

    internal fun vigente(chave: String?) = chave != null && pedido?.chave == chave

    internal fun responder(chave: String?, pronta: Boolean, motivo: String) {
        if (vigente(chave)) pedido?.resposta?.complete(Resultado(pronta, motivo))
    }

    suspend fun preparar(svc: ShopeeAutoPosterService): Resultado = withContext(Dispatchers.Main.immediate) {
        val energia = svc.getSystemService(PowerManager::class.java)
        val bloqueio = svc.getSystemService(KeyguardManager::class.java)
        when (RegraDespertarAgenda.decidir(energia.isInteractive, bloqueio.isKeyguardLocked, bloqueio.isDeviceSecure)) {
            RegraDespertarAgenda.Acao.PRONTA -> return@withContext Resultado(true, "Tela já disponível.")
            RegraDespertarAgenda.Acao.DESBLOQUEIO_MANUAL -> return@withContext Resultado(false,
                "Desbloqueie o Android: há PIN, padrão ou senha configurado.")
            RegraDespertarAgenda.Acao.DESPERTAR -> Unit
        }
        check(pedido == null) { "Já existe uma preparação de tela em andamento." }
        val atual = Pedido(UUID.randomUUID().toString(), CompletableDeferred())
        pedido = atual
        try {
            svc.startActivity(Intent(svc, DespertarAgendaActivity::class.java)
                .putExtra("solicitacao", atual.chave)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
            val resposta = withTimeoutOrNull(6_000L) { atual.resposta.await() }
                ?: Resultado(false, "O Android não liberou a tela a tempo. Abra a Fábrica e confira as permissões.")
            if (resposta.pronta && !svc.telaLivre()) Resultado(false, "A tela voltou a bloquear antes de iniciar a macro.")
            else resposta
        } finally {
            if (pedido === atual) pedido = null
        }
    }
}

class DespertarAgendaActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private var chave: String? = null
    private var terminou = false
    private val verificar = object : Runnable {
        override fun run() {
            if (!DespertarAgenda.vigente(chave)) { finish(); return }
            val energia = getSystemService(PowerManager::class.java)
            val bloqueio = getSystemService(KeyguardManager::class.java)
            if (energia.isInteractive && !bloqueio.isKeyguardLocked) concluir(true, "Tela ligada e sem bloqueio confirmada.")
            else main.postDelayed(this, 100L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        chave = intent.getStringExtra("solicitacao")
        if (!DespertarAgenda.vigente(chave)) { finish(); return }
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(TextView(this).apply {
            text = "Preparando publicação agendada…"
            gravity = Gravity.CENTER
            setTextColor(0xFFF8FAFC.toInt())
            setBackgroundColor(0xFF0E1117.toInt())
            textSize = 20f
        })
    }

    override fun onResume() {
        super.onResume()
        if (!DespertarAgenda.vigente(chave)) { finish(); return }
        val bloqueio = getSystemService(KeyguardManager::class.java)
        if (bloqueio.isKeyguardLocked) {
            if (bloqueio.isDeviceSecure) {
                concluir(false, "O Android passou a exigir desbloqueio manual.")
                return
            }
            bloqueio.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() { main.post(verificar) }
                override fun onDismissCancelled() { concluir(false, "A liberação da tela foi cancelada.") }
                override fun onDismissError() { concluir(false, "O Android não permitiu remover a tela de bloqueio.") }
            })
        }
        main.post(verificar)
    }

    private fun concluir(pronta: Boolean, motivo: String) {
        if (terminou) return
        terminou = true
        FabricaLog.i("DespertarAgenda", motivo)
        DespertarAgenda.responder(chave, pronta, motivo)
        finish()
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        if (!terminou && !isChangingConfigurations) {
            DespertarAgenda.responder(chave, false, "A preparação da tela foi interrompida.")
        }
        super.onDestroy()
    }
}
