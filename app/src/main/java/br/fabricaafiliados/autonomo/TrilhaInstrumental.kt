package br.fabricaafiliados.autonomo

import java.util.Locale
import kotlin.random.Random

/**
 * Catálogo fechado de instrumentais animados 100% livres de direitos (CC0-1.0).
 * Procedência, licenças e hashes SHA-256 auditáveis em `assets/musicas/catalogo.json`.
 */
internal object TrilhaInstrumental {
    val faixas = listOf(
        "upbeat-pop-groove",
        "funky-shop-bounce",
        "energy-drop-promo",
        "bright-tech-pulse",
        "happy-cta-spark",
    )

    fun escolher(ultima: String?, random: Random = Random.Default): String =
        faixas.filterNot { it == ultima }.random(random)

    fun paraClima(clima: ClimaCena): String = when (clima) {
        ClimaCena.CURIOSO -> "funky-shop-bounce"
        ClimaCena.PRECISAO -> "bright-tech-pulse"
        ClimaCena.PROCESSO -> "upbeat-pop-groove"
        ClimaCena.TENSAO -> "energy-drop-promo"
        ClimaCena.CONCLUSAO -> "happy-cta-spark"
    }

    /** Uma faixa contínua por bloco, sem reiniciar quando apenas a cena muda. */
    fun agruparBlocos(faixasPorCena: List<String>, duracoes: List<Double>): List<Pair<String, Double>> {
        require(faixasPorCena.isNotEmpty() && faixasPorCena.size == duracoes.size)
        require(faixasPorCena.all { it in faixas } && duracoes.all { it.isFinite() && it > 0 })
        val blocos = mutableListOf<Pair<String, Double>>()
        faixasPorCena.zip(duracoes).forEach { (faixa, duracao) ->
            val ultimo = blocos.lastOrNull()
            if (ultimo?.first == faixa) blocos[blocos.lastIndex] = faixa to ultimo.second + duracao
            else blocos += faixa to duracao
        }
        return blocos
    }

    /**
     * A voz chega normalizada a -16 LUFS; a cama animada entra viva a -25 LUFS e recua
     * imediatamente via sidechaincompress durante a fala, subindo nas pausas e fechamento.
     */
    fun filtro(duracaoSeg: Double): String {
        require(duracaoSeg.isFinite() && duracaoSeg > 0)
        fun n(v: Double) = String.format(Locale.ROOT, "%.5f", v)
        return "[0:a]asplit=2[voz][controle];" +
            "[1:a]loudnorm=I=-25:TP=-6:LRA=7,atrim=duration=${n(duracaoSeg)},asetpts=PTS-STARTPTS," +
            "afade=t=in:d=0.18,afade=t=out:st=${n(maxOf(0.0, duracaoSeg - .55))}:d=0.55[musica];" +
            "[musica][controle]sidechaincompress=threshold=0.020:ratio=5:attack=8:release=220[fundo];" +
            "[voz][fundo]amix=inputs=2:duration=first:normalize=0,alimiter=limit=0.84:level=false[a]"
    }
}
