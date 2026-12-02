package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class FilaEGaleriaMelhoriasTest {
    @Test fun podeIniciarNaFilaReconheceEsperaErrosEPausadosOuPresosDaFarmacao() {
        assertTrue(FilaLocal.podeIniciarNaFila(PostagemAgendada(id = 1, produtoId = 1, estado = Estado.AGUARDANDO_INICIO.name)))
        assertTrue(FilaLocal.podeIniciarNaFila(PostagemAgendada(id = 2, produtoId = 2, estado = Estado.ERRO.name)))
        assertTrue(FilaLocal.podeIniciarNaFila(PostagemAgendada(id = 3, produtoId = 3, estado = Estado.PREPARANDO.name, farmacaoSessao = 10, farmacaoPausada = true)))
        assertTrue(FilaLocal.podeIniciarNaFila(PostagemAgendada(id = 4, produtoId = 4, estado = Estado.PENDENTE.name, farmacaoSessao = 10, farmacaoManual = false)))
        assertTrue(FilaLocal.podeIniciarNaFila(PostagemAgendada(id = 5, produtoId = 5, estado = Estado.IMPORTANDO_VIDEO.name, farmacaoSessao = 10, farmacaoPausada = true)))

        // Itens que já têm vídeo pronto ou já estão autorizados manualmente não precisam re-autorização.
        assertFalse(FilaLocal.podeIniciarNaFila(PostagemAgendada(id = 6, produtoId = 6, estado = Estado.PRONTO.name, videoUri = "content://media/external_primary/video/media/1")))
        assertFalse(FilaLocal.podeIniciarNaFila(PostagemAgendada(id = 7, produtoId = 7, estado = Estado.ERRO.name, videoUri = "content://media/external_primary/video/media/2")))
        assertFalse(FilaLocal.podeIniciarNaFila(PostagemAgendada(id = 8, produtoId = 8, estado = Estado.PENDENTE.name, farmacaoManual = true, farmacaoPausada = false)))
        assertFalse(FilaLocal.podeIniciarNaFila(PostagemAgendada(id = 9, produtoId = 9, estado = Estado.PUBLICADO.name)))
    }

    @Test fun regexOrfaosReconheceVersoesEVozesExportadas() {
        assertTrue(GaleriaHelper.ehOrfaoFabSemDono("FAB-456.mp4", null))
        assertTrue(GaleriaHelper.ehOrfaoFabSemDono("FAB-456-VERSAO-33945258494133.mp4", null))
        assertTrue(GaleriaHelper.ehOrfaoFabSemDono("FAB-456-LOCAL-GEMINI.mp4", null))
        assertTrue(GaleriaHelper.ehOrfaoFabSemDono("FAB-456-NARRACAO-CORRIGIDA.mp4", ""))
        assertTrue(GaleriaHelper.ehOrfaoFabSemDono("FAB-456-IMPORTADO (1).mp4", null))
        assertFalse(GaleriaHelper.ehOrfaoFabSemDono("FAB-456.mp4", "br.fabricaafiliados.autonomo"))
        assertFalse(GaleriaHelper.ehOrfaoFabSemDono("video-pessoal.mp4", null))
    }
}
