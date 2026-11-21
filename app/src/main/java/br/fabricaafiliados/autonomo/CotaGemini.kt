package br.fabricaafiliados.autonomo

import android.content.Context
import java.text.Normalizer
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Interpreta o tempo de espera informado pelo Gemini quando o limite de geração
 * de vídeos acaba. Sem dependências do Android para permitir testes completos na JVM.
 */
internal object ParserCotaGemini {
    /** Janela padrão quando o Gemini informa limite sem dizer o horário de liberação. */
    const val COOLDOWN_PADRAO_MS = 5L * 60 * 60 * 1000L
    const val COOLDOWN_AMANHA_SEM_HORA_MS = 24L * 60 * 60 * 1000L
    const val MINIMO_MS = 5L * 60 * 1000L
    const val MAXIMO_MS = 7L * 24 * 60 * 60 * 1000L

    private val MESES = mapOf(
        "jan" to 1, "janeiro" to 1, "january" to 1,
        "fev" to 2, "fevereiro" to 2, "feb" to 2, "february" to 2,
        "mar" to 3, "marco" to 3, "march" to 3,
        "abr" to 4, "abril" to 4, "apr" to 4, "april" to 4,
        "mai" to 5, "maio" to 5, "may" to 5,
        "jun" to 6, "junho" to 6, "june" to 6,
        "jul" to 7, "julho" to 7, "july" to 7,
        "ago" to 8, "agosto" to 8, "aug" to 8, "august" to 8,
        "set" to 9, "setembro" to 9, "sep" to 9, "sept" to 9, "september" to 9,
        "out" to 10, "outubro" to 10, "oct" to 10, "october" to 10,
        "nov" to 11, "novembro" to 11, "november" to 11,
        "dez" to 12, "dezembro" to 12, "dec" to 12, "december" to 12,
    )

    private val REGEX_DURACAO_COMPLETA = Regex(
        """(?i)(?:em|daqui\s+a|in|aguarde|espere|wait)\s+(\d{1,3})\s*(?:horas?|hours?|hrs?|h)\s*(?:e|and)?\s*(\d{1,2})\s*(?:minutos?|minutes?|mins?|m)\b"""
    )
    private val REGEX_DURACAO_DIAS = Regex(
        """(?i)(?:em|daqui\s+a|in|por|for|aguarde|espere)\s+(\d{1,2})\s*(?:dias?|days?)\b"""
    )
    private val REGEX_DURACAO_HORAS = Regex(
        """(?i)(?:em|daqui\s+a|in|por|for|aguarde|espere)\s+(\d{1,3})\s*(?:horas?|hours?|hrs?|h)\b"""
    )
    private val REGEX_DURACAO_MINUTOS = Regex(
        """(?i)(?:em|daqui\s+a|in|por|for|aguarde|espere)\s+(\d{1,3})\s*(?:minutos?|minutes?|mins?|min)\b"""
    )
    // Ex: "21 de nov., 16:30", "21 de novembro às 16h30", "21 nov. 08:15"
    private val REGEX_DATA_PT = Regex(
        """(?i)\b(\d{1,2})\s+(?:de\s+)?([a-z]{3,10})\.?(?:\s+de\s+(\d{4}))?(?:[,\s]+(?:as|at|a)?\s*(\d{1,2})(?:[:h](\d{2})|h)(?:\s*(am|pm))?)?"""
    )
    // Ex: "Jun 18, 8:21 AM", "Nov 21 at 16:30", "November 21, 2026, 4:05 PM"
    private val REGEX_DATA_EN = Regex(
        """(?i)\b([a-z]{3,10})\.?\s+(\d{1,2})(?:,?\s+(\d{4}))?(?:[,\s]+(?:at|as)?\s*(\d{1,2})(?:[:h](\d{2})|h)(?:\s*(am|pm))?)?"""
    )
    // Ex: "21/11 às 16:30", "21/11/2026 16:30"
    private val REGEX_DATA_BARRA = Regex(
        """(?i)\b(\d{1,2})/(\d{1,2})(?:/(\d{2,4}))?(?:[,\s]+(?:as|at)?\s*(\d{1,2})(?:[:h](\d{2})|h)(?:\s*(am|pm))?)?"""
    )
    // Ex: "às 23:45", "até 16:30", "until 8:21 AM", "após 14h30", "as 19h"
    private val REGEX_HORA = Regex(
        """(?i)(?:ate|as|apos|depois\s+das?|until|at|after)\s+(?:as\s+)?(\d{1,2})(?:[:h](\d{2})|h)(?:\s*(am|pm))?\b"""
    )
    private val REGEX_HORA_SOLTA = Regex(
        """(?i)\b(\d{1,2}):(\d{2})(?:\s*(am|pm))?\b"""
    )

    internal data class ResultadoEspera(
        val liberadoEmMs: Long,
        val origemExplicita: Boolean,
    )

    fun calcularLiberacao(texto: String, agoraMs: Long, fuso: ZoneId): ResultadoEspera {
        val norm = normalizar(texto)
        val agora = Instant.ofEpochMilli(agoraMs).atZone(fuso)

        // 1. Durações relativas ("em 4 horas e 30 minutos", "in 5 hours", "em 45 minutos", "em 2 dias")
        extrairDuracaoRelativaMs(norm)?.let { duracaoMs ->
            return ResultadoEspera(limitar(agoraMs + duracaoMs, agoraMs), origemExplicita = true)
        }

        // 2. Data explícita + hora opcional ("21 de nov., 16:30", "Jun 18, 8:21 AM", "21/11 às 16:30")
        extrairDataExplicita(norm, agora, fuso)?.let { alvoMs ->
            return ResultadoEspera(limitar(alvoMs, agoraMs), origemExplicita = true)
        }

        // 3. "amanhã" / "tomorrow" (+ hora opcional)
        val mencionaAmanha = norm.contains("amanha") || norm.contains("tomorrow")
        val horaExplicita = extrairHora(norm)
        if (mencionaAmanha) {
            if (horaExplicita != null) {
                val alvo = agora.toLocalDate().plusDays(1).atTime(horaExplicita).atZone(fuso).toInstant().toEpochMilli()
                return ResultadoEspera(limitar(alvo, agoraMs), origemExplicita = true)
            }
            return ResultadoEspera(limitar(agoraMs + COOLDOWN_AMANHA_SEM_HORA_MS, agoraMs), origemExplicita = true)
        }

        // 4. Apenas horário ("até às 23:45", "until 8:21 AM") -> hoje se futuro, senão amanhã
        if (horaExplicita != null) {
            var candidato = agora.toLocalDate().atTime(horaExplicita).atZone(fuso)
            if (!candidato.toInstant().isAfter(agora.toInstant())) {
                candidato = candidato.plusDays(1)
            }
            return ResultadoEspera(limitar(candidato.toInstant().toEpochMilli(), agoraMs), origemExplicita = true)
        }

        // 5. Fallback seguro quando o Gemini não informou horário exato
        return ResultadoEspera(agoraMs + COOLDOWN_PADRAO_MS, origemExplicita = false)
    }

    fun formatarEspera(restanteMs: Long): String {
        val totalMin = ((restanteMs + 59_999L) / 60_000L).coerceAtLeast(1L)
        val dias = totalMin / (24 * 60)
        val horas = (totalMin % (24 * 60)) / 60
        val mins = totalMin % 60
        return when {
            dias > 0 && horas > 0 -> "${dias}d ${horas}h"
            dias > 0 -> "${dias}d"
            horas > 0 && mins > 0 -> "${horas}h ${mins}min"
            horas > 0 -> "${horas}h"
            else -> "${mins}min"
        }
    }

    fun formatarHorario(epochMs: Long, fuso: ZoneId): String =
        DateTimeFormatter.ofPattern("dd/MM HH:mm", Locale.ROOT).format(Instant.ofEpochMilli(epochMs).atZone(fuso))

    private fun extrairDuracaoRelativaMs(norm: String): Long? {
        REGEX_DURACAO_COMPLETA.find(norm)?.let { m ->
            val h = m.groupValues[1].toLongOrNull() ?: return@let
            val min = m.groupValues[2].toLongOrNull() ?: return@let
            return (h * 60L + min) * 60_000L
        }
        REGEX_DURACAO_DIAS.find(norm)?.let { m ->
            val d = m.groupValues[1].toLongOrNull() ?: return@let
            if (d > 0) return d * 24L * 60L * 60_000L
        }
        REGEX_DURACAO_HORAS.find(norm)?.let { m ->
            val h = m.groupValues[1].toLongOrNull() ?: return@let
            if (h > 0) return h * 60L * 60_000L
        }
        REGEX_DURACAO_MINUTOS.find(norm)?.let { m ->
            val min = m.groupValues[1].toLongOrNull() ?: return@let
            if (min > 0) return min * 60_000L
        }
        return null
    }

    private fun extrairDataExplicita(norm: String, agora: ZonedDateTime, fuso: ZoneId): Long? {
        for (m in REGEX_DATA_PT.findAll(norm)) {
            val mes = MESES[m.groupValues[2].lowercase()] ?: continue
            val dia = m.groupValues[1].toIntOrNull() ?: continue
            val ano = m.groupValues[3].toIntOrNull()
            val hora = montarHora(m.groupValues[4], m.groupValues[5], m.groupValues[6]) ?: extrairHora(norm)
            resolverData(dia, mes, ano, hora, agora, fuso)?.let { return it }
        }
        for (m in REGEX_DATA_EN.findAll(norm)) {
            val mes = MESES[m.groupValues[1].lowercase()] ?: continue
            val dia = m.groupValues[2].toIntOrNull() ?: continue
            val ano = m.groupValues[3].toIntOrNull()
            val hora = montarHora(m.groupValues[4], m.groupValues[5], m.groupValues[6]) ?: extrairHora(norm)
            resolverData(dia, mes, ano, hora, agora, fuso)?.let { return it }
        }
        for (m in REGEX_DATA_BARRA.findAll(norm)) {
            val dia = m.groupValues[1].toIntOrNull() ?: continue
            val mes = m.groupValues[2].toIntOrNull() ?: continue
            val anoBruto = m.groupValues[3].toIntOrNull()
            val ano = when {
                anoBruto == null -> null
                anoBruto < 100 -> 2000 + anoBruto
                else -> anoBruto
            }
            val hora = montarHora(m.groupValues[4], m.groupValues[5], m.groupValues[6]) ?: extrairHora(norm)
            resolverData(dia, mes, ano, hora, agora, fuso)?.let { return it }
        }
        return null
    }

    private fun resolverData(
        dia: Int,
        mes: Int,
        anoExplicito: Int?,
        hora: LocalTime?,
        agora: ZonedDateTime,
        fuso: ZoneId,
    ): Long? {
        if (mes !in 1..12 || dia !in 1..31) return null
        val ano = anoExplicito ?: agora.year
        val dataBase = runCatching { LocalDate.of(ano, mes, dia) }.getOrNull() ?: return null
        val horario = hora ?: agora.toLocalTime().withSecond(0).withNano(0)
        var alvo = dataBase.atTime(horario).atZone(fuso)
        if (anoExplicito == null && alvo.toInstant().isBefore(agora.toInstant().minusSeconds(3600))) {
            // Virada de ano (ex: em 31/12 receber "1 de jan.")
            val proximoAno = runCatching { LocalDate.of(ano + 1, mes, dia) }.getOrNull()
            if (proximoAno != null) alvo = proximoAno.atTime(horario).atZone(fuso)
        }
        val ms = alvo.toInstant().toEpochMilli()
        return if (ms > agora.toInstant().toEpochMilli()) ms else null
    }

    private fun extrairHora(norm: String): LocalTime? {
        REGEX_HORA.find(norm)?.let { m ->
            montarHora(m.groupValues[1], m.groupValues[2], m.groupValues[3])?.let { return it }
        }
        REGEX_HORA_SOLTA.find(norm)?.let { m ->
            montarHora(m.groupValues[1], m.groupValues[2], m.groupValues[3])?.let { return it }
        }
        return null
    }

    private fun montarHora(hStr: String, mStr: String, ampm: String): LocalTime? {
        if (hStr.isBlank()) return null
        var h = hStr.toIntOrNull() ?: return null
        val min = if (mStr.isBlank()) 0 else (mStr.toIntOrNull() ?: return null)
        if (min !in 0..59) return null
        when (ampm.lowercase()) {
            "am" -> {
                if (h !in 1..12) return null
                if (h == 12) h = 0
            }
            "pm" -> {
                if (h !in 1..12) return null
                if (h < 12) h += 12
            }
            else -> if (h !in 0..23) return null
        }
        return LocalTime.of(h, min)
    }

    private fun limitar(alvoMs: Long, agoraMs: Long): Long {
        val delta = (alvoMs - agoraMs).coerceIn(MINIMO_MS, MAXIMO_MS)
        return agoraMs + delta
    }

    private fun normalizar(texto: String): String =
        Normalizer.normalize(texto, Normalizer.Form.NFD)
            .replace(Regex("""\p{InCombiningDiacriticalMarks}+"""), "")
            .replace('\n', ' ')
            .lowercase(Locale.ROOT)
}

/**
 * Persiste o período de espera do Gemini após atingir o limite de geração de vídeos.
 * Enquanto o prazo não expira, o app pula o Gemini automaticamente sem abrir o app à toa.
 */
internal object CotaGemini {
    private const val PREFS = "geracao_video"
    private const val CHAVE_ATE = "gemini_bloqueado_ate"
    private const val CHAVE_MOTIVO = "gemini_bloqueado_motivo"
    private const val CHAVE_EM = "gemini_bloqueado_em"
    /** Pequena margem para evitar tentar segundos antes de o Google renovar a cota. */
    private const val MARGEM_SEGURANCA_MS = 2L * 60 * 1000L

    private fun prefs(c: Context) = c.getSharedPreferences(ContasGemini.chaveCota(c), Context.MODE_PRIVATE)

    fun registrarLimite(
        c: Context,
        motivo: String,
        agoraMs: Long = System.currentTimeMillis(),
        fuso: ZoneId = ZoneId.systemDefault(),
    ): Long {
        val calculado = ParserCotaGemini.calcularLiberacao(motivo, agoraMs, fuso)
        val liberadoEm = calculado.liberadoEmMs + MARGEM_SEGURANCA_MS
        prefs(c).edit()
            .putLong(CHAVE_ATE, liberadoEm)
            .putString(CHAVE_MOTIVO, motivo.trim().take(400))
            .putLong(CHAVE_EM, agoraMs)
            .apply()
        FabricaLog.w(
            "CotaGemini",
            "Limite do Gemini salvo até ${ParserCotaGemini.formatarHorario(liberadoEm, fuso)} " +
                "(espera ${ParserCotaGemini.formatarEspera(liberadoEm - agoraMs)}; " +
                "explicito=${calculado.origemExplicita}): ${motivo.take(180)}"
        )
        return liberadoEm
    }

    fun bloqueadoAte(c: Context, agoraMs: Long = System.currentTimeMillis()): Long? {
        val ate = prefs(c).getLong(CHAVE_ATE, 0L)
        if (ate <= 0L) return null
        if (agoraMs >= ate) {
            limpar(c)
            return null
        }
        return ate
    }

    fun motivo(c: Context): String? = prefs(c).getString(CHAVE_MOTIVO, null)?.takeIf { it.isNotBlank() }

    fun limpar(c: Context) {
        prefs(c).edit().remove(CHAVE_ATE).remove(CHAVE_MOTIVO).remove(CHAVE_EM).apply()
    }

    fun resumoEspera(
        c: Context,
        agoraMs: Long = System.currentTimeMillis(),
        fuso: ZoneId = ZoneId.systemDefault(),
    ): String? {
        val ate = bloqueadoAte(c, agoraMs) ?: return null
        val falta = ParserCotaGemini.formatarEspera(ate - agoraMs)
        val quando = ParserCotaGemini.formatarHorario(ate, fuso)
        return "Gemini no limite · libera em $falta ($quando)"
    }
}
