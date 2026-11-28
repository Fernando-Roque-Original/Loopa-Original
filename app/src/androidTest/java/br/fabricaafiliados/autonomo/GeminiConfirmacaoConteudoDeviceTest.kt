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

/** Opt-in: não aceita Share em teste de rascunho, pois o aceite também pode consumir geração. */
class GeminiConfirmacaoConteudoDeviceTest {
    private suspend fun servico(): ShopeeAutoPosterService {
        val inst = InstrumentationRegistry.getInstrumentation(); val c = inst.targetContext
        val automation = inst.getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        val existentes = Settings.Secure.getString(c.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            .orEmpty().split(":").filter { it.isNotBlank() && it != "null" }
        val componente = requireNotNull(existentes.firstOrNull { ComponentName.unflattenFromString(it)?.className == ShopeeAutoPosterService::class.java.name })
        for (valor in listOf(existentes.filter { it != componente }, existentes)) {
            val lista = valor.joinToString(":"); check(lista.all { it.isLetterOrDigit() || it in ".:/_" })
            val cmd = if (lista.isEmpty()) "settings delete secure enabled_accessibility_services" else "settings put secure enabled_accessibility_services $lista"
            ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(cmd)).use { it.readBytes() }
        }
        return withTimeout(20_000) {
            while (ShopeeAutoPosterService.instancia?.prontoParaMacros() != true || ShopeeAutoPosterService.instancia?.estaOcupado() == true) delay(200)
            requireNotNull(ShopeeAutoPosterService.instancia)
        }
    }
    @Test fun identificaAvisoRealSemAceitarNemEnviar() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("verificarAvisoGemini") == "true")
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val dao = FabricaDb.obter(c).dao()
        check(dao.producaoAtual() == null && dao.paraPreparar().isEmpty())
        val antes = dao.todasPostagens().associate { it.id to it.estado }
        val svc = servico()
        withContext(Dispatchers.Main) {
            val ui = FlowInterface(svc, GeminiAutomatico.PACOTE)
            assertTrue(MonitorGemini.temConfirmacaoShare(ui.todosNos()))
            assertNull(EnvioGemini.localizar(ui.todosNos()))
            try { ui.verificarConfirmacaoEnvioGemini(); fail("Deve devolver o aceite ao executor.") }
            catch (e: ConfirmacaoEnvioGemini) { assertEquals(MonitorGemini.botaoConfirmarShare(ui.todosNos()), e.botao) }
            assertTrue(MonitorGemini.temConfirmacaoShare(ui.todosNos()))
            println("AVISO_GEMINI_RECONHECIDO_SEM_CLIQUE")
        }
        assertEquals(antes, dao.todasPostagens().associate { it.id to it.estado })
    }
    @Test fun retomaResultadoExistenteEEntregaNaConferenciaSemNovoPedido() = runBlocking {
        val id = InstrumentationRegistry.getArguments().getString("recuperarVideoGemini")?.toLong()
        assumeTrue(id != null)
        val c = InstrumentationRegistry.getInstrumentation().targetContext
        val dao = FabricaDb.obter(c).dao()
        check(dao.producaoAtual() == null && dao.paraPreparar().isEmpty())
        val postagem = requireNotNull(dao.postagem(id!!))
        val p = requireNotNull(FlowRepositorio.carregar(c, id)); val s = requireNotNull(FlowAutoStore.obter(c, id))
        check(postagem.estado == Estado.ERRO.name && postagem.aprovadaEm == null && postagem.horario == null)
        check(p.motor == "gemini" && s.versaoPacote == p.versao && !s.cancelada)
        val cena = s.cenas.single(); check(cena.fase in setOf(FaseCenaFlow.ENVIO_ARMADO, FaseCenaFlow.GERANDO, FaseCenaFlow.RESULTADO))
        val svc = servico()
        withContext(Dispatchers.Main) {
            val ns = FlowInterface(svc, GeminiAutomatico.PACOTE).todosNos()
            assertTrue(ControlesImagemGemini.pedidoVisivel(ns, cena.projeto))
            assertEquals(EstadoMonitorGemini.VideoPronto, MonitorGemini.avaliar(ns))
        }
        FlowAutoStore.alterar(c, id, p.versao) { it.copy(ultimoErro = null) }
        check(dao.mudarEstado(id, Estado.ERRO.name, Estado.AGUARDANDO_FLOW.name, "Recuperando vídeo já gerado no Gemini para conferência.", System.currentTimeMillis()) == 1)
        withContext(Dispatchers.Main) { check(svc.iniciarFlow(id)) }
        withTimeout(20 * 60_000L) {
            var anterior = ""
            while (true) {
                val atual = requireNotNull(dao.postagem(id))
                if (atual.estado != anterior) { println("RETOMADA_GEMINI id=$id estado=${atual.estado}"); anterior = atual.estado }
                check(atual.aprovadaEm == null && atual.horario == null && atual.publicadaEm == null)
                check(atual.estado != Estado.ERRO.name) { atual.detalhe.orEmpty() }
                if (atual.estado == Estado.PRONTO.name) {
                    assertNotNull(atual.videoUri)
                    val final = requireNotNull(FlowAutoStore.obter(c, id))
                    assertEquals(p.versao, final.versaoPacote)
                    assertEquals(cena.envioArmadoEm, final.cenas.single().envioArmadoEm)
                    withContext(Dispatchers.Main) { c.startActivity(ConclusaoVideo.intent(c, id)) }
                    println("CONFIRMACAO_GEMINI_CONFERENCIA_OK id=$id reciboOriginalPreservado=true")
                    break
                }
                delay(1000)
            }
        }
    }
}
