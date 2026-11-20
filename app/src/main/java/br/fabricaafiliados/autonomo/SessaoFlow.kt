package br.fabricaafiliados.autonomo

/** O envio é armado em disco antes do clique; uma retomada nunca repete Gerar por falta de recibo. */
internal enum class FaseCenaFlow { PREPARAR, ENVIO_ARMADO, GERANDO, RESULTADO, BAIXANDO, IMPORTANDO, CONCLUIDA, CANCELADA }
internal enum class AcaoCenaFlow { PREPARAR_INTERFACE, OBSERVAR_GERACAO, BAIXAR_RESULTADO, OBSERVAR_DOWNLOAD, IMPORTAR, NENHUMA }

internal data class CenaFlowAuto(
    val indice: Int,
    val projeto: String,
    val fase: FaseCenaFlow = FaseCenaFlow.PREPARAR,
    val envioArmadoEm: Long? = null,
    val envioObservadoEm: Long? = null,
    val resultado: String? = null,
    val downloadIniciadoEm: Long? = null,
    val videosAntesDownload: Set<Long> = emptySet(),
    val videoUri: String? = null,
    val sha256: String? = null,
    val ultimoErro: String? = null,
) {
    val proximaAcao: AcaoCenaFlow get() = when (fase) {
        FaseCenaFlow.PREPARAR -> AcaoCenaFlow.PREPARAR_INTERFACE
        FaseCenaFlow.ENVIO_ARMADO, FaseCenaFlow.GERANDO -> AcaoCenaFlow.OBSERVAR_GERACAO
        FaseCenaFlow.RESULTADO -> AcaoCenaFlow.BAIXAR_RESULTADO
        FaseCenaFlow.BAIXANDO -> AcaoCenaFlow.OBSERVAR_DOWNLOAD
        FaseCenaFlow.IMPORTANDO -> AcaoCenaFlow.IMPORTAR
        FaseCenaFlow.CONCLUIDA, FaseCenaFlow.CANCELADA -> AcaoCenaFlow.NENHUMA
    }
    fun armarEnvio(agora: Long): CenaFlowAuto {
        check(fase == FaseCenaFlow.PREPARAR) { "A geração já foi solicitada; confira o resultado existente." }
        return copy(fase = FaseCenaFlow.ENVIO_ARMADO, envioArmadoEm = agora, ultimoErro = null)
    }
    fun observarEnvio(agora: Long): CenaFlowAuto {
        check(fase in setOf(FaseCenaFlow.ENVIO_ARMADO, FaseCenaFlow.GERANDO))
        return copy(fase = FaseCenaFlow.GERANDO, envioObservadoEm = envioObservadoEm ?: agora, ultimoErro = null)
    }
    fun observarResultado(identidade: String): CenaFlowAuto {
        check(fase in setOf(FaseCenaFlow.ENVIO_ARMADO, FaseCenaFlow.GERANDO, FaseCenaFlow.RESULTADO))
        require(identidade.isNotBlank())
        check(resultado == null || resultado == identidade) { "O resultado observado mudou de identidade." }
        return copy(fase = FaseCenaFlow.RESULTADO, resultado = identidade, ultimoErro = null)
    }
    fun armarDownload(agora: Long, baseline: Set<Long>): CenaFlowAuto {
        check(fase == FaseCenaFlow.RESULTADO)
        return copy(fase = FaseCenaFlow.BAIXANDO, downloadIniciadoEm = agora,
            videosAntesDownload = baseline.toSet(), ultimoErro = null)
    }
    fun observarDownload(uri: String, mediaId: Long): CenaFlowAuto {
        check(fase == FaseCenaFlow.BAIXANDO)
        check(mediaId !in videosAntesDownload) { "O arquivo já existia antes deste download." }
        require(uri.startsWith("content://media/"))
        return copy(fase = FaseCenaFlow.IMPORTANDO, videoUri = uri, ultimoErro = null)
    }
    fun concluir(hash: String): CenaFlowAuto {
        check(fase == FaseCenaFlow.IMPORTANDO && !videoUri.isNullOrBlank())
        require(hash.matches(Regex("[a-f0-9]{64}")))
        return copy(fase = FaseCenaFlow.CONCLUIDA, sha256 = hash, ultimoErro = null)
    }
    fun cancelar(): CenaFlowAuto = copy(fase = FaseCenaFlow.CANCELADA)
}

internal data class SessaoFlowAuto(
    val postagemId: Long,
    val versaoPacote: Long,
    val cenas: List<CenaFlowAuto>,
    val referenciaUri: String? = null,
    val referenciaSha256: String? = null,
    val cancelada: Boolean = false,
) {
    val proximaCena: CenaFlowAuto? get() = if (cancelada) null else cenas.firstOrNull { it.fase != FaseCenaFlow.CONCLUIDA }
    val concluida: Boolean get() = !cancelada && cenas.isNotEmpty() && cenas.all { it.fase == FaseCenaFlow.CONCLUIDA }
    fun conferirVersao(versao: Long) { check(versao == versaoPacote) { "O pacote mudou; esta sessão não pode continuar." } }
    fun atualizar(cena: CenaFlowAuto): SessaoFlowAuto {
        check(!cancelada) { "A postagem foi removida da fila." }
        require(cena.indice in cenas.indices && cenas[cena.indice].projeto == cena.projeto)
        return copy(cenas = cenas.mapIndexed { i, atual -> if (i == cena.indice) cena else atual })
    }
    fun cancelar(): SessaoFlowAuto = copy(cancelada = true, cenas = cenas.map { it.cancelar() })

    companion object {
        fun criar(id: Long, versao: Long, quantidade: Int): SessaoFlowAuto {
            require(id > 0 && versao > 0 && quantidade in 1..8)
            return SessaoFlowAuto(id, versao, (0 until quantidade).map { i ->
                CenaFlowAuto(i, "FAB$id-${versao.toString(36)}-C${i + 1}")
            })
        }
    }
}
