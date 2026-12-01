package br.fabricaafiliados.autonomo

import android.content.Context
import java.time.ZoneId

/** Avisos de atividade não são falta de saldo e não autorizam rodízio de contas. */
internal object RecusaFlow {
    fun pausaTemporaria(texto: String): Boolean {
        val n = RecusaGeracao.normalizar(texto)
        return listOf("atividade incomum", "atividade suspeita", "unusual activity", "suspicious activity",
            "temporariamente bloquead", "temporarily blocked", "temporarily restricted",
            "muitas solicitacoes", "too many requests", "too many generation", "rate limit",
            "tente novamente mais tarde", "try again later", "temporariamente indisponivel",
            "temporarily unavailable", "temporarily disabled", "taking a break", "fazendo uma pausa").any(n::contains) ||
            Regex("(?:tente novamente|try again) (?:em|in|apos|after|as|at) ").containsMatchIn(n)
    }

    fun falhaConfirmada(texto: String): Boolean {
        val n = RecusaGeracao.normalizar(texto)
        return Regex("\\b(?:falhou|failed)\\b").containsMatchIn(n) ||
            listOf("falha na geracao", "generation failed", "nao foi possivel gerar", "nao conseguimos gerar",
                "couldn't generate", "could not generate", "unable to generate", "nao consegui gerar", "nao foi possivel criar",
                "algo deu errado ao gerar",
                "nao posso gerar", "nao consigo gerar", "can't generate", "cannot generate").any(n::contains)
    }

    fun liberacao(texto: String, agora: Long, fuso: ZoneId): Long {
        val calculado = ParserCotaGemini.calcularLiberacao(texto, agora, fuso)
        // Sem prazo informado, o app espera 30 minutos antes de consultar o Flow de novo.
        return if (calculado.origemExplicita) calculado.liberadoEmMs + 60_000L else agora + 30 * 60_000L
    }
}

internal class FlowRecusaException(val detalhe: String, val confirmada: Boolean, val temporaria: Boolean = false) : IllegalStateException(detalhe)

internal object PausaFlow {
    private fun prefs(c: Context) = c.getSharedPreferences("pausa_flow", Context.MODE_PRIVATE)
    fun registrar(c: Context, texto: String, agora: Long = System.currentTimeMillis()) {
        if (bloqueadoAte(c, agora) != null) return
        check(prefs(c).edit().putLong("ate", RecusaFlow.liberacao(texto, agora, ZoneId.systemDefault()))
            .putString("motivo", texto.take(500)).commit())
    }
    fun bloqueadoAte(c: Context, agora: Long = System.currentTimeMillis()): Long? =
        prefs(c).getLong("ate", 0).takeIf { it > agora }

    fun resumo(c: Context): String? = bloqueadoAte(c)?.let {
        "Flow em pausa temporária até ${ParserCotaGemini.formatarHorario(it, ZoneId.systemDefault())}. " +
            "O pedido foi preservado; retome após a pausa."
    }
    fun exigirDisponivel(c: Context) { resumo(c)?.let { throw FlowRecusaException(it, false, temporaria = true) } }

    fun conferirResposta(c: Context, texto: String, reconhecerFalha: Boolean = true) {
        if (RecusaFlow.pausaTemporaria(texto)) {
            registrar(c, texto)
            throw FlowRecusaException("${resumo(c)} Aviso do Flow: ${texto.take(300)}", reconhecerFalha && RecusaFlow.falhaConfirmada(texto), temporaria = true)
        }
        if (RecusaGeracao.ehLimiteCota(texto)) throw FlowSemCreditosException("Flow sem créditos: ${texto.take(300)}", reconhecerFalha && RecusaFlow.falhaConfirmada(texto))
        if (reconhecerFalha && RecusaFlow.falhaConfirmada(texto)) throw FlowRecusaException(texto.take(500), true)
    }
}
