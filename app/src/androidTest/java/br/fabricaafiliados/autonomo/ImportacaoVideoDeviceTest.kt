package br.fabricaafiliados.autonomo

import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.work.WorkManager
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.ReturnCode
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ImportacaoVideoDeviceTest {
    @Test fun reaproveitaVideoComAudioEIncluiFotoDuranteTodoVideoSemAprovar() = runBlocking {
        withContext(Dispatchers.IO) {
            val c = InstrumentationRegistry.getInstrumentation().targetContext
            val db = FabricaDb.obter(c); val dao = db.dao()
            val item = db.receber("https://shopee.com.br/product/900000098/${System.currentTimeMillis()}", "Produto de teste importação")
            val pasta = File(c.cacheDir, "teste-importacao-${item.id}").apply { mkdirs() }
            val uris = mutableListOf<Uri>()
            try {
                val foto = File(pasta, "produto.jpg")
                val bmp = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(Color.RED)
                foto.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }; bmp.recycle()
                val fonte = File(pasta, "fonte.mp4")
                val sessao = FFmpegKit.executeWithArguments(arrayOf("-nostdin", "-y", "-f", "lavfi", "-i",
                    "color=c=blue:s=720x1280:r=30:d=5", "-f", "lavfi", "-i", "sine=frequency=440:duration=5",
                    "-c:v", "h264_mediacodec", "-pix_fmt", "nv12", "-c:a", "aac", "-shortest", fonte.path))
                assertTrue(sessao.output, ReturnCode.isSuccess(sessao.returnCode))
                val uri = VideoRenderEngine(c).exportar(fonte, "FAB-TESTE-IMPORTACAO-${item.id}.mp4").also(uris::add)
                assertEquals(1, dao.iniciarPreparacao(item.id, 1))
                assertEquals(1, dao.aguardarFlow(item.id, "Roteiro que não deve ser narrado novamente", "Legenda #teste #produto",
                    FotosBase.Conjunto(listOf(foto.path), listOf(foto.path)).toJson(), 2))
                ImportacaoVideo.iniciar(c, item.id, uri, manterAudio = true, manterLegendas = true)
                val prazo = System.currentTimeMillis() + 180_000
                while (System.currentTimeMillis() < prazo && dao.postagem(item.id)?.estado == Estado.IMPORTANDO_VIDEO.name) delay(400)
                val pronto = requireNotNull(dao.postagem(item.id))
                assertEquals(pronto.detalhe, Estado.PRONTO.name, pronto.estado)
                assertNull(pronto.aprovadaEm); assertNull(pronto.horario)
                val resultado = Uri.parse(requireNotNull(pronto.videoUri)).also(uris::add)
                val leitor = MediaMetadataRetriever()
                try {
                    leitor.setDataSource(c, resultado)
                    assertTrue(leitor.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong() >= 10_000)
                    assertEquals("yes", leitor.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO))
                    for (tempo in listOf(500_000L, 5_000_000L, 9_500_000L)) {
                        val quadro = requireNotNull(leitor.getFrameAtTime(tempo, MediaMetadataRetriever.OPTION_CLOSEST))
                        try {
                            val pixel = quadro.getPixel(180, 400)
                            assertTrue("Foto vermelha deve estar presente em $tempo", Color.red(pixel) > 180 && Color.blue(pixel) < 80)
                            val fundo = quadro.getPixel(600, 1200)
                            assertTrue("Vídeo original azul deve ser mantido", Color.blue(fundo) > 180 && Color.red(fundo) < 80)
                        } finally { quadro.recycle() }
                    }
                } finally { leitor.release() }
                println("IMPORTACAO_OK minimo10s audioPreservado fotoPersistente novaConferencia")
            } finally {
                WorkManager.getInstance(c).cancelUniqueWork("importar-video-${item.id}").result.get()
                uris.forEach { c.contentResolver.delete(it, null, null) }; pasta.deleteRecursively()
                db.openHelper.writableDatabase.execSQL("DELETE FROM PostagemAgendada WHERE id=?", arrayOf(item.id))
                db.openHelper.writableDatabase.execSQL("DELETE FROM Produto WHERE id=?", arrayOf(item.produtoId))
            }
        }
    }
}
