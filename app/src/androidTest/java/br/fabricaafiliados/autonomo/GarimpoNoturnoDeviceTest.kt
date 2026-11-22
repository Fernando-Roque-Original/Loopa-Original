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
import org.json.JSONObject

/** Opt-in: navega, copia link e lê o anúncio. Não grava fila nem gera/publica vídeo. */
class GarimpoNoturnoDeviceTest {
    @Test fun listaRealAbreAnuncioNormalECopiaIdentidadeSemProduzir() = runBlocking {
        val inst = InstrumentationRegistry.getInstrumentation()
        assumeTrue(InstrumentationRegistry.getArguments().getString("permitirBuscaNoturna") == "true")
        val c = inst.targetContext
        val ui = inst.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val existentes = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty().split(":").filter { it.isNotBlank() && it != "null" }
        val componente = requireNotNull(existentes.firstOrNull {
            ComponentName.unflattenFromString(it)?.className == ShopeeAutoPosterService::class.java.name
        })
        for (valor in listOf(existentes.filter { it != componente }, existentes)) {
            val lista = valor.joinToString(":")
            check(lista.all { it.isLetterOrDigit() || it in ".:/_" })
            val cmd = if (lista.isEmpty()) "settings delete secure enabled_accessibility_services" else "settings put secure enabled_accessibility_services $lista"
            ParcelFileDescriptor.AutoCloseInputStream(ui.executeShellCommand(cmd)).use { it.readBytes() }
        }
        withContext(Dispatchers.Main) {
            val svc = withTimeout(15_000) {
                while (ShopeeAutoPosterService.instancia == null || ShopeeAutoPosterService.instancia?.estaOcupado() == true) delay(200)
                requireNotNull(ShopeeAutoPosterService.instancia)
            }
            try {
                svc.mostrarPopupTrabalho("Teste da busca noturna", "Somente leitura; sem produção/publicação")
                val produto = withTimeout(6 * 60_000L) { GarimpoNoturno.buscar(svc, AgendaNoturna.INTERVALO_MS) {} }
                assertNotNull("A lista real precisa trazer um produto novo elegível.", produto)
                val resultado = requireNotNull(produto)
                assertNotNull(resultado.produto.lojaId); assertNotNull(resultado.produto.itemId)
                assertTrue(resultado.produto.imagens != "[]")
                assertTrue(JSONObject(resultado.evidencia).getBoolean("anuncio_normal_confirmado"))
                assertNull(FabricaDb.obter(c).dao().produtoPelaCanonica(requireNotNull(resultado.produto.urlCanonica)))
                println("GARIMPO_NOTURNO_OK fonte=${JSONObject(resultado.evidencia).getString("fonte")} anuncio=${resultado.produto.urlCanonica} sem_producao=true")
                svc.salvarScreenshotEvidencia("garimpo-noturno-sem-producao")
                Unit
            } finally { svc.ocultarPopupTrabalho() }
        }
    }
}
