package br.fabricaafiliados.autonomo

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.random.Random

object Agenda {
    const val MIN_DIARIO = 1
    const val MAX_DIARIO = 30
    const val LIMITE_DIARIO = 15
    private const val INICIO_MIN = 8 * 60
    private const val FIM_MIN = 23 * 60

    /** O dia, fuso, seed e quantidade produzem a mesma grade depois de reiniciar o app. */
    fun horarios(dia: LocalDate, fuso: ZoneId, seed: Long, quantidade: Int = LIMITE_DIARIO): List<Long> {
        val qtd = quantidade.coerceIn(MIN_DIARIO, MAX_DIARIO)
        if (qtd == LIMITE_DIARIO) {
            val random = Random(seed xor dia.toEpochDay())
            return List(LIMITE_DIARIO) { indice ->
                val deslocamento = random.nextInt(7, 16) * if (random.nextBoolean()) 1 else -1
                dia.atTime(LocalTime.of(8 + indice, 30).plusMinutes(deslocamento.toLong()))
                    .atZone(fuso).toInstant().toEpochMilli()
            }
        }
        val random = Random(seed xor dia.toEpochDay() xor (qtd.toLong() shl 32))
        val passo = (FIM_MIN - INICIO_MIN).toDouble() / qtd.toDouble()
        val maxJitter = minOf(15, (passo / 4.0).toInt())
        val minJitter = minOf(7, maxJitter)
        return List(qtd) { indice ->
            val baseMin = (INICIO_MIN + (indice + 0.5) * passo).toInt()
            val deslocamento = if (maxJitter >= 1) {
                random.nextInt(minJitter, maxJitter + 1) * if (random.nextBoolean()) 1 else -1
            } else 0
            val minuto = (baseMin + deslocamento).coerceIn(INICIO_MIN, FIM_MIN - 1)
            dia.atTime(LocalTime.of(minuto / 60, minuto % 60))
                .atZone(fuso).toInstant().toEpochMilli()
        }
    }

    /**
     * Recalcula os horários restantes do próprio dia após um atraso (ex.: falta de internet),
     * respeitando margem mínima a partir de [agora] e intervalo mínimo entre publicações.
     * O que não couber até o fim da janela de hoje fica para a grade de amanhã.
     */
    fun horariosRestantes(
        agora: Long,
        dia: LocalDate,
        fuso: ZoneId,
        quantidade: Int,
        margemMinutos: Int = 20,
        intervaloMinimoMinutos: Int = 20,
    ): List<Long> {
        if (quantidade <= 0) return emptyList()
        val inicioDia = dia.atTime(LocalTime.of(8, 0)).atZone(fuso).toInstant().toEpochMilli()
        val fimDia = dia.atTime(LocalTime.of(22, 50)).atZone(fuso).toInstant().toEpochMilli()
        val inicioBruto = maxOf(inicioDia, agora + margemMinutos * 60_000L)
        // Arredonda para o minuto cheio seguinte para evitar colisões sub-minuto.
        val inicio = ((inicioBruto + 59_999L) / 60_000L) * 60_000L
        if (inicio > fimDia) return emptyList()
        val duracaoMin = ((fimDia - inicio) / 60_000L).toInt()
        val maximoQueCabe = (duracaoMin / intervaloMinimoMinutos) + 1
        val qtdHoje = minOf(quantidade, maximoQueCabe)
        if (qtdHoje == 1) return listOf(inicio)
        val passoMin = duracaoMin.toDouble() / (qtdHoje - 1).toDouble()
        return List(qtdHoje) { indice ->
            val deslocMin = kotlin.math.round(indice * passoMin).toLong()
            minOf(fimDia, inicio + deslocMin * 60_000L)
        }.distinct().sorted()
    }
}
