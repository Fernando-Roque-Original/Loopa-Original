package br.fabricaafiliados.autonomo

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import java.io.File

internal data class QuadroStoryboard(
    val indice: Int,
    val left: Int,
    val top: Int,
    val width: Int,
    val height: Int,
)

/**
 * Fatia um storyboard editorial em grade 2 colunas × 3 linhas (6 cenas)
 * em 6 quadros individuais limpos para uso na Montagem Local.
 */
internal object StoryboardFatiador {
    const val COLUNAS = 2
    const val LINHAS = 3

    /**
     * Calcula os 6 retângulos de corte em ordem de leitura (esquerda->direita, cima->baixo),
     * aplicando margem interna de 3% em cada célula para remover divisórias entre painéis.
     */
    fun calcularQuadros2x3(
        largura: Int,
        altura: Int,
        margemFracao: Double = 0.03,
    ): List<QuadroStoryboard> {
        require(largura >= COLUNAS * 16 && altura >= LINHAS * 16) {
            "Dimensões inválidas para storyboard 2×3: ${largura}x${altura}."
        }
        val m = margemFracao.coerceIn(0.0, 0.15)
        val cellW = largura / COLUNAS
        val cellH = altura / LINHAS
        val padX = (cellW * m).toInt()
        val padY = (cellH * m).toInt()
        val saida = mutableListOf<QuadroStoryboard>()
        var idx = 0
        for (row in 0 until LINHAS) {
            for (col in 0 until COLUNAS) {
                val x0 = col * cellW + padX
                val y0 = row * cellH + padY
                val x1 = ((col + 1) * cellW - padX).coerceAtMost(largura)
                val y1 = ((row + 1) * cellH - padY).coerceAtMost(altura)
                saida += QuadroStoryboard(
                    indice = idx++,
                    left = x0,
                    top = y0,
                    width = (x1 - x0).coerceAtLeast(16),
                    height = (y1 - y0).coerceAtLeast(16),
                )
            }
        }
        return saida
    }

    fun fatiarParaArquivos(storyboard: File, pastaDestino: File): List<File> {
        require(storyboard.isFile && storyboard.length() > 0L) { "Arquivo de storyboard 2×3 indisponível." }
        val bmp = BitmapFactory.decodeFile(storyboard.path)
            ?: error("Não foi possível decodificar a imagem do storyboard 2×3.")
        pastaDestino.mkdirs()
        return try {
            val quadros = calcularQuadros2x3(bmp.width, bmp.height)
            quadros.map { q ->
                val corte = Bitmap.createBitmap(bmp, q.left, q.top, q.width, q.height)
                val destino = File(pastaDestino, "storyboard-quadro-${q.indice + 1}.jpg")
                try {
                    destino.outputStream().use { out ->
                        corte.compress(Bitmap.CompressFormat.JPEG, 92, out)
                    }
                } finally {
                    corte.recycle()
                }
                destino
            }
        } finally {
            bmp.recycle()
        }
    }
}
