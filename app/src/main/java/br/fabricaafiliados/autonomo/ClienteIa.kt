package br.fabricaafiliados.autonomo

import android.content.Context
import android.util.Base64
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class SugestaoViral(val nome: String, val buscaShopee: String, val gancho: String)

internal class ClienteIa(
    private val provedor: Provedor,
    private val modelo: String,
    endpoint: String,
    private val token: String,
    private val fallback: ClienteIa? = null,
) {
    private val base: HttpUrl? = if (provedor == Provedor.OPENAI_COMPATIVEL) endpoint.toHttpUrlOrNull()?.takeIf {
        it.isHttps && it.username.isEmpty() && it.password.isEmpty() && it.query == null && it.fragment == null
    } ?: error("Informe a URL HTTPS da base do provedor, incluindo /v1 se necessário.") else null

    init {
        require(modelo.matches(Regex("[a-zA-Z0-9_.:/-]{1,150}")) && token.isNotBlank()) { "Modelo ou chave inválidos." }
        if (provedor == Provedor.GEMINI) require(!modelo.contains('/')) { "Use apenas o código do modelo Gemini." }
    }

    fun validarChave() {
        val resposta = perguntar("Responda em JSON com a chave ok e valor true.", "Teste de conexão.", maxTokens = 512)
        check(resposta.optBoolean("ok")) { "O modelo não confirmou o teste." }
    }

    fun sugerirVirais(nicho: String, quantidade: Int = 4): List<SugestaoViral> {
        val instrucao = """
            Você é um especialista em mineração de achadinhos virais da Shopee e TikTok Shop Brasil.
            Sugira $quantidade produtos físicos altamente virais, com alto apelo visual para demonstração e grande volume de vendas no nicho informado.
            Responda exclusivamente em formato JSON com a chave "produtos": array de objetos com "nome", "busca_shopee" e "gancho".
        """.trimIndent()
        val entrada = JSONObject().put("nicho", nicho).toString()
        val r = perguntar(instrucao, entrada, maxTokens = 1024)
        val arr = r.optJSONArray("produtos") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            SugestaoViral(
                nome = o.optString("nome"),
                buscaShopee = o.optString("busca_shopee"),
                gancho = o.optString("gancho")
            )
        }.filter { it.nome.isNotBlank() }
    }

    fun criar(produto: Produto): ConteudoUgc {
        val inicio = System.currentTimeMillis()
        val dados = JSONObject().put("titulo", produto.titulo).put("url", produto.urlCanonica)
        var erroAnterior: String? = null
        repeat(2) { tentativa ->
            val instrucaoAtual = if (erroAnterior == null) {
                RegrasUgc.instrucao
            } else {
                RegrasUgc.instrucao + "\n\nCORREÇÃO OBRIGATÓRIA (tentativa anterior recusada por: $erroAnterior). Corrija exatamente este problema."
            }
            val r = perguntar(instrucaoAtual, dados.toString(), maxTokens = 1024)
            try {
                val conteudo = ConteudoUgc(
                    r.optString("roteiro").trim(),
                    RegrasUgc.normalizarLegenda(r.optString("legenda"), produto.titulo),
                    r.optString("prompt_visual").trim(),
                    r.optString("direcao_voz").trim().ifBlank { "Voz PT-BR, tom ágil, comercial e persuasivo" },
                    PlanoNarracao.deJson(r.optJSONArray("cenas"))
                )
                ConteudoUgc.validar(conteudo, produto.titulo)
                FabricaLog.i(
                    "ClienteIa",
                    "Conteúdo UGC validado na tentativa ${tentativa + 1} em ${System.currentTimeMillis() - inicio}ms"
                )
                return conteudo
            } catch (e: IllegalArgumentException) {
                erroAnterior = e.message
                FabricaLog.w("ClienteIa", "Validação UGC falhou na tentativa ${tentativa + 1}: ${e.message}")
                if (tentativa == 1) throw e
            }
        }
        error("Não foi possível gerar conteúdo UGC válido.")
    }

    fun extrairTextoOcr(imagem: ByteArray, mime: String = "image/jpeg"): String = try {
        val resposta = perguntar(
            """
            Extraia todos os textos legíveis visíveis nesta captura de tela de aplicativo Android.
            Responda exclusivamente em JSON: {"texto": "..."} contendo os textos separados por quebra de linha.
            """.trimIndent(),
            "Leia os textos visíveis na tela, dando atenção especial a botões e nomes de produtos no carrinho.",
            imagem,
            mime,
            maxTokens = 512
        )
        resposta.optString("texto").trim()
    } catch (e: Exception) {
        FabricaLog.w("ClienteIa", "OCR via visão indisponível neste modelo: ${e.message}")
        ""
    }

    /**
     * Compara visualmente (foto + título) o produto alvo à esquerda da colagem com os
     * candidatos numerados (#1..#N) da tela de busca da Shopee à direita.
     * Retorna indice=0 se nenhum candidato for o mesmo produto.
     */
    fun identificarCardProduto(
        colagemJpeg: ByteArray,
        tituloProduto: String,
        cardsTexto: List<String>,
    ): ResultadoSelecaoVisualIa? = try {
        val listaNumerada = cardsTexto.mapIndexed { i, t -> "#${i + 1}: ${t.take(120)}" }.joinToString("\n")
        val entrada = JSONObject()
            .put("produto_alvo", tituloProduto)
            .put("candidatos_shopee", listaNumerada)
            .toString()
        val resposta = perguntar(
            """
            Você compara produtos da Shopee por IMAGEM e TÍTULO para evitar vincular o produto errado.
            Na imagem enviada:
            - À esquerda ("PRODUTO ALVO") está a foto real do produto que estamos anunciando.
            - À direita ("CANDIDATOS NA SHOPEE") estão miniaturas numeradas (#1, #2, ...) da tela de busca.
            Ignore selos promocionais, etiquetas de frete ou faixas de preço nas bordas das miniaturas.
            Compare o objeto em si (modelo, formato, cor, número de prateleiras/peças, estampa, design) e o título.
            Escolha o número (1 a ${cardsTexto.size}) APENAS se for claramente o MESMO produto.
            Se NENHUM candidato for o mesmo produto (apenas similares ou modelos diferentes), responda indice 0.
            Responda exclusivamente em JSON: {"indice": 0, "confianca": 0.0, "motivo": "frase curta"}.
            """.trimIndent(),
            entrada,
            colagemJpeg,
            "image/jpeg",
            maxTokens = 256,
        )
        val idx = resposta.optInt("indice", 0).coerceIn(0, cardsTexto.size)
        val conf = resposta.optDouble("confianca", if (idx > 0) 0.7 else 0.0).coerceIn(0.0, 1.0)
        val motivo = resposta.optString("motivo", "").trim()
        ResultadoSelecaoVisualIa(idx, conf, motivo)
    } catch (e: Exception) {
        FabricaLog.w("ClienteIa", "Comparação visual de produto indisponível: ${e.message}")
        null
    }

    internal fun conferirVideoProduto(colagem: ByteArray, titulo: String): ParecerVideoProduto {
        val r = perguntar(
            """
            Compare as FOTOS REAIS DO ANÚNCIO na linha superior com os três QUADROS DO VÍDEO na linha inferior.
            Examine todas as FOTOS REAIS e aceite como referência principal a foto mais condizente com o produto do anúncio que permita reconhecê-lo inteiro e nítido. A posição 1 não define obrigatoriamente a variante.
            Compare os três quadros à mesma variante escolhida entre as fotos; ignore variantes diferentes e nunca aceite misturá-las.
            Um detalhe pode aparecer em qualquer foto da mesma variante; não reprove porque ele está oculto em outra foto.
            Não exija lados não demonstrados nem invente características pelo título.
            Aprove somente se o MESMO produto aparecer nos três quadros, preservando formato,
            modelo, peças, estampa e cor, sem transformações em objetos diferentes.
            Não basta ser da mesma categoria. Produto ausente, parecido ou dúvida devem reprovar.
            Reprove QUALQUER close, inclusive moderado, zoom ou recorte de partes do produto, mesmo que reconhecíveis. O produto inteiro deve permanecer enquadrado. Se nenhuma foto mostrar o item inteiro, aceite somente o enquadramento mais amplo comprovado, sem reconstruir partes ausentes.
            Reprove roupas ou objetos flutuando ou levitando no ar sem apoio físico.
            Aceite manequim simples sem rosto ou apoio neutro (cama, mesa, bancada ou prateleira) usados apenas para sustentar o produto naturalmente sem fazê-lo flutuar.
            Reprove partes, lados, acessórios extras, mãos, pessoas reais ou demonstrações inventadas que não aparecem nas fotos.
            A foto estática só comprova aparência, não comprova funcionamento, elasticidade ou uma ação.
            Aceite cortes secos e múltiplas cenas entre as vistas completas fotografadas da mesma variante. Cada quadro pode corresponder a uma foto diferente; não exija uma única pose/enquadramento durante todo o vídeo. Mantenha a silhueta e as proporções da referência correspondente a cada cena.
            Ignore apenas textos de interface e marcas d'água da referência; não exija que sejam reproduzidos. Responda JSON:
            {"aprovado":false,"confianca":0.0,"motivo":"explicação curta em português"}.
            """.trimIndent(), JSONObject().put("produto", titulo).toString(), colagem, "image/jpeg", maxTokens = 300)
        val confianca = r.optDouble("confianca", 0.0)
        return ParecerVideoProduto(r.optBoolean("aprovado", false) && confianca.isFinite() && confianca >= .85,
            r.optString("motivo", "Correspondência não confirmada.").take(220))
    }

    data class AvaliacaoImagem(val aprovada: Boolean, val adequacao: Int)

    fun avaliarImagem(imagem: ByteArray, mime: String, titulo: String): AvaliacaoImagem = try {
        val resposta = perguntar(
            """
            Avalie se esta foto representa legitimamente o produto informado ou seu uso/detalhe.
            Responda exclusivamente em JSON { "aprovada": true, "adequacao": 0 }.
            adequacao é uma nota inteira de 0 a 100 para escolher a melhor foto BASE de um vídeo deste anúncio.
            Dê a maior nota à foto mais condizente com o produto do título: modelo e peças corretos,
            produto inteiro, nítido, reconhecível, bem enquadrado, com poucos textos sobrepostos.
            Dê notas menores a detalhes isolados, recortes, tabelas de medidas, colagens e variantes de outro modelo.
            O título ajuda a identificar o produto; não invente cor, aparência ou partes que a foto não mostre.
            CRITÉRIOS DE APROVAÇÃO:
            1. Aprove se a imagem mostrar o produto informado (visão do item, detalhes, peças ou aplicação).
            2. REPROVE apenas se houver rostos humanos frontais ou retratos nítidos de pessoas.
            3. REPROVE banners que sejam somente cupons, tabelas de frete ou que não mostrem o produto.
            Fotos de catálogo e demonstração são APROVADAS.
            """.trimIndent(), JSONObject().put("produto", titulo).toString(), imagem, mime, maxTokens = 256
        )
        AvaliacaoImagem(resposta.optBoolean("aprovada", true), resposta.optInt("adequacao", 0).coerceIn(0, 100))
    } catch (_: Exception) {
        AvaliacaoImagem(true, 0)
    }

    private fun perguntar(instrucao: String, entrada: String, imagem: ByteArray? = null,
                         mime: String = "image/jpeg", maxTokens: Int = 1024): JSONObject {
        return try {
            perguntarDireto(instrucao, entrada, imagem, mime, maxTokens)
        } catch (e: Exception) {
            val fb = fallback ?: throw e
            FabricaLog.w(
                "ClienteIa",
                "Provedor primário ($provedor/$modelo) falhou (${e.message}); acionando fallback (${fb.provedor}/${fb.modelo})."
            )
            fb.perguntarDireto(instrucao, entrada, imagem, mime, maxTokens)
        }
    }

    private fun perguntarDireto(instrucao: String, entrada: String, imagem: ByteArray? = null,
                                mime: String = "image/jpeg", maxTokens: Int = 1024): JSONObject {
        val b64 = imagem?.let { Base64.encodeToString(it, Base64.NO_WRAP) }
        val requisicao = if (provedor == Provedor.GEMINI) {
            val partes = JSONArray().put(JSONObject().put("text", entrada))
            if (b64 != null) partes.put(JSONObject().put("inlineData", JSONObject().put("mimeType", mime).put("data", b64)))
            val genConfig = JSONObject()
                .put("responseMimeType", "application/json")
                .put("maxOutputTokens", maxTokens)
                .put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
            val dados = JSONObject()
                .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", instrucao))))
                .put("contents", JSONArray().put(JSONObject().put("parts", partes)))
                .put("generationConfig", genConfig)
            Request.Builder().url("https://generativelanguage.googleapis.com/v1beta/models/$modelo:generateContent")
                .header("x-goog-api-key", token).post(dados.toString().toRequestBody(JSON))
        } else {
            val partes = JSONArray().put(JSONObject().put("type", "text").put("text", entrada))
            if (b64 != null) partes.put(JSONObject().put("type", "image_url")
                .put("image_url", JSONObject().put("url", "data:$mime;base64,$b64")))
            val mensagens = JSONArray().put(JSONObject().put("role", "system").put("content", instrucao))
                .put(JSONObject().put("role", "user").put("content", if (b64 == null) entrada else partes))
            val dados = JSONObject().put("model", modelo).put("messages", mensagens)
                .put("response_format", JSONObject().put("type", "json_object")).put("max_tokens", maxTokens)
            val urlBase = requireNotNull(base)
            if (urlBase.host.endsWith("nvidia.com", ignoreCase = true) || modelo.contains("nemotron", ignoreCase = true)) {
                dados.put("chat_template_kwargs", JSONObject().put("enable_thinking", false))
            }
            val url = urlBase.newBuilder().addPathSegments("chat/completions").build()
            Request.Builder().url(url).header("Authorization", "Bearer $token").post(dados.toString().toRequestBody(JSON))
        }
        val resposta = HTTP.newCall(requisicao.build()).execute().use { r ->
            check(r.isSuccessful) { "O provedor de IA retornou HTTP ${r.code}." }
            JSONObject(requireNotNull(r.body).lerAte(512 * 1024).decodeToString())
        }
        val texto = if (provedor == Provedor.GEMINI) {
            val candidato = resposta.optJSONArray("candidates")?.optJSONObject(0)
                ?: error("O Gemini não retornou candidatos válidos.")
            val conteudo = candidato.optJSONObject("content")
                ?: error("Resposta sem conteúdo do Gemini: ${candidato.optString("finishReason")}")
            val partes = conteudo.optJSONArray("parts") ?: JSONArray()
            val txt = (0 until partes.length()).map { partes.getJSONObject(it) }.filter { !it.optBoolean("thought") }
                .joinToString("") { it.optString("text") }
            if (txt.isBlank()) error("O Gemini retornou texto vazio.")
            txt
        } else {
            val msg = resposta.getJSONArray("choices").getJSONObject(0).getJSONObject("message")
            val txt = if (msg.isNull("content")) "" else msg.optString("content", "")
            if (txt.isBlank()) error("O provedor de IA retornou resposta vazia.")
            txt
        }
        return extrairJsonObjeto(texto)
    }

    private fun extrairJsonObjeto(bruto: String): JSONObject {
        val limpo = bruto.trim()
            .removePrefix("```json")
            .removePrefix("```JSON")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        runCatching { return JSONObject(limpo) }
        val inicio = limpo.indexOf('{')
        val fim = limpo.lastIndexOf('}')
        if (inicio >= 0 && fim > inicio) {
            return JSONObject(limpo.substring(inicio, fim + 1))
        }
        return JSONObject(limpo)
    }

    internal companion object {
        val JSON = "application/json".toMediaType()
        val HTTP = OkHttpClient.Builder().followRedirects(false).callTimeout(60, TimeUnit.SECONDS).build()

        fun deConfiguracao(c: Context, cfg: ConfiguracaoApp): ClienteIa = ClienteIa(
            provedor = Provedor.valueOf(cfg.provedor),
            modelo = cfg.modelo,
            endpoint = cfg.endpoint,
            token = Segredos(c).ler(cfg.credencialAlias),
            fallback = FallbackIa.lerCliente(c),
        )
    }
}

internal fun okhttp3.ResponseBody.lerAte(limite: Int): ByteArray {
    require(contentLength() <= limite.toLong()) { "Resposta maior que o limite de dados." }
    val saida = java.io.ByteArrayOutputStream()
    byteStream().use { entrada ->
        val buffer = ByteArray(8192)
        while (true) {
            val lidos = entrada.read(buffer)
            if (lidos < 0) break
            require(saida.size() + lidos <= limite) { "Resposta maior que o limite de dados." }
            saida.write(buffer, 0, lidos)
        }
    }
    return saida.toByteArray()
}
