package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class ConclusaoVideoTest {
    @Test fun retornaDoGeradorSomenteComVideoProntoEAindaSemAprovacao() {
        fun pode(estado: String? = "PRONTO", uri: String? = "content://video/1", aprovada: Long? = null,
                 livre: Boolean = true, ocupado: Boolean = false, pacote: String? = GeminiAutomatico.PACOTE) =
            ConclusaoVideo.podeAbrir(estado, uri, aprovada, livre, ocupado, pacote)
        assertTrue(pode())
        assertTrue(pode(pacote = FlowRepositorio.PACOTE_GOOGLE))
        assertFalse(pode(estado = "MONTANDO_FLOW"))
        assertFalse(pode(estado = "CANCELADO"))
        assertFalse(pode(uri = null))
        assertFalse(pode(aprovada = 1L))
        assertFalse(pode(livre = false))
        assertFalse(pode(ocupado = true))
        assertFalse(pode(pacote = "com.whatsapp"))
    }
}
