package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

class CandidatosVideoTest {
    @Test fun preservaCandidatosReprovadosEAlternaSelecaoSemDuplicar() {
        val dir = Files.createTempDirectory("cand-test").toFile()
        try {
            val pasta = File(dir, "candidatos")
            val f1 = File(dir, "g1.mp4").apply { writeText("video-gemini-1") }
            val f2 = File(dir, "fl1.mp4").apply { writeText("video-flow-1") }
            val f3 = File(dir, "loc1.mp4").apply { writeText("video-local-1") }

            val c1 = CandidatosVideo.registrarEmPasta(
                pasta = pasta,
                motor = "gemini",
                arquivoOrigem = f1,
                sha256 = "sha-g1",
                aprovadoIa = false,
                motivoIa = "Fundo um pouco diferente.",
                selecionado = false,
                agora = 1000L,
            )
            assertEquals("Gemini · Tentativa 1", c1.rotulo)
            assertEquals(false, c1.aprovadoIa)
            assertFalse(c1.selecionado)

            val c2 = CandidatosVideo.registrarEmPasta(
                pasta = pasta,
                motor = "flow",
                arquivoOrigem = f2,
                sha256 = "sha-fl1",
                aprovadoIa = false,
                motivoIa = "Ângulo alternativo.",
                selecionado = false,
                agora = 2000L,
            )
            assertEquals("Flow · Tentativa 1", c2.rotulo)

            val c3 = CandidatosVideo.registrarEmPasta(
                pasta = pasta,
                motor = "local",
                arquivoOrigem = f3,
                sha256 = "sha-loc1",
                aprovadoIa = null,
                motivoIa = null,
                selecionado = true,
                agora = 3000L,
            )
            assertEquals("Montagem local", c3.rotulo)
            assertTrue(c3.selecionado)

            // Re-registrar mesmo SHA não duplica o arquivo
            CandidatosVideo.registrarEmPasta(pasta, "local", f3, "sha-loc1", selecionado = true, agora = 4000L)
            val lista = CandidatosVideo.listarEmPasta(pasta)
            assertEquals(3, lista.size)
            assertEquals(c3.id, lista.single { it.selecionado }.id)

            // Operador escolhe o vídeo do Gemini que a IA tinha reprovado
            val escolhido = CandidatosVideo.marcarSelecionadoEmPasta(pasta, c1.id)
            assertNotNull(escolhido)
            assertTrue(escolhido!!.selecionado)
            val aposTroca = CandidatosVideo.listarEmPasta(pasta)
            assertEquals(c1.id, aposTroca.single { it.selecionado }.id)
            assertTrue(File(aposTroca.first().arquivo).isFile)
        } finally {
            dir.deleteRecursively()
        }
    }
}
