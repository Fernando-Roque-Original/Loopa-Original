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
import java.io.File

/** Opt-in: usa Storyboard já existente, prepara Animar e fecha; nunca toca em Gerar. */
class FlowStoryboardAgrupadoDeviceTest {
    @Test fun reconheceResultadoNoGrupoEPreparaVideoSemPedirNovaGeracao() = runBlocking {
        val projeto = InstrumentationRegistry.getArguments().getString("projetoStoryboard")
        assumeTrue(!projeto.isNullOrBlank())
        val inst = InstrumentationRegistry.getInstrumentation(); val c = inst.targetContext
        val dao = FabricaDb.obter(c).dao()
        check(dao.producaoAtual() == null && dao.paraPreparar().isEmpty()) { "Aguarde a produção atual antes do teste de interface." }
        val estadosAntes = dao.todasPostagens().associate { it.id to it.estado }
        val automation = inst.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val existentes = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty().split(":").filter { it.isNotBlank() && it != "null" }
        val componente = requireNotNull(existentes.firstOrNull {
            ComponentName.unflattenFromString(it)?.className == ShopeeAutoPosterService::class.java.name
        })
        for (valor in listOf(existentes.filter { it != componente }, existentes)) {
            val lista = valor.joinToString(":")
            check(lista.all { it.isLetterOrDigit() || it in ".:/_" })
            val cmd = if (lista.isEmpty()) "settings delete secure enabled_accessibility_services" else "settings put secure enabled_accessibility_services $lista"
            ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(cmd)).use { it.readBytes() }
        }
        val svc = withTimeout(20_000) {
            while (ShopeeAutoPosterService.instancia?.prontoParaMacros() != true || ShopeeAutoPosterService.instancia?.estaOcupado() == true) delay(200)
            requireNotNull(ShopeeAutoPosterService.instancia)
        }
        withContext(Dispatchers.Main) {
            val ui = FlowInterface(svc)
            try {
                ui.projeto(requireNotNull(projeto), criarSeAusente = false)
                ui.imagens()
                val id = Regex("^FAB([1-9][0-9]*)-").find(projeto)!!.groupValues[1]
                val referencia = File(c.filesDir, "flow/$id/referencia-flow-0.txt").readText().trim()
                val resultado = ui.nos().single { RecursosFlow.valido(it) && RecursosFlow.novo(it.contentDesc, setOf(referencia)) }
                assertTrue(RecursosFlow.interpretar(resultado.contentDesc)!!.quantidade >= 2)
                ui.prepararVideoDeStoryboard("Show the exact referenced product in motion, preserving its real features. No text.", resultado.contentDesc)
                assertNotNull(ControlesFlow.botaoGerar(ui.nos()))
                assertTrue(ui.nos().any { it.editable && it.texto.contains("exact referenced product") })
                println("STORYBOARD_AGRUPADO_OK resultadoReconhecido=true itemCorreto=true videoPreparado=true pedidosEnviados=0")
            } finally {
                // Fecha somente o compositor de teste, preservando os recursos e a fila.
                ui.projeto(requireNotNull(projeto), criarSeAusente = false)
            }
        }
        assertEquals(estadosAntes, dao.todasPostagens().associate { it.id to it.estado })
    }
}
