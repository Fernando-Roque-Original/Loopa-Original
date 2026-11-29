package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class AgrupamentoFilaTest {
    private fun item(id: Long, estado: Estado, horario: Long? = null, publicadaEm: Long? = null) =
        PostagemAgendada(id = id, produtoId = id, estado = estado.name, horario = horario, publicadaEm = publicadaEm)

    @Test fun todosEstadosDaFilaSaoMapeadosParaAlgumGrupo() {
        for (estado in Estado.entries) {
            if (estado == Estado.CANCELADO) continue
            val grupo = AgrupamentoFila.grupoDe(estado.name)
            assertNotNull(grupo)
        }
    }

    @Test fun agrupaNaOrdemOperacionalEOrdenaAgendadosPorHorarioMaisProximo() {
        val itens = listOf(
            item(1, Estado.PUBLICADO, publicadaEm = 100L),
            item(2, Estado.PUBLICADO, publicadaEm = 300L),
            item(3, Estado.AGENDADO, horario = 5000L),
            item(4, Estado.AGENDADO, horario = 2000L),
            item(5, Estado.APROVADO, horario = null),
            item(6, Estado.PREPARANDO),
            item(7, Estado.PRONTO),
            item(8, Estado.AGUARDANDO_INICIO),
            item(9, Estado.AGUARDANDO_INICIO),
        )
        val secoes = AgrupamentoFila.agrupar(itens)
        assertEquals(
            listOf(GrupoFila.EM_ANDAMENTO, GrupoFila.ATENCAO, GrupoFila.EM_ESPERA, GrupoFila.AGENDADOS, GrupoFila.PUBLICADOS),
            secoes.map { it.grupo },
        )
        assertEquals(listOf(4L, 3L, 5L), secoes.first { it.grupo == GrupoFila.AGENDADOS }.itens.map { it.id })
        assertEquals(listOf(8L, 9L), secoes.first { it.grupo == GrupoFila.EM_ESPERA }.itens.map { it.id })
        assertEquals(listOf(2L, 1L), secoes.first { it.grupo == GrupoFila.PUBLICADOS }.itens.map { it.id })
    }

    @Test fun filasDeLojasComMesmoNomeFicamSeparadasEAvulsosTemSuaFila() {
        val produtos = mapOf(
            1L to Produto(id = 1, origem = "a", lojaId = "10", nomeLoja = "Loja"),
            2L to Produto(id = 2, origem = "b", lojaId = "20", nomeLoja = "Loja"),
            3L to Produto(id = 3, origem = "c", lojaId = "10"),
            4L to Produto(id = 4, origem = "d"),
        )
        val secoes = AgrupamentoFila.agruparPainel(listOf(
            item(4, Estado.AGUARDANDO_INICIO), item(3, Estado.AGUARDANDO_FLOW),
            item(2, Estado.PENDENTE), item(1, Estado.AGUARDANDO_INICIO),
        ), produtos)
        assertEquals(listOf("10", "20", null), secoes.map { it.lojaId })
        assertEquals(listOf(3L, 1L), secoes[0].itens.map { it.id })
        assertEquals(3, secoes.map { it.chave }.distinct().size)
        assertTrue(secoes.all { it.filaProducao })
    }

    @Test fun soVideoConcluidoSaiDaLojaParaPostagemESemVideoContinuaNaProducao() {
        val produtos = (1L..7L).associateWith { Produto(id = it, origem = "$it", lojaId = "10") }
        val itens = listOf(
            item(1, Estado.ERRO),
            item(2, Estado.PRONTO).copy(videoUri = "content://video/2"),
            item(3, Estado.MONTANDO_FLOW).copy(videoUri = "content://video/antigo"),
            item(4, Estado.EXECUTANDO).copy(videoUri = "content://video/4"),
            item(5, Estado.CANCELADO).copy(videoUri = "content://video/5"),
            item(6, Estado.PRONTO).copy(videoUri = " ", videoSha256 = "hash-sem-uri"),
            item(7, Estado.PUBLICADO).copy(videoSha256 = "hash-da-midia-limpa"),
        )
        val secoes = AgrupamentoFila.agruparPainel(itens, produtos)
        assertEquals(setOf(1L, 3L, 6L), secoes.filter { it.filaProducao }.flatMap { it.itens }.map { it.id }.toSet())
        assertEquals(setOf(2L, 4L, 7L), secoes.filterNot { it.filaProducao }.flatMap { it.itens }.map { it.id }.toSet())
        assertEquals("📤 Postando agora", secoes.first { !it.filaProducao && it.grupo == GrupoFila.EM_ANDAMENTO }.titulo)

        val concluido = itens[2].copy(estado = Estado.PRONTO.name, videoUri = "content://video/3")
        val depois = AgrupamentoFila.agruparPainel(listOf(concluido), produtos)
        assertFalse(depois.single().filaProducao)
        assertEquals(GrupoFila.ATENCAO, depois.single().grupo)
    }
}
