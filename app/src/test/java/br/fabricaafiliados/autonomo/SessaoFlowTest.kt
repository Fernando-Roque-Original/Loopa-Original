package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class SessaoFlowTest {
    @Test fun retomadaPreservaFasesRecibosEClipesSemRearmarEnvioOuDownload() {
        val base = SessaoFlowAuto.criar(106, 1000, 2)
        val envio = base.cenas[0].armarEnvio(10)
        val gerando = envio.observarEnvio(20)
        val resultado = gerando.observarResultado("video-1")
        val baixando = resultado.armarDownload(30, setOf(1, 2))
        val importando = baixando.observarDownload("content://media/external/video/media/3", 3)
        for (cena in listOf(envio, gerando, resultado, baixando, importando)) {
            val retomada = base.atualizar(cena.copy(ultimoErro = "Interrompido")).copy(ultimoErro = "Conexão").paraRetomada()
            assertEquals(cena, retomada.cenas[0])
            assertNull(retomada.ultimoErro)
        }
        val final = base.atualizar(importando.concluir("a".repeat(64)))
        assertEquals(final, final.paraRetomada())
        assertThrows(IllegalStateException::class.java) { base.cancelar().paraRetomada() }
    }

    @Test fun repeteUmaVezSomenteFalhaConfirmadaEPreservaRecibo() {
        val s = SessaoFlowAuto.criar(106, 1000, 2)
        val envio = s.cenas[0].armarEnvio(1)
        assertThrows(IllegalStateException::class.java) { envio.repetirFalhaConfirmada() }
        val falhou = envio.confirmarFalha("Falhou. Reembolso confirmado.", 2)
        val retry = falhou.repetirFalhaConfirmada()
        assertEquals(FaseCenaFlow.PREPARAR, retry.fase)
        assertEquals(envio.projeto + "-T2", retry.projeto)
        assertEquals(1L, retry.falhas.single().envioArmadoEm)
        assertEquals(retry, s.atualizar(falhou).atualizar(retry).cenas[0])
        val falhouOutraVez = retry.armarEnvio(3).confirmarFalha("Falhou novamente.", 4)
        assertThrows(IllegalStateException::class.java) { falhouOutraVez.repetirFalhaConfirmada() }
        val terceira = falhouOutraVez.novaTentativaAutorizada()
        assertTrue(terceira.projeto.endsWith("-T3"))
        assertEquals(2, terceira.falhas.size)
        assertEquals(terceira, s.atualizar(falhou).atualizar(retry).atualizar(falhouOutraVez).atualizar(terceira).cenas[0])
        assertThrows(IllegalArgumentException::class.java) { s.atualizar(envio.copy(projeto = "outro")) }
    }
    @Test fun retomaEnvioIncertoObservandoSemGerarOutraVez() {
        val cena = SessaoFlowAuto.criar(106, 1795130000000, 2).cenas[0].armarEnvio(100)
        assertEquals(AcaoCenaFlow.OBSERVAR_GERACAO, cena.proximaAcao)
        assertThrows(IllegalStateException::class.java) { cena.armarEnvio(200) }
        val observada = cena.observarEnvio(300).observarEnvio(400)
        assertEquals(300L, observada.envioObservadoEm)
        assertEquals(AcaoCenaFlow.OBSERVAR_GERACAO, observada.copy(ultimoErro = "Conexão interrompida").proximaAcao)
    }
    @Test fun cadaCenaTemProjetoEstavelESeparado() {
        val a = SessaoFlowAuto.criar(106, 1000, 2)
        assertEquals(a, SessaoFlowAuto.criar(106, 1000, 2))
        assertNotEquals(a.cenas[0].projeto, a.cenas[1].projeto)
        assertNotEquals(a.cenas[0].projeto, SessaoFlowAuto.criar(105, 1000, 2).cenas[0].projeto)
        assertNotEquals(a.cenas[0].projeto, SessaoFlowAuto.criar(106, 1001, 2).cenas[0].projeto)
        assertThrows(IllegalStateException::class.java) { a.conferirVersao(1001) }
    }
    @Test fun retomaDownloadSemReaproveitarVideoAnterior() {
        val cena = SessaoFlowAuto.criar(106, 1000, 2).cenas[0].armarEnvio(1)
            .observarResultado("video-da-cena-1").armarDownload(2, setOf(20, 21))
        assertEquals(AcaoCenaFlow.OBSERVAR_DOWNLOAD, cena.proximaAcao)
        assertThrows(IllegalStateException::class.java) { cena.observarDownload("content://media/external/video/media/20", 20) }
        val importando = cena.observarDownload("content://media/external/video/media/22", 22)
        assertEquals(AcaoCenaFlow.IMPORTAR, importando.proximaAcao)
        assertEquals(AcaoCenaFlow.NENHUMA, importando.concluir("a".repeat(64)).proximaAcao)
    }
    @Test fun cancelamentoImpedeCallbacksAtrasadosEConclusao() {
        val s = SessaoFlowAuto.criar(106, 1000, 2).cancelar()
        assertNull(s.proximaCena)
        assertFalse(s.concluida)
        assertTrue(s.cenas.all { it.proximaAcao == AcaoCenaFlow.NENHUMA })
        assertThrows(IllegalStateException::class.java) { s.atualizar(s.cenas[0]) }
        assertThrows(IllegalStateException::class.java) { s.cenas[0].observarResultado("resultado atrasado") }
    }
    @Test fun resultadoNaoPodeMudarDeIdentidadeDuranteRetomada() {
        val c = SessaoFlowAuto.criar(106, 1000, 2).cenas[0].armarEnvio(1).observarResultado("video-1")
        assertEquals(c, c.observarResultado("video-1"))
        assertThrows(IllegalStateException::class.java) { c.observarResultado("video-2") }
    }
}
