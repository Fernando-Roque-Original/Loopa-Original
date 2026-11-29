package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class RoteiroUgcTest {
    private fun conteudo(
        gancho: String = "Organizador pra separar os talheres?",
        detalhe: String = "São dois compartimentos pra manter cada tipo no seu lugar, sem misturar as peças na gaveta.",
        cta: String = RoteiroUgc.CTA,
    ): ConteudoUgc {
        val cenas = listOf(CenaNarracao(gancho, "curioso"), CenaNarracao(detalhe, "precisao"), CenaNarracao(cta, "conclusao"))
        return ConteudoUgc(cenas.joinToString(" ") { it.texto },
            "Organizador de talheres para gaveta #cozinha #organizacao",
            "Use only the photographed product and its supported views.",
            "Voz feminina PT-BR, conversa confiante, curiosidade na abertura e convite no fim.", cenas)
    }

    @Test fun novoConteudoPreservaFalaCompletaComCtaCurto() {
        val c = conteudo()
        RegrasUgc.validarGerado(c, "Organizador de Talheres Ajustável para Gavetas de Cozinha")
        assertEquals(c.roteiro, c.cenas.joinToString(" ") { it.texto })
        assertEquals("Clica no carrinho.", c.cenas.last().texto)
    }

    @Test fun kitMantemQuantidadeSemAlongarCta() {
        val c = conteudo("Seis copos pra montar sua mesa?",
            "As peças deste conjunto permitem separar uma bebida pra cada lugar na mesa, com o mesmo formato.")
            .copy(legenda = "Seis copos para compor a mesa #mesa #cozinha")
        RegrasUgc.validarGerado(c, "Kit 6 copos")
        assertThrows(IllegalArgumentException::class.java) {
            RegrasUgc.validarGerado(c.copy(legenda = "Quatro copos para compor a mesa #mesa #cozinha"), "Kit 6 copos")
        }
    }

    @Test fun rejeitaClichesEDepoimentoMesmoComCtaEDuracaoAdequados() {
        for (gancho in listOf("Você precisa conhecer esse organizador!", "Perfeito para você, esse organizador!",
            "Eu testei esse organizador na gaveta!", "Aqui em casa, esse organizador separa tudo!")) {
            val erro = assertThrows(IllegalArgumentException::class.java) { RegrasUgc.validarGerado(conteudo(gancho)) }
            assertTrue(erro.message.orEmpty(), erro.message.orEmpty().contains("genérica") || erro.message.orEmpty().contains("depoimento"))
        }
    }

    @Test fun naoAceitaLocucaoLongaNemFalaSemDesenvolvimento() {
        for (detalhe in listOf("Veja.", "São dois compartimentos para separar os talheres na gaveta. ".repeat(5))) {
            val erro = assertThrows(IllegalArgumentException::class.java) { RoteiroUgc.validar(conteudo(detalhe = detalhe)) }
            assertTrue(erro.message.orEmpty().contains("18 a 32 palavras"))
        }
    }

    @Test fun exigeTresTrechosComGanchoBreveEDesenvolvimentoAntesDoConvite() {
        val c = conteudo()
        assertThrows(IllegalArgumentException::class.java) { RoteiroUgc.validar(c.copy(cenas = emptyList())) }
        assertThrows(IllegalArgumentException::class.java) {
            RoteiroUgc.validar(c.copy(cenas = listOf(CenaNarracao(c.roteiro))))
        }
        val longo = conteudo("Esse organizador para talheres tem dois compartimentos para separar cada tipo?", "Você escolhe onde colocar cada peça na gaveta.")
        assertTrue(assertThrows(IllegalArgumentException::class.java) { RoteiroUgc.validar(longo) }.message.orEmpty().contains("gancho"))
        val curto = conteudo(detalhe = "São dois compartimentos separados.")
        assertThrows(IllegalArgumentException::class.java) { RoteiroUgc.validar(curto) }
    }

    @Test fun naoLeInstrucoesNemTrocaOCtaNaGeracaoNova() {
        for (detalhe in listOf("[pausa] São dois compartimentos pra separar cada tipo de talher e manter as peças no lugar.",
            "Detalhe: são dois compartimentos pra separar cada tipo de talher e manter as peças no lugar.")) {
            assertTrue(assertThrows(IllegalArgumentException::class.java) {
                RoteiroUgc.validar(conteudo(detalhe = detalhe))
            }.message.orEmpty().contains("somente palavras para locução"))
        }
        assertTrue(assertThrows(IllegalArgumentException::class.java) {
            RoteiroUgc.validar(conteudo(cta = "Clica no carrinho laranja aqui embaixo."))
        }.message.orEmpty().contains("CTA exato"))
    }

    @Test fun validacaoLegadaNaoAplicaRegrasEditoriaisNovas() {
        val antigo = conteudo().copy(roteiro = "Veja. Clica no carrinho laranja aqui embaixo.", cenas = emptyList())
        RegrasUgc.validar(antigo)
        PlanoNarracao.resolver(antigo.roteiro)
    }

    @Test fun multimodalETextoTemMesmaDirecaoComProvasDiferentes() {
        val r = FiltroRelevanciaProduto.avaliar("Organizador de talheres")
        val texto = ClienteIa.montarInstrucaoCriacao(r)
        val fotos = ClienteIa.montarInstrucaoCriacao(r, multimodal = true)
        assertTrue(texto.contains("Como você não recebeu a fotografia"))
        assertFalse(fotos.contains("Como você não recebeu a fotografia"))
        assertTrue(fotos.contains("Você RECEBEU a colagem"))
        listOf(texto, fotos).forEach {
            assertTrue(it.contains("22 a 28"))
            assertTrue(it.contains("Clica no carrinho."))
            assertFalse(it.contains("20 a 45 palavras"))
            assertFalse(it.contains("Termine exatamente com uma destas frases"))
        }
        val retry = ClienteIa.montarInstrucaoCriacao(r, erroAnterior = "Troque a frase genérica.")
        assertTrue(retry.contains("Atualize roteiro e cenas juntos"))
    }
}
