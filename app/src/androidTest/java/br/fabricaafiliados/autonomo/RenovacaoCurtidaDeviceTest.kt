package br.fabricaafiliados.autonomo

import android.app.UiAutomation
import android.content.ComponentName
import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.Settings
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Executa a preparação real da macro, seguida somente de DELAY; não seleciona vídeo nem publica. */
class RenovacaoCurtidaDeviceTest {
    @Test fun produtoRecebeCurtidaNovaOuRenovadaPelaMacro() = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation()
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("permitirRenovacaoCurtida") == "true")
        val id = requireNotNull(args.getString("produtoId")?.toLongOrNull())
        val c = inst.targetContext
        val dao = FabricaDb.obter(c).dao()
        val produto = requireNotNull(dao.produto(id))
        val titulo = requireNotNull(produto.titulo)
        val link = requireNotNull(LinkShopee.doTexto(produto.urlCanonica ?: produto.origem)).toString()
        val postagemAntes = dao.postagemDoProduto(id)
        val uiAutomation = inst.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val existentes = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty().split(":").filter { it.isNotBlank() && it != "null" }
        val componente = requireNotNull(existentes.firstOrNull {
            ComponentName.unflattenFromString(it)?.className == ShopeeAutoPosterService::class.java.name
        }) { "Ative a acessibilidade antes do teste." }
        for (valor in listOf(existentes.filter { it != componente }, existentes)) {
            val lista = valor.joinToString(":")
            check(lista.all { it.isLetterOrDigit() || it in ".:/_" })
            val comando = if (lista.isEmpty()) "settings delete secure enabled_accessibility_services"
                else "settings put secure enabled_accessibility_services $lista"
            ParcelFileDescriptor.AutoCloseInputStream(uiAutomation.executeShellCommand(comando)).use { it.readBytes() }
        }
        withContext(Dispatchers.Main) {
            val svc = withTimeout(15_000) {
                while (ShopeeAutoPosterService.instancia == null || ShopeeAutoPosterService.instancia?.estaOcupado() == true) delay(200)
                requireNotNull(ShopeeAutoPosterService.instancia)
            }
            check(!svc.estaOcupado()) { "Outra automação está em execução." }
            val pacote = MacroPadraoShopee.PACOTE_SHOPEE
            val ui = FlowInterface(svc, pacote)
            fun paginaCorreta(nos: List<CandidatoNo>) = nos.any {
                it.resourceId.substringAfterLast('/') == "labelProductPageProductName" && RegrasUgc.validarProdutoNoTexto(it.texto, titulo).valido
            }
            suspend fun abrirProduto() {
                svc.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).setPackage(pacote)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                ui.esperar("Página do produto não carregou.", 30_000) {
                    it.resourceId.substringAfterLast('/') == "labelProductPageProductName" && RegrasUgc.validarProdutoNoTexto(it.texto, titulo).valido
                }
            }
            svc.reiniciarAplicativo(pacote)
            abrirProduto()
            val inicial = ui.esperar("Botão da curtida indisponível.", 20_000, teste = CurtidaProduto::ehControle)
            val jaCurtido = CurtidaProduto.jaCurtido(inicial)
            svc.salvarScreenshotEvidencia("renovacao-curtida-antes")
            val estados = mutableListOf(jaCurtido)
            val observador = launch {
                while (isActive) {
                    val nos = ui.todosNos()
                    if (paginaCorreta(nos)) nos.firstOrNull(CurtidaProduto::ehControle)?.let {
                        val estado = CurtidaProduto.jaCurtido(it)
                        if (estados.last() != estado) {
                            estados.add(estado)
                            println("RENOVACAO_ESTADO curtido=$estado")
                        }
                    }
                    delay(100)
                }
            }
            try {
                val passos = listOf(PassoMacro(tipo = TipoPasso.DELAY.name, duracaoMs = 10, esperaMs = 0))
                MacroEngine(svc).reproduzir(Macro(nome = "Teste de renovação sem publicar", pacote = pacote),
                    passos, mapOf("LINK_PRODUTO" to link, "PRODUTO" to titulo))
                assertEquals("A macro deve confirmar a nova curtida", if (jaCurtido) listOf(true, false, true) else listOf(false, true), estados)
                abrirProduto()
                val final = ui.esperar("Curtida final não confirmada.", 12_000) {
                    CurtidaProduto.ehControle(it) && CurtidaProduto.jaCurtido(it)
                }
                assertTrue(CurtidaProduto.jaCurtido(final))
                svc.salvarScreenshotEvidencia("renovacao-curtida-depois")
                assertEquals("O teste não deve alterar a postagem", postagemAntes, dao.postagemDoProduto(id))
                println("RENOVACAO_CURTIDA_OK produto=$id estados=$estados publicacao=false")
            } finally {
                observador.cancelAndJoin()
                // Se o teste for interrompido entre os dois toques, restaura o estado curtido inicial.
                val nos = ui.todosNos()
                if (paginaCorreta(nos)) nos.firstOrNull(CurtidaProduto::ehControle)?.let {
                    if (!CurtidaProduto.jaCurtido(it)) {
                        ui.tocar(it)
                        ui.esperar("Não foi possível restaurar a curtida inicial.", 12_000) { n ->
                            CurtidaProduto.ehControle(n) && CurtidaProduto.jaCurtido(n)
                        }
                    }
                }
                svc.ocultarPopupTrabalho()
            }
        }
    }
}
