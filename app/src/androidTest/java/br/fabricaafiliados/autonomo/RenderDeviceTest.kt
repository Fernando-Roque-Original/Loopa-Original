package br.fabricaafiliados.autonomo

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

@RunWith(AndroidJUnit4::class)
class RenderDeviceTest {
    @Test fun codificaH264EAacComMídiaSintética() = validarRender(1)

    @Test fun tresFotosRenderizamTransicoesSemPerderDuracaoOuCamadas() = validarRender(3)

    private fun validarRender(quantidadeFotos: Int) = runBlocking {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val pasta = requireNotNull(c.cacheDir).resolve("teste-render-${System.nanoTime()}").apply { mkdirs() }
        try {
            val quadro = File(pasta, "imagem.jpg")
            val bmp = Bitmap.createBitmap(540, 960, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val tinta = Paint()
            // Textura conhecida: o blur remove os quadrados do fundo, mas o card precisa
            // preservá-los. Uma foto totalmente lisa não distingue as duas camadas.
            for (y in 0 until 960 step 40) for (x in 0 until 540 step 40) {
                tinta.color = if ((x / 40 + y / 40) % 2 == 0) 0xFFF4D9AD.toInt() else 0xFF274E69.toInt()
                canvas.drawRect(x.toFloat(), y.toFloat(), (x + 40).toFloat(), (y + 40).toFloat(), tinta)
            }
            quadro.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            bmp.recycle()
            val audio = File(pasta, "teste.wav")
            audio.writeBytes(wav())
            val roteiro = "Ganhe espaço na mesa com este suporte. Deixe o fone sempre à mão e libere sua bancada. Clica no carrinho laranja aqui embaixo."
            val saida = VideoRenderEngine(c).renderizarComAudio(List(quantidadeFotos) { quadro }, roteiro, audio, pasta)
            assertTrue(saida.length() > 10_000)
            val faixa = File(pasta, "trilha-escolhida.txt").readText().trim()
            assertTrue("A montagem deve receber uma trilha do catálogo licenciado", faixa in TrilhaInstrumental.faixas)
            assertTrue("A trilha precisa estar no MP4 entregue", saida.name.endsWith("-musica.mp4"))
            val extrator = MediaExtractor()
            try {
                extrator.setDataSource(saida.path)
                val formatos = (0 until extrator.trackCount).map(extrator::getTrackFormat)
                val video = formatos.single { it.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
                assertEquals("video/avc", video.getString(MediaFormat.KEY_MIME))
                assertEquals(1080, video.getInteger(MediaFormat.KEY_WIDTH))
                assertEquals(1920, video.getInteger(MediaFormat.KEY_HEIGHT))
                assertTrue(video.getLong(MediaFormat.KEY_DURATION) in 10_000_000L..10_500_000L)
                assertTrue(formatos.any { it.getString(MediaFormat.KEY_MIME) == "audio/mp4a-latm" })
            } finally { extrator.release() }
            val leitor = MediaMetadataRetriever()
            try {
                leitor.setDataSource(saida.path)
                // Abertura sem fade: o primeiro quadro já deve mostrar o cenário e a foto.
                val primeiro = requireNotNull(leitor.getFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST))
                try {
                    for (x in listOf(4, 1076)) {
                        val media = (300..1600 step 10).map { y -> luminancia(primeiro.getPixel(x, y)) }.average()
                        assertTrue("Fundo deve preencher a lateral x=$x, luminância=$media", media > 30)
                    }
                } finally { primeiro.recycle() }
                val meio = requireNotNull(leitor.getFrameAtTime(4_500_000, MediaMetadataRetriever.OPTION_CLOSEST))
                try {
                    val card = (1000..1200 step 10).flatMap { y -> (430..650 step 10).map { x -> luminancia(meio.getPixel(x, y)) } }
                    val fundo = (1000..1200 step 10).map { y -> luminancia(meio.getPixel(4, y)) }
                    val contrasteCard = card.max() - card.min()
                    val contrasteFundo = fundo.max() - fundo.min()
                    assertTrue("Card deve preservar textura nítida: $contrasteCard", contrasteCard > 100)
                    assertTrue("Fundo deve suavizar a textura: $contrasteFundo", contrasteFundo < 30)
                    val brancosLegenda = (160..480 step 2).sumOf { y -> (70..1010 step 2).count { x ->
                        val p = meio.getPixel(x, y)
                        (p shr 16 and 255) > 225 && (p shr 8 and 255) > 225 && (p and 255) > 225
                    } }
                    assertTrue("Legenda grande deve aparecer na faixa superior: $brancosLegenda pixels", brancosLegenda > 150)
                    if (InstrumentationRegistry.getArguments().getString("preservarArtefatos") == "true") {
                        val evidencias = File(c.filesDir, "homologacao-render").apply { mkdirs() }
                        saida.copyTo(File(evidencias, "local-$quantidadeFotos.mp4"), overwrite = true)
                        File(evidencias, "local-$quantidadeFotos-meio.png").outputStream().use { meio.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    }
                    println("RENDER_LOCAL_OK fotos=$quantidadeFotos contrasteCard=$contrasteCard contrasteFundo=$contrasteFundo legenda=$brancosLegenda tamanho=${saida.length()}")
                } finally { meio.recycle() }
            } finally { leitor.release() }
        } finally { pasta.deleteRecursively() }
    }

    @Test fun tresFotosAbremSemFadeECortamEmOitoDecimosSemZoom() = runBlocking {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val pasta = File(c.cacheDir, "teste-cenas-${System.nanoTime()}").apply { mkdirs() }
        try {
            val cores = listOf(android.graphics.Color.RED, android.graphics.Color.GREEN, android.graphics.Color.BLUE)
            val fotos = cores.mapIndexed { i, cor ->
                File(pasta, "foto-$i.png").also { foto ->
                    val b = Bitmap.createBitmap(300, 500, Bitmap.Config.ARGB_8888)
                    try {
                        b.eraseColor(cor)
                        foto.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    } finally { b.recycle() }
                }
            }
            val audio = File(pasta, "voz.wav").apply { writeBytes(wav(segundos = 3)) }
            val saida = VideoRenderEngine(c).renderizarComAudio(fotos,
                "Veja este produto. Clica no carrinho laranja aqui embaixo.", audio, pasta)
            val leitor = MediaMetadataRetriever()
            try {
                leitor.setDataSource(saida.path)
                assertTrue(leitor.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong() >= 10_000)
                for ((tempo, foto) in listOf(0L to 0, 700_000L to 0, 950_000L to 1, 4_000_000L to 2, 6_000_000L to 0, 8_500_000L to 1)) {
                    val quadro = requireNotNull(leitor.getFrameAtTime(tempo, MediaMetadataRetriever.OPTION_CLOSEST))
                    try {
                        // Quatro pontos no produto devem manter a foto inteira reconhecível, sem entrada lenta/zoom.
                        for ((x, y) in listOf(300 to 650, 780 to 650, 300 to 1500, 780 to 1500)) {
                            val p = quadro.getPixel(x, y)
                            val canais = listOf(android.graphics.Color.red(p), android.graphics.Color.green(p), android.graphics.Color.blue(p))
                            assertTrue("Foto $foto ausente em t=$tempo ponto=$x,$y RGB=$canais",
                                canais[foto] > 150 && canais.filterIndexed { i, _ -> i != foto }.all { canais[foto] > it + 50 })
                        }
                        if (tempo == 0L) {
                            val destino = File(c.filesDir, "homologacao-cenas").apply { mkdirs() }
                            File(destino, "primeiro-quadro.png").outputStream().use { quadro.compress(Bitmap.CompressFormat.PNG, 100, it) }
                            saida.copyTo(File(destino, "tres-fotos.mp4"), overwrite = true)
                        }
                    } finally { quadro.recycle() }
                }
                println("CENAS_DINAMICAS_OK primeiroQuadroVisivel corte0800ms tresFotos semZoom")
            } finally { leitor.release() }
        } finally { pasta.deleteRecursively() }
    }

    private fun luminancia(p: Int): Double =
        .2126 * (p shr 16 and 255) + .7152 * (p shr 8 and 255) + .0722 * (p and 255)

    @Test fun roteiroLongoDe14SegundosRenderizaNaMontagemLocal() = runBlocking {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val pasta = requireNotNull(c.cacheDir).resolve("teste-render-longo-${System.nanoTime()}").apply { mkdirs() }
        try {
            val quadro = File(pasta, "imagem.jpg")
            val bmp = Bitmap.createBitmap(540, 960, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val tinta = Paint().apply { color = 0xFF274E69.toInt() }
            canvas.drawRect(0f, 0f, 540f, 960f, tinta)
            quadro.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            bmp.recycle()
            val audio = File(pasta, "longo.wav")
            audio.writeBytes(wav(segundos = 14))
            val roteiro = "Quer um chinelo que aguenta a correria? Palmilha cem por cento EVA extramacia, solado tratorado e muito conforto no seu dia a dia. Clica no carrinho laranja aqui embaixo."
            val saida = VideoRenderEngine(c).renderizarComAudio(listOf(quadro, quadro), roteiro, audio, pasta)
            assertTrue(saida.length() > 10_000)
            val extrator = MediaExtractor()
            try {
                extrator.setDataSource(saida.path)
                val formatos = (0 until extrator.trackCount).map(extrator::getTrackFormat)
                val video = formatos.single { it.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
                assertEquals(1080, video.getInteger(MediaFormat.KEY_WIDTH))
                assertEquals(1920, video.getInteger(MediaFormat.KEY_HEIGHT))
                assertTrue("Duração esperada ~12.5s: ${video.getLong(MediaFormat.KEY_DURATION)}",
                    video.getLong(MediaFormat.KEY_DURATION) in 11_500_000L..15_500_000L)
            } finally { extrator.release() }
        } finally { pasta.deleteRecursively() }
    }

    private fun wav(segundos: Int = 10): ByteArray {
        val taxa = 16_000
        val n = taxa * segundos
        return ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + n * 2)
            put("WAVEfmt ".toByteArray()); putInt(16); putShort(1); putShort(1)
            putInt(taxa); putInt(taxa * 2); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(n * 2)
            repeat(n) { i -> putShort((sin(2 * PI * 240 * i / taxa) * 7500).toInt().toShort()) }
        }.array()
    }
}
