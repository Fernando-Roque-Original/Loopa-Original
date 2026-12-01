package br.fabricaafiliados.autonomo

/** O envio é armado em disco antes do clique; uma retomada nunca repete Gerar por falta de recibo. */
internal enum class FaseCenaFlow { PREPARAR, ENVIO_ARMADO, GERANDO, FALHOU_CONFIRMADO, RESULTADO, OPCOES_DOWNLOAD, BAIXANDO, IMPORTANDO, CONCLUIDA, CANCELADA }
internal enum class AcaoCenaFlow { PREPARAR_INTERFACE, OBSERVAR_GERACAO, REPETIR_FALHA_CONFIRMADA, BAIXAR_RESULTADO, CONFIRMAR_DOWNLOAD, OBSERVAR_DOWNLOAD, IMPORTAR, NENHUMA }
internal data class FalhaTentativaFlow(val projeto: String, val envioArmadoEm: Long, val confirmadaEm: Long, val motivo: String)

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
    val falhas: List<FalhaTentativaFlow> = emptyList(),
    val falhaConfirmada: FalhaTentativaFlow? = null,
    val envioPorCompartilhamento: Boolean = false,
) {
    val proximaAcao: AcaoCenaFlow get() = when (fase) {
        FaseCenaFlow.PREPARAR -> AcaoCenaFlow.PREPARAR_INTERFACE
        FaseCenaFlow.ENVIO_ARMADO, FaseCenaFlow.GERANDO -> AcaoCenaFlow.OBSERVAR_GERACAO
        FaseCenaFlow.FALHOU_CONFIRMADO -> AcaoCenaFlow.REPETIR_FALHA_CONFIRMADA
        FaseCenaFlow.RESULTADO -> AcaoCenaFlow.BAIXAR_RESULTADO
        FaseCenaFlow.OPCOES_DOWNLOAD -> AcaoCenaFlow.CONFIRMAR_DOWNLOAD
        FaseCenaFlow.BAIXANDO -> AcaoCenaFlow.OBSERVAR_DOWNLOAD
        FaseCenaFlow.IMPORTANDO -> AcaoCenaFlow.IMPORTAR
        FaseCenaFlow.CONCLUIDA, FaseCenaFlow.CANCELADA -> AcaoCenaFlow.NENHUMA
    }
    fun armarEnvio(agora: Long): CenaFlowAuto {
        check(fase == FaseCenaFlow.PREPARAR) { "A geração já foi solicitada; confira o resultado existente." }
        return copy(fase = FaseCenaFlow.ENVIO_ARMADO, envioArmadoEm = agora, ultimoErro = null)
    }
    fun armarCompartilhamento(agora: Long): CenaFlowAuto {
        check(fase in setOf(FaseCenaFlow.PREPARAR, FaseCenaFlow.ENVIO_ARMADO))
        val armada = if (fase == FaseCenaFlow.PREPARAR) armarEnvio(agora) else this
        return armada.copy(envioPorCompartilhamento = true)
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
        check(fase in setOf(FaseCenaFlow.RESULTADO, FaseCenaFlow.OPCOES_DOWNLOAD, FaseCenaFlow.BAIXANDO))
        return copy(fase = FaseCenaFlow.BAIXANDO, downloadIniciadoEm = agora,
            videosAntesDownload = baseline.toSet(), ultimoErro = null)
    }
    fun rebaixarParaResultado(motivo: String? = null): CenaFlowAuto {
        check(fase in setOf(FaseCenaFlow.RESULTADO, FaseCenaFlow.OPCOES_DOWNLOAD, FaseCenaFlow.BAIXANDO))
        require(!resultado.isNullOrBlank())
        return copy(
            fase = FaseCenaFlow.RESULTADO,
            downloadIniciadoEm = null,
            videosAntesDownload = emptySet(),
            ultimoErro = motivo,
        )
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
    fun confirmarFalha(motivo: String, agora: Long): CenaFlowAuto {
        check(fase in setOf(FaseCenaFlow.ENVIO_ARMADO, FaseCenaFlow.GERANDO, FaseCenaFlow.RESULTADO, FaseCenaFlow.OPCOES_DOWNLOAD, FaseCenaFlow.BAIXANDO))
        require(motivo.isNotBlank())
        return copy(
            fase = FaseCenaFlow.FALHOU_CONFIRMADO,
            resultado = null,
            downloadIniciadoEm = null,
            videosAntesDownload = emptySet(),
            falhaConfirmada = FalhaTentativaFlow(projeto, requireNotNull(envioArmadoEm), agora, motivo),
        )
    }
    fun repetirFalhaConfirmada(): CenaFlowAuto {
        check(fase == FaseCenaFlow.FALHOU_CONFIRMADO && falhaConfirmada != null) { "A falha precisa estar confirmada pelo Flow." }
        check(falhas.isEmpty()) { "O Flow falhou nas duas tentativas. Confira o erro no Google antes de preparar outro pacote." }
        return CenaFlowAuto(indice, "$projeto-T2", falhas = falhas + falhaConfirmada)
    }
    fun novaTentativaAutorizada(): CenaFlowAuto {
        check(fase == FaseCenaFlow.FALHOU_CONFIRMADO && falhaConfirmada != null && falhas.isNotEmpty())
        val historico = falhas + falhaConfirmada
        val base = projeto.replace(Regex("-T\\d+$"), "")
        return CenaFlowAuto(indice, "$base-T${historico.size + 1}", falhas = historico)
    }
}

internal data class SessaoFlowAuto(
    val postagemId: Long,
    val versaoPacote: Long,
    val cenas: List<CenaFlowAuto>,
    val referenciaUri: String? = null,
    val referenciaSha256: String? = null,
    val cancelada: Boolean = false,
    val ultimoErro: String? = null,
) {
    val proximaCena: CenaFlowAuto? get() = if (cancelada) null else cenas.firstOrNull { it.fase != FaseCenaFlow.CONCLUIDA }
    val concluida: Boolean get() = !cancelada && cenas.isNotEmpty() && cenas.all { it.fase == FaseCenaFlow.CONCLUIDA }
    fun conferirVersao(versao: Long) { check(versao == versaoPacote) { "O pacote mudou; esta sessão não pode continuar." } }
    fun atualizar(cena: CenaFlowAuto): SessaoFlowAuto {
        check(!cancelada) { "A postagem foi removida da fila." }
        require(cena.indice in cenas.indices)
        val anterior = cenas[cena.indice]
        require(anterior.projeto == cena.projeto || (anterior.fase == FaseCenaFlow.FALHOU_CONFIRMADO &&
            cena == if (anterior.falhas.isEmpty()) anterior.repetirFalhaConfirmada() else anterior.novaTentativaAutorizada()))
        return copy(cenas = cenas.mapIndexed { i, atual -> if (i == cena.indice) cena else atual })
    }
    fun paraRetomada(): SessaoFlowAuto {
        check(!cancelada) { "A sessão foi cancelada." }
        val cena = proximaCena ?: return copy(ultimoErro = null)
        val retomada = if (cena.fase == FaseCenaFlow.FALHOU_CONFIRMADO) {
            if (cena.falhas.isEmpty()) cena.repetirFalhaConfirmada() else cena.novaTentativaAutorizada()
        } else cena.copy(ultimoErro = null)
        return atualizar(retomada).copy(ultimoErro = null)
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
