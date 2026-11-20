package br.fabricaafiliados.autonomo

import android.content.ContentUris
import android.content.ContentValues
import android.os.Bundle
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

/** Não altera banco/configuração: cria e remove somente suas próprias linhas de mídia. */
@RunWith(AndroidJUnit4::class)
class GaleriaHelperDeviceTest {
    private val c get() = InstrumentationRegistry.getInstrumentation().targetContext
    private val colecao get() = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    @Test fun isolaPorIdIncluiPendingNaRestauracaoEPreservaOutrasPastas() {
        val cr = c.contentResolver
        val pastaTeste = "Movies/FabricaAfiliadosTeste-${System.nanoTime()}/"
        val criados = mutableListOf<android.net.Uri>()
        fun criar(pasta: String): android.net.Uri {
            val uri = cr.insert(colecao, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "FAB-teste-${System.nanoTime()}.mp4")
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.MediaColumns.RELATIVE_PATH, pasta)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
            })!!.also { criados.add(it) }
            InstrumentationRegistry.getInstrumentation().context.assets.open("galeria-amostra.mp4").use { entrada ->
                cr.openOutputStream(uri)!!.use { entrada.copyTo(it) }
            }
            check(cr.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null) == 1)
            return uri
        }
        fun pending(uri: android.net.Uri): Int {
            val b = Bundle().apply { putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE) }
            return cr.query(uri, arrayOf(MediaStore.MediaColumns.IS_PENDING), b, null)!!.use {
                check(it.moveToFirst()); it.getInt(0)
            }
        }
        try {
            // Recupera também os vídeos ocultados pela versão antiga do helper.
            GaleriaHelper.restaurarTodos(c, pastaTeste)
            val alvo = criar(pastaTeste)
            val outro = criar(pastaTeste)
            val fora = criar("Movies/FabricaAfiliadosTeste/")
            val alias = "content://media/external/video/media/${ContentUris.parseId(alvo)}"
            val ocultos = GaleriaHelper.isolarParaPostagem(c, alias, pastaTeste)
            assertTrue(ocultos.contains(outro))
            assertEquals(0, pending(alvo))
            assertEquals(1, pending(outro))
            assertEquals(0, pending(fora))
            assertTrue(GaleriaHelper.validarAlvoIsolado(c, alias, pastaTeste).startsWith("FAB-teste-"))
            GaleriaHelper.restaurarTodos(c, pastaTeste)
            assertEquals(0, pending(outro))
            println("GALERIA_OK alvo=$alvo ocultos=${ocultos.size} restaurado=${pending(outro)} fora=${pending(fora)}")
        } finally {
            GaleriaHelper.restaurarTodos(c, pastaTeste)
            criados.forEach { uri ->
                // O scanner pode remover uma linha inválida; não esconda a falha original na limpeza.
                runCatching { cr.delete(uri, null, null) }
            }
        }
    }
}
