package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class LimpezaFlowTest {
    private fun no(
        indice: Int,
        desc: String = "",
        texto: String = "",
        clickable: Boolean = true,
        top: Int = 400,
        bottom: Int = 560,
        left: Int = 40,
        right: Int = 1040,
    ) = CandidatoNo(
        indice = indice,
        texto = texto,
        contentDesc = desc,
        hintText = "",
        resourceId = "",
        className = "android.view.View",
        clickable = clickable,
        editable = false,
        visible = true,
        enabled = true,
        caixa = CaixaPx(left, top, right, bottom),
    )

    @Test fun detectaListaVaziaEmPortuguesEIngles() {
        assertTrue(MonitorLimpezaFlow.ehListaVazia(listOf(no(0, desc = "Nenhum projeto foi encontrado"))))
        assertTrue(MonitorLimpezaFlow.ehListaVazia(listOf(no(0, texto = "No projects found"))))
        assertFalse(MonitorLimpezaFlow.ehListaVazia(listOf(no(0, desc = "O título do projeto é FAB1-C1, 2 itens"))))
    }

    @Test fun alinhaMaisOpcoesAoCartaoCorretoEIgnoraMenuDoTopo() {
        val menuTopo = no(0, desc = "Mais opções", top = 80, bottom = 180, left = 920, right = 1040)
        val cartao1 = no(1, desc = "O título do projeto é FAB10-C1, 2 itens", top = 400, bottom = 600)
        val menu1 = no(2, desc = "Mais opções", top = 460, bottom = 540, left = 920, right = 1040)
        val cartao2 = no(3, desc = "Project title is FAB10-C2, 1 item", top = 700, bottom = 900)
        val menu2 = no(4, desc = "More options", top = 760, bottom = 840, left = 920, right = 1040)

        val par = MonitorLimpezaFlow.maisOpcoesDoProjeto(listOf(menuTopo, cartao1, menu1, cartao2, menu2), alturaTela = 2340)
        assertNotNull(par)
        assertEquals(cartao1.indice, par!!.first.indice)
        assertEquals(menu1.indice, par.second.indice)

        val parEn = MonitorLimpezaFlow.maisOpcoesDoProjeto(listOf(menuTopo, cartao2, menu2), alturaTela = 2340)
        assertNotNull(parEn)
        assertEquals(cartao2.indice, parEn!!.first.indice)
        assertEquals(menu2.indice, parEn.second.indice)
    }

    @Test fun reconheceMenuOpcoesEDialogoConfirmacaoExcluir() {
        val menu = listOf(
            no(0, desc = "Dispensar menu"),
            no(1, desc = "Renomear"),
            no(2, desc = "Excluir"),
        )
        assertTrue(MonitorLimpezaFlow.ehMenuOpcoesProjeto(menu))
        assertEquals(2, MonitorLimpezaFlow.botaoExcluir(menu)?.indice)

        val dialogoPt = listOf(
            no(0, desc = "Excluir projeto", clickable = false),
            no(1, desc = "Cancelar"),
            no(2, desc = "Excluir"),
        )
        assertTrue(MonitorLimpezaFlow.ehDialogoExcluirProjeto(dialogoPt))
        assertEquals(2, MonitorLimpezaFlow.botaoExcluir(dialogoPt)?.indice)

        val dialogoEn = listOf(
            no(0, texto = "Permanently delete the project?", clickable = false),
            no(1, texto = "Delete"),
        )
        assertTrue(MonitorLimpezaFlow.ehDialogoExcluirProjeto(dialogoEn))
        assertEquals(1, MonitorLimpezaFlow.botaoExcluir(dialogoEn)?.indice)
    }
}
