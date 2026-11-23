package br.fabricaafiliados.autonomo

import java.util.Locale
import kotlin.random.Random

/** Catálogo fechado de instrumentais CC0; procedência e licença em assets/musicas. */
internal object TrilhaInstrumental {
    val faixas = listOf("evergreen-open-road", "horizon-monolith", "afterglow-vast", "quiet-room", "bedroom-window-outlands")

    fun escolher(ultima: String?, random: Random = Random.Default): String =
        faixas.filterNot { it == ultima }.random(random)

    fun paraClima(clima: ClimaCena): String = when (clima) {
        ClimaCena.CURIOSO -> "bedroom-window-outlands"
        ClimaCena.PRECISAO -> "quiet-room"
        ClimaCena.PROCESSO -> "evergreen-open-road"
        ClimaCena.TENSAO -> "horizon-monolith"
        ClimaCena.CONCLUSAO -> "afterglow-vast"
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

    /** A voz já chega normalizada a -16 LUFS; cama a -34 LUFS e redução adicional durante a fala. */
    fun filtro(duracaoSeg: Double): String {
        require(duracaoSeg.isFinite() && duracaoSeg > 0)
        fun n(v: Double) = String.format(Locale.ROOT, "%.5f", v)
        return "[0:a]asplit=2[voz][controle];" +
            "[1:a]loudnorm=I=-34:TP=-9:LRA=7,atrim=duration=${n(duracaoSeg)},asetpts=PTS-STARTPTS," +
            "afade=t=in:d=0.18,afade=t=out:st=${n(maxOf(0.0, duracaoSeg - .55))}:d=0.55[musica];" +
            "[musica][controle]sidechaincompress=threshold=0.025:ratio=4:attack=10:release=250[fundo];" +
            "[voz][fundo]amix=inputs=2:duration=first:normalize=0,alimiter=limit=0.84:level=false[a]"
    }
}
