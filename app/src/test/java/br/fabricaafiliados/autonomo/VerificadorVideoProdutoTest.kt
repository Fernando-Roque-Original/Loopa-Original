package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class VerificadorVideoProdutoTest {
    @Test fun extraiIdDePostagemDeNomesFabSemFalsosPositivos() {
        assertEquals(214L, RegrasVinculoVideoProduto.extrairPostagemIdDoNome("FAB-214.mp4"))
        assertEquals(214L, RegrasVinculoVideoProduto.extrairPostagemIdDoNome("FAB-214-VOZ.mp4"))
        assertEquals(214L, RegrasVinculoVideoProduto.extrairPostagemIdDoNome("FAB-214-IMPORTADO.mp4"))
        assertEquals(214L, RegrasVinculoVideoProduto.extrairPostagemIdDoNome("FAB-214 (2).mp4"))
        assertNull(RegrasVinculoVideoProduto.extrairPostagemIdDoNome("video-externo.mp4"))
        assertNull(RegrasVinculoVideoProduto.extrairPostagemIdDoNome(null))
    }

    @Test fun bloqueiaVideoDeOutraPostagemOuShaDivergenteSemUsarIa() {
        val ok = RegrasVinculoVideoProduto.validarVinculoEstrutural(
            postagemId = 214L,
            itemProdutoId = 99L,
            produtoId = 99L,
            shaEsperado = "a".repeat(64),
            shaObservado = "a".repeat(64),
            displayName = "FAB-214.mp4",
        )
        assertNull(ok)

        val erroNome = RegrasVinculoVideoProduto.validarVinculoEstrutural(
            postagemId = 214L,
            itemProdutoId = 99L,
            produtoId = 99L,
            shaEsperado = "a".repeat(64),
            shaObservado = "a".repeat(64),
            displayName = "FAB-215.mp4",
        )
        assertNotNull(erroNome)
        assertTrue(erroNome!!.contains("215"))

        val erroSha = RegrasVinculoVideoProduto.validarVinculoEstrutural(
            postagemId = 214L,
            itemProdutoId = 99L,
            produtoId = 99L,
            shaEsperado = "a".repeat(64),
            shaObservado = "b".repeat(64),
            displayName = "FAB-214.mp4",
        )
        assertNotNull(erroSha)
        assertTrue(erroSha!!.contains("SHA-256"))

        val erroProduto = RegrasVinculoVideoProduto.validarVinculoEstrutural(
            postagemId = 214L,
            itemProdutoId = 99L,
            produtoId = 100L,
            shaEsperado = null,
            shaObservado = null,
        )
        assertNotNull(erroProduto)
    }

    @Test fun decisaoVisualLocalAprovaForteReprovaDivergenteEAcionaIaNaZonaCinzenta() {
        assertEquals(
            VereditoLocalVideoProduto.APROVADO_LOCAL,
            RegrasVinculoVideoProduto.decidirCorrespondenciaVisualLocal(0.84, 0.55, temMiniaturaEmbutida = true),
        )
        assertEquals(
            VereditoLocalVideoProduto.APROVADO_LOCAL,
            RegrasVinculoVideoProduto.decidirCorrespondenciaVisualLocal(0.20, 0.75, temMiniaturaEmbutida = false),
        )
        assertEquals(
            VereditoLocalVideoProduto.REPROVADO_LOCAL,
            RegrasVinculoVideoProduto.decidirCorrespondenciaVisualLocal(0.28, 0.31, temMiniaturaEmbutida = true),
        )
        assertEquals(
            VereditoLocalVideoProduto.INCONCLUSIVO_PRECISA_IA,
            RegrasVinculoVideoProduto.decidirCorrespondenciaVisualLocal(0.55, 0.52, temMiniaturaEmbutida = true),
        )
        assertEquals(
            VereditoLocalVideoProduto.INCONCLUSIVO_PRECISA_IA,
            RegrasVinculoVideoProduto.decidirCorrespondenciaVisualLocal(0.20, 0.40, temMiniaturaEmbutida = false),
        )
    }
}
