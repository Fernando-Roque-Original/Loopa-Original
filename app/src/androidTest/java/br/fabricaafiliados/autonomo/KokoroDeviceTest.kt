package br.fabricaafiliados.autonomo

import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

@RunWith(AndroidJUnit4::class)
class KokoroDeviceTest {
    @Test fun doraEAlexGeramWav24kNaMesmaSessaoLocal() = runBlocking {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val pasta = File(c.filesDir, "homologacao-kokoro").apply { mkdirs() }
        val texto = "Quer conhecer este suporte? Veja os detalhes no anúncio."
        val hashes = mutableListOf<String>()
        Narrador.comSessao(c, EscolhaVoz(VozNarracao.DUPLA, 1f)) { narrador ->
            for ((i, voz) in listOf(VozNarracao.DORA, VozNarracao.ALEX).withIndex()) {
                val f = File(pasta, "${voz.codigo}.wav")
                val inicio = System.currentTimeMillis()
                narrador.narrar(texto, f, EscolhaVoz(voz, 1f).paraCena(i, ClimaCena.CURIOSO))
                val bytes = f.readBytes()
                assertEquals("RIFF", bytes.copyOfRange(0, 4).toString(Charsets.US_ASCII))
                assertEquals("WAVE", bytes.copyOfRange(8, 12).toString(Charsets.US_ASCII))
                val extractor = MediaExtractor()
                try {
                    extractor.setDataSource(f.path)
                    val formato = extractor.getTrackFormat(0)
                    assertEquals(24000, formato.getInteger(MediaFormat.KEY_SAMPLE_RATE))
                    assertTrue(formato.getLong(MediaFormat.KEY_DURATION) > 1_000_000)
                } finally { extractor.release() }
                val pcm = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                val pico = (44 until bytes.size - 1 step 2).maxOf { kotlin.math.abs(pcm.getShort(it).toInt()) }
                assertTrue("WAV precisa ter fala, não silêncio", pico > 500)
                hashes += MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
                println("KOKORO_REAL_OK voz=${voz.codigo} bytes=${bytes.size} pico=$pico tempoMs=${System.currentTimeMillis()-inicio}")
            }
        }
        assertNotEquals("As duas vozes devem produzir áudio diferente", hashes[0], hashes[1])
        File(pasta, "resultado.txt").writeText("Dora pf_dora 42 + Alex pm_alex 43: WAV 24000 Hz local; sessão única encerrada.\n${hashes.joinToString("\n")}\n")
    }
}
