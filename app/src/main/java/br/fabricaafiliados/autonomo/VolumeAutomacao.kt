package br.fabricaafiliados.autonomo

import android.content.Context
import android.media.AudioManager

/** Preferência explícita do operador: toda automação começa com mídia no zero. */
internal object VolumeAutomacao {
    fun zerar(c: Context) {
        val audio = c.getSystemService(AudioManager::class.java)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
        check(audio.getStreamVolume(AudioManager.STREAM_MUSIC) == 0) {
            "O Android não permitiu zerar o volume de mídia. A automação não foi iniciada."
        }
        FabricaLog.i("VolumeAutomacao", "Volume de mídia confirmado no zero antes da automação.")
    }
}
