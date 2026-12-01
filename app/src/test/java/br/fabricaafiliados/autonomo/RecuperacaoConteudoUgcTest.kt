package br.fabricaafiliados.autonomo

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class RecuperacaoConteudoUgcTest {
    private val titulo = "Caixa de Som Retrô Portátil 360° Som Surround com USB / TF / AUX"
    private fun valido(): JSONObject {
        val cenas = listOf(CenaNarracao("Caixa de som pra sua mesa?", "curioso"),
            CenaNarracao("Você escolhe onde apoiar a caixinha e combina o espaço com sua rotina.", "processo"),
            CenaNarracao(RoteiroUgc.CTA, "conclusao"))
        return JSONObject().put("roteiro", cenas.joinToString(" ") { it.texto })
            .put("legenda", "Caixa de som para sua mesa #som #casa")
            .put("prompt_visual", "Use only the attached photographs of this exact product and its photographed views.")
            .put("direcao_voz", "Voz feminina PT-BR próxima e confiante.")
            .put("cenas", PlanoNarracao.json(cenas))
    }
    private fun curto() = valido().put("roteiro", "Caixa de som. Clica no carrinho.")
        .put("cenas", PlanoNarracao.json(listOf(CenaNarracao("Caixa de som."), CenaNarracao("Clica no carrinho."))))

    @Test fun instrucaoTecnicaProibidaEReparadaSemOutraChamadaNemAlterarFala() = runBlocking {
        val resposta = valido().put("prompt_visual", "Use the attached photographs. No prices, discounts or coupons.")
            .put("direcao_voz", "Voz de promoção imperdível.")
        var chamadas = 0
        val c = RecuperacaoConteudoUgc.executar(titulo, listOf(FonteConteudoUgc("principal", { _, _ -> chamadas++; resposta })))
        assertEquals(1, chamadas)
        assertEquals(resposta.getString("roteiro"), c.roteiro)
        assertEquals(PlanoNarracao.deJson(resposta.getJSONArray("cenas")), c.cenas)
        assertEquals(RecuperacaoConteudoUgc.VISUAL_SEGURO, c.promptVisual)
        assertEquals(RecuperacaoConteudoUgc.VOZ_SEGURA, c.direcaoVoz)
        RegrasUgc.validarGerado(c, titulo)
    }
    @Test fun corrigeFalaCurtaAutomaticamenteComRespostaAnteriorEProgresso() = runBlocking {
        val anterior = curto()
        var chamadas = 0
        val mensagens = mutableListOf<String>()
        val c = RecuperacaoConteudoUgc.executar(titulo, listOf(FonteConteudoUgc("principal", { erro, recebido ->
            chamadas++
            if (chamadas == 1) { assertNull(erro); assertNull(recebido); anterior }
            else { assertTrue(erro.orEmpty().contains("palavras")); assertSame(anterior, recebido); valido() }
        })), progresso = { mensagens += it })
        assertEquals(valido().getString("roteiro"), c.roteiro)
        assertEquals(2, chamadas)
        assertTrue(mensagens.last().contains("Corrigindo conteúdo automaticamente"))
    }
    @Test fun falhaDeValidacaoRepetidaAcionaProximoProvedorComContexto() = runBlocking {
        val chamadas = mutableListOf<String>()
        val c = RecuperacaoConteudoUgc.executar(titulo, listOf(
            FonteConteudoUgc("principal", { _, _ -> chamadas += "principal"; curto() }),
            FonteConteudoUgc("fallback", { erro, anterior ->
                chamadas += "fallback"
                assertNotNull(erro); assertNotNull(anterior)
                valido()
            })))
        assertEquals(listOf("principal", "principal", "fallback"), chamadas)
        RegrasUgc.validarGerado(c, titulo)
    }
    @Test fun promocaoNaFalaNaoESilenciadaPorUmaCorrecaoTecnica() = runBlocking {
        val promocional = valido().put("roteiro", "Caixa de som barata. Clica no carrinho.")
            .put("cenas", PlanoNarracao.json(listOf(CenaNarracao("Caixa de som barata. Clica no carrinho."))))
        var chamadas = 0
        val c = RecuperacaoConteudoUgc.executar(titulo, listOf(FonteConteudoUgc("principal", { erro, _ ->
            chamadas++
            if (chamadas == 1) promocional else {
                assertTrue(erro.orEmpty().contains("Campo roteiro"))
                assertTrue(erro.orEmpty().contains("barata"))
                valido()
            }
        })))
        assertEquals(2, chamadas)
        assertEquals(valido().getString("roteiro"), c.roteiro)
    }
    @Test fun limiteGlobalInterrompeSemAceitarConteudoInvalido() = runBlocking {
        var chamadas = 0
        val fontes = (1..10).map { FonteConteudoUgc("IA $it", { _, _ -> chamadas++; curto() }) }
        try { RecuperacaoConteudoUgc.executar(titulo, fontes); fail("Não pode liberar conteúdo inválido") }
        catch (e: IllegalStateException) { assertTrue(e.message.orEmpty().contains("após 6 tentativa")) }
        assertEquals(6, chamadas)
    }
    @Test fun falhaDeConexaoPulaProvedorSemRepetirEConservaFallback() = runBlocking {
        var falhas = 0; var chamadas = 0
        val c = RecuperacaoConteudoUgc.executar(titulo, listOf(
            FonteConteudoUgc("fora", { _, _ -> chamadas++; throw java.net.SocketTimeoutException("timeout") }, { falhas++ }),
            FonteConteudoUgc("disponível", { _, _ -> chamadas++; valido() })))
        assertEquals(2, chamadas); assertEquals(1, falhas)
        RegrasUgc.validarGerado(c, titulo)
    }
    @Test fun cancelamentoNaoContinuaCorrigindoNemChamaOutroProvedor() = runBlocking {
        var chamadas = 0
        try {
            RecuperacaoConteudoUgc.executar(titulo, listOf(
                FonteConteudoUgc("primeiro", { _, _ -> throw CancellationException("Cancelado pelo operador") }),
                FonteConteudoUgc("segundo", { _, _ -> chamadas++; valido() })))
            fail("Deve propagar cancelamento")
        } catch (_: CancellationException) {}
        assertEquals(0, chamadas)
    }
    @Test fun cenasMalformadasTambemGeramCorrecaoAutomatica() = runBlocking {
        var chamadas = 0
        val c = RecuperacaoConteudoUgc.executar(titulo, listOf(FonteConteudoUgc("principal", { erro, _ ->
            chamadas++
            if (chamadas == 1) valido().put("cenas", org.json.JSONArray().put("formato incorreto"))
            else { assertNotNull(erro); valido() }
        })))
        assertEquals(2, chamadas)
        assertEquals(c.roteiro, c.cenas.joinToString(" ") { it.texto })
    }
    @Test fun conteudoAprovadoPermaneceInteiroSemAcionarOutraIa() = runBlocking {
        val original = valido()
        val c = RecuperacaoConteudoUgc.executar(titulo, listOf(
            FonteConteudoUgc("primeiro", { _, _ -> original }),
            FonteConteudoUgc("segundo", { _, _ -> error("Não deve ser chamado") })))
        assertEquals(original.getString("prompt_visual"), c.promptVisual)
        assertEquals(original.getString("direcao_voz"), c.direcaoVoz)
        assertEquals(original.getString("roteiro"), c.roteiro)
        assertEquals(original.getString("legenda"), c.legenda)
    }
}
