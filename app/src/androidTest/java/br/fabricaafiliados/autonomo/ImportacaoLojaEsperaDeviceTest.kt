package br.fabricaafiliados.autonomo

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Rect
import android.widget.Button
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** UI com callbacks falsos e banco em memória: não altera a fila real nem inicia produção. */
class ImportacaoLojaEsperaDeviceTest {
    @Test fun tresAcoesContinuamVisiveisComListaLongaESoAdicionarNaoSolicitaProducao() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val activity = inst.startActivitySync(Intent(inst.targetContext, PainelActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val chamadas = mutableListOf<Boolean>()
        var dialogo: AlertDialog? = null
        try {
            inst.runOnMainSync {
                dialogo = DialogoProdutosLoja.mostrar(activity, "Loja de teste · 80 produtos", Array(80) { "Produto de teste $it\nComissão e detalhes" }, BooleanArray(80) { true }) {
                    chamadas += it; true
                }
            }
            inst.waitForIdleSync()
            inst.runOnMainSync {
                val janela = activity.windowManager.currentWindowMetrics.bounds
                for (id in listOf(android.R.id.button1, android.R.id.button3, android.R.id.button2)) {
                    val botao = requireNotNull(dialogo!!.findViewById<Button>(id))
                    val visivel = Rect()
                    assertTrue("Ação precisa estar visível: ${botao.text}", botao.getGlobalVisibleRect(visivel))
                    assertEquals(botao.height, visivel.height())
                    assertTrue(janela.contains(visivel))
                }
                dialogo!!.findViewById<Button>(android.R.id.button1).performClick()
                assertEquals(listOf(false), chamadas)
                assertFalse(dialogo!!.isShowing)
            }
        } finally {
            inst.runOnMainSync { dialogo?.dismiss(); activity.finish() }
        }
    }
    @Test fun callbackRecusadoMantemSelecaoAbertaEComecarExigeAcaoDiferente() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val activity = inst.startActivitySync(Intent(inst.targetContext, PainelActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        val chamadas = mutableListOf<Boolean>()
        var dialogo: AlertDialog? = null
        try {
            inst.runOnMainSync {
                dialogo = DialogoProdutosLoja.mostrar(activity, "Loja de teste", arrayOf("Produto"), booleanArrayOf(false)) {
                    chamadas += it; it
                }
                dialogo!!.findViewById<Button>(android.R.id.button1).performClick()
                assertTrue(dialogo!!.isShowing)
                dialogo!!.findViewById<Button>(android.R.id.button3).performClick()
                assertEquals(listOf(false, true), chamadas)
                assertFalse(dialogo!!.isShowing)
            }
        } finally { inst.runOnMainSync { dialogo?.dismiss(); activity.finish() } }
    }
    @Test fun importacaoDaLojaSoAdicionaEmEsperaEPreservaDuplicados() = runBlocking {
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(c, FabricaDb::class.java).build()
        try {
            val produtos = (1..2).map { Produto(origem = "https://shopee.com.br/product/900001/$it", lojaId = "900001", itemId = "$it", titulo = "Produto de teste $it", comissaoPct = .15) }
            assertEquals(2, ImportacaoLojaShopee.enfileirar(db, produtos).adicionados)
            assertTrue(db.dao().todasPostagens().all { it.estado == Estado.AGUARDANDO_INICIO.name })
            assertTrue(db.dao().paraPreparar().isEmpty())
            assertNull(FilaLocal.reservarProxima(db))
            val duplicado = ImportacaoLojaShopee.enfileirar(db, produtos)
            assertEquals(0, duplicado.adicionados); assertEquals(2, duplicado.jaNaFila)
            val terceiro = Produto(origem = "https://shopee.com.br/product/900001/3", lojaId = "900001", itemId = "3")
            assertEquals(1, ImportacaoLojaShopee.enfileirar(db, listOf(terceiro), iniciarProducao = true).adicionados)
            assertEquals(1, db.dao().todasPostagens().count { it.estado == Estado.PENDENTE.name })
            assertEquals(2, db.dao().todasPostagens().count { it.estado == Estado.AGUARDANDO_INICIO.name })
        } finally { db.close() }
    }
}
