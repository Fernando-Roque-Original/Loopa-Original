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

    @Test fun rotacaoContasFlowNaoEscapaDasPermitidasENaoDeslogaSemAlternativa() {
        val nos = listOf(
            no(0, desc = "Usar Conta Um a@gmail.com"),
            no(1, desc = "Usar Conta Dois b@gmail.com"),
            no(2, desc = "Usar Conta Extra fora@gmail.com Google One"),
        )
        val opcoes = RotacaoContasFlow.extrairOpcoes(nos)
        val chaveA = RotacaoContasFlow.chave("a@gmail.com")
        val chaveB = RotacaoContasFlow.chave("b@gmail.com")
        val permitidas = setOf(chaveA, chaveB)

        // Quando todas as permitidas estão esgotadas, não escolhe conta fora da lista.
        assertNull(RotacaoContasFlow.escolherProxima(opcoes, esgotadas = setOf(chaveA, chaveB), permitidas = permitidas))
        assertFalse(RotacaoContasFlow.temOutraDisponivel(permitidas, esgotadas = setOf(chaveB), chaveAtual = chaveA))
        assertTrue(RotacaoContasFlow.temOutraDisponivel(permitidas, esgotadas = emptySet(), chaveAtual = chaveA))
        assertTrue(RotacaoContasFlow.temOutraDisponivel(emptySet(), esgotadas = setOf(chaveA), chaveAtual = chaveA))

        // Limite dinâmico acompanha quantidade de contas configuradas (ex.: 7 contas -> 6 trocas).
        assertEquals(4, RotacaoContasFlow.limiteTrocas(0))
        assertEquals(4, RotacaoContasFlow.limiteTrocas(3))
        assertEquals(4, RotacaoContasFlow.limiteTrocas(5))
        assertEquals(6, RotacaoContasFlow.limiteTrocas(7))
    }

    @Test fun rotacaoContasFlowReconheceTelaLoginEContaSelecionadaSemConfundirAvatar() {
        val telaBoasVindas = listOf(
            no(0, desc = "Google Flow", clickable = false),
            no(1, desc = "Criar com o Google Flow"),
        )
        assertTrue(RotacaoContasFlow.ehTelaLogin(telaBoasVindas))

        val telaHome = listOf(
            no(0, desc = "Google Flow", clickable = false),
            no(1, desc = "Usar avatar"),
            no(2, desc = "Novo"),
        )
        assertFalse(RotacaoContasFlow.ehTelaLogin(telaHome))
        assertTrue(RotacaoContasFlow.extrairOpcoes(telaHome).isEmpty())

        val menuAberto = listOf(
            no(0, desc = "Menu de contas aberto. Toque para fechar esse menu"),
            no(1, desc = "Pedro Paulo primeiro@gmail.com. Conta selecionada. 1 de 3, Menu de contas aberto. Toque para fechar esse menu"),
            no(2, desc = "Usar Segundo segundo@gmail.com Conta do Google One. 2 de 3"),
            no(3, desc = "Adicionar outra conta"),
            no(4, desc = "Continuar como Pedro Paulo"),
        )
        assertTrue(RotacaoContasFlow.ehTelaLogin(menuAberto))
        val opcoes = RotacaoContasFlow.extrairOpcoes(menuAberto)
        assertEquals(2, opcoes.size)
        assertEquals(RotacaoContasFlow.chave("primeiro@gmail.com"), opcoes[0].chave)
        assertTrue(opcoes[0].jaSelecionada)
        assertEquals(RotacaoContasFlow.chave("segundo@gmail.com"), opcoes[1].chave)
        assertFalse(opcoes[1].jaSelecionada)
        assertTrue(opcoes[1].googleOne)

        val alvoPrimeira = RotacaoContasFlow.escolherProxima(
            opcoes = opcoes,
            esgotadas = emptySet(),
            emailAlvo = "primeiro@gmail.com",
        )
        assertEquals(opcoes[0].chave, alvoPrimeira?.chave)
    }
}
