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
    @Test fun configuracaoNeutraEMigracaoSomenteDeEscolhaExplicita() = isolado { c, _, _ ->
        assertEquals(TipoCapaVideo.SEM_CAPA, Configuracoes.tipoCapaVideo(c))
        val p = c.getSharedPreferences("operacao", 0)
        p.edit().putBoolean("capaOfertasAbsurdas", true).commit()
        assertEquals(TipoCapaVideo.OFERTAS_ABSURDAS, Configuracoes.tipoCapaVideo(c))
        Configuracoes.definirTipoCapaVideo(c, TipoCapaVideo.SEM_CAPA)
        assertEquals(TipoCapaVideo.SEM_CAPA, Configuracoes.tipoCapaVideo(c))
    }

    @Test fun capaPersonalizadaEhCopiadaEImportacaoInvalidaPreservaEscolha() = isolado { c, pasta, _ ->
        val origem = foto(pasta)
        CapasVideo.importar(c, android.net.Uri.fromFile(origem))
        assertEquals(TipoCapaVideo.PERSONALIZADA, Configuracoes.tipoCapaVideo(c))
        val salvo = CapasVideo.personalizada(c).readBytes()
        origem.delete()
        assertTrue(CapasVideo.personalizada(c).isFile)
        val invalida = File(pasta, "invalida.txt").apply { writeText("isto não é uma imagem") }
        try {
            CapasVideo.importar(c, android.net.Uri.fromFile(invalida))
            fail("Uma imagem inválida não pode substituir a capa escolhida.")
        } catch (_: java.io.IOException) { /* ImageDecoder recusa sem alterar a escolha anterior. */ }
        assertEquals(TipoCapaVideo.PERSONALIZADA, Configuracoes.tipoCapaVideo(c))
        assertArrayEquals(salvo, CapasVideo.personalizada(c).readBytes())
        Configuracoes.definirTipoCapaVideo(c, TipoCapaVideo.SEM_CAPA)
        assertNull(CapasVideo.criar(c, invalida, File(pasta, "sem-capa.png")))
    }

    @Test fun primeiroFrameUsaMinhaImagemSemMarcaAdicionada() = isolado { c, pasta, evidencias ->
        val origem = foto(pasta)
        CapasVideo.importar(c, android.net.Uri.fromFile(origem))
        val imagem = android.graphics.BitmapFactory.decodeFile(CapasVideo.personalizada(c).path)
        try {
            assertEquals(1080, imagem.width); assertEquals(1920, imagem.height)
            assertEquals(Color.WHITE, imagem.getPixel(20, 100))
        } finally { imagem.recycle() }
        val wav = File(pasta, "fala.wav").apply { writeBytes(wav()) }
        val saida = VideoRenderEngine(c).renderizarComAudio(listOf(origem), "Teste. Clica no carrinho.", wav, pasta, adicionarTrilhaInstrumental = false)
        duracao(saida)
        frame(saida, 0, File(evidencias, "capa-personalizada-primeiro-frame.png")) { b ->
            val topo = b.getPixel(20, 100)
            assertTrue("Barras brancas preservam a imagem inteira", Color.red(topo) > 230 && Color.green(topo) > 230)
            val centro = b.getPixel(540, 1000)
            assertTrue("A imagem escolhida deve estar no centro", Color.red(centro) < 40 && Color.green(centro) > 100)
        }
        saida.copyTo(File(evidencias, "capa-personalizada.mp4"), true)
    }

    @Test fun capaLocalSemPretoSemFotoNoCantoEComOnzeADozeSegundos() = isolado { c, pasta, evidencias ->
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
        frame(saida, (FFprobeKit.getMediaInformation(saida.path).mediaInformation!!.duration.toDouble() * .8 * 1_000_000).toLong(), File(evidencias, "texto-sobre-foto.png")) { b ->
            val brancos = (885..1035 step 2).sumOf { y -> (280..800 step 2).count { x ->
                val p = b.getPixel(x, y); Color.red(p) > 220 && Color.green(p) > 220 && Color.blue(p) > 220
            } }
            assertTrue("CONFIRA JÁ deve aparecer sobre a foto central: $brancos", brancos > 400)
        }
        saida.copyTo(File(evidencias, "gerado-final.mp4"), true)
    }

    @Test fun roupaUsaModeloNosDoisPedidosEPersisteAoTrocarConfiguracao() = isolado { c, _, _ ->
        for (plano in PlanoStoryboard.combinacoes) {
            Configuracoes.definirStoryboardRoupas(c, true)
            val p = FlowRepositorio.preparar(c, 1, "Vestido feminino", ConteudoUgc("Veja o vestido. Clica no carrinho.", "Vestido #moda #achados", "POV"),
                motor = "storyboard", planoStoryboard = plano)
            assertTrue(p.roupaComModelo)
            assertTrue(p.promptStoryboard.contains("one adult male or female model"))
            assertTrue(p.prompts.isNotEmpty())
            assertTrue(p.prompts.all { it.contains("Crop the face out") })
            assertTrue(p.prompts.none { it.contains("DO NOT GENERATE THE HUMAN MODEL") })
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
        assertTrue("Duração final: ${info.duration}", info.duration.toDouble() in 11.0..12.0)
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
