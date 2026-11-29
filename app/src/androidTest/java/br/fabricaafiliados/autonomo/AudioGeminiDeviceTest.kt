package br.fabricaafiliados.autonomo

import androidx.test.platform.app.InstrumentationRegistry
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFprobeKit
import com.arthenica.ffmpegkit.ReturnCode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Clipe sintético com tom conhecido: confirma a fonte do áudio, sem rede, TTS ou banco real. */
class AudioGeminiDeviceTest {
    @Test fun montagemPreservaAudioDoClipeGeminiSemNarrarNovamente() = runBlocking {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val pasta = File(c.cacheDir, "teste-audio-gemini-${System.nanoTime()}").apply { mkdirs() }
        try {
            val fonte = File(pasta, "fonte.mp4")
            val sessao = FFmpegKit.executeWithArguments(arrayOf("-nostdin", "-y", "-f", "lavfi", "-i",
                "color=c=blue:s=720x1280:r=30:d=5", "-f", "lavfi", "-i", "sine=frequency=440:duration=5",
                "-c:v", "h264_mediacodec", "-pix_fmt", "nv12", "-c:a", "aac", "-shortest", fonte.path))
            assertTrue(sessao.output, ReturnCode.isSuccess(sessao.returnCode))
            val saida = VideoRenderEngine(c).montarClipesFlow(listOf(fonte), "Este texto não deve ser narrado novamente.", pasta, manterAudio = true)
            val info = requireNotNull(FFprobeKit.getMediaInformation(saida.path).mediaInformation)
            assertTrue(info.streams.any { it.type == "audio" })
            assertTrue(info.duration.toDouble() >= 10.0)
            assertFalse(File(pasta, "fala-flow.wav").exists())
            assertFalse(File(pasta, "trilha-escolhida.txt").exists())
            val pcm = File(pasta, "saida.pcm")
            val extracao = FFmpegKit.executeWithArguments(arrayOf("-nostdin", "-y", "-i", saida.path,
                "-ss", "0.5", "-t", "1", "-vn", "-ar", "16000", "-ac", "1", "-f", "s16le", pcm.path))
            assertTrue(extracao.output, ReturnCode.isSuccess(extracao.returnCode))
            val bytes = ByteBuffer.wrap(pcm.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
            val amostras = List(bytes.remaining() / 2) { bytes.short.toDouble() }
            fun energia(frequencia: Double): Double {
                var re = 0.0; var im = 0.0
                amostras.forEachIndexed { i, v ->
                    val angulo = 2 * PI * frequencia * i / 16000
                    re += v * cos(angulo); im += v * sin(angulo)
                }
                return re * re + im * im
            }
            assertTrue("O tom original de 440 Hz deve permanecer", energia(440.0) > 100 * energia(700.0))
            println("AUDIO_GEMINI_OK audioOriginalPreservado semTts semTrilhaExtra")
        } finally { pasta.deleteRecursively() }
    }
}
