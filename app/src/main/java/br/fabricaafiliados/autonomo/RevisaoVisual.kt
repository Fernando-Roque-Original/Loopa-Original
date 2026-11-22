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

    internal suspend fun encaminhar(c: Context, db: FabricaDb, pacote: PacoteFlow, parecer: ParecerVideoProduto): PacoteFlow = db.withTransaction {
        val acao = decidir(parecer, pacote.correcoesVisuais)
        require(acao in setOf(AcaoRevisaoVisual.REPETIR, AcaoRevisaoVisual.LOCAL))
        val dao = db.dao()
        val item = requireNotNull(dao.postagem(pacote.id))
        check(item.estado == Estado.MONTANDO_FLOW.name) { "A postagem saiu da análise visual." }
        check(FlowRepositorio.carregar(c, pacote.id)?.versao == pacote.versao) { "Pacote substituído durante a análise." }
        val sessao = FlowAutoStore.obter(c, pacote.id)
        check(sessao == null || (sessao.versaoPacote == pacote.versao && sessao.concluida)) {
            "Existe envio sem conclusão confirmada. Confira o resultado antes de repetir."
        }
        val destino = if (acao == AcaoRevisaoVisual.REPETIR) pacote.motor else "local"
        FlowRepositorio.arquivarTentativa(c, pacote)
        val novo = FlowRepositorio.preparar(c, pacote.id, dao.produto(item.produtoId)?.titulo.orEmpty(),
            ConteudoUgc(item.roteiro.orEmpty(), item.legenda.orEmpty(), pacote.visual, pacote.direcaoVoz),
            destino, pacote.ordem, pacote.indisponiveis, pacote.contasGeminiTentadas,
            pacote.correcoesVisuais + parecer.motivo)
        FlowAutoStore.iniciar(c, novo)
        val motivo = if (destino == "local") "Segunda tentativa reprovada. Montagem local: ${parecer.motivo}"
            else "Primeira tentativa reprovada. Prompt corrigido; preparando segunda tentativa: ${parecer.motivo}"
        check(dao.mudarEstado(item.id, Estado.MONTANDO_FLOW.name, Estado.AGUARDANDO_FLOW.name,
            motivo, System.currentTimeMillis()) == 1)
        FabricaLog.w("AnaliseVideo", "Postagem ${item.id}: $motivo")
        novo
    }
}
