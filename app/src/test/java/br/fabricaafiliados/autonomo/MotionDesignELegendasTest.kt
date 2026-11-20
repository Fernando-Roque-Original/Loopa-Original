package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class MotionDesignELegendasTest {
    @Test fun legendasEstiloCortesTemPalavrasMaioresEPosicaoCentralAcimaDoMeio() {
        val ass = LegendasAss.gerar(
            "Organize sua cozinha inteira em segundos com esse suporte prático. Clica no carrinho laranja aqui embaixo",
            centesimosLegenda = 965,
            fechamento = true,
            centesimosVideo = 1200,
        )
        assertTrue(LegendasAss.TAMANHO_FONTE >= 90)
        assertTrue("MarginV deve posicionar a legenda acima do centro (y <= 800)", LegendasAss.MARGEM_VERTICAL >= 1100)
        assertTrue(ass.contains("Style: Default,Roboto,${LegendasAss.TAMANHO_FONTE},"))
        assertTrue(ass.contains(",${LegendasAss.ALINHAMENTO},${LegendasAss.MARGEM_LATERAL},${LegendasAss.MARGEM_LATERAL},${LegendasAss.MARGEM_VERTICAL},1"))
        assertTrue(ass.contains("CONFIRA JÁ"))
        assertTrue(ass.contains("\\pos(540,960)"))
    }

    @Test fun agrupamentoCortesMantemBlocosCurtosELegiveis() {
        val blocos = LegendasAss.agruparPalavras("Olha como esse organizador multifuncional facilita toda a sua rotina na cozinha")
        assertTrue(blocos.size >= 4)
        assertEquals("Olha como esse organizador multifuncional facilita toda a sua rotina na cozinha", blocos.joinToString(" "))
        for (b in blocos) {
            val palavras = b.split(" ")
            assertTrue("Bloco grande demais: '$b'", palavras.size in 1..3)
        }
    }

    @Test fun agrupamentoSeparaEspacosQuebrasETabulacoesSemPerderPalavras() {
        assertEquals(listOf("Olha como esse", "produto ajuda"),
            LegendasAss.agruparPalavras("Olha  como\nesse\tproduto ajuda"))
    }

    @Test fun filtroMotionDesignNaoUsaBordasPretasEAplicaParallaxCardBrilhoEXfade() {
        val g1 = MotionDesignLocal.montarFiltroGrafico(1, 9.67, 0.0, "/tmp/l.ass", 1.0)
        assertFalse("Não deve usar pad preto", g1.contains("color=black"))
        assertTrue(g1.contains("crop=1080:1920"))
        assertTrue(g1.contains("overlay="))
        assertTrue(g1.contains("ass=filename=/tmp/l.ass"))
        assertFalse(g1.contains("xfade="))

        val g3 = MotionDesignLocal.montarFiltroGrafico(3, 3.503, 0.42, "/tmp/l.ass", 1.05)
        assertFalse(g3.contains("color=black"))
        assertTrue(g3.contains("split=3[sh0][sh1][sh2]"))
        assertTrue(g3.contains("xfade=transition=smoothleft"))
        assertTrue(g3.contains("xfade=transition=smoothup"))
    }
}
