package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class RegrasTest {
    private val base = ConteudoUgc(
        "Ganhe espaço na mesa com este suporte. Deixe o fone sempre à mão e libere sua bancada. Clica no carrinho laranja aqui embaixo.",
        "Suporte para fone na mesa #setup #organizacao",
        "First-person kinetic demonstration showing only hands holding the product."
    )

    @Test fun naoRejeitaRoteiroPelaContagemDePalavras() {
        RegrasUgc.validar(base.copy(roteiro = "Veja. Clica no carrinho laranja aqui embaixo"))
        RegrasUgc.validar(base.copy(roteiro = "Veja os detalhes deste suporte. ".repeat(20) + "Clica no carrinho laranja aqui embaixo"))
    }

    @Test fun aceitaConteudoValido() = RegrasUgc.validar(base)

    @Test fun aceitaConteudoValidoComTitulo() =
        RegrasUgc.validar(base, "Suporte para fone de mesa ajustavel")

    @Test fun bloqueiaLegendaComNomeGenerico() {
        // O caso real: o anuncio era "Organizador Movel Com 4 Prateleiras..."
        // mas a legenda dizia "Organizador multiuso", entao nao casava com o
        // produto vinculado no video.
        val generica = base.copy(legenda = "Organizador multiuso para sua casa #casa #organizacao")
        val e = assertThrows(IllegalArgumentException::class.java) {
            RegrasUgc.validar(generica, "Organizador Movel Com 4 Prateleiras Para Diversos Itens")
        }
        assertTrue("mensagem pouco clara: ${e.message}", e.message!!.contains("não cita o produto"))
    }

    @Test fun tituloNuloNaoExigeNome() = RegrasUgc.validar(base, null)

    @Test fun bloqueiaPrecoEmojiEHashtagExtra() {
        for (texto in listOf("Por 12 reais #fone #setup", "Suporte 🎧 #fone #setup", "Suporte #fone #a #b #c")) {
            assertThrows(IllegalArgumentException::class.java) { RegrasUgc.validar(base.copy(legenda = texto)) }
        }
        assertThrows(IllegalArgumentException::class.java) { RegrasUgc.validar(base.copy(roteiro = "Olá! " + base.roteiro)) }
    }

    @Test fun cabecalhoDeVozNaoPodeSerNarrado() {
        val erro = assertThrows(IllegalArgumentException::class.java) {
            RegrasUgc.validar(base.copy(roteiro = "Voz masculina: " + base.roteiro))
        }
        assertTrue(erro.message.orEmpty().contains("cabeçalho separado"))
        RegrasUgc.validar(base.copy(direcaoVoz = "Voz PT-BR, tom ágil, nicho tech"))
    }

    @Test fun calculaQuinzeHorariosSemSairDaJanela() {
        val dia = LocalDate.of(2026, 11, 8)
        val fuso = ZoneId.of("America/Bahia")
        for (seed in 0L..30) {
            val agenda = Agenda.horarios(dia, fuso, seed)
            assertEquals(15, agenda.distinct().size)
            assertEquals(agenda, Agenda.horarios(dia, fuso, seed))
            assertTrue(agenda.zipWithNext().all { (a, b) -> b - a in 30 * 60_000L..90 * 60_000L })
            assertTrue(agenda.all { Instant.ofEpochMilli(it).atZone(fuso).hour in 8..22 })
        }
    }

    @Test fun quantidadeDiariaConfiguravelAjustaHorariosNaJanela() {
        val dia = LocalDate.of(2026, 11, 8)
        val fuso = ZoneId.of("America/Bahia")
        for (qtd in listOf(1, 2, 5, 10, 15, 20, 30)) {
            val agenda = Agenda.horarios(dia, fuso, 42L, qtd)
            assertEquals("Quantidade $qtd", qtd, agenda.distinct().size)
            assertEquals(agenda, Agenda.horarios(dia, fuso, 42L, qtd))
            assertTrue("Ordem crescente para $qtd", agenda.zipWithNext().all { (a, b) -> b > a })
            assertTrue("Dentro de 08h..22h para $qtd", agenda.all { Instant.ofEpochMilli(it).atZone(fuso).hour in 8..22 })
        }
    }

    @Test fun replanejamentoDoRestanteDoDiaRespeitaMargemEFimDoExpediente() {
        val dia = LocalDate.of(2026, 11, 8)
        val fuso = ZoneId.of("America/Bahia")
        val meioDia = dia.atTime(12, 0).atZone(fuso).toInstant().toEpochMilli()
        val slots = Agenda.horariosRestantes(meioDia, dia, fuso, quantidade = 5)
        assertEquals(5, slots.size)
        assertTrue(slots.first() >= meioDia + 20 * 60_000L)
        assertTrue(slots.zipWithNext().all { (a, b) -> b - a >= 20 * 60_000L })
        assertTrue(slots.last() <= dia.atTime(22, 50).atZone(fuso).toInstant().toEpochMilli())

        val quaseFim = dia.atTime(22, 10).atZone(fuso).toInstant().toEpochMilli()
        val poucos = Agenda.horariosRestantes(quaseFim, dia, fuso, quantidade = 5)
        assertEquals(2, poucos.size)

        val muitoTarde = dia.atTime(22, 35).atZone(fuso).toInstant().toEpochMilli()
        assertTrue(Agenda.horariosRestantes(muitoTarde, dia, fuso, quantidade = 5).isEmpty())
    }

    @Test fun aceitaProdutoERejeitaDominiosFalsos() {
        val produto = LinkShopee.doTexto("Confira https://shopee.com.br/coisa-i.123.456?abc=1.")
        assertEquals("https://shopee.com.br/product/123/456", produto.toString())
        assertNull(LinkShopee.doTexto("https://shopee.com.br.exemplo.net/product/1/2"))
    }
}
