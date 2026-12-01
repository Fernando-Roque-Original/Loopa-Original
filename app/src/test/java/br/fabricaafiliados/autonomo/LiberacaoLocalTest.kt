package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class LiberacaoLocalTest {
    private val item = PostagemAgendada(id = 1, produtoId = 2, videoUri = "content://video/1", videoSha256 = "a".repeat(64),
        roteiro = "Roteiro do produto.", legenda = "Produto #casa #oferta", fotosBase = "fotos-originais")
    private fun prova(motor: String = "local", fotos: Boolean = true, roteiro: Boolean = true,
                      offline: Boolean = true, auditada: Boolean = false) =
        LiberacaoLocal.registrar(item, motor, fotos, roteiro, offline, auditada)

    @Test fun localEGeminiAuditadoSaoElegiveisSomenteComOpcaoAtivada() {
        for (token in listOf(prova(), prova(OrdemGeracao.MOTOR_LOCAL_GEMINI, offline = false, auditada = true),
            prova(OrdemGeracao.MOTOR_LOCAL_GEMINI, offline = true))) {
            assertNotNull(token)
            val validado = item.copy(validacaoLocal = token)
            assertTrue(LiberacaoLocal.confere(validado))
            assertFalse(LiberacaoLocal.semConferencia(ConfigPostagemMassa(), validado))
            assertTrue(LiberacaoLocal.semConferencia(ConfigPostagemMassa(dispensarConferenciaLocal = true), validado))
        }
        assertNull(prova(fotos = false)); assertNull(prova(roteiro = false))
        assertNull(prova(OrdemGeracao.MOTOR_LOCAL_GEMINI, offline = false))
        for (motor in listOf("gemini", "flow", "storyboard", "importado")) assertNull(prova(motor, auditada = true))
    }
    @Test fun qualquerMudancaNaMidiaOuNoConteudoRevogaEvidencia() {
        val v = item.copy(validacaoLocal = prova())
        for (mudou in listOf(v.copy(id = 5), v.copy(produtoId = 6), v.copy(videoUri = "outro"),
            v.copy(videoSha256 = "b".repeat(64)), v.copy(roteiro = "Outra fala"), v.copy(legenda = "Outra legenda"), v.copy(fotosBase = "outras fotos")))
            assertFalse(LiberacaoLocal.confere(mudou))
    }
    @Test fun copiaIdenticaPrecisaDeNovaEvidenciaMasNaoDeNovaGeracao() {
        val v = item.copy(validacaoLocal = prova())
        val copia = v.copy(id = 3, videoUri = "content://video/3", fotosBase = "copia das fotos")
        assertFalse(LiberacaoLocal.confere(copia))
        assertTrue(LiberacaoLocal.confere(copia.copy(validacaoLocal = LiberacaoLocal.copiarEvidencia(v, copia))))
        assertNull(LiberacaoLocal.copiarEvidencia(v, copia.copy(videoSha256 = "b".repeat(64))))
    }
    @Test fun repeticaoVemDesligadaESessaoAntigaContinuaCompativel() {
        val antiga = org.json.JSONObject(SessaoPostagemMassa(1, listOf(1), ConfigPostagemMassa()).json())
            .apply { remove("dispensarConferenciaLocal"); remove("repeticoes"); remove("intervaloRepeticaoSeg") }
        val cfg = SessaoPostagemMassa.de(antiga.toString()).config
        assertEquals(1, cfg.repeticoes); assertFalse(cfg.dispensarConferenciaLocal)
        val nova = SessaoPostagemMassa(1, listOf(1), ConfigPostagemMassa(120, 30, true, 3, 7200))
        assertEquals(nova, SessaoPostagemMassa.de(nova.json()))
        assertThrows(IllegalArgumentException::class.java) { ConfigPostagemMassa(repeticoes = 0) }
        assertThrows(IllegalArgumentException::class.java) { ConfigPostagemMassa(repeticoes = 101) }
        assertThrows(IllegalArgumentException::class.java) { ConfigPostagemMassa(intervaloRepeticaoSeg = 59) }
    }
}
