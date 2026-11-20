package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class FlowDownloadsTest {
    private val cena = CenaFlowAuto(0, "teste").armarEnvio(100).observarResultado("resultado").armarDownload(20_100, setOf(1, 2))
    private fun video(id: Long, dono: String? = FlowRepositorio.PACOTE_GOOGLE, data: Long = 21, pendente: Boolean = false, bytes: Long = 20) =
        VideoBaixadoFlow(id, "content://media/external/video/media/$id", "video-$id.mp4", dono, data, pendente, bytes)
    @Test fun aceitaSomenteArquivoNovoCompletoDoFlow() {
        val lista = listOf(video(1), video(3, "outro.app"), video(4, null), video(5, data = 19), video(6, pendente = true), video(7, bytes = 0), video(8))
        assertEquals(8L, FlowDownloads.selecionar(lista, cena)!!.id)
    }
    @Test fun recusaAmbiguidadeEmVezDeEscolherOMaisRecente() {
        assertThrows(IllegalStateException::class.java) { FlowDownloads.selecionar(listOf(video(8), video(9, data = 22)), cena) }
    }
    @Test fun aguardaArquivoAindaPendenteSemRepetirDownload() {
        assertNull(FlowDownloads.selecionar(listOf(video(8, pendente = true)), cena))
        assertEquals(AcaoCenaFlow.OBSERVAR_DOWNLOAD, cena.proximaAcao)
        assertEquals(8L, FlowDownloads.selecionar(listOf(video(8)), cena)!!.id)
    }
}
