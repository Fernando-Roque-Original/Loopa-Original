package br.fabricaafiliados.autonomo

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** Horários locais; o fim é exclusivo. 01:00–08:00 tem 14 buscas. */
internal object AgendaNoturna {
    const val INTERVALO_MS = 30 * 60_000L
    data class Config(val ativo: Boolean = false, val inicioMin: Int = 60, val fimMin: Int = 480, val metodo: String = "padrao", val usarFarmacao: Boolean = false) {
        init {
            require(inicioMin in 0..1439 && fimMin in 0..1439 && inicioMin % 30 == 0 && fimMin % 30 == 0 && inicioMin != fimMin)
            require(metodo in MetodoGeracao.opcoes)
        }
    }
    fun horarios(dia: LocalDate, fuso: ZoneId, cfg: Config): List<Long> {
        val inicio = dia.atTime(LocalTime.of(cfg.inicioMin / 60, cfg.inicioMin % 60)).atZone(fuso).toInstant().toEpochMilli()
        val fim = dia.plusDays(if (cfg.fimMin <= cfg.inicioMin) 1 else 0)
            .atTime(LocalTime.of(cfg.fimMin / 60, cfg.fimMin % 60)).atZone(fuso).toInstant().toEpochMilli()
        return generateSequence(inicio) { it + INTERVALO_MS }.takeWhile { it < fim }.toList()
    }
    fun proximo(agora: Long, fuso: ZoneId, cfg: Config): Long? {
        if (!cfg.ativo) return null
        val dia = Instant.ofEpochMilli(agora).atZone(fuso).toLocalDate()
        return (-1L..2L).flatMap { horarios(dia.plusDays(it), fuso, cfg) }.filter { it > agora }.minOrNull()
    }
    fun vigente(slot: Long, agora: Long, fuso: ZoneId, cfg: Config): Boolean {
        if (!cfg.ativo || agora < slot || agora >= slot + INTERVALO_MS) return false
        val dia = Instant.ofEpochMilli(slot).atZone(fuso).toLocalDate()
        return slot in horarios(dia, fuso, cfg) || slot in horarios(dia.minusDays(1), fuso, cfg)
    }
    data class Janela(val inicio: Long, val fim: Long)
    fun janelaAtual(agora: Long, fuso: ZoneId, cfg: Config): Janela? {
        if (!cfg.ativo) return null
        val dia = Instant.ofEpochMilli(agora).atZone(fuso).toLocalDate()
        return listOf(dia.minusDays(1), dia).map { data ->
            val slots = horarios(data, fuso, cfg)
            Janela(slots.first(), slots.last() + INTERVALO_MS)
        }.firstOrNull { agora >= it.inicio && agora < it.fim }
    }

    fun fonte(slot: Long) = if ((slot / INTERVALO_MS) % 3 == 0L) "mais_vendidos" else "tendencia"
}
