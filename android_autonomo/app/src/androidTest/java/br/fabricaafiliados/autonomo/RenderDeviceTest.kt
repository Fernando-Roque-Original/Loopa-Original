package br.fabricaafiliados.autonomo

import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

@RunWith(AndroidJUnit4::class)
class RenderDeviceTest {
    @Test fun codificaH264EAacComMídiaSintética() = runBlocking {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val pasta = requireNotNull(c.cacheDir).resolve("teste-render").apply { mkdirs() }
        try {
            val quadro = File(pasta, "imagem.jpg")
            val bmp = Bitmap.createBitmap(540, 960, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(0xFF274E69.toInt())
            quadro.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 95, it) }
            bmp.recycle()
            val audio = File(pasta, "teste.wav")
            audio.writeBytes(wav())
            val roteiro = "Ganhe espaço na mesa com este suporte. Deixe o fone sempre à mão e libere sua bancada. Clica no carrinho laranja aqui embaixo."
            val saida = VideoRenderEngine(c).renderizarComAudio(listOf(quadro), roteiro, audio, pasta)
            assertTrue(saida.length() > 10_000)
        } finally { pasta.deleteRecursively() }
    }

    private fun wav(): ByteArray {
        val taxa = 16_000
        val n = taxa * 10
        return ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt(36 + n * 2)
            put("WAVEfmt ".toByteArray()); putInt(16); putShort(1); putShort(1)
            putInt(taxa); putInt(taxa * 2); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(n * 2)
            repeat(n) { i -> putShort((sin(2 * PI * 240 * i / taxa) * 7500).toInt().toShort()) }
        }.array()
    }
}
