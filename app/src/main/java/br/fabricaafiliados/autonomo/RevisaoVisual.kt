package br.fabricaafiliados.autonomo

import android.content.Context
import androidx.room.withTransaction

internal enum class AcaoRevisaoVisual { APROVAR, REPETIR, LOCAL, PARAR, AGUARDAR_ANALISE }

/** Duas gerações no total: a segunda recebe os defeitos concretos da primeira. */
internal object RevisaoVisual {
    fun decidir(parecer: ParecerVideoProduto, correcoes: List<String>, metodoEspecifico: Boolean = false): AcaoRevisaoVisual = when {
        !parecer.disponivel -> AcaoRevisaoVisual.AGUARDAR_ANALISE
        parecer.aprovado -> AcaoRevisaoVisual.APROVAR
        correcoes.isEmpty() -> AcaoRevisaoVisual.REPETIR
        metodoEspecifico -> AcaoRevisaoVisual.PARAR
        else -> AcaoRevisaoVisual.LOCAL
    }

    /**
     * Escolhe o próximo motor de fallback seguindo a ordem configurada pelo usuário
     * (por exemplo: Gemini → Flow → Montagem local), ignorando motores já reprovados ou indisponíveis.
     */
    internal fun proximoMotorFallback(
        ordem: List<String>,
        motorAtual: String,
        motoresReprovados: List<String>,
        disponivel: (String) -> Boolean,
    ): String {
        val excluidos = motoresReprovados.toSet() + motorAtual
        val aposAtual = ordem.dropWhile { it != motorAtual }.drop(1)
        val candidatos = (aposAtual + ordem).distinct().filter { it !in excluidos }
        return candidatos.firstOrNull(disponivel) ?: "local"
    }

    internal suspend fun encaminhar(c: Context, db: FabricaDb, pacote: PacoteFlow, parecer: ParecerVideoProduto): PacoteFlow = db.withTransaction {
        val acao = decidir(parecer, pacote.correcoesVisuais, pacote.motor == OrdemGeracao.MOTOR_STORYBOARD)
        require(acao in setOf(AcaoRevisaoVisual.REPETIR, AcaoRevisaoVisual.LOCAL))
        val dao = db.dao()
        val item = requireNotNull(dao.postagem(pacote.id))
        check(item.estado == Estado.MONTANDO_FLOW.name) { "A postagem saiu da análise visual." }
        check(FlowRepositorio.carregar(c, pacote.id)?.versao == pacote.versao) { "Pacote substituído durante a análise." }
        val sessao = FlowAutoStore.obter(c, pacote.id)
        check(sessao == null || (sessao.versaoPacote == pacote.versao && sessao.concluida)) {
            "Existe envio sem conclusão confirmada. Confira o resultado antes de repetir."
        }
        val destino = if (acao == AcaoRevisaoVisual.REPETIR) {
            pacote.motor
        } else {
            val ordemEfetiva = pacote.ordem.ifEmpty { FlowRepositorio.ordem(c) }
            proximoMotorFallback(ordemEfetiva, pacote.motor, pacote.motoresReprovados) { motor ->
                !(pacote.motor == "gemini" && motor == OrdemGeracao.MOTOR_LOCAL_GEMINI) &&
                    OrdemGeracao.motivoIndisponivel(c, motor) == null
            }
        }
        val trocouMotor = destino != pacote.motor
        val novosReprovados = if (trocouMotor) (pacote.motoresReprovados + pacote.motor).distinct() else pacote.motoresReprovados
        FlowRepositorio.arquivarTentativa(c, pacote)
        val qtdCenasFlow = ReferenciasGemini.selecionar(FotosBase.Conjunto.de(item.fotosBase)).size.coerceIn(2, 3)
        val novo = FlowRepositorio.preparar(
            c = c,
            id = pacote.id,
            produto = dao.produto(item.produtoId)?.titulo.orEmpty(),
            conteudo = ConteudoUgc(item.roteiro.orEmpty(), item.legenda.orEmpty(), pacote.visual, pacote.direcaoVoz),
            motor = destino,
            ordem = pacote.ordem,
            indisponiveis = pacote.indisponiveis,
            contasGeminiTentadas = pacote.contasGeminiTentadas,
            correcoesVisuais = pacote.correcoesVisuais + parecer.motivo,
            motoresReprovados = novosReprovados,
            aplicarCorrecoesNoPrompt = !trocouMotor,
            quantidadeCenasFlow = qtdCenasFlow,
            planoStoryboard = pacote.storyboard,
            nivelCriatividade = pacote.nivelCriatividade, roupaComModelo = pacote.roupaComModelo,
        )
        FlowAutoStore.iniciar(c, novo)
        val nomeDestino = OrdemGeracao.nome(destino)
        val motivo = when {
            !trocouMotor -> "Primeira tentativa reprovada (vídeo guardado para conferência). Preparando segunda tentativa: ${parecer.motivo}"
            destino == "local" -> "Reprovado pela IA (vídeo guardado para conferência). Seguindo para Montagem local: ${parecer.motivo}"
            else -> "Reprovado pela IA (vídeo guardado para conferência). Seguindo para $nomeDestino: ${parecer.motivo}"
        }
        check(dao.mudarEstado(item.id, Estado.MONTANDO_FLOW.name, Estado.AGUARDANDO_FLOW.name,
            motivo, System.currentTimeMillis()) == 1)
        FabricaLog.w("AnaliseVideo", "Postagem ${item.id}: $motivo")
        novo
    }
}
