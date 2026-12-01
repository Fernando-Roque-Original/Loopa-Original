package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class PlanoPostagemMassaTest {
    @Test fun doisMinutosVariaTrintaSegundosSemMudarNaRetomada() {
        val cfg = ConfigPostagemMassa(120, 30)
        val valores = (0..500).map { PlanoPostagemMassa.intervaloMs(cfg, 12345, it) }
        assertTrue(valores.all { it in 90_000L..150_000L })
        assertTrue(valores.any { it < 120_000L }); assertTrue(valores.any { it > 120_000L })
        assertTrue(valores.distinct().size > 50)
        assertEquals(valores, (0..500).map { PlanoPostagemMassa.intervaloMs(cfg, 12345, it) })
    }
    @Test fun intervaloFixoELimitesInvalidos() {
        for (i in 0..20) assertEquals(120_000L, PlanoPostagemMassa.intervaloMs(ConfigPostagemMassa(120, 0), 7, i))
        assertThrows(IllegalArgumentException::class.java) { ConfigPostagemMassa(0, 0) }
        assertThrows(IllegalArgumentException::class.java) { ConfigPostagemMassa(120, -1) }
        assertThrows(IllegalArgumentException::class.java) { ConfigPostagemMassa(120, 111) }
    }
    @Test fun sessaoPersisteIntencaoDeEnvioEIntervaloAposReinicio() {
        val s = SessaoPostagemMassa(123, listOf(1, 2), ConfigPostagemMassa(), atualId = 1, proximaEm = 456)
        assertEquals(s, SessaoPostagemMassa.de(s.json()))
    }
}
