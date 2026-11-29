package br.fabricaafiliados.autonomo

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class KokoroMontagemDeviceTest {
    @Test fun montaVideoComDuplaClimaEBlocosMusicaisContinuos() = runBlocking {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val pasta = File(base.cacheDir, "teste-kokoro-comercial-${System.nanoTime()}").apply { mkdirs() }
        val preferencias = mutableSetOf<String>()
        val c = object : android.content.ContextWrapper(base) {
            override fun getFilesDir() = pasta
            override fun getSharedPreferences(name: String, mode: Int) =
                base.getSharedPreferences("${pasta.name}-$name".also(preferencias::add), mode)
        }
        val config = ConfigVoz(c)
        val anterior = config.obter()
        try {
            config.salvar(EscolhaVoz(VozNarracao.DUPLA, 1f))
            val foto = File(pasta, "referencia.jpg")
            val bmp = Bitmap.createBitmap(540, 960, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            val tinta = Paint().apply { color = 0xFF274E69.toInt() }
            canvas.drawRect(0f, 0f, 540f, 960f, tinta)
            tinta.color = 0xFFEE4D2D.toInt()
            canvas.drawRect(140f, 250f, 400f, 700f, tinta)
            foto.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }; bmp.recycle()
            val cenas = listOf(CenaNarracao("Veja este suporte.", "processo"),
                CenaNarracao("Confira o produto no anúncio.", "processo"),
                CenaNarracao("Clica no carrinho laranja aqui embaixo.", "conclusao"))
            val roteiro = cenas.joinToString(" ") { it.texto }
            val saida = VideoRenderEngine(c).renderizar(listOf(foto), roteiro, pasta, cenas)
            val trilha = JSONArray(File(pasta, "trilha-cenas.json").readText())
            assertEquals(3, trilha.length())
            assertEquals(trilha.getJSONObject(0).getString("faixa"), trilha.getJSONObject(1).getString("faixa"))
            assertEquals(2, pasta.listFiles()!!.count { it.name.startsWith("trilha-bloco-") })
            val extrator = MediaExtractor()
            try {
                extrator.setDataSource(saida.path)
                val formatos = (0 until extrator.trackCount).map(extrator::getTrackFormat)
                val video = formatos.single { it.getString(MediaFormat.KEY_MIME)?.startsWith("video/") == true }
                assertEquals(1080, video.getInteger(MediaFormat.KEY_WIDTH))
                assertEquals(1920, video.getInteger(MediaFormat.KEY_HEIGHT))
                assertTrue(video.getLong(MediaFormat.KEY_DURATION) >= 10_000_000)
                assertTrue(formatos.any { it.getString(MediaFormat.KEY_MIME) == "audio/mp4a-latm" })
            } finally { extrator.release() }
            println("KOKORO_MONTAGEM_OK bytes=${saida.length()} cenas=3 blocos=2 saida=${saida.name}")
            val evidencias = File(base.filesDir, "homologacao-comercial").apply { mkdirs() }
            saida.copyTo(File(evidencias, "vozes-offline.mp4"), true)
            Unit
        } finally {
            config.salvar(anterior)
            preferencias.forEach(base::deleteSharedPreferences)
            pasta.deleteRecursively()
        }
    }
}
