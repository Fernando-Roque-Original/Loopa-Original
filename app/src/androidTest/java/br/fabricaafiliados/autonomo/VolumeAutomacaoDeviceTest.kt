package br.fabricaafiliados.autonomo

import android.app.UiAutomation
import android.content.ComponentName
import android.media.AudioManager
import android.os.ParcelFileDescriptor
import android.provider.Settings
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

/** Macro de um DELAY nas Configurações: nenhuma alteração de configuração ou publicação. */
class VolumeAutomacaoDeviceTest {
    @Test fun macroDeOutroAplicativoComecaComMidiaNoZero() = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation(); val c = inst.targetContext
        val audio = c.getSystemService(AudioManager::class.java)
        val ui = inst.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val existentes = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty().split(":").filter { it.isNotBlank() && it != "null" }
        val componente = requireNotNull(existentes.firstOrNull { ComponentName.unflattenFromString(it)?.className == ShopeeAutoPosterService::class.java.name })
        for (valor in listOf(existentes.filter { it != componente }, existentes)) {
            val lista = valor.joinToString(":")
            check(lista.all { it.isLetterOrDigit() || it in ".:/_" })
            val cmd = if (lista.isEmpty()) "settings delete secure enabled_accessibility_services" else "settings put secure enabled_accessibility_services $lista"
            ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(cmd)).use { it.readBytes() }
        }
        withContext(Dispatchers.Main) {
            val svc = withTimeout(15_000) {
                while (ShopeeAutoPosterService.instancia == null || ShopeeAutoPosterService.instancia?.estaOcupado() == true) delay(200)
                requireNotNull(ShopeeAutoPosterService.instancia)
            }
            try {
                audio.setStreamVolume(AudioManager.STREAM_MUSIC, 2, 0)
                assertTrue(audio.getStreamVolume(AudioManager.STREAM_MUSIC) > 0)
                MacroEngine(svc).reproduzir(Macro(nome = "Volume em qualquer macro", pacote = "com.android.settings"),
                    listOf(PassoMacro(tipo = TipoPasso.DELAY.name, duracaoMs = 10, esperaMs = 0)))
                assertEquals(0, audio.getStreamVolume(AudioManager.STREAM_MUSIC))
                VolumeAutomacao.zerar(c)
                assertEquals(0, audio.getStreamVolume(AudioManager.STREAM_MUSIC))
                println("VOLUME_MACRO_OK pacote=com.android.settings volume=0")
            } finally { VolumeAutomacao.zerar(c) }
        }
    }
}
