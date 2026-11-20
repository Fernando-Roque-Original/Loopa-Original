package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class EnvioGeminiTest {
    private fun no(indice: Int, caixa: CaixaPx, desc: String = "", id: String = "") = CandidatoNo(
        indice, id, "", desc, "", "android.view.View", caixa,
        clickable = false, editable = false, visible = true, enabled = true,
    )
    private val send = no(44, CaixaPx(877, 1326, 954, 1403), "Send")

    @Test fun composeNaoClicavelUsaRotuloIdentificadoDentroDoContainer() {
        val container = no(21, CaixaPx(849, 1298, 981, 1430), id =
            "com.google.android.googlequicksearchbox:id/assistant_robin_input_send_button_compose")
        assertEquals(send, EnvioGemini.localizar(listOf(container, send)))
    }
    @Test fun ausenteDesabilitadoOuInvisivelNaoAutorizaEnvio() {
        assertNull(EnvioGemini.localizar(emptyList()))
        assertNull(EnvioGemini.localizar(listOf(send.copy(enabled = false))))
        assertNull(EnvioGemini.localizar(listOf(send.copy(visible = false))))
        assertNull(EnvioGemini.localizar(listOf(send.copy(contentDesc = "Enviar feedback"))))
    }
    @Test fun doisBotoesSeparadosSaoRecusadosAntesDeArmarEnvio() {
        try {
            EnvioGemini.localizar(listOf(send, send.copy(indice = 45, caixa = CaixaPx(10, 10, 60, 60))))
            fail("Não deve escolher um envio arbitrariamente.")
        } catch (e: IllegalStateException) { assertTrue(e.message!!.contains("ambíguo")) }
    }
}
