package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class RecursosFlowTest {
    private fun no(desc: String) = CandidatoNo(1, "", "", desc, "", "android.view.View",
        CaixaPx(0, 0, 200, 200), true, false, true, true)

    @Test fun reconheceReferenciaUnicaEGrupoRealQueAntesCausavaTimeout() {
        assertEquals(RecursoFlow("Blue swim trunks variations", 1), RecursosFlow.interpretar("Blue swim trunks variations, 1 item"))
        assertEquals(RecursoFlow("Blue swim trunks variations", 2), RecursosFlow.interpretar("Blue swim trunks variations, 2 itens"))
        assertTrue(RecursosFlow.valido(no("Produto, 2 itens")))
        assertEquals(RecursoFlow("Product", 3), RecursosFlow.interpretar("Product, 3 items"))
        assertEquals(RecursoFlow("Título, com vírgula", 12), RecursosFlow.interpretar("Título, com vírgula, 12 itens"))
    }
    @Test fun ignoraCartoesIncompletosFalhosInvisiveisEDesabilitados() {
        for (desc in listOf("Produto", "Produto, 0 itens", "Produto, -1 item", "Produto, 999999999999 itens", ", 1 item")) {
            assertNull(RecursosFlow.interpretar(desc))
        }
        assertFalse(RecursosFlow.valido(no("Falhou, 1 item")))
        assertFalse(RecursosFlow.valido(no("Failed, 2 items")))
        assertFalse(RecursosFlow.valido(no("Produto, 2 itens").copy(visible = false)))
        assertFalse(RecursosFlow.valido(no("Produto, 2 itens").copy(enabled = false)))
        assertFalse(RecursosFlow.valido(no("Produto, 2 itens").copy(clickable = false)))
    }
    @Test fun storyboardPodeSurgirNoMesmoGrupoSemMudarOTitulo() {
        val antes = setOf("Produto, 1 item")
        assertFalse(RecursosFlow.novo("Produto, 1 item", antes))
        assertTrue(RecursosFlow.novo("Produto, 2 itens", antes))
        assertTrue(RecursosFlow.novo("Storyboard cinematográfico, 1 item", antes))
        assertFalse(RecursosFlow.novo("Produto, 1 item", setOf("Produto, 2 itens")))
        assertFalse(RecursosFlow.novo("Produto, 2 itens", setOf("Produto, 2 itens")))
    }
    @Test fun mantemIdentidadeEIndiceDoResultadoMesmoSeGrupoCrescer() {
        assertTrue(RecursosFlow.corresponde("Produto, 3 itens", "Produto, 2 itens"))
        assertTrue(RecursosFlow.corresponde("Produto, 2 itens", "Produto")) // recibo antigo, só título
        assertFalse(RecursosFlow.corresponde("Produto, 1 item", "Produto, 2 itens"))
        assertFalse(RecursosFlow.corresponde("Outro, 2 itens", "Produto, 2 itens"))
    }
    @Test fun selecaoDoItemDoGrupoExigeIndiceExatoEConfirmacaoVisual() {
        assertTrue(RecursosFlow.opcaoItem(no("Ir para o item 2 de 2"), 2))
        assertTrue(RecursosFlow.opcaoItem(no("Go to item 2 of 3"), 2))
        assertFalse(RecursosFlow.opcaoItem(no("Ir para o item 1 de 2"), 2))
        assertFalse(RecursosFlow.opcaoItem(no("Ir para o item 12 de 12"), 2))
        assertTrue(RecursosFlow.itemSelecionado(no("2 de 2"), 2, 2))
        assertTrue(RecursosFlow.itemSelecionado(no("2 of 3"), 2, 3))
        assertFalse(RecursosFlow.itemSelecionado(no("1 de 2"), 2, 2))
    }
    @Test fun resultadoAbertoDiretoEhConfirmadoSemExigirImagemClicavel() {
        val imagem = no("2 de 2").copy(className = "android.widget.ImageView", clickable = false)
        assertTrue(RecursosFlow.itemSelecionado(imagem, 2, 2))
        assertFalse(RecursosFlow.opcaoItem(imagem, 2))
        assertFalse(RecursosFlow.itemSelecionado(imagem, 1, 2))
        assertFalse(RecursosFlow.itemSelecionado(imagem, 2, 3))
        assertFalse(RecursosFlow.itemSelecionado(imagem.copy(visible = false), 2, 2))
    }
}

class RegistroStoryboardFlowTest {
    private val antes = setOf("Produto, 1 item")
    private val projeto = "FAB312-fixture-C1"
    @Test fun intencaoDuravelBloqueiaSegundoEnvioMesmoSemResultado() {
        val registro = RegistroStoryboardFlow(antes).armar(123)
        val restaurado = RegistroStoryboardStore.decodificar(RegistroStoryboardStore.codificar(registro, projeto), projeto)
        assertEquals(registro, restaurado)
        assertThrows(IllegalStateException::class.java) { restaurado.armar(456) }
        assertNull(restaurado.resultado)
    }
    @Test fun resultadoAgrupadoSobreviveRetomadaSemAutorizarNovaGeracao() {
        val r = RegistroStoryboardFlow(antes).armar(123).concluir("Produto, 2 itens")
        val lido = RegistroStoryboardStore.decodificar(RegistroStoryboardStore.codificar(r, projeto), projeto)
        assertEquals("Produto, 2 itens", lido.resultado)
        assertThrows(IllegalStateException::class.java) { lido.armar(456) }
    }
    @Test fun recuperaStoryboardDaVersaoAnteriorSemInventarHorarioDoEnvio() {
        val r = RegistroStoryboardFlow(antes).concluir("Produto, 2 itens")
        val lido = RegistroStoryboardStore.decodificar(RegistroStoryboardStore.codificar(r, projeto), projeto)
        assertNull(lido.envioArmadoEm)
        assertEquals("Produto, 2 itens", lido.resultado)
    }
    @Test fun referenciaOriginalNaoViraStoryboardEResultadoNaoTrocaDeIdentidade() {
        assertThrows(IllegalArgumentException::class.java) { RegistroStoryboardFlow(antes).concluir("Produto, 1 item") }
        val r = RegistroStoryboardFlow(antes).concluir("Produto, 2 itens")
        assertThrows(IllegalStateException::class.java) { r.concluir("Outro, 1 item") }
    }
    @Test fun registroCorrompidoOuDeOutroProjetoNaoAutorizaEnvio() {
        val json = RegistroStoryboardStore.codificar(RegistroStoryboardFlow(antes).armar(123), projeto)
        assertThrows(IllegalArgumentException::class.java) { RegistroStoryboardStore.decodificar(json, "FAB313-fixture-C1") }
        assertThrows(Exception::class.java) { RegistroStoryboardStore.decodificar("invalid", projeto) }
        assertThrows(IllegalArgumentException::class.java) {
            RegistroStoryboardStore.decodificar(RegistroStoryboardStore.codificar(RegistroStoryboardFlow(antes), projeto), projeto)
        }
    }
}

class CacheRecursosFlowTest {
    @Test fun migraLegadoDoMesmoPacoteSemApagarOriginal() {
        val pasta = java.nio.file.Files.createTempDirectory("cache-flow").toFile()
        try {
            val legado = java.io.File(pasta, "referencia-flow-0.txt").apply { writeText("Produto, 1 item"); setLastModified(2000) }
            val arquivo = CacheRecursosFlow.arquivo(pasta, "referencia-flow", "FAB1-fixture-C1", 0, 1000, true)
            assertEquals("Produto, 1 item", arquivo.readText())
            assertTrue(legado.isFile)
        } finally { pasta.deleteRecursively() }
    }
    @Test fun pacoteNovoETentativaNovaNaoHerdamResultadoAnterior() {
        val pasta = java.nio.file.Files.createTempDirectory("cache-flow").toFile()
        try {
            java.io.File(pasta, "storyboard-desc-0.txt").apply { writeText("Resultado antigo, 2 itens"); setLastModified(2000) }
            assertFalse(CacheRecursosFlow.arquivo(pasta, "storyboard-desc", "FAB1-novo-C1", 0, 3000, true).exists())
            assertFalse(CacheRecursosFlow.arquivo(pasta, "storyboard-desc", "FAB1-fixture-C1-T2", 0, 1000, false).exists())
        } finally { pasta.deleteRecursively() }
    }
    @Test fun cacheDaTentativaAtualNuncaESubstituidoPeloLegado() {
        val pasta = java.nio.file.Files.createTempDirectory("cache-flow").toFile()
        try {
            java.io.File(pasta, "referencia-flow-0.txt").writeText("Legado, 1 item")
            java.io.File(pasta, "referencia-flow-FAB1-fixture-C1.txt").writeText("Atual, 1 item")
            assertEquals("Atual, 1 item", CacheRecursosFlow.arquivo(pasta, "referencia-flow", "FAB1-fixture-C1", 0, 1, true).readText())
        } finally { pasta.deleteRecursively() }
    }
}
