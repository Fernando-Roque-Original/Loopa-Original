package br.fabricaafiliados.autonomo

import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ReferenciasGeminiDeviceTest {
    @Test fun tresUrisRecebemPermissaoESaoCompartilhadasJuntas() {
        val uris = (1..3).map { Uri.parse("content://media/external/images/media/$it") }
        val intent = ReferenciasGemini.intent(uris, "Use as três referências.")
        assertEquals(Intent.ACTION_SEND_MULTIPLE, intent.action)
        assertEquals(uris, intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM))
        assertEquals(3, intent.clipData!!.itemCount)
        assertTrue(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
        assertEquals(Intent.ACTION_SEND, ReferenciasGemini.intent(uris.take(1), "prompt").action)
    }

    @Test fun selecionaTresFotosDistintasEFallbackPreservaAsTresNaPrancha() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = File(base.cacheDir, "referencias-${System.nanoTime()}").apply { mkdirs() }
        val c = object : ContextWrapper(base) { override fun getFilesDir() = dir }
        try {
            val fotos = (1..4).map { i ->
                File(dir, "$i.png").also { f ->
                    val b = Bitmap.createBitmap(20, 40, Bitmap.Config.ARGB_8888)
                    try { b.eraseColor(0xff000000.toInt() or (i * 0x303030)); f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
                    finally { b.recycle() }
                }
            }
            val copia = File(dir, "copia.png").also { fotos.first().copyTo(it) }
            val selecionadas = ReferenciasGemini.selecionar(FotosBase.Conjunto(
                listOf(copia.path) + fotos.map { it.path }, listOf(fotos.first().path)))
            assertEquals(fotos.take(3), selecionadas)
            val conjunto = FotosBase.Conjunto(fotos.map { it.path }, selecionadas.map { it.path })
            assertEquals(selecionadas.first(), ReferenciasGemini.paraFlow(c, 2, conjunto, multiplas = false))
            val flow = ReferenciasGemini.paraFlow(c, 2, conjunto, multiplas = true)
            assertEquals("referencias-flow.jpg", flow.name)
            assertNotEquals(selecionadas.first(), flow)
            assertEquals(fotos.first(), ReferenciasGemini.paraFlow(c, 3,
                FotosBase.Conjunto(listOf(fotos.first().path), listOf(fotos.first().path)), multiplas = true))
            val prancha = ReferenciasGemini.prancha(c, 1, selecionadas)
            assertArrayEquals(prancha.readBytes(), flow.readBytes())
            val b = BitmapFactory.decodeFile(prancha.path)
            try {
                assertEquals(1440, b.width)
                assertEquals(1280, b.height)
                assertNotEquals(b.getPixel(240, 180), b.getPixel(720, 180))
                assertNotEquals(b.getPixel(720, 180), b.getPixel(1200, 180))
            } finally { b.recycle() }
        } finally { dir.deleteRecursively() }
    }
    @Test fun naoConfundeBotaoAdicionarImagemComTresAnexosConfirmados() {
        fun no(i: Int, descricao: String, x: Int = i * 50) = CandidatoNo(i, "", "", descricao, "", "android.widget.ImageView",
            CaixaPx(x, 0, x + 30, 30), true, false, true, true)
        assertFalse(ReferenciasGemini.anexosConfirmados(listOf(no(1, "Adicionar imagem")), 1))
        val um = no(1, "Remover imagem 1")
        assertFalse(ReferenciasGemini.anexosConfirmados(listOf(um, um.copy(indice = 2), um.copy(indice = 3)), 3))
        assertFalse(ReferenciasGemini.anexosConfirmados(listOf(um, um.copy(indice = 2,
            caixa = CaixaPx(51, 1, 79, 29)), no(3, "Remove image 2")), 3))
        assertTrue(ReferenciasGemini.anexosConfirmados((1..3).map { no(it, "Remove image $it") }, 3))
        assertFalse(ReferenciasGemini.anexosConfirmados((1..4).map { no(it, "Remove image $it") }, 3))
    }

}
