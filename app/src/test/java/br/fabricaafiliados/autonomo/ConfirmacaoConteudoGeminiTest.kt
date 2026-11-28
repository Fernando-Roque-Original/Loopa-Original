package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class ConfirmacaoConteudoGeminiTest {
    private fun no(i: Int, texto: String, id: String = "", clicavel: Boolean = false) = CandidatoNo(
        i, id, texto, "", "", "android.widget.Button", CaixaPx(100, i * 100, 900, i * 100 + 80),
        clickable = clicavel, editable = false, visible = true, enabled = true,
    )
    private val mensagem = no(1, "This content was automatically added from another app. Share it with Gemini?", "android:id/message")
    private val positivo = no(3, "Share", "android:id/button1", true)
    private val negativo = no(2, "Not now", "android:id/button2", true)
    private val enviarAoFundo = no(4, "", clicavel = true).copy(contentDesc = "Send")

    @Test fun avisoRealEmInglesBloqueiaEnviarAoFundoESelecionaSomenteShare() {
        val tela = listOf(mensagem, negativo, positivo, enviarAoFundo)
        assertEquals(positivo, MonitorGemini.botaoConfirmarShare(tela))
        assertNull(EnvioGemini.localizar(tela))
        assertEquals(enviarAoFundo, EnvioGemini.localizar(listOf(enviarAoFundo)))
    }
    @Test fun portuguesAceitaAppOuAplicativoSemConfundirAgoraNao() {
        val compartilhar = positivo.copy(texto = "Compartilhar")
        for (texto in listOf(
            "Este conteúdo foi adicionado automaticamente de outro app. Compartilhar com o Gemini?",
            "Este conteúdo foi adicionado automaticamente de outro aplicativo. Compartilhar com o Gemini?",
            "Esse conteúdo foi adicionado automaticamente por outro app. Compartilhar com o Gemini?",
            "Esse conteúdo foi adicionado automaticamente por outro aplicativo. Compartilhar com o Gemini?",
        )) {
            val tela = listOf(mensagem.copy(texto = texto), negativo.copy(texto = "Agora não"), compartilhar)
            assertEquals(compartilhar, MonitorGemini.botaoConfirmarShare(tela))
        }
    }
    @Test fun rotulosEmDescricaoTambemSaoReconhecidos() {
        val tela = listOf(mensagem.copy(texto = "", contentDesc = mensagem.texto),
            positivo.copy(texto = "", contentDesc = "Share"), negativo)
        assertNotNull(MonitorGemini.botaoConfirmarShare(tela))
    }
    @Test fun textoColadoRespostaOuAvisoInvisivelNaoAutorizaConfirmacao() {
        for (falso in listOf(mensagem.copy(editable = true), mensagem.copy(visible = false),
            mensagem.copy(resourceId = "app:id/assistant_robin_user_message_text"),
            mensagem.copy(resourceId = "app:id/assistant_robin_text"))) {
            assertFalse(MonitorGemini.temConfirmacaoShare(listOf(falso, positivo)))
            assertNull(MonitorGemini.botaoConfirmarShare(listOf(falso, positivo)))
        }
        assertNull(MonitorGemini.botaoConfirmarShare(listOf(positivo)))
    }
    @Test fun botaoPositivoInvalidoNaoAutorizaCliqueNemMesmoComIdButton1() {
        for (invalido in listOf(positivo.copy(texto = "Not now"), positivo.copy(texto = "Agora não"),
            positivo.copy(enabled = false), positivo.copy(visible = false), positivo.copy(clickable = false))) {
            assertNull(MonitorGemini.botaoConfirmarShare(listOf(mensagem, negativo, invalido)))
        }
    }
    @Test fun textoSoFicaConfirmadoDepoisQueModalSome() {
        val campo = no(4, "  meu texto\ncom anexos  ").copy(editable = true)
        assertFalse(MonitorGemini.promptConfirmado(listOf(mensagem, campo), "meu texto com anexos"))
        assertTrue(MonitorGemini.promptConfirmado(listOf(campo), "meu texto com anexos"))
        assertFalse(MonitorGemini.promptConfirmado(listOf(campo), "outro texto"))
    }
    @Test fun compartilhamentoPersisteEnvioEReaproveitaReciboJaArmado() {
        val sessao = SessaoFlowAuto.criar(314, 1000, 1)
        val cena = sessao.cenas.single().armarEnvio(100).armarCompartilhamento(200)
        val retomada = FlowAutoStore.decodificar(FlowAutoStore.codificar(sessao.atualizar(cena))).cenas.single()
        assertTrue(retomada.envioPorCompartilhamento)
        assertEquals(100L, retomada.envioArmadoEm)
        assertEquals(AcaoCenaFlow.OBSERVAR_GERACAO, retomada.proximaAcao)
        assertThrows(IllegalStateException::class.java) { retomada.armarEnvio(300) }
        val novo = sessao.cenas.single().armarCompartilhamento(400)
        assertTrue(novo.envioPorCompartilhamento)
        assertEquals(400L, novo.envioArmadoEm)
    }
    @Test fun reciboAntigoSemCampoDeCompartilhamentoContinuaCompativel() {
        val s = SessaoFlowAuto.criar(314, 1000, 1)
        val j = org.json.JSONObject(FlowAutoStore.codificar(s.atualizar(s.cenas.single().armarEnvio(100))))
        j.getJSONArray("cenas").getJSONObject(0).remove("envioPorCompartilhamento")
        assertFalse(FlowAutoStore.decodificar(j.toString()).cenas.single().envioPorCompartilhamento)
    }

}
