package br.fabricaafiliados.autonomo

import org.junit.Assert.*
import org.junit.Test

class RotuloIaDetectorTest {
    private val w = 1080
    private val h = 2340
    private fun no(id: String, texto: String, caixa: CaixaPx) = CandidatoNo(1,
        "com.shopee.br.dfpluginshopee16:id/$id", texto, "", "", "android.widget.TextView",
        caixa, false, false, true, true)
    private val titulo = no("tv_ai_generated_title", "Rótulo de conteúdo gerado por IA", CaixaPx(44, 1488, 876, 1547))
    private val descricao = no("tv_ai_generated_desc", "Ative isso se o seu vídeo incluir conteúdo gerado por IA", CaixaPx(44, 1553, 876, 1761))
    private val track = CaixaPx(911, 1590, 1034, 1658)
    private fun imagem(ativo: Boolean, deslocamento: Int = 0): IntArray {
        val pixels = IntArray(w * h) { 0xFFFFFFFF.toInt() }
        for (y in track.top + deslocamento until track.bottom + deslocamento)
            for (x in track.left until track.right) pixels[y * w + x] = if (ativo) 0xFF00C62A.toInt() else 0xFFDFDFDF.toInt()
        // Outro switch verde, fora da seção de IA.
        for (y in 1340..1390) for (x in 911..1033) pixels[y * w + x] = 0xFF00C62A.toInt()
        return pixels
    }
    @Test fun reconheceDesligadoELigadoNaRegiaoAncorada() {
        val roi = RotuloIaDetector.regiao(listOf(titulo, descricao), w, h)!!
        assertEquals(RotuloIaDetector.Controle(track, false), RotuloIaDetector.detectar(w, h, imagem(false), roi))
        assertEquals(RotuloIaDetector.Controle(track, true), RotuloIaDetector.detectar(w, h, imagem(true), roi))
    }
    @Test fun acompanhaDeslocamentoDoLayoutSemCoordenadaFixa() {
        val desloc = 220
        fun deslocar(n: CandidatoNo) = n.copy(caixa = n.caixa.let { CaixaPx(it.left, it.top + desloc, it.right, it.bottom + desloc) })
        val roi = RotuloIaDetector.regiao(listOf(deslocar(titulo), deslocar(descricao)), w, h)!!
        val controle = RotuloIaDetector.detectar(w, h, imagem(true, desloc), roi)!!
        assertEquals(track.top + desloc, controle.caixa.top)
        assertTrue(controle.ativo)
    }
    @Test fun recusaTituloAusenteENaoUsaOutroSwitchComoFallback() {
        assertNull(RotuloIaDetector.regiao(listOf(descricao), w, h))
        val roi = RotuloIaDetector.regiao(listOf(titulo, descricao), w, h)!!
        assertNull(RotuloIaDetector.detectar(w, h, IntArray(w * h) { -1 }, roi))
    }
    @Test fun recusaDoisControlesNaMesmaSecao() {
        val pixels = imagem(false)
        for (y in 1680..1747) for (x in 911..1033) pixels[y * w + x] = 0xFF00C62A.toInt()
        assertNull(RotuloIaDetector.detectar(w, h, pixels, RotuloIaDetector.regiao(listOf(titulo, descricao), w, h)!!))
    }
}
