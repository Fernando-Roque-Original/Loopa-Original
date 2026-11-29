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

internal class FalhaHttpIaException(val codigoHttp: Int, mensagem: String) : IllegalStateException(mensagem)

internal class ClienteIa(
    internal val provedor: Provedor,
    internal val modelo: String,
    internal val endpointBruto: String,
    internal val token: String,
    private val fallbacks: List<ClienteIa> = emptyList(),
    internal val slot: SlotIa = SlotIa.deConfig(provedor.name, endpointBruto),
) {
    private val base: HttpUrl? = if (provedor == Provedor.OPENAI_COMPATIVEL) endpointBruto.toHttpUrlOrNull()?.takeIf {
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

    fun sugerirVirais(
        nicho: String,
        quantidade: Int = 4,
        padroesVencedoresRoi: String? = null,
    ): List<SugestaoViral> {
        val instrucao = """
            Você é um especialista em mineração de achadinhos virais da Shopee e TikTok Shop Brasil.
            Sugira $quantidade produtos físicos altamente virais, com alto apelo visual para demonstração e grande volume de vendas no nicho informado.
            Se forem informados padrões vencedores do canal, inspire-se no tipo de produto e gancho que já converteu de verdade.
            Responda exclusivamente em formato JSON com a chave "produtos": array de objetos com "nome", "busca_shopee" e "gancho".
        """.trimIndent()
        val entrada = JSONObject().put("nicho", nicho).apply {
            if (!padroesVencedoresRoi.isNullOrBlank()) put("padroes_vencedores_canal", padroesVencedoresRoi)
        }.toString()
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

    fun criar(
        produto: Produto,
        colagemFotos: ByteArray? = null,
        padroesVencedoresRoi: String? = null,
    ): ConteudoUgc {
        val inicio = System.currentTimeMillis()
        val provaSocial = ProvaSocialProduto.montarTexto(produto)
        val relevancia = FiltroRelevanciaProduto.avaliar(produto)
        val dados = JSONObject()
            .put("titulo", SanitizadorComercial.nomeSeguro(produto.titulo))
            .put("nome_comum_para_fala", LinguagemProduto.nomeComum(produto.titulo))
            .put("url", produto.urlCanonica)
            .put("especificacoes_verificaveis", EspecificacoesProduto.extrair(produto.descricao))
            .put("quantidade_obrigatoria", relevancia.instrucaoQuantidade)
            .apply {
                if (!provaSocial.isNullOrBlank()) put("prova_social_real", provaSocial)
                if (!padroesVencedoresRoi.isNullOrBlank()) put("padroes_vencedores_canal", padroesVencedoresRoi)
            }
        var erroAnterior: String? = null
        repeat(2) { tentativa ->
            val instrucaoAtual = montarInstrucaoCriacao(
                relevancia = relevancia,
                multimodal = colagemFotos != null,
                provaSocial = provaSocial,
                padroesVencedoresRoi = padroesVencedoresRoi,
                erroAnterior = erroAnterior,
            )
            val r = perguntar(
                instrucao = instrucaoAtual,
                entrada = dados.toString(),
                imagem = colagemFotos,
                mime = "image/jpeg",
                maxTokens = 1536,
            )
            try {
                val conteudo = ConteudoUgc(
                    r.optString("roteiro").trim(),
                    RegrasUgc.normalizarLegenda(r.optString("legenda"), produto.titulo),
                    r.optString("prompt_visual").trim(),
                    r.optString("direcao_voz").trim().ifBlank { "Voz PT-BR, tom ágil, comercial e persuasivo" },
                    PlanoNarracao.deJson(r.optJSONArray("cenas"))
                )
                RegrasUgc.validarGerado(conteudo, produto.titulo)
                FabricaLog.i(
                    "ClienteIa",
                    "Conteúdo UGC validado na tentativa ${tentativa + 1} em ${System.currentTimeMillis() - inicio}ms (multimodal=${colagemFotos != null}, provaSocial=${provaSocial != null}, roi=${padroesVencedoresRoi != null})"
                )
                return conteudo
            } catch (e: IllegalArgumentException) {
                erroAnterior = e.message
                // A correção recebe o texto recusado para reescrever fala e cenas em conjunto.
                dados.put("conteudo_anterior_para_reescrever", r)
                FabricaLog.w("ClienteIa", "Validação UGC falhou na tentativa ${tentativa + 1}: ${e.message}")
                if (tentativa == 1) throw e
            }
        }
        error("Não foi possível gerar conteúdo UGC válido.")
    }

    fun lerEspecificacoes(imagem: ByteArray, mime: String): String = try {
        val r = perguntar(
            "Leia somente especificações técnicas literalmente legíveis nesta foto aprovada do produto. " +
                "Nunca infira pelo aspecto. Ignore preço, desconto, promoção, avaliações e promessas de resultado. " +
                "Responda JSON {\"especificacoes\":\"Material: ...\\nDimensões: ...\"}; use vazio se ilegível.",
            "Transcreva material, medidas, capacidade, voltagem e itens inclusos comprovados.", imagem, mime, maxTokens = 512)
        EspecificacoesProduto.extrair(r.optString("especificacoes"))
    } catch (_: Exception) { "" }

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
            Seu objetivo é confirmar se o vídeo mostra o MESMO produto anunciado com boa fidelidade visual para divulgação na Shopee, sem reprovar vídeos bons por rigidez excessiva.
            Examine todas as FOTOS REAIS e use como referência a variante mais condizente com o vídeo (a foto 1 não é obrigatoriamente a única variante).
            Um detalhe presente em qualquer foto da mesma variante é válido; não reprove só porque está oculto em outra foto ou em outro ângulo.

            O QUE É NORMAL E DEVE SER APROVADO:
            - Variações naturais de iluminação, brilho, reflexos, sombras, temperatura de cor e cenário/fundo entre foto de catálogo e vídeo.
            - Somente ângulos fotografados, planos abertos/médios e aproximações moderadas que mantenham o produto reconhecível. Sem ampliação de textura.
            - Mostrar o produto fora da caixa/embalagem (ou sem a caixa visível em todos os quadros).
            - Apoios naturais (mesa, cama, bancada, prateleira, manequim sem rosto, ou mãos segurando/apresentando o item) e decoração neutra de ambiente (como cadeiras perto de uma mesa, objetos de fundo desfocados) desde que não confundam o que vem incluído.
            - Múltiplas cenas/cortes mostrando vistas diferentes do mesmo produto.

            O QUE DEVE REPROVAR:
            - Produto diferente do anunciado (outro modelo, outra categoria, cor principal totalmente errada ou estampa completamente diferente).
            - Produto ausente do vídeo ou irreconhecível.
            - Distorção severa de IA (derretimento, deformação grotesca, produto se transformando em outro objeto).
            - Macro, zoom de textura, fibras/tramas ampliadas ou recorte de superfície que perde a silhueta reconhecível do produto.
            - Rosto humano visível. Para roupas admite-se modelo adulto vestindo a peça com rosto fora do quadro; nos demais produtos, somente mãos e produto.
            - Produto flutuando/levitando bizarramente no ar sem nenhum apoio.
            - Interface da Shopee/TikTok, selos de preço/promoção, marcas d'água de plataforma ou telas de anúncio reproduzidas dentro do vídeo.
            - Acessórios ou itens extras enganosos claramente apresentados como parte do kit sem existir no anúncio.

            REGRAS PARA OS CAMPOS BOOLEANOS (MUITO IMPORTANTE — "não se aplica" = true):
            - cor_fiel: true se a cor principal corresponde (tolerando variação normal de luz/sombra).
            - formato_fiel: true se o formato/design principal corresponde ao mesmo produto.
            - estampa_fiel: true se a estampa/detalhe corresponde OU se o produto é liso/sem estampa.
            - embalagem_fiel: true se a embalagem corresponde OU se o vídeo mostra apenas o produto sem inventar uma caixa errada/corrompida.
            - proporcao_fiel: true se as proporções gerais são coerentes com o produto real (tolerando perspectiva de câmera).
            - sem_extras: true se não há itens extras enganosos (cenário neutro, móveis de ambiente, apoio ou mãos NÃO contam como extras).

            Responda exclusivamente em JSON:
            {"aprovado":true,"cor_fiel":true,"formato_fiel":true,"estampa_fiel":true,"embalagem_fiel":true,"proporcao_fiel":true,"sem_extras":true,"confianca":0.0,"motivo":"explicação curta em português"}.
            """.trimIndent(), JSONObject().put("produto", titulo).toString(), colagem, "image/jpeg", maxTokens = 320)
        val confianca = r.optDouble("confianca", 0.0)
        val fiel = FidelidadeVisual(
            cor = r.optBoolean("cor_fiel", false),
            formato = r.optBoolean("formato_fiel", false),
            estampa = r.optBoolean("estampa_fiel", true),
            embalagem = r.optBoolean("embalagem_fiel", true),
            proporcao = r.optBoolean("proporcao_fiel", false),
            semExtras = r.optBoolean("sem_extras", true),
        )
        val aprovadoIa = r.optBoolean("aprovado", false)
        return ParecerVideoProduto(
            aprovado = fiel.aprovadaParaVideo(aprovadoIa, confianca),
            motivo = r.optString("motivo", "Correspondência não confirmada.").take(220),
        )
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
            3. REPROVE screenshots da página com interface da Shopee e imagens com preço/promoção sobre o produto.
            4. REPROVE banners que sejam somente cupons, tabelas de frete ou que não mostrem o produto.
            Fotos de catálogo e demonstração são APROVADAS.
            """.trimIndent(), JSONObject().put("produto", titulo).toString(), imagem, mime, maxTokens = 256
        )
        AvaliacaoImagem(resposta.optBoolean("aprovada", false), resposta.optInt("adequacao", 0).coerceIn(0, 100))
    } catch (_: Exception) {
        AvaliacaoImagem(false, 0)
    }

    /**
     * Recebe 1 grade numerada (#1..#N) das fotos baixadas do anúncio e escolhe em
     * 1 única chamada multimodal até 3 fotos da MESMA cor/variante, já ordenadas:
     * capa principal (produto inteiro) -> ângulo alternativo -> detalhe/uso.
     */
    fun selecionarFotosMesmaVariante(
        gradeJpeg: ByteArray,
        totalFotos: Int,
        titulo: String,
        maximo: Int = 3,
    ): ResultadoSelecaoFotos? = try {
        val resposta = perguntar(
            """
            Você está vendo uma grade numerada (#1 a #$totalFotos) com fotos de um anúncio da Shopee.
            Selecione até $maximo fotos (números inteiros entre 1 e $totalFotos) que mostrem EXCLUSIVAMENTE A MESMA COR/VARIANTE do produto anunciado.
            ORDEM OBRIGATÓRIA no array "selecionadas":
            1º número: melhor foto CAPA (produto inteiro, nítido, bem enquadrado, sem cortes nem excesso de texto).
            2º número: outro ângulo/vista do MESMO produto na MESMA cor/variante.
            3º número: detalhe, acessório ou uso do MESMO produto na MESMA cor/variante.
            REGRAS DE REPROVAÇÃO (NUNCA selecione):
            - Fotos de outra cor, outra estampa ou outra variante diferente da escolhida como 1ª foto.
            - Rostos humanos frontais ou retratos nítidos de pessoas.
            - Prints/screenshots da interface da Shopee, tabelas puras de medidas ou banners de preço/cupom/promoção.
            - Imagens que não mostrem o produto real.
            Responda exclusivamente em JSON: {"selecionadas":[1,2,3],"variante":"cor/modelo escolhido","motivo":"frase curta"}.
            """.trimIndent(),
            JSONObject()
                .put("produto", SanitizadorComercial.nomeSeguro(titulo))
                .put("total_fotos", totalFotos)
                .toString(),
            gradeJpeg,
            "image/jpeg",
            maxTokens = 240,
        )
        SelecaoFotosVariante.parsearResposta(resposta, totalFotos, maximo)
    } catch (e: Exception) {
        FabricaLog.w("ClienteIa", "Seleção em grade única falhou (acionando fallback foto a foto): ${e.message}")
        null
    }

    fun classificarComplexidadeVisual(imagem: ByteArray, mime: String, titulo: String): ParecerComplexidadeVisual = try {
        val resposta = perguntar(
            """
            Classifique a complexidade visual deste produto para geradores de vídeo IA (como Google Veo/Flow).
            Responda exclusivamente em JSON: {"complexidade_visual":"BAIXA|MEDIA|ALTA","motivo":"frase curta"}.
            Critérios:
            - ALTA: kits com muitas peças pequenas/acessórios juntos, eletrônicos cheios de botões/visores/telas/cabos, embalagens/tabelas/cartelas com muito texto detalhado ou estampas textuais complexas (tendem a derreter/deformar em geradores de vídeo IA).
            - MEDIA: produto principal bem definido com alguns detalhes moderados.
            - BAIXA: produto simples, forma limpa e fotogênica (ex.: garrafa, luminária, bolsa lisa, organizador simples).
            """.trimIndent(),
            JSONObject().put("produto", SanitizadorComercial.nomeSeguro(titulo)).toString(),
            imagem,
            mime,
            maxTokens = 160,
        )
        ParecerComplexidadeVisual(
            nivel = ComplexidadeVisual.deTexto(resposta.optString("complexidade_visual")),
            motivo = resposta.optString("motivo", "").trim().take(160),
        )
    } catch (e: Exception) {
        FabricaLog.w("ClienteIa", "Classificação de complexidade visual indisponível: ${e.message}")
        ParecerComplexidadeVisual(ComplexidadeVisual.MEDIA, "fallback padrão")
    }

    private fun perguntar(instrucao: String, entrada: String, imagem: ByteArray? = null,
                         mime: String = "image/jpeg", maxTokens: Int = 1024): JSONObject {
        val cadeiaCompleta = (listOf(this) + fallbacks).map { it.slot to it }
        val agora = System.currentTimeMillis()
        val selecionada = CircuitBreakerIa.selecionarCadeia(cadeiaCompleta, agora)
        val pulados = cadeiaCompleta.map { it.first } - selecionada.map { it.first }.toSet()
        if (pulados.isNotEmpty()) {
            FabricaLog.i(
                "ClienteIa",
                "Pulando provedor(es) em cooldown: ${pulados.joinToString(", ") { it.titulo }}"
            )
        }
        var ultimoErro: Exception? = null
        for ((idx, par) in selecionada.withIndex()) {
            val (slotAtual, cliente) = par
            try {
                val inicio = System.currentTimeMillis()
                val resposta = cliente.perguntarDireto(instrucao, entrada, imagem, mime, maxTokens)
                CircuitBreakerIa.registrarSucesso(slotAtual)
                FabricaLog.i(
                    "ClienteIa",
                    "Resposta via ${slotAtual.titulo} (${cliente.modelo}) em ${System.currentTimeMillis() - inicio}ms"
                )
                return resposta
            } catch (e: Exception) {
                ultimoErro = e
                val codigoHttp = (e as? FalhaHttpIaException)?.codigoHttp
                if (CircuitBreakerIa.deveAplicarCooldown(e, codigoHttp)) {
                    CircuitBreakerIa.registrarFalhaTransitoria(slotAtual, e.message ?: "falha transitória")
                    FabricaLog.w(
                        "ClienteIa",
                        "Provedor ${slotAtual.titulo} entrou em cooldown de 5 min (${e.message})."
                    )
                }
                val proximo = selecionada.getOrNull(idx + 1)?.second
                if (proximo != null) {
                    FabricaLog.w(
                        "ClienteIa",
                        "Provedor (${slotAtual.titulo}/${cliente.modelo}) falhou (${e.message}); acionando fallback (${proximo.slot.titulo}/${proximo.modelo})."
                    )
                }
            }
        }
        throw ultimoErro ?: IllegalStateException("Nenhum provedor de IA disponível.")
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
                .put("response_format", JSONObject().put("type", "json_object"))
                .put("max_tokens", maxOf(maxTokens, 512))
            val urlBase = requireNotNull(base)
            if (urlBase.host.endsWith("nvidia.com", ignoreCase = true) || modelo.contains("nemotron", ignoreCase = true)) {
                dados.put("chat_template_kwargs", JSONObject().put("enable_thinking", false))
            }
            val url = urlBase.newBuilder().addPathSegments("chat/completions").build()
            Request.Builder().url(url).header("Authorization", "Bearer $token").post(dados.toString().toRequestBody(JSON))
        }
        val resposta = HTTP.newCall(requisicao.build()).execute().use { r ->
            if (!r.isSuccessful) throw FalhaHttpIaException(r.code, "O provedor de IA retornou HTTP ${r.code}.")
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

        fun montarInstrucaoCriacao(
            relevancia: RelevanciaProduto,
            multimodal: Boolean = false,
            provaSocial: String? = null,
            padroesVencedoresRoi: String? = null,
            erroAnterior: String? = null,
        ): String = buildString {
            val textoBase = if (multimodal) {
                RegrasUgc.instrucao.replace(
                    "Como você não recebeu a fotografia nesta etapa, não descreva cor, botões, detalhes, estampas ou mecanismos específicos no prompt_visual.",
                    "Você RECEBEU a colagem das fotos reais aprovadas deste produto (#1, #2 e #3, quando disponíveis, são referências da mesma variante). Escolha um detalhe realmente visível e reconhecível na vista completa para sustentar a fala; não pressuponha close ou demonstração de funcionamento. Observe atentamente as fotos para citar no roteiro e na legenda apenas diferenciais visuais reais e visíveis nas imagens, sem inventar ou alucinar recursos ausentes."
                )
            } else {
                RegrasUgc.instrucao
            }
            append(textoBase)
            val instrucaoQtd = relevancia.instrucaoQuantidade
            if (instrucaoQtd.isNotBlank()) {
                append("\n")
                append(instrucaoQtd)
            }
            if (!provaSocial.isNullOrBlank()) {
                append("\nPROVA SOCIAL REAL FORNECIDA: contexto opcional; priorize o detalhe e o uso do produto. Só use volume de vendas ou selo de loja fornecidos se couberem naturalmente, sem substituir a explicação do produto nem alongar a fala. Nunca cite avaliações, notas ou estrelas. Use o nome comum do produto de forma natural; não leia o título do anúncio. Mantenha ZERO menção a preço, moeda, desconto ou promoção.")
            }
            if (!padroesVencedoresRoi.isNullOrBlank()) {
                append("\nAPRENDIZADO DE CONVERSÃO: use os padrões vencedores do canal apenas como referência de ritmo e gancho para este produto, sem copiar frases, promessas ou atributos de outro anúncio, sem citar outros produtos nem valores monetários. As regras de fala atual têm prioridade sobre os exemplos antigos.")
            }
            if (!erroAnterior.isNullOrBlank()) {
                append("\n\nCORREÇÃO OBRIGATÓRIA (tentativa anterior recusada por: ")
                append(erroAnterior)
                append("). Reescreva o conteúdo anterior fornecido nos dados, corrigindo este problema e mantendo todas as regras. Atualize roteiro e cenas juntos; devolva o JSON completo, nunca uma explicação.")
                relevancia.quantidade?.let { qtd ->
                    if (erroAnterior.contains("unidades", ignoreCase = true) || erroAnterior.contains("Quantidade divergente", ignoreCase = true)) {
                        val un = if (qtd == 1) "1 unidade" else "$qtd unidades"
                        val pc = if (qtd == 1) "1 peça" else "$qtd peças"
                        append(" Inclua literalmente \"$un\" ou \"$pc\" no roteiro, nas cenas e no início da legenda, e remova qualquer outro número seguido de unidades, peças, pares, copos, potes, pratos, talheres ou panos.")
                    }
                }
            }
        }

        fun deConfiguracao(c: Context, cfg: ConfiguracaoApp): ClienteIa {
            val cadeia = ProvedoresIa.lerCadeiaClientes(c, cfg)
            if (cadeia.isNotEmpty()) {
                val primeiro = cadeia.first()
                return ClienteIa(
                    provedor = primeiro.provedor,
                    modelo = primeiro.modelo,
                    endpointBruto = primeiro.endpointBruto,
                    token = primeiro.token,
                    fallbacks = cadeia.drop(1),
                )
            }
            return ClienteIa(
                provedor = Provedor.valueOf(cfg.provedor),
                modelo = cfg.modelo,
                endpointBruto = cfg.endpoint,
                token = Segredos(c).ler(cfg.credencialAlias),
                fallbacks = listOfNotNull(FallbackIa.lerCliente(c)),
            )
        }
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
