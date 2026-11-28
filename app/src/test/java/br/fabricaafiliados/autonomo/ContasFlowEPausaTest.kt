package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test
import kotlin.random.Random

class ContasFlowEPausaTest {
    private fun no(
        indice: Int,
        desc: String = "",
        texto: String = "",
        clickable: Boolean = true,
    ) = CandidatoNo(
        indice = indice,
        texto = texto,
        contentDesc = desc,
        hintText = "",
        resourceId = "",
        className = "android.view.View",
        clickable = clickable,
        editable = false,
        visible = true,
        enabled = true,
        caixa = CaixaPx(0, 0, 200, 80),
    )

    @Test fun rotacaoContasFlowPriorizaGoogleOneEIgnoraEsgotadasSemExporEmail() {
        val nos = listOf(
            no(0, desc = "Usar Conta Um conta1@gmail.com"),
            no(1, desc = "Usar Conta Pro pro@gmail.com Google One"),
            no(2, desc = "Usar Conta Tres tres@gmail.com"),
        )
        val opcoes = RotacaoContasFlow.extrairOpcoes(nos)
        assertEquals(3, opcoes.size)
        assertFalse(opcoes.any { it.chave.contains("@") })

        val primeira = RotacaoContasFlow.escolherProxima(opcoes, emptySet())
        assertEquals(opcoes[1].chave, primeira?.chave)

        val segunda = RotacaoContasFlow.escolherProxima(opcoes, setOf(opcoes[1].chave))
        assertEquals(opcoes[0].chave, segunda?.chave)

        assertNull(RotacaoContasFlow.escolherProxima(opcoes, opcoes.map { it.chave }.toSet()))
    }

    @Test fun pausaAcaoRespeitaLimitesEEscala() {
        val rng = Random(42)
        repeat(30) {
            val v = PausaAcao.sortear(500L, 1_500L, rng)
            assertTrue(v in 500L..1_500L)
        }
        assertEquals(500L, PausaAcao.sortear(500L, 500L, rng))
        assertEquals(1_000L, PausaAcao.aplicarEscala(1_000L, 1.0f))
        assertEquals(600L, PausaAcao.aplicarEscala(1_000L, 0.2f)) // clamp em 0.60x
        assertEquals(2_000L, PausaAcao.aplicarEscala(1_000L, 3.0f)) // clamp em 2.00x
    }

    @Test fun controlesFlowReconheceSeletorModeloEmVersoesNovasDoFlow() {
        assertTrue(ControlesFlow.seletorModelo(no(0, desc = "Veo 3.1 - Fast")))
        assertTrue(ControlesFlow.seletorModelo(no(1, desc = "Animar\n9:16 · x1")))
        assertTrue(ControlesFlow.seletorModelo(no(2, desc = "Vídeo\n9:16 · x1")))
        assertFalse(ControlesFlow.seletorModelo(no(3, desc = "Gerar")))
    }

    @Test fun rotacaoContasFlowSuportaAlvoProativoEInglesEListaPermitida() {
        val nos = listOf(
            no(0, desc = "Use Account One alpha@gmail.com"),
            no(1, desc = "Use Account Two beta@gmail.com Google One"),
            no(2, desc = "Usar Conta Tres gamma@gmail.com"),
        )
        val opcoes = RotacaoContasFlow.extrairOpcoes(nos)
        assertEquals(3, opcoes.size)

        val alvoDireto = RotacaoContasFlow.escolherProxima(
            opcoes = opcoes,
            esgotadas = emptySet(),
            emailAlvo = "alpha@gmail.com",
        )
        assertEquals(RotacaoContasFlow.chave("alpha@gmail.com"), alvoDireto?.chave)

        val filtradaPermitida = RotacaoContasFlow.escolherProxima(
            opcoes = opcoes,
            esgotadas = emptySet(),
            permitidas = setOf(RotacaoContasFlow.chave("gamma@gmail.com")),
        )
        assertEquals(RotacaoContasFlow.chave("gamma@gmail.com"), filtradaPermitida?.chave)
    }
}
