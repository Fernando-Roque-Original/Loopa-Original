package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class CurtidaProdutoTest {
    private val coracao = CandidatoNo(1, "buttonItemLike", "", "", "", "android.widget.ImageView",
        CaixaPx(1004, 1135, 1047, 1179), false, false, true, true)

    @Test fun coracaoInternacionalSemCliqueNativoMantemEstadoPeloId() {
        assertTrue(CurtidaProduto.ehControle(coracao))
        assertFalse(CurtidaProduto.jaCurtido(coracao))
        assertTrue(CurtidaProduto.jaCurtido(coracao.copy(resourceId = "buttonItemLiked")))
        assertTrue(CurtidaProduto.ehControle(coracao.copy(resourceId = "com.shopee.br:id/buttonItemLike")))
        assertFalse(CurtidaProduto.ehControle(coracao.copy(resourceId = "like_icon"))) // avaliação não é produto
    }

    @Test fun reflowDoPrecoOuMudancaDeEstadoExigeNovaEspera() {
        assertTrue(CurtidaProduto.controleEstavel(coracao, coracao.copy(indice = 98)))
        assertFalse(CurtidaProduto.controleEstavel(coracao, coracao.copy(caixa = CaixaPx(1004, 1449, 1047, 1493))))
        assertFalse(CurtidaProduto.controleEstavel(coracao, coracao.copy(resourceId = "buttonItemLiked")))
        assertFalse(CurtidaProduto.controleEstavel(coracao, coracao.copy(visible = false)))
    }

    @Test fun tituloSoConfirmaNaPaginaDoProdutoCorreto() {
        val titulo = coracao.copy(resourceId = "com.shopee.br:id/labelProductPageProductName", texto = "Leitor Cassete Bluetooth Rádio")
        assertTrue(CurtidaProduto.paginaConfirmada(listOf(titulo), "Leitor Cassete Bluetooth Rádio"))
        assertFalse(CurtidaProduto.paginaConfirmada(listOf(titulo), "Fone esportivo Q71"))
        assertFalse(CurtidaProduto.paginaConfirmada(listOf(titulo.copy(resourceId = "comment_text")), titulo.texto))
    }
}
