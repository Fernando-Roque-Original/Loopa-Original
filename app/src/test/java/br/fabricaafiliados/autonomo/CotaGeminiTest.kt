package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class CotaGeminiTest {
    private val fuso = ZoneId.of("America/Bahia")
    private val base = ZonedDateTime.of(2026, 11, 20, 18, 0, 0, 0, fuso).toInstant().toEpochMilli()

    @Test fun interpretaDuracaoRelativaHorasEMinutos() {
        val r1 = ParserCotaGemini.calcularLiberacao(
            "Você atingiu o limite de geração de vídeos. Tente novamente em 4 horas e 30 minutos.",
            base,
            fuso,
        )
        assertTrue(r1.origemExplicita)
        assertEquals(base + (4 * 60 + 30) * 60_000L, r1.liberadoEmMs)

        val r2 = ParserCotaGemini.calcularLiberacao(
            "You've reached your video generation limit. Try again in 5 hours.",
            base,
            fuso,
        )
        assertTrue(r2.origemExplicita)
        assertEquals(base + 5 * 3_600_000L, r2.liberadoEmMs)

        val r3 = ParserCotaGemini.calcularLiberacao(
            "Aguarde 45 minutos para gerar novos vídeos.",
            base,
            fuso,
        )
        assertTrue(r3.origemExplicita)
        assertEquals(base + 45 * 60_000L, r3.liberadoEmMs)
    }

    @Test fun interpretaDataEHoraExplicitaEmPortuguesEIngles() {
        val rPt = ParserCotaGemini.calcularLiberacao(
            "Você atingiu o limite de geração de vídeos até 21 de nov., 16:30.",
            base,
            fuso,
        )
        val esperadoPt = ZonedDateTime.of(2026, 11, 21, 16, 30, 0, 0, fuso).toInstant().toEpochMilli()
        assertTrue(rPt.origemExplicita)
        assertEquals(esperadoPt, rPt.liberadoEmMs)

        val rEn = ParserCotaGemini.calcularLiberacao(
            "You've reached your video generation limit until Nov 21, 8:21 AM.",
            base,
            fuso,
        )
        val esperadoEn = ZonedDateTime.of(2026, 11, 21, 8, 21, 0, 0, fuso).toInstant().toEpochMilli()
        assertTrue(rEn.origemExplicita)
        assertEquals(esperadoEn, rEn.liberadoEmMs)

        val rBarra = ParserCotaGemini.calcularLiberacao(
            "Limite atingido. Disponível novamente em 21/11 às 14h15.",
            base,
            fuso,
        )
        val esperadoBarra = ZonedDateTime.of(2026, 11, 21, 14, 15, 0, 0, fuso).toInstant().toEpochMilli()
        assertTrue(rBarra.origemExplicita)
        assertEquals(esperadoBarra, rBarra.liberadoEmMs)
    }

    @Test fun interpretaAmanhaEHorarioIsoladoComViradaDeDia() {
        val rAmanhaHora = ParserCotaGemini.calcularLiberacao(
            "Limite atingido. Tente novamente amanhã às 09:40.",
            base,
            fuso,
        )
        assertEquals(
            ZonedDateTime.of(2026, 11, 21, 9, 40, 0, 0, fuso).toInstant().toEpochMilli(),
            rAmanhaHora.liberadoEmMs,
        )

        val rAmanhaSemHora = ParserCotaGemini.calcularLiberacao(
            "Você atingiu o limite diário. Tente amanhã.",
            base,
            fuso,
        )
        assertEquals(base + ParserCotaGemini.COOLDOWN_AMANHA_SEM_HORA_MS, rAmanhaSemHora.liberadoEmMs)

        val rHojeMaisTarde = ParserCotaGemini.calcularLiberacao(
            "Limite atingido até às 22:15.",
            base,
            fuso,
        )
        assertEquals(
            ZonedDateTime.of(2026, 11, 20, 22, 15, 0, 0, fuso).toInstant().toEpochMilli(),
            rHojeMaisTarde.liberadoEmMs,
        )

        val rPassouHoje = ParserCotaGemini.calcularLiberacao(
            "Limite atingido até às 10:30.",
            base,
            fuso,
        )
        assertEquals(
            ZonedDateTime.of(2026, 11, 21, 10, 30, 0, 0, fuso).toInstant().toEpochMilli(),
            rPassouHoje.liberadoEmMs,
        )
    }

    @Test fun usaEsperaPadraoQuandoMensagemNaoTrazHorario() {
        val r = ParserCotaGemini.calcularLiberacao(
            "Você atingiu o limite de geração de vídeos.",
            base,
            fuso,
        )
        assertFalse(r.origemExplicita)
        assertEquals(base + ParserCotaGemini.COOLDOWN_PADRAO_MS, r.liberadoEmMs)
        assertEquals("5h", ParserCotaGemini.formatarEspera(5 * 3_600_000L))
        assertEquals("2h 15min", ParserCotaGemini.formatarEspera((2 * 60 + 15) * 60_000L))
    }
}
