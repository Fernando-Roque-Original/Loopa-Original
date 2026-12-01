package br.fabricaafiliados.autonomo

/** A confirmação pode enviar o pedido diretamente; o executor deve registrar a intenção antes do clique. */
internal class ConfirmacaoEnvioGemini(val botao: CandidatoNo) : IllegalStateException("O Gemini exige Share/Compartilhar para enviar o conteúdo.")

internal object EnvioGemini {
    fun localizar(nos: List<CandidatoNo>): CandidatoNo? {
        if (MonitorGemini.temConfirmacaoShare(nos)) return null
        val candidatos = nos.filter { c -> c.visible && c.enabled && c.caixa.valida &&
            (c.resourceId == "com.google.android.googlequicksearchbox:id/assistant_robin_input_send_button_compose" ||
                listOf("Enviar", "Enviar mensagem", "Send").any { c.contentDesc.equals(it, true) }) }
        // Compose pode expor o rótulo Send como não clicável dentro do container de envio.
        // Só são equivalentes nós sobrepostos; dois botões separados exigem intervenção.
        check(candidatos.none { a -> candidatos.any { b ->
            maxOf(a.caixa.left, b.caixa.left) >= minOf(a.caixa.right, b.caixa.right) ||
                maxOf(a.caixa.top, b.caixa.top) >= minOf(a.caixa.bottom, b.caixa.bottom)
        } }) { "Botão Enviar ambíguo no Gemini. Nenhum pedido foi enviado." }
        return candidatos.minByOrNull { it.caixa.area }
    }
}

internal sealed class EstadoMonitorGemini {
    data object VideoPronto : EstadoMonitorGemini()
    data object Gerando : EstadoMonitorGemini()
    data class Recusa(val motivo: String, val ehLimiteCota: Boolean) : EstadoMonitorGemini()
    data class RespostaSemVideo(val texto: String) : EstadoMonitorGemini()
    data object Aguardando : EstadoMonitorGemini()
}

/**
 * Classifica a tela atual do aplicativo Gemini a partir dos nós de acessibilidade.
 * Sem dependências do Android para validação direta em testes JVM.
 */
internal object MonitorGemini {
    private val FRASES_EM_ANDAMENTO = listOf(
        "gerando", "criando", "generating", "creating",
        "alguns minutos", "few minutes", "aguarde", "working on", "em andamento",
        // O player pode carregar depois do texto. Isto não confirma ausência de vídeo.
        "your video is ready", "seu video esta pronto", "video pronto",
    )

    fun coletarMensagensSistema(nos: List<CandidatoNo>): String =
        nos.filter { n ->
            !n.editable &&
                !n.resourceId.endsWith("/assistant_robin_user_message_text") &&
                !n.resourceId.contains("user_message")
        }.flatMap { listOf(it.texto, it.contentDesc) }
            .filter(String::isNotBlank)
            .distinct()
            .joinToString("\n")

    fun coletarResposta(nos: List<CandidatoNo>): String =
        nos.filter { it.resourceId.endsWith("/assistant_robin_text") }
            .map { it.texto.trim() }
            .filter(String::isNotBlank)
            .distinct()
            .joinToString("\n")

    fun mensagemUsuarioVisivel(nos: List<CandidatoNo>, marca: String, projeto: String): Boolean =
        nos.any { n ->
            !n.editable && (
                n.texto.contains(marca) ||
                    n.texto.contains(projeto) ||
                    (n.resourceId.endsWith("/assistant_robin_user_message_text") && n.texto.isNotBlank())
                )
        }

    fun promptAindaNoCampo(nos: List<CandidatoNo>, projeto: String): Boolean =
        nos.any { it.editable && (it.texto.contains(projeto) || it.texto.length > 120) }

    fun temConfirmacaoShare(nos: List<CandidatoNo>): Boolean = nos.any { n ->
        if (!n.visible || !n.caixa.valida || n.editable || n.resourceId.contains("user_message") ||
            n.resourceId.endsWith("/assistant_robin_text")) return@any false
        val t = RecusaGeracao.normalizar("${n.texto} ${n.contentDesc}")
        t.contains("automatically added from another app") ||
            t.contains("adicionado automaticamente de outro app") ||
            t.contains("adicionado automaticamente de outro aplicativo") ||
            t.contains("adicionado automaticamente por outro app") ||
            t.contains("adicionado automaticamente por outro aplicativo") ||
            t.contains("adicionado de outro aplicativo")
    }

    fun botaoConfirmarShare(nos: List<CandidatoNo>): CandidatoNo? {
        if (!temConfirmacaoShare(nos)) return null
        val candidatos = nos.filter { n ->
            n.visible && n.caixa.valida && n.clickable && n.enabled &&
                listOf(n.texto, n.contentDesc).any {
                    RecusaGeracao.normalizar(it.trim()) in setOf("share", "compartilhar")
                }
        }
        check(candidatos.map { it.indiceAcionavel ?: it.indice }.distinct().size <= 1) {
            "Confirmação de compartilhamento ambígua no Gemini. Nenhum pedido foi enviado."
        }
        return candidatos.singleOrNull()
    }

    fun promptConfirmado(nos: List<CandidatoNo>, prompt: String): Boolean {
        fun normalizar(t: String) = t.trim().replace(Regex("\\s+"), " ")
        return !temConfirmacaoShare(nos) && nos.any {
            it.visible && it.enabled && it.editable && normalizar(it.texto) == normalizar(prompt)
        }
    }

    fun avaliar(nos: List<CandidatoNo>): EstadoMonitorGemini {
        val temPlayer = nos.any {
            it.resourceId.endsWith("/assistant_robin_toucan_video_gen_player") ||
                it.resourceId.endsWith("/assistant_robin_toucan_native_player_view") ||
                it.contentDesc.equals("Mostrar controles do player", true) ||
                it.contentDesc.equals("Show player controls", true)
        }
        if (temPlayer) return EstadoMonitorGemini.VideoPronto

        val resposta = coletarResposta(nos)
        val sistema = coletarMensagensSistema(nos)

        val textoRecusa = when {
            RecusaGeracao.confirmada(resposta) -> resposta
            RecusaGeracao.confirmada(sistema) -> sistema
            else -> null
        }
        if (textoRecusa != null) {
            return EstadoMonitorGemini.Recusa(
                motivo = textoRecusa,
                ehLimiteCota = RecusaGeracao.ehLimiteCota(textoRecusa),
            )
        }

        val temIndicadorGerando = nos.any {
            it.resourceId.endsWith("/assistant_robin_toucan_working_header_text") ||
                it.resourceId.endsWith("/assistant_robin_toucan_working_message_text") ||
                it.resourceId.endsWith("/assistant_robin_stop_icon_button_compose") ||
                it.contentDesc.equals("Parar de gerar resposta", true) ||
                it.contentDesc.equals("Stop generating", true) ||
                it.contentDesc.equals("Stop response", true)
        }
        if (temIndicadorGerando) return EstadoMonitorGemini.Gerando

        if (resposta.isNotBlank()) {
            val respostaNorm = RecusaGeracao.normalizar(resposta)
            if (FRASES_EM_ANDAMENTO.any { respostaNorm.contains(it) }) {
                return EstadoMonitorGemini.Gerando
            }
            return EstadoMonitorGemini.RespostaSemVideo(resposta)
        }

        return EstadoMonitorGemini.Aguardando
    }
}
