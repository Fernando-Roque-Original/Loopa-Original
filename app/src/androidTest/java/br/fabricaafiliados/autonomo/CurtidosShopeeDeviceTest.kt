package br.fabricaafiliados.autonomo

import android.app.UiAutomation
import android.os.ParcelFileDescriptor
import android.provider.Settings
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Requer o seletor de produtos aberto. Só muda a aba e adiciona o primeiro item ao rascunho. */
class CurtidosShopeeDeviceTest {
    @Test fun selecionaCurtidosEAdicionaOPrimeiroSemPesquisarNemPublicar() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("permitirSelecaoCurtidos") == "true")
        val inst = InstrumentationRegistry.getInstrumentation()
        val ui = inst.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val existentes = Settings.Secure.getString(inst.targetContext.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty().split(":").filter { it.isNotBlank() && it != "null" }
        val componente = requireNotNull(existentes.firstOrNull {
            android.content.ComponentName.unflattenFromString(it)?.className == ShopeeAutoPosterService::class.java.name
        }) { "Ative a acessibilidade antes do teste." }
        for (valor in listOf(existentes.filter { it != componente }, existentes)) {
            val lista = valor.joinToString(":")
            check(lista.all { it.isLetterOrDigit() || it in ".:/_" })
            val comando = if (lista.isEmpty()) "settings delete secure enabled_accessibility_services"
                else "settings put secure enabled_accessibility_services $lista"
            ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(comando)).use { it.readBytes() }
        }
        withContext(Dispatchers.Main) {
            val svc = withTimeout(15_000) {
                while (ShopeeAutoPosterService.instancia == null) delay(200)
                requireNotNull(ShopeeAutoPosterService.instancia)
            }
            check(!svc.estaOcupado())
            val pacote = MacroPadraoShopee.PACOTE_SHOPEE
            val engine = MacroEngine(svc, modoTesteSeguro = true)
            val passos = MacroPadraoShopee.obterPassos()
            engine.executar(pacote, passos.single { it.seletor == "produtos_curtidos" })
            assertTrue(engine.abaCurtidosConfirmada(pacote))
            // Repetir a seleção mantém a mesma aba.
            engine.executar(pacote, passos.single { it.seletor == "produtos_curtidos" })
            delay(2_000)
            val tela = svc.tamanhoTela()
            val antes = BuscaProgressivaProduto.avaliarTela(svc.coletarCandidatosComMapa(pacote).first, "", tela.x, tela.y)
            val primeiro = requireNotNull(antes.primeiroBotao)
            engine.executar(pacote, passos.single { it.seletor == "adicionar_produto" })
            delay(1_000)
            val interfaceShopee = FlowInterface(svc, pacote)
            val depoisToque = interfaceShopee.todosNos()
            if (depoisToque.any { it.texto == "Editar informações do produto" }) {
                assertTrue("O modal deve conter o nome do primeiro card", depoisToque.any {
                    it.texto.length >= 15 && primeiro.textoCard.contains(it.texto)
                })
                engine.executar(pacote, passos.single { it.seletor == "confirmar_produto" })
                delay(1_000)
            }
            val depois = BuscaProgressivaProduto.avaliarTela(svc.coletarCandidatosComMapa(pacote).first, "", tela.x, tela.y)
            val formulario = interfaceShopee.todosNos()
            if (formulario.any { it.resourceId.endsWith("/et_caption") }) {
                assertTrue(formulario.any { it.texto.length >= 15 && primeiro.textoCard.contains(it.texto.trimEnd('.', '…')) })
            } else {
                assertTrue(requireNotNull(depois.primeiroBotao).jaAdicionado)
                assertEquals(primeiro.textoCard, depois.primeiroBotao!!.textoCard)
            }
            svc.despejarArvoreRemota(pacote)
            svc.salvarScreenshotEvidencia("curtidos-primeiro-adicionado-sem-publicar")
            println("CURTIDOS_OK primeiro_adicionado=true busca=false publicacao=false")
        }
    }
}
