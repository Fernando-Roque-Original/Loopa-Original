package br.fabricaafiliados.autonomo

import android.app.UiAutomation
import android.content.ComponentName
import android.os.ParcelFileDescriptor
import android.provider.Settings
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Reproduz a edição inline e recupera o formulário já aberto. Nunca executa Postar. */
class RecuperacaoLegendaDeviceTest {
    @Test fun fechaEdicaoAtivaRotuloIaERepeteSemPublicar(): Unit = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation(); val c = inst.targetContext
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("permitirRecuperacaoLegenda") == "true")
        val id = requireNotNull(args.getString("postagemId")?.toLongOrNull())
        val dao = FabricaDb.obter(c).dao(); val antes = requireNotNull(dao.postagem(id))
        val automation = inst.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val existentes = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty().split(":").filter { it.isNotBlank() && it != "null" }
        val componente = requireNotNull(existentes.firstOrNull { ComponentName.unflattenFromString(it)?.className == ShopeeAutoPosterService::class.java.name })
        for (valor in listOf(existentes.filter { it != componente }, existentes)) {
            val lista = valor.joinToString(":"); check(lista.all { it.isLetterOrDigit() || it in ".:/_" })
            val cmd = if (lista.isEmpty()) "settings delete secure enabled_accessibility_services" else "settings put secure enabled_accessibility_services $lista"
            ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(cmd)).use { it.readBytes() }
        }
        withContext(Dispatchers.Main) {
            val svc = withTimeout(15_000) {
                while (ShopeeAutoPosterService.instancia == null || ShopeeAutoPosterService.instancia?.estaOcupado() == true) delay(200)
                requireNotNull(ShopeeAutoPosterService.instancia)
            }
            val pkg = MacroPadraoShopee.PACOTE_SHOPEE; val ui = FlowInterface(svc, pkg)
            val engine = MacroEngine(svc, modoTesteSeguro = true)
            val legenda = requireNotNull(EdicaoLegendaShopee.campo(ui.nos())).texto
            assertTrue("O teste reproduz o produto que contém Karaokê.", BoxDetector.normalizar(legenda).contains("karaoke"))
            VolumeAutomacao.zerar(c)
            suspend fun abrirEdicao() {
                val nos = ui.nos(); val campo = requireNotNull(EdicaoLegendaShopee.campo(nos))
                val tela = svc.tamanhoTela()
                val x = campo.caixa.centerX.toFloat() / tela.x; val y = campo.caixa.centerY.toFloat() / tela.y
                check(ProtecaoTeste.permiteGesto(nos, tela.x, tela.y, x, y, x, y))
                check(svc.despacharGesto(x, y, x, y, 85))
                withTimeout(8_000) {
                    while (!svc.tecladoAberto() && EdicaoLegendaShopee.mascara(ui.nos()) == null) delay(100)
                }
            }
            abrirEdicao()
            // A máscara aparece depois que o teclado fecha, como ocorreu no incidente.
            if (svc.tecladoAberto()) {
                check(svc.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK))
            }
            ui.esperar("A máscara de edição não apareceu após fechar o teclado.", 8_000) {
                BoxDetector.idBate(it.resourceId, "com.shopee.br:id/rl_overlay")
            }
            engine.executar(pkg, PassoMacro(tipo = TipoPasso.CLICK_BOX.name, seletor = "legenda_ok"))
            assertNull(EdicaoLegendaShopee.mascara(ui.nos())); assertFalse(svc.tecladoAberto())
            assertEquals(legenda, EdicaoLegendaShopee.campo(ui.nos())!!.texto)
            abrirEdicao()
            val passoIa = PassoMacro(tipo = TipoPasso.CLICK_BOX.name, seletor = "rotulo_ia")
            repeat(2) { engine.executar(pkg, passoIa) }
            assertNull(EdicaoLegendaShopee.mascara(ui.nos()))
            assertEquals(legenda, EdicaoLegendaShopee.campo(ui.nos())!!.texto)
            val capturas = coroutineScope { (1..3).map { async { svc.capturarTelaBitmap() } }.map { it.await() } }
            assertTrue("Capturas consecutivas precisam respeitar o intervalo do Android.", capturas.all { it != null })
            capturas.forEach { it?.recycle() }
            assertTrue(ui.nos().any { it.resourceId.endsWith("/btn_post") && it.visible })
            assertEquals("O teste não pode alterar a postagem nem confirmar publicação.", antes, dao.postagem(id))
            svc.salvarScreenshotEvidencia("legenda-recuperada-ia-ativa-sem-publicar")
            println("LEGENDA_IA_RECUPERADA_OK postagem=$id capturas=3 legenda_preservada=true publicacao=false")
        }
    }
}
