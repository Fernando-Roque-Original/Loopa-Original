package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class TipoCapaVideoTest {
    @Test fun instalacaoNovaNaoRecebeMarcaDeOutraPessoa() {
        assertEquals(TipoCapaVideo.SEM_CAPA, TipoCapaVideo.resolver(null, null))
    }
    @Test fun escolhaExplicitaAntigaEhPreservada() {
        assertEquals(TipoCapaVideo.OFERTAS_ABSURDAS, TipoCapaVideo.resolver(null, true))
        assertEquals(TipoCapaVideo.SEM_CAPA, TipoCapaVideo.resolver(null, false))
    }
    @Test fun escolhaNovaPrevaleceSobreBooleanoAntigo() {
        assertEquals(TipoCapaVideo.PERSONALIZADA, TipoCapaVideo.resolver("PERSONALIZADA", true))
        assertEquals(TipoCapaVideo.SEM_CAPA, TipoCapaVideo.resolver("SEM_CAPA", true))
        assertEquals(TipoCapaVideo.OFERTAS_ABSURDAS, TipoCapaVideo.resolver("OFERTAS_ABSURDAS", false))
        assertEquals(TipoCapaVideo.SEM_CAPA, TipoCapaVideo.resolver("DESCONHECIDA", true))
    }
}
