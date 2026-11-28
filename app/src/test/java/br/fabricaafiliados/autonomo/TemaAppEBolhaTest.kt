package br.fabricaafiliados.autonomo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TemaAppEBolhaTest {

    @Test fun resolveModoEscuroConformePreferenciaESistema() {
        assertFalse(TemaApp.resolverEscuro(ModoTema.CLARO, sistemaEscuro = false))
        assertFalse(TemaApp.resolverEscuro(ModoTema.CLARO, sistemaEscuro = true))
        assertTrue(TemaApp.resolverEscuro(ModoTema.ESCURO, sistemaEscuro = false))
        assertTrue(TemaApp.resolverEscuro(ModoTema.ESCURO, sistemaEscuro = true))
        assertFalse(TemaApp.resolverEscuro(ModoTema.SISTEMA, sistemaEscuro = false))
        assertTrue(TemaApp.resolverEscuro(ModoTema.SISTEMA, sistemaEscuro = true))
    }

    @Test fun converteIdDeModoComFallbackSeguroParaSistema() {
        assertEquals(ModoTema.SISTEMA, ModoTema.deId("sistema"))
        assertEquals(ModoTema.CLARO, ModoTema.deId("claro"))
        assertEquals(ModoTema.ESCURO, ModoTema.deId("escuro"))
        assertEquals(ModoTema.SISTEMA, ModoTema.deId(null))
        assertEquals(ModoTema.SISTEMA, ModoTema.deId("desconhecido"))
    }

    @Test fun alternaModosEmCicloCompleto() {
        assertEquals(ModoTema.ESCURO, TemaApp.proximoModo(ModoTema.SISTEMA))
        assertEquals(ModoTema.CLARO, TemaApp.proximoModo(ModoTema.ESCURO))
        assertEquals(ModoTema.SISTEMA, TemaApp.proximoModo(ModoTema.CLARO))
    }

    @Test fun paletaEscuraUsaSuperficiesETextosComContrasteAdequado() {
        val escura = TemaApp.paleta(escuro = true)
        assertTrue(escura.escuro)
        assertEquals(0xFF0F1115.toInt(), escura.fundo)
        assertEquals(0xFF1A1D24.toInt(), escura.card)
        assertEquals(0xFF232732.toInt(), escura.subcard)
        assertEquals(0xFF2E3340.toInt(), escura.borda)
        assertEquals(0xFFF3F4F6.toInt(), escura.textoTitulo)
        assertEquals(0xFFD1D5DB.toInt(), escura.textoPadrao)
        assertEquals(0xFF9CA3AF.toInt(), escura.textoMuted)
        assertEquals(0xFFEE4D2D.toInt(), escura.shopee)

        val clara = TemaApp.paleta(escuro = false)
        assertFalse(clara.escuro)
        assertEquals(0xFFF5F5F5.toInt(), clara.fundo)
        assertEquals(0xFFFFFFFF.toInt(), clara.card)
        assertEquals(0xFFEE4D2D.toInt(), clara.shopee)
    }

    @Test fun bolhaShopeeNuncaAutorizaProducaoAutomaticaEFormataMensagemCurta() {
        assertFalse(PoliticaBolhaShopee.AUTORIZAR_PRODUCAO_AUTOMATICA)
        assertEquals("✓ Adicionado à fila em espera (1 hoje)", PoliticaBolhaShopee.mensagemConfirmacao(1))
        assertEquals("✓ Adicionado à fila em espera (12 hoje)", PoliticaBolhaShopee.mensagemConfirmacao(12))
    }

    @Test fun detectaSheetDeCompartilharAbertaNaShopee() {
        assertTrue(PoliticaBolhaShopee.sheetCompartilharAberta(listOf("WhatsApp", "Copiar Link", "Cancelar")))
        assertTrue(PoliticaBolhaShopee.sheetCompartilharAberta(listOf("Compartilhar em", "Instagram")))
        assertFalse(PoliticaBolhaShopee.sheetCompartilharAberta(listOf("Comprar agora", "Adicionar ao carrinho")))
    }
}
