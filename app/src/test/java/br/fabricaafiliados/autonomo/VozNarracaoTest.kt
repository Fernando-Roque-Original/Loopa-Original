package br.fabricaafiliados.autonomo

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class VozNarracaoTest {
    @Test fun identificadoresDasVozesESpeakersSaoEstaveis() {
        assertEquals(VozNarracao.DORA, VozNarracao.ler("pf_dora"))
        assertEquals(42, VozNarracao.DORA.speaker)
        assertEquals(43, VozNarracao.ALEX.speaker)
        assertEquals(VozNarracao.DUPLA, VozNarracao.ler("dora_alex"))
        assertEquals(VozNarracao.ANDROID, VozNarracao.ler("android"))
        assertEquals(VozNarracao.DORA, VozNarracao.ler("desconhecida"))
    }
    @Test fun duplaAlternaSemMudarAEscolhaOriginal() {
        val v = EscolhaVoz(VozNarracao.DUPLA, 1f)
        assertEquals(listOf(VozNarracao.DORA, VozNarracao.ALEX, VozNarracao.DORA), (0..2).map { v.paraCena(it).voz })
        assertEquals(VozNarracao.DUPLA, v.voz)
        assertEquals(RitmoVoz.EMOCIONAL, v.ritmo)
    }
    @Test fun cadenciaEmocionalSegueOClimaComLimitesEmTodosOsRitmos() {
        val fatores = mapOf(ClimaCena.CURIOSO to .93f, ClimaCena.PRECISAO to .91f,
            ClimaCena.PROCESSO to 1.03f, ClimaCena.TENSAO to 1.09f, ClimaCena.CONCLUSAO to .96f)
        fatores.forEach { (clima, fator) ->
            assertEquals(fator, EscolhaVoz(VozNarracao.DORA, 1f).paraCena(1, clima).velocidade, .0001f)
            RitmoVoz.entries.forEach { ritmo ->
                for (base in listOf(.8f, 1f, 1.25f)) {
                    assertTrue(EscolhaVoz(VozNarracao.ALEX, base, ritmo).paraCena(1, clima).velocidade in .8f..1.25f)
                }
            }
        }
        assertEquals(.8f, EscolhaVoz(VozNarracao.DORA, .8f).paraCena(0, ClimaCena.PRECISAO).velocidade, 0f)
        assertEquals(1.25f, EscolhaVoz(VozNarracao.ALEX, 1.25f).paraCena(1, ClimaCena.TENSAO).velocidade, 0f)
    }
    @Test fun rejeitaVelocidadesInvalidas() {
        for (valor in listOf(Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, .79f, 1.26f)) {
            assertThrows(IllegalArgumentException::class.java) { EscolhaVoz(VozNarracao.DORA, valor) }
        }
    }
    @Test fun ritmoNaturalPreservaVelocidade() {
        ClimaCena.entries.forEach {
            assertEquals(1.1f, EscolhaVoz(VozNarracao.DORA, 1.1f, RitmoVoz.NATURAL).paraCena(0, it).velocidade, 0f)
        }
    }
    @Test fun inferePontuacaoEDetalheSemInventarTexto() {
        assertEquals(ClimaCena.CURIOSO, ClimaCena.inferirTexto("Quer conhecer este suporte?"))
        assertEquals(ClimaCena.CURIOSO, ClimaCena.inferirTexto("Olha só..."))
        assertEquals(ClimaCena.PRECISAO, ClimaCena.inferirTexto("Confira este acabamento delicado."))
        assertEquals(ClimaCena.TENSAO, ClimaCena.inferirTexto("Veja o produto!"))
        assertEquals(ClimaCena.CONCLUSAO, ClimaCena.inferirTexto("Clica no carrinho laranja aqui embaixo."))
        assertEquals(ClimaCena.PROCESSO, ClimaCena.inferirTexto("Veja o produto do anúncio."))
        assertEquals(ClimaCena.PRECISAO, ClimaCena.ler("Precisão"))
        assertNull(ClimaCena.ler("inválido"))
    }
    @Test fun climaExplicitoTemPrioridadeInclusiveNoGancho() {
        assertEquals(ClimaCena.PRECISAO, ClimaCena.resolver(CenaNarracao("Produto!", "precisao"), 0, 3))
        assertEquals(ClimaCena.CURIOSO, ClimaCena.resolver(CenaNarracao("Produto."), 0, 3))
        assertEquals(ClimaCena.CONCLUSAO, ClimaCena.resolver(CenaNarracao("Produto."), 2, 3))
    }
    @Test fun roteiroAntigoSemCenasOuClimaContinuaFuncionando() {
        val antigo = JSONObject("""{"roteiro":"Quer este suporte? Veja o acabamento. Clica no carrinho laranja aqui embaixo."}""")
        val cenas = PlanoNarracao.resolver(antigo.getString("roteiro"), PlanoNarracao.deJson(antigo.optJSONArray("cenas")))
        assertEquals(3, cenas.size)
        assertEquals(antigo.getString("roteiro"), cenas.joinToString(" ") { it.texto })
        assertTrue(cenas.all { it.clima == null })
        assertEquals(cenas, PlanoNarracao.deJson(PlanoNarracao.json(cenas)))
    }
    @Test fun jsonNovoPreservaTextoEClimaSemOmitirCTAOuAcrescentarAlegacao() {
        val texto = "Veja o suporte. Clica no carrinho laranja aqui embaixo."
        val cenas = listOf(CenaNarracao("Veja o suporte.", "curioso"), CenaNarracao("Clica no carrinho laranja aqui embaixo.", "conclusao"))
        assertEquals(cenas, PlanoNarracao.resolver(texto, PlanoNarracao.deJson(PlanoNarracao.json(cenas))))
        assertThrows(IllegalArgumentException::class.java) { PlanoNarracao.validar(texto, cenas.take(1)) }
        assertThrows(IllegalArgumentException::class.java) { PlanoNarracao.validar(texto, cenas + CenaNarracao("Últimas unidades!")) }
        assertThrows(IllegalArgumentException::class.java) { PlanoNarracao.validar(texto, cenas.reversed()) }
        assertThrows(IllegalArgumentException::class.java) { PlanoNarracao.validar(texto, cenas.map { it.copy(clima = "feliz") }) }
    }
    @Test fun agrupaSoFaixasConsecutivasEPreservaDuracao() {
        val a = TrilhaInstrumental.paraClima(ClimaCena.PROCESSO)
        val b = TrilhaInstrumental.paraClima(ClimaCena.TENSAO)
        assertEquals(listOf(a to 5.0, b to 4.0, a to 2.0),
            TrilhaInstrumental.agruparBlocos(listOf(a, a, b, a), listOf(2.0, 3.0, 4.0, 2.0)))
        assertTrue(ClimaCena.entries.all { TrilhaInstrumental.paraClima(it) in TrilhaInstrumental.faixas })
        assertThrows(IllegalArgumentException::class.java) { TrilhaInstrumental.agruparBlocos(listOf(a), listOf(Double.NaN)) }
        assertThrows(IllegalArgumentException::class.java) { TrilhaInstrumental.agruparBlocos(listOf(a), emptyList()) }
    }
    @Test fun mixagemFazDuckingPelaVozIsoladaELimitaSemGanhoAutomatico() {
        val f = TrilhaInstrumental.filtro(10.1)
        assertTrue(f.contains("[0:a]asplit=2[voz][controle]"))
        assertTrue(f.contains("[musica][controle]sidechaincompress"))
        assertTrue(f.indexOf("alimiter") > f.indexOf("loudnorm"))
        assertTrue(f.contains("level=false"))
    }
}
