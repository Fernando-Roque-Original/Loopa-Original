package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class SeletorArquivoFlowTest {
    private fun no(
        indice: Int,
        resourceId: String = "",
        texto: String = "",
        contentDesc: String = "",
        className: String = "android.widget.TextView",
        caixa: CaixaPx = CaixaPx(100, 300, 560, 360),
        clickable: Boolean = true,
        editable: Boolean = false,
        visible: Boolean = true,
    ) = CandidatoNo(
        indice = indice,
        resourceId = resourceId,
        texto = texto,
        contentDesc = contentDesc,
        hintText = "",
        className = className,
        caixa = caixa,
        clickable = clickable,
        editable = editable,
        visible = visible,
        enabled = true,
    )

    @Test fun ignoraCaixaDePesquisaELinhaDeHistoricoDoDocumentsUi() {
        val nomeArquivo = "FAB-FLOW-47-59877a135268.jpg"
        val telaHistorico = listOf(
            no(
                indice = 1,
                resourceId = "com.google.android.documentsui:id/search_src_text",
                texto = nomeArquivo,
                className = "android.widget.EditText",
                caixa = CaixaPx(120, 60, 600, 120),
                editable = true,
            ),
            no(
                indice = 2,
                resourceId = "android:id/text1",
                texto = "FAB-FLOW-47-59877a135268",
                caixa = CaixaPx(160, 260, 560, 320),
            ),
            no(
                indice = 3,
                resourceId = "com.google.android.documentsui:id/icon2",
                contentDesc = "Remover",
                className = "android.widget.ImageView",
                caixa = CaixaPx(600, 265, 660, 315),
            ),
        )
        assertNull(SeletorArquivoFlow.encontrarArquivoNoPicker(telaHistorico, nomeArquivo))
        val sugestao = SeletorArquivoFlow.encontrarSugestaoHistorico(telaHistorico, "FAB-FLOW-47-59877a135268")
        assertNotNull(sugestao)
        assertEquals(2, sugestao!!.indice)
    }

    @Test fun selecionaArquivoRealDoDocumentsUiQuandoListaCarrega() {
        val nomeArquivo = "FAB-FLOW-47-59877a135268.jpg"
        val telaComResultado = listOf(
            no(
                indice = 1,
                resourceId = "com.google.android.documentsui:id/search_src_text",
                texto = "FAB-FLOW-47-59877a135268",
                className = "android.widget.EditText",
                caixa = CaixaPx(120, 60, 600, 120),
                editable = true,
            ),
            no(
                indice = 2,
                resourceId = "android:id/title",
                texto = "FAB-FLOW-47-59877a135268.jpg",
                caixa = CaixaPx(40, 420, 340, 460),
                clickable = false,
            ),
        )
        val alvo = SeletorArquivoFlow.encontrarArquivoNoPicker(telaComResultado, nomeArquivo)
        assertNotNull(alvo)
        assertEquals(2, alvo!!.indice)
    }

    @Test fun extraiNomeAlbumFlowDoArquivoDeReferencia() {
        assertEquals("FAB-FLOW-47", SeletorArquivoFlow.extrairNomeAlbumFlow("FAB-FLOW-47-59877a135268.jpg"))
        assertNull(SeletorArquivoFlow.extrairNomeAlbumFlow("foto-comum.jpg"))
    }
}
