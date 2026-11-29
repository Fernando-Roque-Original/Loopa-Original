package br.fabricaafiliados.autonomo

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GroqWhisperTest {

    @Test fun parseiaVerboseJsonComPalavrasETimestamps() {
        val json = JSONObject()
            .put("text", "Olha esse organizador incrível. Clica no carrinho laranja aqui embaixo.")
            .put("language", "portuguese")
            .put("duration", 6.4)
            .put(
                "words",
                JSONArray()
                    .put(JSONObject().put("word", "Olha").put("start", 0.35).put("end", 0.62))
                    .put(JSONObject().put("word", "esse").put("start", 0.65).put("end", 0.90))
                    .put(JSONObject().put("word", "organizador").put("start", 0.95).put("end", 1.55))
            )

        val res = GroqWhisper.parsearVerboseJson(json)
        assertEquals("portuguese", res.idioma)
        assertEquals(6.4, res.duracaoSeg, 0.001)
        assertEquals(3, res.palavras.size)
        assertEquals("organizador", res.palavras[2].palavra)
        assertEquals(0.95, res.palavras[2].inicioSeg, 0.001)
    }

    @Test fun auditoriaAprovaNarracaoPtBrFielComCtaIntacto() {
        val roteiro = "Sua cozinha vive bagunçada? Esse organizador giratório deixa seus temperos à mão. Clica no carrinho laranja aqui embaixo."
        val transcricao = TranscricaoWhisper(
            texto = "Sua cozinha vive bagunçada? Esse organizador giratório deixa seus temperos à mão. Clica no carrinho laranja aqui embaixo.",
            idioma = "pt",
            duracaoSeg = 7.2,
            palavras = listOf(
                PalavraWhisper("Sua", 0.1, 0.3),
                PalavraWhisper("embaixo.", 6.5, 7.0),
            ),
        )
        val parecer = AuditoriaVozGemini.auditar(transcricao, roteiro)
        assertTrue(parecer.aprovado)
        assertTrue(parecer.ctaDetectado)
        assertTrue(parecer.coberturaRoteiro >= 0.8)
    }

    @Test fun auditoriaReprovaAudioMudoOuMuitoCurto() {
        val roteiro = "Olha esse mini processador elétrico. Clica no carrinho laranja aqui embaixo."
        val mudo = TranscricaoWhisper("", "pt", 8.0, emptyList())
        assertFalse(AuditoriaVozGemini.auditar(mudo, roteiro).aprovado)

        val curto = TranscricaoWhisper(
            texto = "Olha esse",
            idioma = "pt",
            duracaoSeg = 0.8,
            palavras = listOf(PalavraWhisper("Olha", 0.1, 0.3), PalavraWhisper("esse", 0.4, 0.6)),
        )
        assertFalse(AuditoriaVozGemini.auditar(curto, roteiro).aprovado)
    }

    @Test fun auditoriaReprovaPortunholGraveECtaCortado() {
        val roteiro = "Essa luminária LED acende sozinha no escuro. Clica no carrinho laranja aqui embaixo."

        val portunhol = TranscricaoWhisper(
            texto = "Mira esto producto increible, haz clic en el carrito naranja aqui abajo para el tuyo.",
            idioma = "es",
            duracaoSeg = 6.0,
            palavras = listOf(PalavraWhisper("Mira", 0.2, 0.5), PalavraWhisper("tuyo.", 5.1, 5.7)),
        )
        val parecerPortunhol = AuditoriaVozGemini.auditar(portunhol, roteiro)
        assertFalse(parecerPortunhol.aprovado)
        assertTrue(parecerPortunhol.motivo.contains("Portunhol", ignoreCase = true))

        val ctaCortado = TranscricaoWhisper(
            texto = "Essa luminária LED acende sozinha no escuro e ilumina todo o corredor.",
            idioma = "pt",
            duracaoSeg = 5.5,
            palavras = listOf(PalavraWhisper("Essa", 0.1, 0.4), PalavraWhisper("corredor.", 4.8, 5.4)),
        )
        val parecerCortado = AuditoriaVozGemini.auditar(ctaCortado, roteiro)
        assertFalse(parecerCortado.aprovado)
        assertFalse(parecerCortado.ctaDetectado)
    }

    @Test fun cortaApenasSilencioInicialEGeraLegendasSincronizadasPorPalavra() {
        val palavras = listOf(
            PalavraWhisper("Olha", 0.80, 1.05),
            PalavraWhisper("esse", 1.08, 1.28),
            PalavraWhisper("mini", 1.30, 1.55),
            PalavraWhisper("processador!", 1.60, 2.25),
            PalavraWhisper("Clica", 2.80, 3.10),
            PalavraWhisper("no", 3.12, 3.25),
            PalavraWhisper("carrinho", 3.28, 3.70),
        )
        val janela = LegendasWhisper.calcularJanelaCorteSilencio(palavras, duracaoOriginalSeg = 5.0)
        assertNotNull(janela)
        assertEquals(0.72, janela!!.inicioCorteSeg, 0.001)
        assertEquals(5.0, janela.fimCorteSeg, 0.001)

        // Sem silêncio morto relevante -> não precisa cortar
        val semSilencio = LegendasWhisper.calcularJanelaCorteSilencio(
            listOf(PalavraWhisper("Oi", 0.05, 0.30), PalavraWhisper("fim", 2.75, 2.95)),
            duracaoOriginalSeg = 3.0,
        )
        assertNull(semSilencio)
        // Fala imediata com descanso longo no final: não há nada para cortar.
        assertNull(LegendasWhisper.calcularJanelaCorteSilencio(
            listOf(PalavraWhisper("Clica", 0.05, 0.30), PalavraWhisper("carrinho", 1.50, 2.0)), 12.0))

        val cues = LegendasWhisper.gerarCuesPorPalavras(palavras, deslocamentoCorteSeg = janela.inicioCorteSeg, maxCentVideo = 400)
        assertTrue(cues.size >= 2)
        // Primeiro cue começa próximo de 0.08s após o corte inicial
        assertEquals(8, cues.first().inicioCent)
        // Monotonicidade estrita
        for (i in 1 until cues.size) {
            assertTrue(cues[i].inicioCent >= cues[i - 1].fimCent)
        }
        val ass = LegendasAss.gerarPorPalavras(palavras, deslocamentoCorteSeg = janela.inicioCorteSeg, fechamento = true, centesimosVideo = 400)
        assertTrue(ass.contains("Dialogue:"))
        assertTrue(ass.contains("CONFIRA JÁ"))
    }
}
