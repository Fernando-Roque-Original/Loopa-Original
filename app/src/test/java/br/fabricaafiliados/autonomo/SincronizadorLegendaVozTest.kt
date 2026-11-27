package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin

class SincronizadorLegendaVozTest {
    @Test fun pesoFoneticoPtBrValorizaPrecosPorcentagensESiglasParaEvitarLegendaAdiantada() {
        val preco = SincronizadorLegendaVoz.pesoFoneticoPtBr("Por R$ 49,90")
        val textoCurto = SincronizadorLegendaVoz.pesoFoneticoPtBr("Por um item")
        assertTrue("Preço '$preco' deveria pesar muito mais que frase curta '$textoCurto'", preco > textoCurto * 1.8)

        val pct = SincronizadorLegendaVoz.pesoFoneticoPtBr("50% off")
        assertTrue(pct > 20.0)

        val comPonto = SincronizadorLegendaVoz.pesoFoneticoPtBr("Olha isso.")
        val semPonto = SincronizadorLegendaVoz.pesoFoneticoPtBr("Olha isso")
        assertTrue("Pontuação deve acrescentar peso de pausa", comPonto > semPonto + 4.0)
    }

    @Test fun analisaEnvelopeDeWavPcmDetectandoInicioFimEPausaInterna() {
        val wav = File.createTempFile("teste-fala-", ".wav")
        try {
            val sr = 24_000
            val durSeg = 2.0
            val totalSamples = (sr * durSeg).toInt()
            val samples = ShortArray(totalSamples)
            // 0.00..0.10s silêncio | 0.10..0.80s fala | 0.80..1.10s pausa (300ms) | 1.10..1.80s fala | 1.80..2.00s pad final
            for (i in 0 until totalSamples) {
                val t = i.toDouble() / sr
                val ativo = (t in 0.10..0.80) || (t in 1.10..1.80)
                samples[i] = if (ativo) (sin(2.0 * PI * 320.0 * t) * 14_000.0).toInt().toShort() else 0
            }
            escreverWavMono16(wav, sr, samples)

            val env = SincronizadorLegendaVoz.analisarWav(wav)
            assertNotNull(env)
            assertEquals(2.0, env!!.duracaoTotalSeg, 0.02)
            assertEquals(0.10, env.inicioFalaSeg, 0.05)
            assertEquals(1.84, env.fimFalaSeg, 0.06)
            assertEquals("Deve detectar exatamente 1 pausa interna de ~300ms", 1, env.pausasInternasSeg.size)
            val (pIni, pFim) = env.pausasInternasSeg.single()
            assertTrue("Pausa detectada fora da faixa: $pIni..$pFim", pIni in 0.76..0.86 && pFim in 1.04..1.16)
        } finally {
            wav.delete()
        }
    }

    @Test fun sincroniaPorCenaNaoAcumulaDerivaEPreservaTextoExato() {
        val trechos = listOf(
            TrechoSincronizado("Por R$ 49,90 você leva esse organizador.", ClimaCena.CURIOSO, duracaoTotalSeg = 3.50, inicioFalaSeg = 0.05, fimFalaSeg = 3.30),
            TrechoSincronizado("Clica no carrinho laranja agora!", ClimaCena.CONCLUSAO, duracaoTotalSeg = 2.40, inicioFalaSeg = 0.04, fimFalaSeg = 2.25),
        )
        val cues = SincronizadorLegendaVoz.planejarCuesPorTrechos(trechos, centesimosVideo = 1010)
        assertTrue(cues.size >= 4)
        // Texto reconstruído é 100% idêntico ao que foi entregue ao TTS
        assertEquals(
            "Por R$ 49,90 você leva esse organizador. Clica no carrinho laranja agora!",
            cues.joinToString(" ") { it.texto },
        )
        // Cena 2 só começa após os 3,50s reais da Cena 1 (zero deriva!)
        val primeiroCena2 = cues.first { it.texto.startsWith("Clica") }
        assertTrue("Cena 2 começou cedo demais (${primeiroCena2.inicioCent}cs)", primeiroCena2.inicioCent >= 350)
        // Cues estritamente monotônicos e sem sobreposição
        for (i in 1 until cues.size) {
            assertTrue(cues[i].inicioCent >= cues[i - 1].fimCent)
            assertTrue(cues[i].fimCent > cues[i].inicioCent)
        }
    }

    @Test fun estilizarBlocoDestacaPalavrasChaveSemAlterarTexto() {
        val estilizado = SincronizadorLegendaVoz.estilizarBlocoAss("Oferta no carrinho")
        assertTrue(estilizado.contains("\\c&H0033E0FF&"))
        val limpo = estilizado.replace(Regex("""\{[^}]*}"""), "")
        assertEquals("Oferta no carrinho", limpo)
    }

    @Test fun filtroTransicaoParUsaXfadeComSettbAvtbESemSplit() {
        val f = MotionDesignLocal.montarFiltroTransicaoPar(2.5, 0.30, MotionDesignLocal.escolherTransicao(0))
        assertTrue(f.contains("xfade=transition=smoothleft:duration=0.30000:offset=2.20000"))
        assertTrue(f.contains("settb=AVTB"))
        assertFalse(f.contains("split="))
    }

    private fun escreverWavMono16(destino: File, sampleRate: Int, samples: ShortArray) {
        val dataSize = samples.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(36 + dataSize)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16)
            putShort(1) // PCM
            putShort(1) // mono
            putInt(sampleRate)
            putInt(sampleRate * 2)
            putShort(2)
            putShort(16)
            put("data".toByteArray())
            putInt(dataSize)
        }
        val body = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
        samples.forEach(body::putShort)
        FileOutputStream(destino).use { out ->
            out.write(header.array())
            out.write(body.array())
        }
    }
}
