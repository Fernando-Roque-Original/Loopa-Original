package br.fabricaafiliados.autonomo

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class FechamentoVideoDeviceTest {
    @Test fun clipeUnicoFechaEmDezSegundosComTextoCentralEFadePreto() = runBlocking {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val pasta = File(c.cacheDir, "teste-fechamento-${System.nanoTime()}").apply { mkdirs() }
        val extrator = MediaMetadataRetriever()
        try {
            val fonte = File(pasta, "fonte.mp4")
            val sessao = FFmpegKit.executeWithArguments(arrayOf("-nostdin", "-y", "-f", "lavfi", "-i",
                "color=c=gray:s=720x1280:r=30:d=10", "-c:v", "h264_mediacodec", "-pix_fmt", "nv12", fonte.path))
            assertTrue(sessao.output, ReturnCode.isSuccess(sessao.returnCode))
            val roteiro = "Veja cada detalhe deste produto em uso e escolha uma solução prática para facilitar sua rotina. Clica no carrinho laranja aqui embaixo"
            val saida = VideoRenderEngine(c).montarClipesFlow(listOf(fonte), roteiro, pasta)
            extrator.setDataSource(saida.path)
            assertEquals("1080", extrator.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH))
            assertEquals("1920", extrator.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT))
            assertTrue(extrator.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong() >= 10_000)
            assertEquals("yes", extrator.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO))
            fun centroBranco(tempo: Long): Int {
                val b = requireNotNull(extrator.getFrameAtTime(tempo, MediaMetadataRetriever.OPTION_CLOSEST))
                var total = 0
                for (y in 800..1120 step 2) for (x in 200..880 step 2) {
                    val p = b.getPixel(x, y)
                    if ((p shr 16 and 255) > 230 && (p shr 8 and 255) > 230 && (p and 255) > 230) total++
                }
                b.recycle()
                return total
            }
            val duracaoFinalUs = extrator.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong() * 1000
            assertTrue("Texto central deve aparecer somente no fechamento", centroBranco(duracaoFinalUs * 8 / 10) > centroBranco(duracaoFinalUs / 2) + 300)
            val ultimo = requireNotNull(extrator.getFrameAtTime(duracaoFinalUs - 33_334, MediaMetadataRetriever.OPTION_CLOSEST))
            var brilho = 0L; var n = 0
            for (y in 0 until ultimo.height step 20) for (x in 0 until ultimo.width step 20) {
                val p = ultimo.getPixel(x, y); brilho += (p shr 16 and 255) + (p shr 8 and 255) + (p and 255); n += 3
            }
            ultimo.recycle()
            assertTrue("Último quadro precisa estar preto: ${brilho.toDouble()/n}", brilho.toDouble()/n < 5)
        } finally { extrator.release(); pasta.deleteRecursively() }
    }
}
