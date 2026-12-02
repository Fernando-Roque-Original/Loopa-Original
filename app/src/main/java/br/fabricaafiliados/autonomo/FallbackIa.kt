package br.fabricaafiliados.autonomo

import android.content.Context

/**
 * Os sete slots de IA suportados simultaneamente pela Loopa.
 * Todos podem ficar salvos ao mesmo tempo; o operador escolhe qual é o principal
 * no aplicativo e os demais atuam automaticamente como fallback em cadeia.
 */
internal enum class SlotIa(
    val id: String,
    val titulo: String,
    val provedor: Provedor,
    val modeloPadrao: String,
    val endpointPadrao: String,
    val indiceCartao: Int,
) {
    GEMINI(
        id = "gemini",
        titulo = "Gemini",
        provedor = Provedor.GEMINI,
        modeloPadrao = "gemini-3.5-flash-lite",
        endpointPadrao = "",
        indiceCartao = 0,
    ),
    NVIDIA(
        id = "nvidia",
        titulo = "NVIDIA",
        provedor = Provedor.OPENAI_COMPATIVEL,
        modeloPadrao = "nvidia/nemotron-3.5-super-vl-120b-a12b",
        endpointPadrao = "https://integrate.api.nvidia.com/v1",
        indiceCartao = 1,
    ),
    RIVER(
        id = "river",
        titulo = "River",
        provedor = Provedor.OPENAI_COMPATIVEL,
        modeloPadrao = "deepseek-ai/DeepSeek-V4.1-Flash",
        endpointPadrao = "https://api.river.ai/v1",
        indiceCartao = 2,
    ),
    CEREBRAS(
        id = "cerebras",
        titulo = "Cerebras",
        provedor = Provedor.OPENAI_COMPATIVEL,
        modeloPadrao = "qwen-3.8-27b",
        endpointPadrao = "https://api.cerebras.ai/v1",
        indiceCartao = 3,
    ),
    GROQ(
        id = "groq",
        titulo = "Groq",
        provedor = Provedor.OPENAI_COMPATIVEL,
        modeloPadrao = "qwen/qwen3.8-27b",
        endpointPadrao = "https://api.groq.com/openai/v1",
        indiceCartao = 4,
    ),
    COHERE(
        id = "cohere",
        titulo = "Cohere",
        provedor = Provedor.OPENAI_COMPATIVEL,
        modeloPadrao = "command-a-vision-07-2025",
        endpointPadrao = "https://api.cohere.ai/compatibility/v1",
        indiceCartao = 5,
    ),
    OPENROUTER(
        id = "openrouter",
        titulo = "OpenRouter",
        provedor = Provedor.OPENAI_COMPATIVEL,
        modeloPadrao = "nvidia/nemotron-3.5-super-vl:free",
        endpointPadrao = "https://openrouter.ai/api/v1",
        indiceCartao = 6,
    );

    companion object {
        fun deConfig(provedor: String, endpoint: String): SlotIa = when {
            provedor == Provedor.GEMINI.name -> GEMINI
            endpoint.contains("nvidia", ignoreCase = true) -> NVIDIA
            endpoint.contains("cerebras", ignoreCase = true) -> CEREBRAS
            endpoint.contains("groq", ignoreCase = true) -> GROQ
            endpoint.contains("cohere", ignoreCase = true) -> COHERE
            endpoint.contains("openrouter", ignoreCase = true) -> OPENROUTER
            else -> RIVER
        }

        fun deIndice(indice: Int): SlotIa =
            entries.firstOrNull { it.indiceCartao == indice } ?: RIVER

        fun deId(id: String?): SlotIa? = entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) }
    }
}

internal data class PerfilProvedorIa(
    val slot: SlotIa,
    val provedor: Provedor,
    val modelo: String,
    val endpoint: String,
    val alias: String,
    val validadaEm: Long,
)

/** Regras puras de ordenação (principal primeiro, depois fallbacks na ordem determinística). */
internal object OrdemProvedoresIa {
    private val ORDEM_FALLBACK = listOf(
        SlotIa.RIVER,
        SlotIa.GEMINI,
        SlotIa.CEREBRAS,
        SlotIa.GROQ,
        SlotIa.COHERE,
        SlotIa.NVIDIA,
        SlotIa.OPENROUTER,
    )

    fun <T> ordenar(principal: SlotIa?, salvos: Map<SlotIa, T>): List<Pair<SlotIa, T>> {
        if (salvos.isEmpty()) return emptyList()
        val efetivo = principal?.takeIf { it in salvos }
            ?: ORDEM_FALLBACK.firstOrNull { it in salvos }
            ?: salvos.keys.first()
        val resultado = mutableListOf<Pair<SlotIa, T>>()
        salvos[efetivo]?.let { resultado += efetivo to it }
        for (slot in ORDEM_FALLBACK) {
            if (slot != efetivo) {
                salvos[slot]?.let { resultado += slot to it }
            }
        }
        return resultado
    }
}

/**
 * Circuit-breaker em memória (thread-safe) para os 7 slots de IA.
 *
 * Slots que falham com HTTP 429, 5xx ou timeout entram em cooldown de 5 minutos
 * e são pulados automaticamente nas chamadas seguintes, evitando desperdiçar
 * segundos em filas/timeouts. Se todos os slots configurados estiverem em
 * cooldown, a cadeia inteira volta a ser tentada (começando pelo que vence antes).
 */
internal object CircuitBreakerIa {
    const val COOLDOWN_MS = 5L * 60L * 1000L

    internal data class EstadoCooldown(val ateMs: Long, val motivo: String)

    private val cooldowns = java.util.concurrent.ConcurrentHashMap<SlotIa, EstadoCooldown>()
    private val REGEX_HTTP = Regex("""HTTP\s+(\d{3})""", RegexOption.IGNORE_CASE)

    @Volatile var ultimoProvedorRespondente: SlotIa? = null
        private set
    @Volatile var ultimoRespondidoEm: Long = 0L
        private set

    fun extrairCodigoHttp(mensagem: String?): Int? =
        mensagem?.let { REGEX_HTTP.find(it)?.groupValues?.getOrNull(1)?.toIntOrNull() }

    fun deveAplicarCooldown(erro: Throwable?, httpCode: Int? = null): Boolean {
        val codigo = httpCode ?: extrairCodigoHttp(erro?.message)
        if (codigo != null) return codigo == 429 || codigo in 500..599
        var atual = erro
        while (atual != null) {
            if (atual is java.net.SocketTimeoutException || atual is java.io.InterruptedIOException) return true
            val msg = atual.message.orEmpty()
            if (msg.contains("timeout", ignoreCase = true) || msg.contains("timed out", ignoreCase = true)) return true
            atual = atual.cause
        }
        return false
    }

    fun registrarFalhaTransitoria(
        slot: SlotIa,
        motivo: String,
        agoraMs: Long = System.currentTimeMillis(),
        duracaoMs: Long = COOLDOWN_MS,
    ) {
        cooldowns[slot] = EstadoCooldown(agoraMs + duracaoMs, motivo.take(120))
    }

    fun registrarSucesso(slot: SlotIa, agoraMs: Long = System.currentTimeMillis()) {
        cooldowns.remove(slot)
        ultimoProvedorRespondente = slot
        ultimoRespondidoEm = agoraMs
    }

    fun emCooldown(slot: SlotIa, agoraMs: Long = System.currentTimeMillis()): Boolean {
        val estado = cooldowns[slot] ?: return false
        if (agoraMs >= estado.ateMs) {
            cooldowns.remove(slot, estado)
            return false
        }
        return true
    }

    fun restanteSegundos(slot: SlotIa, agoraMs: Long = System.currentTimeMillis()): Long {
        val estado = cooldowns[slot] ?: return 0L
        val diff = estado.ateMs - agoraMs
        if (diff <= 0L) {
            cooldowns.remove(slot, estado)
            return 0L
        }
        return (diff + 999L) / 1000L
    }

    fun slotsEmCooldown(agoraMs: Long = System.currentTimeMillis()): Map<SlotIa, Long> {
        val ativos = linkedMapOf<SlotIa, Long>()
        for (slot in SlotIa.entries) {
            val seg = restanteSegundos(slot, agoraMs)
            if (seg > 0L) ativos[slot] = seg
        }
        return ativos
    }

    /**
     * Filtra slots em cooldown ativo. Se TODOS estiverem em cooldown, retorna
     * todos ordenados pelo menor tempo restante para não interromper o app.
     */
    fun <T> selecionarCadeia(
        cadeia: List<Pair<SlotIa, T>>,
        agoraMs: Long = System.currentTimeMillis(),
    ): List<Pair<SlotIa, T>> {
        if (cadeia.isEmpty()) return emptyList()
        val livres = cadeia.filter { !emCooldown(it.first, agoraMs) }
        if (livres.isNotEmpty()) return livres
        return cadeia.sortedBy { cooldowns[it.first]?.ateMs ?: 0L }
    }

    fun formatarTempo(segundos: Long): String {
        val s = segundos.coerceAtLeast(1L)
        val min = s / 60L
        val resto = s % 60L
        return if (min > 0L) "${min}m%02ds".format(resto) else "${resto}s"
    }

    fun resumoStatus(agoraMs: Long = System.currentTimeMillis()): String? {
        val partes = mutableListOf<String>()
        ultimoProvedorRespondente?.let { partes += "Última resposta: ${it.titulo}" }
        val pausados = slotsEmCooldown(agoraMs)
        if (pausados.isNotEmpty()) {
            val txt = pausados.entries.joinToString(", ") { (slot, seg) -> "${slot.titulo} (${formatarTempo(seg)})" }
            partes += "Cooldown: $txt"
        }
        return partes.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }

    fun limparTudo() {
        cooldowns.clear()
        ultimoProvedorRespondente = null
        ultimoRespondidoEm = 0L
    }
}

/**
 * Cofre de múltiplos provedores de IA (River, Gemini e NVIDIA ao mesmo tempo).
 *
 * - Cada provedor mantém seu próprio modelo, endpoint e chave cifrada em [Segredos].
 * - Salvar ou trocar o provedor principal nunca apaga as chaves dos outros provedores.
 * - O provedor principal fica espelhado em [ConfiguracaoApp] para compatibilidade com
 *   o checklist de permissões e telas existentes; os outros provedores salvos formam a
 *   cadeia automática de fallback em [ClienteIa].
 */
internal object ProvedoresIa {
    private const val ARQUIVO = "provedores_ia"
    private const val CHAVE_PRINCIPAL = "principal"

    private fun prefs(c: Context) = c.getSharedPreferences(ARQUIVO, Context.MODE_PRIVATE)
    private fun kModelo(slot: SlotIa) = "slot_${slot.id}_modelo"
    private fun kEndpoint(slot: SlotIa) = "slot_${slot.id}_endpoint"
    private fun kAlias(slot: SlotIa) = "slot_${slot.id}_alias"
    private fun kValidada(slot: SlotIa) = "slot_${slot.id}_validadaEm"

    @Synchronized
    fun sincronizarLegado(c: Context, cfg: ConfiguracaoApp? = null) {
        val p = prefs(c)
        val ed = p.edit()
        var alterou = false

        // 1. Importa a configuração primária do Room se o slot ainda não estiver no cofre.
        if (cfg != null && cfg.credencialAlias.isNotBlank() && cfg.modelo.isNotBlank()) {
            val slot = SlotIa.deConfig(cfg.provedor, cfg.endpoint)
            if (p.getString(kAlias(slot), "").isNullOrBlank()) {
                ed.putString(kModelo(slot), cfg.modelo.trim())
                    .putString(kEndpoint(slot), cfg.endpoint.trim())
                    .putString(kAlias(slot), cfg.credencialAlias.trim())
                    .putLong(kValidada(slot), cfg.chaveValidadaEm ?: System.currentTimeMillis())
                alterou = true
            }
            if (p.getString(CHAVE_PRINCIPAL, null).isNullOrBlank()) {
                ed.putString(CHAVE_PRINCIPAL, slot.id)
                alterou = true
            }
        }

        // 2. Importa o fallback único legado (fallback_ia.xml) se ainda não estiver no cofre.
        val leg = c.getSharedPreferences("fallback_ia", Context.MODE_PRIVATE)
        val legProv = leg.getString("provedor", null)
        val legModelo = leg.getString("modelo", "").orEmpty().trim()
        val legEndpoint = leg.getString("endpoint", "").orEmpty().trim()
        val legAlias = leg.getString("credencialAlias", "").orEmpty().trim()
        if (!legProv.isNullOrBlank() && legModelo.isNotBlank() && legAlias.isNotBlank()) {
            val slot = SlotIa.deConfig(legProv, legEndpoint)
            if (p.getString(kAlias(slot), "").isNullOrBlank()) {
                ed.putString(kModelo(slot), legModelo)
                    .putString(kEndpoint(slot), legEndpoint)
                    .putString(kAlias(slot), legAlias)
                    .putLong(kValidada(slot), System.currentTimeMillis())
                alterou = true
            }
        }

        if (alterou) check(ed.commit())
    }

    @Synchronized
    fun perfil(c: Context, slot: SlotIa, cfg: ConfiguracaoApp? = null): PerfilProvedorIa? {
        sincronizarLegado(c, cfg)
        val p = prefs(c)
        val alias = p.getString(kAlias(slot), "").orEmpty().trim()
        val modelo = p.getString(kModelo(slot), "").orEmpty().trim()
        if (alias.isBlank() || modelo.isBlank()) return null
        val endpoint = if (slot == SlotIa.GEMINI) "" else p.getString(kEndpoint(slot), slot.endpointPadrao).orEmpty().trim()
        val validadaEm = p.getLong(kValidada(slot), 0L)
        return PerfilProvedorIa(
            slot = slot,
            provedor = slot.provedor,
            modelo = modelo,
            endpoint = endpoint,
            alias = alias,
            validadaEm = validadaEm,
        )
    }

    @Synchronized
    fun salvos(c: Context, cfg: ConfiguracaoApp? = null): Map<SlotIa, PerfilProvedorIa> {
        sincronizarLegado(c, cfg)
        val mapa = linkedMapOf<SlotIa, PerfilProvedorIa>()
        for (slot in SlotIa.entries) {
            perfil(c, slot, cfg = null)?.let { mapa[slot] = it }
        }
        return mapa
    }

    @Synchronized
    fun principal(c: Context, cfg: ConfiguracaoApp? = null): SlotIa? {
        val mapa = salvos(c, cfg)
        if (mapa.isEmpty()) return null
        val marcado = SlotIa.deId(prefs(c).getString(CHAVE_PRINCIPAL, null))
        if (marcado != null && marcado in mapa) return marcado
        val doBanco = cfg?.takeIf { it.credencialAlias.isNotBlank() }?.let { SlotIa.deConfig(it.provedor, it.endpoint) }
        if (doBanco != null && doBanco in mapa) return doBanco
        return OrdemProvedoresIa.ordenar(null, mapa).firstOrNull()?.first
    }

    @Synchronized
    fun aliasEmUsoPorOutroSlot(c: Context, alias: String, exceto: SlotIa? = null): Boolean {
        if (alias.isBlank()) return false
        val p = prefs(c)
        return SlotIa.entries.any { slot ->
            slot != exceto && p.getString(kAlias(slot), "") == alias
        }
    }

    @Synchronized
    fun salvarSlot(
        c: Context,
        slot: SlotIa,
        modelo: String,
        endpoint: String,
        token: String,
        definirPrincipal: Boolean = false,
        agora: Long = System.currentTimeMillis(),
        cfgAtual: ConfiguracaoApp? = null,
    ): PerfilProvedorIa {
        sincronizarLegado(c, cfgAtual)
        val segredos = Segredos(c)
        val novoAlias = segredos.salvar(token.trim())
        return salvarSlotComAlias(
            c = c,
            slot = slot,
            modelo = modelo,
            endpoint = endpoint,
            alias = novoAlias,
            definirPrincipal = definirPrincipal,
            agora = agora,
            cfgAtual = cfgAtual,
        )
    }

    @Synchronized
    fun salvarSlotComAlias(
        c: Context,
        slot: SlotIa,
        modelo: String,
        endpoint: String,
        alias: String,
        definirPrincipal: Boolean = false,
        agora: Long = System.currentTimeMillis(),
        cfgAtual: ConfiguracaoApp? = null,
    ): PerfilProvedorIa {
        sincronizarLegado(c, cfgAtual)
        val p = prefs(c)
        val antigoAlias = p.getString(kAlias(slot), "").orEmpty()
        val principalAtual = SlotIa.deId(p.getString(CHAVE_PRINCIPAL, null))
        val deveVirarPrincipal = definirPrincipal || principalAtual == null ||
            p.getString(kAlias(principalAtual), "").isNullOrBlank()
        val modeloLimpo = modelo.trim().ifBlank { slot.modeloPadrao }
        val endpointLimpo = if (slot == SlotIa.GEMINI) "" else endpoint.trim().ifBlank { slot.endpointPadrao }
        val ed = p.edit()
            .putString(kModelo(slot), modeloLimpo)
            .putString(kEndpoint(slot), endpointLimpo)
            .putString(kAlias(slot), alias.trim())
            .putLong(kValidada(slot), agora)
        if (deveVirarPrincipal) ed.putString(CHAVE_PRINCIPAL, slot.id)
        check(ed.commit())
        if (antigoAlias.isNotBlank() && antigoAlias != alias && !aliasEmUsoPorOutroSlot(c, antigoAlias, exceto = slot)) {
            Segredos(c).remover(antigoAlias)
        }
        return PerfilProvedorIa(slot, slot.provedor, modeloLimpo, endpointLimpo, alias.trim(), agora)
    }

    suspend fun espelharPrincipalNoBanco(
        c: Context,
        dao: FabricaDao,
        marcarSetupCompleto: Boolean? = null,
        registrarConsentimento: Boolean = false,
        agora: Long = System.currentTimeMillis(),
    ): ConfiguracaoApp {
        val atual = dao.config() ?: ConfiguracaoApp()
        val mapa = salvos(c, atual)
        val slotPrincipal = principal(c, atual)
        val perfilPrincipal = slotPrincipal?.let { mapa[it] }
        val nova = if (perfilPrincipal != null) {
            atual.copy(
                provedor = perfilPrincipal.provedor.name,
                modelo = perfilPrincipal.modelo,
                endpoint = perfilPrincipal.endpoint,
                credencialAlias = perfilPrincipal.alias,
                chaveValidadaEm = perfilPrincipal.validadaEm.takeIf { it > 0L } ?: agora,
                consentimentoEm = if (registrarConsentimento) (atual.consentimentoEm ?: agora) else atual.consentimentoEm,
                setupCompleto = marcarSetupCompleto ?: atual.setupCompleto,
            )
        } else {
            atual.copy(
                modelo = "",
                endpoint = "",
                credencialAlias = "",
                chaveValidadaEm = null,
                setupCompleto = false,
            )
        }
        dao.salvarConfig(nova)
        return nova
    }

    suspend fun definirPrincipal(
        c: Context,
        dao: FabricaDao,
        slot: SlotIa,
        agora: Long = System.currentTimeMillis(),
    ): Boolean {
        val cfg = dao.config()
        val perfil = perfil(c, slot, cfg) ?: return false
        // Confirma que o segredo ainda é legível no KeyStore antes de ativar.
        runCatching { Segredos(c).ler(perfil.alias) }.getOrNull()?.takeIf { it.isNotBlank() } ?: return false
        check(prefs(c).edit().putString(CHAVE_PRINCIPAL, slot.id).commit())
        espelharPrincipalNoBanco(c, dao, agora = agora)
        return true
    }

    suspend fun removerSlot(c: Context, dao: FabricaDao, slot: SlotIa) {
        val cfg = dao.config()
        sincronizarLegado(c, cfg)
        val p = prefs(c)
        val alias = p.getString(kAlias(slot), "").orEmpty()
        val eraPrincipal = p.getString(CHAVE_PRINCIPAL, null) == slot.id
        val ed = p.edit()
            .remove(kModelo(slot))
            .remove(kEndpoint(slot))
            .remove(kAlias(slot))
            .remove(kValidada(slot))
        if (eraPrincipal) ed.remove(CHAVE_PRINCIPAL)
        check(ed.commit())
        // Se era o legado em fallback_ia, limpa o ponteiro sem apagar outros segredos.
        val leg = c.getSharedPreferences("fallback_ia", Context.MODE_PRIVATE)
        if (leg.getString("credencialAlias", "") == alias) {
            leg.edit().clear().commit()
        }
        // Promove automaticamente outro provedor salvo se existir.
        val restantes = salvos(c, cfg = null)
        if (eraPrincipal && restantes.isNotEmpty()) {
            val proximo = OrdemProvedoresIa.ordenar(null, restantes).first().first
            check(p.edit().putString(CHAVE_PRINCIPAL, proximo.id).commit())
        }
        espelharPrincipalNoBanco(c, dao)
        if (alias.isNotBlank() && !aliasEmUsoPorOutroSlot(c, alias)) {
            Segredos(c).remover(alias)
        }
    }

    @Synchronized
    fun limparTodos(c: Context) {
        val p = prefs(c)
        val segredos = Segredos(c)
        for (slot in SlotIa.entries) {
            val alias = p.getString(kAlias(slot), "").orEmpty()
            if (alias.isNotBlank()) segredos.remover(alias)
        }
        p.edit().clear().commit()
        FallbackIa.limpar(c)
    }

    fun lerCadeiaClientes(c: Context, cfg: ConfiguracaoApp? = null): List<ClienteIa> {
        val mapa = salvos(c, cfg)
        if (mapa.isEmpty()) return emptyList()
        val principalSlot = principal(c, cfg)
        val ordenados = OrdemProvedoresIa.ordenar(principalSlot, mapa)
        val segredos = Segredos(c)
        return ordenados.mapNotNull { (_, perfil) ->
            runCatching {
                val token = segredos.ler(perfil.alias)
                ClienteIa(perfil.provedor, perfil.modelo, perfil.endpoint, token)
            }.onFailure {
                FabricaLog.w("ProvedoresIa", "Provedor ${perfil.slot.titulo} ignorado por falha na leitura: ${it.message}")
            }.getOrNull()
        }
    }

    fun resumo(c: Context, cfg: ConfiguracaoApp? = null): String {
        val mapa = salvos(c, cfg)
        if (mapa.isEmpty()) return "Nenhuma IA configurada"
        val ordenados = OrdemProvedoresIa.ordenar(principal(c, cfg), mapa)
        val principalTxt = ordenados.first().first.titulo
        val fallbacks = ordenados.drop(1).map { it.first.titulo }
        return if (fallbacks.isEmpty()) {
            "★ $principalTxt (principal)"
        } else {
            "★ $principalTxt (principal) · Fallbacks: ${fallbacks.joinToString(", ")}"
        }
    }
}

/**
 * Fachada de compatibilidade para o fallback de IA legado.
 * Os dados agora vivem em [ProvedoresIa] com suporte simultâneo aos 3 provedores.
 */
internal object FallbackIa {
    private const val ARQUIVO = "fallback_ia"

    private fun prefs(c: Context) = c.getSharedPreferences(ARQUIVO, Context.MODE_PRIVATE)

    fun salvar(c: Context, provedor: Provedor, modelo: String, endpoint: String, token: String) {
        val slot = SlotIa.deConfig(provedor.name, endpoint)
        val perfil = ProvedoresIa.salvarSlot(
            c = c,
            slot = slot,
            modelo = modelo,
            endpoint = endpoint,
            token = token,
            definirPrincipal = false,
        )
        check(
            prefs(c).edit()
                .putString("provedor", perfil.provedor.name)
                .putString("modelo", perfil.modelo)
                .putString("endpoint", perfil.endpoint)
                .putString("credencialAlias", perfil.alias)
                .commit()
        )
    }

    fun limpar(c: Context) {
        val p = prefs(c)
        val antigo = p.getString("credencialAlias", "").orEmpty()
        p.edit().clear().commit()
        if (antigo.isNotEmpty() && !ProvedoresIa.aliasEmUsoPorOutroSlot(c, antigo)) {
            Segredos(c).remover(antigo)
        }
    }

    fun resumo(c: Context, cfg: ConfiguracaoApp? = null): String? {
        val mapa = ProvedoresIa.salvos(c, cfg)
        val ordenados = OrdemProvedoresIa.ordenar(ProvedoresIa.principal(c, cfg), mapa).drop(1)
        if (ordenados.isEmpty()) return null
        return ordenados.joinToString(", ") { "${it.second.provedor}/${it.second.modelo}" }
    }

    fun lerCliente(c: Context): ClienteIa? = runCatching {
        val p = prefs(c)
        val provedorNome = p.getString("provedor", null) ?: return null
        val modelo = p.getString("modelo", "").orEmpty()
        val endpoint = p.getString("endpoint", "").orEmpty()
        val alias = p.getString("credencialAlias", "").orEmpty()
        if (modelo.isBlank() || alias.isBlank()) return null
        val token = Segredos(c).ler(alias)
        ClienteIa(Provedor.valueOf(provedorNome), modelo, endpoint, token)
    }.onFailure {
        FabricaLog.w("FallbackIa", "Fallback de IA ignorado por falha na leitura: ${it.message}")
    }.getOrNull()
}
