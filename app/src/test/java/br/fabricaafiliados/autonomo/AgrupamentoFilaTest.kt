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
}
