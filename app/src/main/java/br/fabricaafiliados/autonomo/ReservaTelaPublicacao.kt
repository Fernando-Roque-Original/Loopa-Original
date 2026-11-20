package br.fabricaafiliados.autonomo

import android.content.Context
import android.os.PowerManager

/** A reserva acompanha a publicação da preparação ao finally da macro, inclusive nas falhas. */
internal class ReservaTelaPublicacao(c: Context) {
    // A macro opera a Activity da Shopee: KEEP_SCREEN_ON só na nossa janela
    // deixaria de valer ao trocar de app. A energia acompanha o dono da execução.
    @Suppress("DEPRECATION")
    private val energia = c.getSystemService(PowerManager::class.java).newWakeLock(
        PowerManager.SCREEN_BRIGHT_WAKE_LOCK, "${c.packageName}:publicacao")

    val mantendoTelaLigada: Boolean get() = energia.isHeld

    fun manterTelaLigada() {
        if (!energia.isHeld) energia.acquire(15 * 60_000L)
    }

    fun liberar() {
        if (energia.isHeld) energia.release()
    }
}
