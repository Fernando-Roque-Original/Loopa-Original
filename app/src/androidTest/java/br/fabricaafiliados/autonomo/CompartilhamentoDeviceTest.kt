package br.fabricaafiliados.autonomo

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class CompartilhamentoDeviceTest {
    @Test fun extraiAnuncioDoLinkCurtoMovelQueFalhava() {
        val produto = ExtratorShopee.extrair(Produto(origem = "https://s.shopee.com.br/20xA5TGYFd"))
        assertEquals("1925695008", produto.lojaId)
        assertEquals("58217919368", produto.itemId)
        assertFalse(produto.titulo.isNullOrBlank())
        assertNotEquals("[]", produto.imagens)
        println("SHARE_OK canonica=${produto.urlCanonica} titulo=${produto.titulo}")
    }
}
