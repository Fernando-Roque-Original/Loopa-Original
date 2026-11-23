package br.fabricaafiliados.autonomo

import android.content.Context

internal enum class VozNarracao(val codigo: String, val rotulo: String, val speaker: Int?) {
    DUPLA("dora_alex", "Dora + Alex · alternar cenas", null),
    DORA("pf_dora", "Dora · calorosa / envolvente · offline", 42),
    ALEX("pm_alex", "Alex · firme / autoridade · offline", 43),
    ANDROID("android", "Voz do Android · PT-BR offline", null);

    companion object {
        fun ler(codigo: String) = entries.firstOrNull { it.codigo == codigo } ?: DORA
    }
}

internal enum class RitmoVoz(val rotulo: String) {
    EMOCIONAL("Emocional · adapta a cadência ao clima da cena"),
    CURIOSO("Curioso · abertura cadenciada"),
    DINAMICO("Dinâmico · frases ágeis"),
    NATURAL("Natural · velocidade constante");
}

internal data class EscolhaVoz(val voz: VozNarracao, val velocidade: Float, val ritmo: RitmoVoz = RitmoVoz.EMOCIONAL) {
    init { require(velocidade.isFinite() && velocidade in .8f..1.25f) { "Use uma velocidade entre 0,80 e 1,25." } }
    fun paraCena(indice: Int, clima: ClimaCena? = null): EscolhaVoz {
        val fator = when (ritmo) {
            RitmoVoz.NATURAL -> 1f
            RitmoVoz.CURIOSO -> if (indice == 0) .94f else if (clima == ClimaCena.TENSAO) 1.06f else 1.02f
            RitmoVoz.DINAMICO -> if (indice == 0) 1f else if (clima == ClimaCena.PRECISAO) 1.02f else 1.07f
            RitmoVoz.EMOCIONAL -> when (clima) {
                ClimaCena.CURIOSO -> .93f
                ClimaCena.TENSAO -> 1.09f
                ClimaCena.PRECISAO -> .91f
                ClimaCena.PROCESSO -> 1.03f
                ClimaCena.CONCLUSAO -> .96f
                null -> if (indice == 0) .93f else 1.02f
            }
        }
        return EscolhaVoz(
            if (voz == VozNarracao.DUPLA) { if (indice % 2 == 0) VozNarracao.DORA else VozNarracao.ALEX } else voz,
            (velocidade * fator).coerceIn(.8f, 1.25f),
            ritmo
        )
    }
}

internal class ConfigVoz(c: Context) {
    private val prefs = c.getSharedPreferences("narracao", Context.MODE_PRIVATE)
    fun obter(): EscolhaVoz = EscolhaVoz(VozNarracao.ler(prefs.getString("voz", "pf_dora").orEmpty()),
        prefs.getFloat("velocidade", 1f).takeIf { it.isFinite() && it in .8f..1.25f } ?: 1f,
        RitmoVoz.entries.firstOrNull { it.name == prefs.getString("ritmo", "EMOCIONAL") } ?: RitmoVoz.EMOCIONAL)
    fun salvar(escolha: EscolhaVoz) {
        check(prefs.edit().putString("voz", escolha.voz.codigo).putFloat("velocidade", escolha.velocidade).putString("ritmo", escolha.ritmo.name).commit())
    }
}
