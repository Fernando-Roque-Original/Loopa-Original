package br.fabricaafiliados.autonomo

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.random.Random

object Agenda {
    const val LIMITE_DIARIO = 15

    /** O dia, fuso e seed persistido produzem a mesma grade depois de reiniciar o app. */
    fun horarios(dia: LocalDate, fuso: ZoneId, seed: Long): List<Long> {
        val random = Random(seed xor dia.toEpochDay())
        return List(LIMITE_DIARIO) { indice ->
            val deslocamento = random.nextInt(7, 16) * if (random.nextBoolean()) 1 else -1
            dia.atTime(LocalTime.of(8 + indice, 30).plusMinutes(deslocamento.toLong()))
                .atZone(fuso).toInstant().toEpochMilli()
        }
    }
}
