package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class MotionDesignELegendasTest {
    @Test fun legendasEFechamentoFicamNaFaixaSuperiorLiberandoOCentro() {
        val ass = LegendasAss.gerar(
            "Organize sua cozinha inteira em segundos com esse suporte prático. Clica no carrinho laranja aqui embaixo",
            centesimosLegenda = 965,
            fechamento = true,
            centesimosVideo = 1200,
        )
        assertTrue(LegendasAss.TAMANHO_FONTE >= 90)
        assertEquals(8, LegendasAss.ALINHAMENTO)
        assertTrue("Legenda deve começar na faixa superior segura", LegendasAss.MARGEM_VERTICAL in 150..280)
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

    @Test fun filtroMotionDesignMantemFotosInteirasComCortesESemFadeDeEntrada() {
        val g1 = MotionDesignLocal.montarFiltroGrafico(1, "/tmp/l.ass", 1.0)
        assertFalse("Não deve usar pad preto", g1.contains("color=black"))
        assertTrue(g1.contains("crop=1080:1920"))
        assertTrue(g1.contains("overlay="))
        assertTrue(g1.contains("ass=filename=/tmp/l.ass"))
        assertFalse(g1.contains("xfade="))

        val g3 = MotionDesignLocal.montarFiltroGrafico(3, "/tmp/l.ass", 1.05)
        assertFalse(g3.contains("color=black"))
        assertTrue(g3.contains("split=3[sh0][sh1][sh2]"))
        assertTrue(g3.contains("concat=n=6:v=1:a=0"))
        assertFalse(g3.contains("xfade="))
        assertFalse(g3.contains("fade=t=in"))
        assertFalse(g3.contains("pow(max(0,1-t/0.45)"))
        assertFalse(g3.contains("zoompan"))
        assertTrue(g3.contains("apad,atrim=duration=11.50000"))

        val gLongo = MotionDesignLocal.montarFiltroGrafico(3, "/tmp/l.ass", 1.12, duracaoTotalSeg = 13.0)
        assertTrue(gLongo.contains("fade=t=out:st=12.78000:d=0.22"))
        assertTrue(gLongo.contains("apad,atrim=duration=13.00000"))
    }

    @Test fun planejamentoComercialTemOnzeADozeSegundosSemCortarPalavras() {
        for (segundos in listOf(.2, 6.5, 9.7, 10.0, 11.0)) {
            val p = PlanejamentoAudioLocal.calcular(segundos)
            assertEquals(11.5, p.duracaoTotalSeg, .0001)
            assertTrue(p.tempoAudio in 1.0..1.15)
            assertEquals(segundos, p.duracaoFalaFinalSeg * p.tempoAudio, .0001)
            assertTrue(p.duracaoFalaFinalSeg <= 11.201)
        }
        for (invalido in listOf(0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY, 14.5, 65.0)) {
            assertThrows(IllegalArgumentException::class.java) { PlanejamentoAudioLocal.calcular(invalido) }
        }
    }

    @Test fun filtroCenaIsoladaNaoUsaSplitNemConcatParaEvitarEstourosDeMemoria() {
        val cena = MotionDesignLocal.montarFiltroCena(indiceFoto = 1, duracaoSeg = 2.4)
        assertTrue(cena.contains("crop=1080:1920"))
        assertTrue(cena.contains("overlay="))
        assertTrue(cena.contains("trim=duration=2.40000"))
        assertFalse(cena.contains("split="))
        assertFalse(cena.contains("concat="))
        assertFalse(cena.contains("zoompan"))
        assertFalse(cena.contains("color=black"))
    }

    @Test fun fundoLocalPercorreImagemEmDiagonaisEHorizontaisSemZoompan() {
        assertTrue("Fundo deve ter folga horizontal >= 500px para pan contínuo", MotionDesignLocal.BG_LARGURA >= 1580)
        assertTrue("Fundo deve ter folga vertical >= 900px para pan diagonal", MotionDesignLocal.BG_ALTURA >= 2820)
        val trajetorias = (0 until 6).map { MotionDesignLocal.expressaoPanFundo(it, 2.4) }
        // Todas as 6 cenas alternam trajetórias distintas (diagonais + horizontais)
        assertEquals(6, trajetorias.toSet().size)
        // Cena 0: diagonal ↘ percorre X e Y monotonicamente com min(t/dur,1)
        assertTrue(trajetorias[0].first.contains("min(t/2.40000,1)"))
        assertTrue(trajetorias[0].second.contains("min(t/2.40000,1)"))
        // Cena 1: horizontal → percorre X mantendo Y fixo
        assertTrue(trajetorias[1].first.contains("min(t/2.40000,1)"))
        assertFalse(trajetorias[1].second.contains("t/"))
        // Cena 2: diagonal ↙ inverte direção horizontal (1-min(...))
        assertTrue(trajetorias[2].first.contains("1-min(t/2.40000,1)"))
    }
}
