package br.fabricaafiliados.autonomo

import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadataRetriever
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

/** Disco e preferências isolados: não altera fila, não gera nem publica na rede. */
class ComercialDeviceTest {
    @Test fun capaLocalSemPretoSemFotoNoCantoEComDezSegundos() = isolado { c, pasta, evidencias ->
        val foto = foto(pasta)
        Configuracoes.definirCapaOfertasAbsurdas(c, true)
        Configuracoes.definirFotoIdentificacao(c, FotoIdentificacao.FIXA)
        val wav = File(pasta, "fala.wav").apply { writeBytes(wav()) }
        val saida = VideoRenderEngine(c).renderizarComAudio(listOf(foto), "Fala de teste. Clica no carrinho.", wav, pasta, adicionarTrilhaInstrumental = false)
        duracao(saida)
        frame(saida, 0, File(evidencias, "local-primeiro-frame.png")) { b ->
            val cor = b.getPixel(20, 900)
            assertTrue("A capa deve começar laranja: $cor", Color.red(cor) > 190 && Color.green(cor) < 120)
            assertTrue(Color.green(b.getPixel(540, 1000)) > 100)
        }
        frame(saida, 1_000_000, File(evidencias, "local-sem-canto.png")) { b ->
            val cor = b.getPixel(45, 245)
            assertFalse("Local não pode receber a moldura branca fixa", Color.red(cor) > 230 && Color.green(cor) > 230 && Color.blue(cor) > 230)
        }
        saida.copyTo(File(evidencias, "local.mp4"), true)
        File(pasta, "capa-ofertas-absurdas.png").copyTo(File(evidencias, "capa.png"), true)
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        File(base.filesDir, "videos").walkTopDown().firstOrNull { it.isFile && it.name.startsWith("base-") && it.extension == "jpg" }?.let {
            CapaOfertasAbsurdas.criar(it, File(evidencias, "capa-produto-real.png"))
        }
    }

    @Test fun fechamentoFicaNaFrenteDaFotoECapaPodeSerDesligada() = isolado { c, pasta, evidencias ->
        Configuracoes.definirCapaOfertasAbsurdas(c, false)
        Configuracoes.definirFotoIdentificacao(c, FotoIdentificacao.FINAL)
        val fonte = File(pasta, "fonte.mp4")
        val gerar = FFmpegKit.executeWithArguments(arrayOf("-nostdin", "-y", "-f", "lavfi", "-i", "color=c=purple:s=720x1280:r=30:d=10",
            "-f", "lavfi", "-i", "sine=frequency=440:duration=10", "-c:v", "h264_mediacodec", "-pix_fmt", "nv12", "-c:a", "aac", "-t", "10", fonte.path))
        assertTrue(gerar.output, ReturnCode.isSuccess(gerar.returnCode))
        val saida = VideoRenderEngine(c).montarClipesFlow(listOf(fonte), "Teste. Clica no carrinho.", pasta, manterAudio = true, fotoProduto = foto(pasta))
        duracao(saida)
        frame(saida, 0, File(evidencias, "gerado-sem-capa.png")) { b -> assertTrue(Color.red(b.getPixel(20, 900)) < 190) }
        frame(saida, 8_000_000, File(evidencias, "texto-sobre-foto.png")) { b ->
            val brancos = (885..1035 step 2).sumOf { y -> (280..800 step 2).count { x ->
                val p = b.getPixel(x, y); Color.red(p) > 220 && Color.green(p) > 220 && Color.blue(p) > 220
            } }
            assertTrue("CONFIRA JÁ deve aparecer sobre a foto central: $brancos", brancos > 400)
        }
        saida.copyTo(File(evidencias, "gerado-final.mp4"), true)
    }

    @Test fun roupaUsaModeloNosDoisPedidosEPersisteAoTrocarConfiguracao() = isolado { c, _, _ ->
        for (plano in PlanoStoryboard.combinacoes) {
            val p = FlowRepositorio.preparar(c, 1, "Vestido feminino", ConteudoUgc("Veja o vestido. Clica no carrinho.", "Vestido #moda #achados", "POV"),
                motor = "storyboard", planoStoryboard = plano)
            assertTrue(p.roupaComModelo)
            assertTrue(p.promptStoryboard.contains("one adult male or female model"))
            assertTrue(p.prompts.single().contains("Crop the face out"))
            assertFalse(p.prompts.single().contains("DO NOT GENERATE THE HUMAN MODEL"))
            Configuracoes.definirStoryboardRoupas(c, false)
            assertEquals(p, FlowRepositorio.carregar(c, 1))
        }
    }

    private fun isolado(bloco: suspend (ContextWrapper, File, File) -> Unit) = runBlocking {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val pasta = File(base.cacheDir, "comercial-teste-${System.nanoTime()}").apply { mkdirs() }
        val prefs = mutableSetOf<String>()
        val c = object : ContextWrapper(base) {
            override fun getFilesDir() = pasta
            override fun getSharedPreferences(name: String, mode: Int) = base.getSharedPreferences("${pasta.name}-$name".also(prefs::add), mode)
        }
        try { bloco(c, pasta, File(base.filesDir, "homologacao-comercial").apply { mkdirs() }) }
        finally { pasta.deleteRecursively(); prefs.forEach(base::deleteSharedPreferences) }
    }
    private fun foto(pasta: File): File = File(pasta, "produto.png").also { f ->
        val b = Bitmap.createBitmap(480, 640, Bitmap.Config.ARGB_8888)
        try { b.eraseColor(Color.rgb(0, 170, 180)); f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        finally { b.recycle() }
    }
    private fun wav(): ByteArray {
        val n = 24000 * 8
        return ByteBuffer.allocate(44+n*2).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36+n*2); put("WAVEfmt ".toByteArray()); putInt(16); putShort(1); putShort(1)
            putInt(24000); putInt(48000); putShort(2); putShort(16); put("data".toByteArray()); putInt(n*2)
            repeat(n) { putShort((kotlin.math.sin(it*2*kotlin.math.PI*440/24000)*6000).toInt().toShort()) }
        }.array()
    }
    private fun duracao(f: File) {
        val info = requireNotNull(FFprobeKit.getMediaInformation(f.path).mediaInformation)
        assertEquals(10.0, info.duration.toDouble(), .06)
        val v = info.streams.single { it.type == "video" }
        assertEquals(1080L, v.width); assertEquals(1920L, v.height)
    }
    private fun frame(f: File, tempo: Long, destino: File, checar: (Bitmap) -> Unit) {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(f.path)
            val b = requireNotNull(r.getFrameAtTime(tempo, MediaMetadataRetriever.OPTION_CLOSEST))
            try { destino.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; checar(b) }
            finally { b.recycle() }
        } finally { r.release() }
    }
}
