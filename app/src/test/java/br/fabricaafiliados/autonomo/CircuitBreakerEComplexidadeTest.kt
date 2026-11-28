package br.fabricaafiliados.autonomo

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.InterruptedIOException
import java.net.SocketTimeoutException

class CircuitBreakerEComplexidadeTest {

    @Before
    fun limparAntes() = CircuitBreakerIa.limparTudo()

    @After
    fun limparDepois() = CircuitBreakerIa.limparTudo()

    @Test fun aplicaCooldownApenasPara429_5xxETimeout() {
        assertTrue(CircuitBreakerIa.deveAplicarCooldown(FalhaHttpIaException(429, "HTTP 429"), 429))
        assertTrue(CircuitBreakerIa.deveAplicarCooldown(FalhaHttpIaException(500, "HTTP 500"), 500))
        assertTrue(CircuitBreakerIa.deveAplicarCooldown(FalhaHttpIaException(503, "HTTP 503"), 503))
        assertTrue(CircuitBreakerIa.deveAplicarCooldown(SocketTimeoutException("Read timed out")))
        assertTrue(CircuitBreakerIa.deveAplicarCooldown(InterruptedIOException("timeout")))
        assertTrue(CircuitBreakerIa.deveAplicarCooldown(IllegalStateException("O provedor retornou HTTP 502.")))

        assertFalse(CircuitBreakerIa.deveAplicarCooldown(FalhaHttpIaException(400, "HTTP 400"), 400))
        assertFalse(CircuitBreakerIa.deveAplicarCooldown(FalhaHttpIaException(401, "HTTP 401"), 401))
        assertFalse(CircuitBreakerIa.deveAplicarCooldown(IllegalArgumentException("JSON inválido")))
    }

    @Test fun pulaSlotsEmCooldownPorCincoMinutosELiberaAposExpirar() {
        val t0 = 1_000_000L
        CircuitBreakerIa.registrarFalhaTransitoria(SlotIa.RIVER, "HTTP 429", agoraMs = t0)
        assertTrue(CircuitBreakerIa.emCooldown(SlotIa.RIVER, t0 + 60_000L))
        assertFalse(CircuitBreakerIa.emCooldown(SlotIa.GEMINI, t0 + 60_000L))

        val cadeia = listOf(SlotIa.RIVER to "river", SlotIa.GEMINI to "gemini", SlotIa.GROQ to "groq")
        val selecionada = CircuitBreakerIa.selecionarCadeia(cadeia, t0 + 60_000L)
        assertEquals(listOf(SlotIa.GEMINI, SlotIa.GROQ), selecionada.map { it.first })

        // Após 5 minutos completos, River volta automaticamente
        val aposCooldown = CircuitBreakerIa.selecionarCadeia(cadeia, t0 + CircuitBreakerIa.COOLDOWN_MS)
        assertEquals(listOf(SlotIa.RIVER, SlotIa.GEMINI, SlotIa.GROQ), aposCooldown.map { it.first })
    }

    @Test fun quandoTodosEstaoEmCooldownTentaNovamentePeloQueVenceAntes() {
        val t0 = 2_000_000L
        CircuitBreakerIa.registrarFalhaTransitoria(SlotIa.RIVER, "HTTP 429", agoraMs = t0 + 20_000L)
        CircuitBreakerIa.registrarFalhaTransitoria(SlotIa.GEMINI, "HTTP 503", agoraMs = t0)
        CircuitBreakerIa.registrarFalhaTransitoria(SlotIa.GROQ, "timeout", agoraMs = t0 + 10_000L)

        val cadeia = listOf(SlotIa.RIVER to "r", SlotIa.GEMINI to "g", SlotIa.GROQ to "q")
        val selecionada = CircuitBreakerIa.selecionarCadeia(cadeia, t0 + 30_000L)
        assertEquals(listOf(SlotIa.GEMINI, SlotIa.GROQ, SlotIa.RIVER), selecionada.map { it.first })
    }

    @Test fun sucessoLimpaCooldownEAtualizaResumoStatus() {
        val t0 = 3_000_000L
        CircuitBreakerIa.registrarFalhaTransitoria(SlotIa.RIVER, "HTTP 429", agoraMs = t0)
        CircuitBreakerIa.registrarSucesso(SlotIa.GEMINI, agoraMs = t0 + 1_000L)

        assertEquals(SlotIa.GEMINI, CircuitBreakerIa.ultimoProvedorRespondente)
        val resumo = CircuitBreakerIa.resumoStatus(t0 + 2_000L).orEmpty()
        assertTrue(resumo.contains("Última resposta: Gemini"))
        assertTrue(resumo.contains("Cooldown: River"))

        CircuitBreakerIa.registrarSucesso(SlotIa.RIVER, agoraMs = t0 + 3_000L)
        assertFalse(CircuitBreakerIa.emCooldown(SlotIa.RIVER, t0 + 4_000L))
        assertEquals("Última resposta: River", CircuitBreakerIa.resumoStatus(t0 + 4_000L))
    }

    @Test fun roteiaProdutosDeComplexidadeAltaDiretoParaLocalGeminiOuLocal() {
        val ordemPadrao = listOf("flow", "gemini", OrdemGeracao.MOTOR_LOCAL_GEMINI, "local")

        // Complexidade ALTA com auto ativo e sem método travado -> pula Flow/Gemini
        assertEquals(
            listOf(OrdemGeracao.MOTOR_LOCAL_GEMINI, "local"),
            OrdemGeracao.aplicarPreferenciaComplexidade(
                ordemBase = ordemPadrao,
                metodoEspecifico = null,
                complexidade = ComplexidadeVisual.ALTA,
                autoLocalComplexos = true,
            ),
        )

        // Com local_gemini desativado -> vai direto para local
        assertEquals(
            listOf("local"),
            OrdemGeracao.aplicarPreferenciaComplexidade(
                ordemBase = listOf("flow", "gemini", "local"),
                metodoEspecifico = null,
                complexidade = ComplexidadeVisual.ALTA,
                autoLocalComplexos = true,
                desativados = setOf(OrdemGeracao.MOTOR_LOCAL_GEMINI),
            ),
        )

        // Operador travou Flow -> respeita escolha explícita
        assertEquals(
            listOf("flow"),
            OrdemGeracao.aplicarPreferenciaComplexidade(
                ordemBase = listOf("flow"),
                metodoEspecifico = "flow",
                complexidade = ComplexidadeVisual.ALTA,
                autoLocalComplexos = true,
            ),
        )

        // Switch desligado ou complexidade BAIXA/MEDIA -> mantém ordem normal
        assertEquals(
            ordemPadrao,
            OrdemGeracao.aplicarPreferenciaComplexidade(ordemPadrao, null, ComplexidadeVisual.ALTA, autoLocalComplexos = false),
        )
        assertEquals(
            ordemPadrao,
            OrdemGeracao.aplicarPreferenciaComplexidade(ordemPadrao, null, ComplexidadeVisual.BAIXA, autoLocalComplexos = true),
        )
        assertEquals(
            ordemPadrao,
            OrdemGeracao.aplicarPreferenciaComplexidade(ordemPadrao, null, ComplexidadeVisual.MEDIA, autoLocalComplexos = true),
        )
    }

    @Test fun converteTextoDeComplexidadeVisualComFallbackSeguro() {
        assertEquals(ComplexidadeVisual.ALTA, ComplexidadeVisual.deTexto("ALTA"))
        assertEquals(ComplexidadeVisual.ALTA, ComplexidadeVisual.deTexto("high"))
        assertEquals(ComplexidadeVisual.BAIXA, ComplexidadeVisual.deTexto("baixa"))
        assertEquals(ComplexidadeVisual.MEDIA, ComplexidadeVisual.deTexto("MEDIA"))
        assertEquals(ComplexidadeVisual.MEDIA, ComplexidadeVisual.deTexto(""))
        assertEquals(ComplexidadeVisual.MEDIA, ComplexidadeVisual.deTexto(null))
    }
}
