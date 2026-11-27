package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.file.Files

class LimpezaArmazenamentoTest {
    private fun postagem(id: Long, estado: Estado, videoUri: String? = null) =
        PostagemAgendada(id = id, produtoId = id, estado = estado.name, videoUri = videoUri)

    @Test fun separaAtivosDeFinalizadosEProtegeVideosEmUso() {
        val lista = listOf(
            postagem(1, Estado.PUBLICADO, "content://media/external_primary/video/media/101"),
            postagem(2, Estado.DESCARTADO, "content://media/external_primary/video/media/102"),
            postagem(3, Estado.CANCELADO, "content://media/external_primary/video/media/103"),
            postagem(4, Estado.AGENDADO, "content://media/external_primary/video/media/104"),
            postagem(5, Estado.PRONTO, "content://media/external_primary/video/media/105"),
            postagem(6, Estado.PREPARANDO),
        )
        assertEquals(setOf(4L, 5L, 6L), LimpezaArmazenamento.idsPostagensAtivas(lista))
        assertEquals(setOf(6L), LimpezaArmazenamento.idsEmProducao(lista))
        assertEquals(setOf(104L, 105L), LimpezaArmazenamento.idsVideosAtivos(lista))
    }

    @Test fun coletaSomenteArquivosInternosECacheDeItensFinalizadosOuOrfaos() {
        val raiz = Files.createTempDirectory("limpeza-teste").toFile()
        try {
            val filesDir = File(raiz, "files").apply { mkdirs() }
            val cacheDir = File(raiz, "cache").apply { mkdirs() }

            // Postagem 1: finalizada (deve entrar na limpeza)
            File(filesDir, "videos/1/foto.jpg").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(1200)) }
            File(filesDir, "flow/1/cena-1.mp4").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(4000)) }
            File(filesDir, "narracao/1.json").apply { parentFile!!.mkdirs(); writeText("{}") }

            // Postagem 2: agendada (ativa, não em produção -> preserva fotos/narração, limpa só tentativas/)
            File(filesDir, "videos/2/foto.jpg").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(1200)) }
            File(filesDir, "flow/2/pacote.json").apply { parentFile!!.mkdirs(); writeText("{}") }
            File(filesDir, "flow/2/tentativas/antiga.mp4").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(3000)) }
            File(filesDir, "narracao/2.json").apply { parentFile!!.mkdirs(); writeText("{}") }

            // Postagem 3: em produção (preserva tudo, inclusive cache)
            File(filesDir, "flow/3/tentativas/atual.mp4").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(2000)) }
            File(cacheDir, "producao-3/tmp.mp4").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(5000)) }

            // Cache órfão da postagem 1 e 99
            File(cacheDir, "montagem-flow-1/tmp.mp4").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(2500)) }
            File(cacheDir, "producao-99/tmp.mp4").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(1500)) }

            // Arquivos de sistema que NUNCA podem entrar
            File(filesDir, "boxes.json").writeText("{}")
            File(filesDir, "kokoro/model.onnx").apply { parentFile!!.mkdirs(); writeBytes(ByteArray(100)) }

            val internos = LimpezaArmazenamento.coletarArquivosInternosRemoviveis(
                filesDir,
                idsAtivos = setOf(2L, 3L),
                idsProducao = setOf(3L),
            )
            val caminhosInternos = internos.map { it.relativeTo(filesDir).path }.toSet()
            assertEquals(setOf("videos/1", "flow/1", "flow/2/tentativas", "narracao/1.json"), caminhosInternos)

            val caches = LimpezaArmazenamento.coletarPastasCacheRemoviveis(cacheDir, idsProducao = setOf(3L))
            assertEquals(setOf("montagem-flow-1", "producao-99"), caches.map { it.name }.toSet())
        } finally {
            raiz.deleteRecursively()
        }
    }

    @Test fun reconhecePastasDeCacheEAlbunsFlow() {
        assertEquals(42L, LimpezaArmazenamento.extrairIdDePastaCache("producao-42"))
        assertEquals(7L, LimpezaArmazenamento.extrairIdDePastaCache("montagem-flow-7"))
        assertNull(LimpezaArmazenamento.extrairIdDePastaCache("outro-dir"))

        assertEquals(15L, LimpezaArmazenamento.extrairIdDeAlbumFlow("Pictures/FAB-FLOW-15/"))
        assertNull(LimpezaArmazenamento.extrairIdDeAlbumFlow("Pictures/Camera/"))
    }

    @Test fun whitelistDownloadsTemporariosFlowProtegeArquivosPessoais() {
        assertTrue(LimpezaArmazenamento.ehDownloadTemporarioFlowOuGemini("Creating_UGC_product_video_3471e129.mp4"))
        assertTrue(LimpezaArmazenamento.ehDownloadTemporarioFlowOuGemini("Create_product_video_generation_…_b1d6e751.mp4"))
        assertTrue(LimpezaArmazenamento.ehDownloadTemporarioFlowOuGemini("gemini_generated_video_12345.mp4"))
        assertTrue(LimpezaArmazenamento.ehDownloadTemporarioFlowOuGemini("FAB-FLOW-22-bd775107c5d4.jpg_36a8f989.jpg"))

        assertFalse(LimpezaArmazenamento.ehDownloadTemporarioFlowOuGemini("documento_pessoal.pdf"))
        assertFalse(LimpezaArmazenamento.ehDownloadTemporarioFlowOuGemini("app_instalador.apk"))
        assertFalse(LimpezaArmazenamento.ehDownloadTemporarioFlowOuGemini("FAB-53.mp4"))
        assertFalse(LimpezaArmazenamento.ehDownloadTemporarioFlowOuGemini("VID_20261126_203011.mp4"))
    }

    @Test fun coletaDownloadsTemporariosRespeitaCarenciaDe10MinutosEArquivosPessoais() {
        val dir = Files.createTempDirectory("downloads-teste").toFile()
        try {
            val agora = 1_795_700_000_000L
            val antigoFlow = File(dir, "Creating_UGC_product_video_3471e129.mp4").apply {
                writeBytes(ByteArray(1024))
                setLastModified(agora - LimpezaArmazenamento.CARENCIA_DOWNLOAD_FLOW_ORFAO_MS - 60_000L)
            }
            val recenteFlow = File(dir, "Creating_video_product_showcase_bf59b27c.mp4").apply {
                writeBytes(ByteArray(1024))
                setLastModified(agora - 60_000L)
            }
            val pessoal = File(dir, "documento_pessoal.pdf").apply {
                writeBytes(ByteArray(1024))
                setLastModified(agora - 86_400_000L)
            }
            val alvos = LimpezaArmazenamento.coletarDownloadsTemporariosRemoviveis(dir, agoraMs = agora)
            assertEquals(listOf(antigoFlow.name), alvos.map { it.name })
            assertTrue(recenteFlow.exists() && pessoal.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun galeriaHelperReconheceSomenteOrfaosFabSemDonoParaAutoCura() {
        assertTrue(GaleriaHelper.ehOrfaoFabSemDono("FAB-14.mp4", null))
        assertTrue(GaleriaHelper.ehOrfaoFabSemDono("FAB-17.mp4", ""))
        assertFalse(GaleriaHelper.ehOrfaoFabSemDono("FAB-14.mp4", "com.outro.app"))
        assertFalse(GaleriaHelper.ehOrfaoFabSemDono("meu_video.mp4", null))
    }
}
