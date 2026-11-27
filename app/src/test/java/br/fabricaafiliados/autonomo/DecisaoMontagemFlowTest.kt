package br.fabricaafiliados.autonomo

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DecisaoMontagemFlowTest {
    @Test fun analiseIndisponivelRetentaAntesDeLiberarParaConferenciaManual() {
        assertFalse(DecisaoMontagemFlow.deveSeguirSemAnaliseIa(0))
        assertFalse(DecisaoMontagemFlow.deveSeguirSemAnaliseIa(1))
        assertTrue(DecisaoMontagemFlow.deveSeguirSemAnaliseIa(2))
        assertTrue(DecisaoMontagemFlow.deveSeguirSemAnaliseIa(5))
    }

    @Test fun erroTransitorioRetentaApenasAteOLimiteEDeterministicoNaoRetenta() {
        assertTrue(DecisaoMontagemFlow.deveTentarNovamente(0, "SocketTimeoutException"))
        assertTrue(DecisaoMontagemFlow.deveTentarNovamente(1, "HTTP 503"))
        assertFalse(DecisaoMontagemFlow.deveTentarNovamente(2, "HTTP 503"))

        assertFalse(DecisaoMontagemFlow.deveTentarNovamente(0, "Este vídeo já existe na fila."))
        assertFalse(DecisaoMontagemFlow.deveTentarNovamente(0, "Conferência Produto×Vídeo bloqueou a montagem: divergiu"))
        assertFalse(DecisaoMontagemFlow.deveTentarNovamente(0, "A postagem foi removida durante a montagem."))
        assertFalse(DecisaoMontagemFlow.deveTentarNovamente(0, "Foto real do produto indisponível."))
    }
}
