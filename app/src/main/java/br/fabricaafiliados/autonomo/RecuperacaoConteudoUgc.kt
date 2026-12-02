package br.fabricaafiliados.autonomo

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONObject

internal data class FonteConteudoUgc(
    val nome: String,
    val responder: (erroAnterior: String?, anterior: JSONObject?) -> JSONObject,
    val registrarFalha: (Exception) -> Unit = {},
)

/** Repara direção técnica sem alterar a fala; conteúdo narrado sempre passa pela validação integral. */
internal object RecuperacaoConteudoUgc {
    const val MAX_TENTATIVAS = 6
    private const val POR_PROVEDOR = 2
    const val VISUAL_SEGURO = "Use only the attached matching product photographs as mandatory visual references. " +
        "Preserve the photographed product, its visible shape and photographed views. " +
        "Show the complete product in a vertical handheld presentation."
    const val VOZ_SEGURA = "Voz PT-BR próxima e confiante, curiosidade no gancho, clareza no detalhe e convite no final."

    fun preparar(resposta: JSONObject, titulo: String?): ConteudoUgc {
        fun direcao(texto: String, padrao: String) = texto.trim().takeUnless {
            it.isBlank() || SanitizadorComercial.contem(it) || LinguagemProduto.contemAvaliacao(it)
        } ?: padrao
        return ConteudoUgc(
            resposta.optString("roteiro").trim(),
            RegrasUgc.normalizarLegenda(resposta.optString("legenda"), titulo),
            direcao(resposta.optString("prompt_visual"), VISUAL_SEGURO),
            direcao(resposta.optString("direcao_voz"), VOZ_SEGURA),
            PlanoNarracao.deJson(resposta.optJSONArray("cenas")),
        )
    }

    private fun diagnostico(resposta: JSONObject, erro: Exception): String = buildString {
        append(erro.message ?: "JSON de conteúdo inválido.")
        for (campo in listOf("roteiro", "legenda", "prompt_visual", "direcao_voz")) {
            val termos = SanitizadorComercial.ocorrencias(resposta.optString(campo))
            if (termos.isNotEmpty()) append(" Campo $campo: remova ${termos.joinToString(", ")} e reescreva a frase inteira.")
        }
        val palavras = Regex("[\\p{L}\\p{N}]+(?:[.,'-][\\p{L}\\p{N}]+)*").findAll(resposta.optString("roteiro")).count()
        append(" A fala anterior tem $palavras palavras; use 18 a 32 no total, com três cenas e CTA único no final.")
    }

    suspend fun executar(
        titulo: String?, fontes: List<FonteConteudoUgc>,
        progresso: suspend (String) -> Unit = {},
    ): ConteudoUgc {
        var anterior: JSONObject? = null
        var correcao: String? = null
        var ultimoErro: Exception? = null
        var total = 0
        for (fonte in fontes) {
            for (tentativa in 0 until POR_PROVEDOR) {
                if (total >= MAX_TENTATIVAS) break
                currentCoroutineContext().ensureActive()
                total++
                progresso(if (correcao == null) "Criando roteiro e legenda com ${fonte.nome}…"
                    else "Corrigindo conteúdo automaticamente com ${fonte.nome} ($total/$MAX_TENTATIVAS)…")
                val resposta = try {
                    fonte.responder(correcao, anterior)
                } catch (e: CancellationException) { throw e
                } catch (e: InterruptedException) { throw e
                } catch (e: Exception) {
                    ultimoErro = e
                    fonte.registrarFalha(e)
                    correcao = "A tentativa anterior não devolveu um JSON utilizável. Gere o conteúdo completo seguindo todas as regras."
                    break // Falha de conexão/serviço: tenta o próximo provedor disponível.
                }
                currentCoroutineContext().ensureActive()
                try {
                    val conteudo = preparar(resposta, titulo)
                    RegrasUgc.validarGerado(conteudo, titulo)
                    return conteudo
                } catch (e: IllegalArgumentException) {
                    ultimoErro = e
                    correcao = diagnostico(resposta, e)
                } catch (e: org.json.JSONException) {
                    ultimoErro = e
                    correcao = diagnostico(resposta, e)
                }
                anterior = resposta
                // Campos/termos do diagnóstico permitem distinguir preço real de
                // falso positivo sem despejar o JSON inteiro nos logs.
                FabricaLog.w("ConteudoUgc", "${fonte.nome}: correção automática $total/$MAX_TENTATIVAS (${correcao.orEmpty().take(1200)}).")
            }
        }
        throw IllegalStateException("Não foi possível corrigir o conteúdo após $total tentativa(s). ${ultimoErro?.message.orEmpty()}", ultimoErro)
    }
}
