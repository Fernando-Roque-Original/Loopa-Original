package br.fabricaafiliados.autonomo

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow

@Entity(indices = [Index("origem", unique = true), Index(value = ["lojaId", "itemId"], unique = true)])
data class Produto(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val origem: String,
    val urlCanonica: String? = null,
    val lojaId: String? = null,
    val itemId: String? = null,
    val titulo: String? = null,
    val imagens: String = "[]",
    val recebidoEm: Long = System.currentTimeMillis(),
    val descricao: String? = null,
    val precoMin: Double? = null,
    val precoMax: Double? = null,
    val descontoPct: Int? = null,
    val comissaoPct: Double? = null,
    val comissaoLojaPct: Double? = null,
    val comissaoShopeePct: Double? = null,
    val comissaoValor: Double? = null,
    val vendas: Int? = null,
    val nota: Double? = null,
    val nomeLoja: String? = null,
    val tipoLoja: String? = null,
    val categoriasJson: String? = null,
    val ofertaExpiraEm: Long? = null,
    val linkAfiliado: String? = null,
    val dadosApiAtualizadosEm: Long? = null,
)

enum class Estado {
    AGUARDANDO_INICIO, PENDENTE, PREPARANDO, PRONTO, AGENDADO, EXECUTANDO, AGUARDA_DESBLOQUEIO,
    CONFERIR_PUBLICACAO, PUBLICADO, ERRO, CANCELADO,

    /** Conferido e aprovado pelo operador: e o unico estado que entra na grade de horarios. */
    APROVADO,

    /** Reprovado na conferencia. Nao volta para a grade sem uma acao explicita. */
    DESCARTADO,
    AGUARDANDO_FLOW, MONTANDO_FLOW, IMPORTANDO_VIDEO,
}

@Entity(
    foreignKeys = [ForeignKey(entity = Produto::class, parentColumns = ["id"], childColumns = ["produtoId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("produtoId"), Index("horario", unique = true), Index(value = ["estado", "horario"])],
)
data class PostagemAgendada(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val produtoId: Long,
    val estado: String = Estado.PENDENTE.name,
    val horario: Long? = null,
    val tentativa: Int = 0,
    val videoUri: String? = null,
    val videoSha256: String? = null,
    val roteiro: String? = null,
    val legenda: String? = null,
    val publicadaEm: Long? = null,
    val detalhe: String? = null,
    val atualizadoEm: Long = System.currentTimeMillis(),

    /** Fotografias aprovadas na triagem, em filesDir. Formato JSON: {"aprovadas":[...],"usadas":[...]}. */
    val fotosBase: String? = null,

    /** Instante em que o operador aprovou o video na conferencia. */
    val aprovadaEm: Long? = null,

    /**
     * Confirmação da publicação. Nulo enquanto nao houver decisao.
     * Quando `confirmacaoManual` e falso, a execucao da macro grava PUBLICADO direto.
     */
    val confirmacaoManual: Boolean = false,
    val publicacaoObservada: Boolean? = null,
    /** Nulo usa a ordem geral; uma escolha explícita não troca automaticamente de motor. */
    val metodoGeracao: String? = null,
    @androidx.room.ColumnInfo(defaultValue = "0") val modoNoturno: Boolean = false,
    val farmacaoSessao: Long? = null,
    val farmacaoTipo: String? = null,
    @androidx.room.ColumnInfo(defaultValue = "0") val farmacaoPausada: Boolean = false,
    @androidx.room.ColumnInfo(defaultValue = "0") val farmacaoManual: Boolean = false,
    /** Retomada autorizada em lote; preserva o pacote até chegar sua vez no executor. */
    @androidx.room.ColumnInfo(defaultValue = "0") val retomarPacote: Boolean = false,
    val lotePublicacaoId: Long? = null,
    val validacaoLocal: String? = null,
    val origemPostagemId: Long? = null,
    val candidatoOrigemId: String? = null,
    val rotuloVersao: String? = null,
    @androidx.room.ColumnInfo(defaultValue = "0") val somenteLote: Boolean = false,
    @androidx.room.ColumnInfo(defaultValue = "0") val aprovacaoLocalAutomatica: Boolean = false,
    /** Posição escolhida pelo operador para produzir; nulo segue a ordem de chegada. */
    val ordemFila: Long? = null,
)

@Entity(primaryKeys = ["conversionId", "itemId"])
data class ConversaoShopee(
    val conversionId: String,
    val itemId: String,
    val orderId: String,
    val itemName: String,
    val itemCommission: Double,
    val totalCommission: Double,
    val conversionStatus: String,
    val purchaseTime: Long,
    val sincronizadoEm: Long,
    val utmContent: String? = null,
    val buyerType: String? = null,
    val qty: Int? = null,
    val itemPrice: Double? = null,
)

@Entity
data class CicloNoturno(
    @PrimaryKey val slot: Long,
    val resultado: String = "BUSCANDO",
    val postagemId: Long? = null,
    val evidencia: String? = null,
    val detalhe: String? = null,
    val atualizadoEm: Long = System.currentTimeMillis(),
)

@Entity(indices = [Index(value = ["nome", "pacote"], unique = true)])
data class Macro(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val nome: String,
    val pacote: String,
    val atualizadoEm: Long = System.currentTimeMillis(),
)

enum class TipoPasso { CLICK_COORD, CLICK_NODE_TEXT, CLICK_NODE_ID, CLICK_BOX, TYPE_TEXT, SWIPE, DELAY }

@Entity(
    primaryKeys = ["macroId", "ordem"],
    foreignKeys = [ForeignKey(entity = Macro::class, parentColumns = ["id"], childColumns = ["macroId"], onDelete = ForeignKey.CASCADE)],
)
data class PassoMacro(
    val macroId: Long = 0,
    val ordem: Int = 0,
    val tipo: String,
    val seletor: String = "",
    val texto: String = "",
    val x: Float = 0f,
    val y: Float = 0f,
    val x2: Float = 0f,
    val y2: Float = 0f,
    val duracaoMs: Long = 350,
    val esperaMs: Long = 0,
)

enum class Provedor { GEMINI, OPENAI_COMPATIVEL }

@Entity
data class ConfiguracaoApp(
    @PrimaryKey val id: Int = 1,
    val provedor: String = Provedor.GEMINI.name,
    val modelo: String = "",
    val endpoint: String = "",
    val credencialAlias: String = "",
    val chaveValidadaEm: Long? = null,
    val consentimentoEm: Long? = null,
    val setupCompleto: Boolean = false,
    val agendaLigada: Boolean = false,
    val fuso: String = "America/Bahia",
)

@Dao
interface FabricaDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun salvarConversoes(itens: List<ConversaoShopee>)
    @Query("SELECT * FROM ConversaoShopee WHERE purchaseTime >= :inicio AND purchaseTime < :fim")
    suspend fun conversoes(inicio: Long, fim: Long): List<ConversaoShopee>
    @Query("SELECT * FROM Produto") suspend fun todosProdutos(): List<Produto>
    @Query("SELECT itemId FROM Produto WHERE itemId IS NOT NULL") suspend fun itensShopeeConhecidos(): List<String>
    @Query("""UPDATE PostagemAgendada SET estado='PRONTO', horario=NULL, aprovadaEm=NULL,
        detalhe=:motivo, atualizadoEm=:agora WHERE id=:id AND estado=:anterior
        AND estado IN ('PRONTO','APROVADO','AGENDADO','AGUARDA_DESBLOQUEIO','CONFERIR_PUBLICACAO')""")
    suspend fun devolverPorOferta(id: Long, anterior: String, motivo: String, agora: Long): Int
    @Query("UPDATE PostagemAgendada SET detalhe=:motivo, atualizadoEm=:agora WHERE id=:id AND estado=:anterior")
    suspend fun detalhar(id: Long, anterior: String, motivo: String, agora: Long): Int
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun reservarCiclo(ciclo: CicloNoturno): Long
    @Query("UPDATE CicloNoturno SET resultado=:resultado, postagemId=:postagemId, evidencia=:evidencia, detalhe=:detalhe, atualizadoEm=:agora WHERE slot=:slot AND resultado='BUSCANDO'")
    suspend fun concluirCiclo(slot: Long, resultado: String, postagemId: Long?, evidencia: String?, detalhe: String?, agora: Long): Int
    @Query("SELECT * FROM CicloNoturno ORDER BY slot DESC LIMIT 1") suspend fun ultimoCicloNoturno(): CicloNoturno?
    @Query("SELECT * FROM CicloNoturno WHERE slot=:slot") suspend fun cicloNoturno(slot: Long): CicloNoturno?
    @Query("UPDATE CicloNoturno SET resultado='INTERROMPIDO', detalhe='O serviço reiniciou durante a busca; horário não será repetido.', atualizadoEm=:agora WHERE resultado='BUSCANDO'")
    suspend fun recuperarBuscasNoturnas(agora: Long): Int
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun inserirProduto(produto: Produto): Long
    @Query("SELECT * FROM Produto WHERE origem = :origem") suspend fun produtoPelaOrigem(origem: String): Produto?
    @Query("SELECT * FROM Produto WHERE urlCanonica = :url LIMIT 1") suspend fun produtoPelaCanonica(url: String): Produto?
    /**
     * Busca pelo par loja/item, que e a identidade real do anuncio na Shopee.
     *
     * O indice unico `(lojaId, itemId)` ja existia na entidade, mas nenhuma
     * consulta o usava: dois links diferentes do MESMO anuncio (universal link,
     * encurtador, `?smtt=` de afiliado) geram `origem` distintas (ou uma origem
     * passa por `product/`) e criavam dois produtos para o mesmo anuncio — dois
     * videos, duas publicacoes e possivel duplicidade na Shopee.
     */
    @Query("SELECT * FROM Produto WHERE lojaId = :lojaId AND itemId = :itemId LIMIT 1")
    suspend fun produtoPeloPar(lojaId: String, itemId: String): Produto?
    @Query("SELECT * FROM Produto WHERE id = :id") suspend fun produto(id: Long): Produto?
    @Update suspend fun atualizarProduto(produto: Produto)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun inserirPostagem(postagem: PostagemAgendada): Long
    @Query("SELECT * FROM PostagemAgendada WHERE id = :id") suspend fun postagem(id: Long): PostagemAgendada?
    @Update suspend fun atualizarPostagem(item: PostagemAgendada)
    @Query("SELECT * FROM PostagemAgendada WHERE origemPostagemId=:origem AND candidatoOrigemId=:candidato AND estado='PRONTO' AND lotePublicacaoId IS NULL ORDER BY id LIMIT 1")
    suspend fun versaoParaConferir(origem: Long, candidato: String): PostagemAgendada?
    @Query("SELECT * FROM PostagemAgendada WHERE origemPostagemId=:origem AND candidatoOrigemId=:candidato ORDER BY id LIMIT 1")
    suspend fun postDoCandidato(origem: Long, candidato: String): PostagemAgendada?
    @Query("SELECT MAX(publicadaEm) FROM PostagemAgendada WHERE videoSha256=:sha AND estado='PUBLICADO'")
    suspend fun ultimaPublicacaoVideo(sha: String): Long?
    @Query("SELECT COUNT(*) FROM PostagemAgendada WHERE videoUri=:uri AND id<>:id AND estado NOT IN ('CANCELADO','DESCARTADO','PUBLICADO')")
    suspend fun outrasReferenciasVideo(uri: String, id: Long): Int
    @Query("SELECT * FROM PostagemAgendada WHERE produtoId = :id AND origemPostagemId IS NULL ORDER BY id LIMIT 1") suspend fun postagemDoProduto(id: Long): PostagemAgendada?
    @Query("SELECT * FROM PostagemAgendada WHERE estado <> 'CANCELADO' ORDER BY id DESC") fun fila(): Flow<List<PostagemAgendada>>
    @Query("SELECT * FROM PostagemAgendada") suspend fun todasPostagens(): List<PostagemAgendada>
    @Query("""
        UPDATE PostagemAgendada SET videoUri = NULL, fotosBase = NULL, atualizadoEm = :agora
        WHERE id = :id AND estado IN ('PUBLICADO','DESCARTADO','CANCELADO')
    """)
    suspend fun limparMidiaFinalizada(id: Long, agora: Long): Int
    @Query("SELECT * FROM PostagemAgendada WHERE estado='AGUARDANDO_FLOW' ORDER BY id")
    suspend fun geracoesFlowPendentes(): List<PostagemAgendada>
    @Query("SELECT COUNT(*) FROM PostagemAgendada WHERE estado='CONFERIR_PUBLICACAO' AND detalhe LIKE 'Preparado sem clicar em Publicar.%'")
    suspend fun preparacoesManuaisPendentes(): Int
    @Query("""
        UPDATE PostagemAgendada SET estado='CANCELADO', horario=NULL, aprovadaEm=NULL,
        detalhe='Removido da fila pelo operador.', atualizadoEm=:agora
        WHERE id=:id AND estado NOT IN ('EXECUTANDO','CANCELADO')
    """)
    suspend fun removerDaFila(id: Long, agora: Long): Int

    @Query("""
        UPDATE PostagemAgendada SET estado=:estadoInicial, horario=NULL, videoUri=NULL, videoSha256=NULL,
        roteiro=NULL, legenda=NULL, fotosBase=NULL, aprovadaEm=NULL, publicacaoObservada=NULL,
        publicadaEm=NULL, detalhe=NULL, metodoGeracao=NULL, retomarPacote=0, lotePublicacaoId=NULL, validacaoLocal=NULL, aprovacaoLocalAutomatica=0, farmacaoPausada=0, farmacaoManual=1, ordemFila=NULL, atualizadoEm=:agora
        WHERE id=:id AND estado IN ('CANCELADO','DESCARTADO','PUBLICADO','ERRO')
    """)
    suspend fun receberNovamente(id: Long, agora: Long, estadoInicial: String = Estado.PENDENTE.name): Int
    @Query("SELECT * FROM PostagemAgendada WHERE estado IN ('PENDENTE','PREPARANDO') ORDER BY id")
    suspend fun paraPreparar(): List<PostagemAgendada>
    @Query("SELECT * FROM PostagemAgendada WHERE estado='AGUARDANDO_INICIO' ORDER BY id")
    suspend fun aguardandoInicio(): List<PostagemAgendada>
    @Query("SELECT COUNT(*) FROM PostagemAgendada WHERE farmacaoPausada=0 AND estado IN ('PREPARANDO','AGUARDANDO_FLOW','MONTANDO_FLOW')")
    suspend fun producoesAtivas(): Int
    @Query("SELECT * FROM PostagemAgendada WHERE farmacaoPausada=0 AND estado IN ('PREPARANDO','AGUARDANDO_FLOW','MONTANDO_FLOW') ORDER BY id LIMIT 1")
    suspend fun producaoAtual(): PostagemAgendada?
    @Query("""
        SELECT * FROM PostagemAgendada
        WHERE farmacaoPausada=0 AND estado='PENDENTE'
        ORDER BY CASE WHEN ordemFila IS NULL THEN 1 ELSE 0 END, ordemFila ASC, id ASC
        LIMIT 1
    """)
    suspend fun proximaProducao(): PostagemAgendada?
    @Query("""
        SELECT p.* FROM PostagemAgendada p
        LEFT JOIN Produto pr ON pr.id = p.produtoId
        WHERE p.estado = 'PENDENTE' AND p.farmacaoPausada=0
        ORDER BY CASE WHEN p.ordemFila IS NULL THEN 1 ELSE 0 END, p.ordemFila ASC, COALESCE(pr.comissaoValor, -1.0) DESC, p.id ASC
        LIMIT 1
    """)
    suspend fun proximaProducaoPorComissao(): PostagemAgendada?
    @Query("UPDATE PostagemAgendada SET estado='PENDENTE', farmacaoManual=1, farmacaoPausada=0, detalhe='Na fila para começar.', atualizadoEm=:agora WHERE id=:id AND estado='AGUARDANDO_INICIO'")
    suspend fun autorizarInicio(id: Long, agora: Long): Int
    @Query("UPDATE PostagemAgendada SET ordemFila=:ordem WHERE id=:id")
    suspend fun definirOrdemFila(id: Long, ordem: Long?): Int
    @Query("UPDATE PostagemAgendada SET farmacaoManual=1, farmacaoPausada=0, atualizadoEm=:agora WHERE id=:id AND farmacaoSessao IS NOT NULL AND farmacaoManual=0 AND farmacaoPausada=0 AND estado IN ('PENDENTE','PREPARANDO','AGUARDANDO_FLOW','MONTANDO_FLOW','IMPORTANDO_VIDEO')")
    suspend fun autorizarProducaoManual(id: Long, agora: Long = System.currentTimeMillis()): Int
    @Query("UPDATE PostagemAgendada SET estado='PENDENTE', farmacaoManual=1, farmacaoPausada=0, detalhe='Na fila para começar.', atualizadoEm=:agora WHERE estado='AGUARDANDO_INICIO'")
    suspend fun autorizarTodos(agora: Long): Int
    /** Autoriza somente a fila desta loja; nulo representa produtos sem loja identificada. */
    @Query("""UPDATE PostagemAgendada SET estado='PENDENTE', farmacaoManual=1, farmacaoPausada=0, detalhe='Na fila para começar.', atualizadoEm=:agora
        WHERE estado='AGUARDANDO_INICIO' AND produtoId IN (
            SELECT id FROM Produto WHERE NULLIF(TRIM(lojaId), '') IS :lojaId
        )""")
    suspend fun autorizarLoja(lojaId: String?, agora: Long): Int
    /** A retomada fica na fila, sem reservar vários geradores simultaneamente. */
    @Query("""UPDATE PostagemAgendada SET estado='PENDENTE', farmacaoManual=1,
        farmacaoPausada=0, retomarPacote=1, detalhe='Retomada autorizada. Aguardando sua vez na fila.', atualizadoEm=:agora
        WHERE id=:id AND (videoUri IS NULL OR videoUri='') AND (
            estado='ERRO' OR (farmacaoPausada=1 AND estado IN ('PENDENTE','PREPARANDO','AGUARDANDO_FLOW','MONTANDO_FLOW','IMPORTANDO_VIDEO')))
    """)
    suspend fun enfileirarRetomada(id: Long, agora: Long): Int
    @Query("""UPDATE PostagemAgendada SET retomarPacote=0, estado=:destino,
        detalhe='Retomando produção autorizada.', atualizadoEm=:agora
        WHERE id=:id AND estado='PREPARANDO' AND farmacaoPausada=0 AND retomarPacote=1""")
    suspend fun consumirRetomada(id: Long, destino: String, agora: Long): Int
    /** Corrige flags antigas sem perder a etapa remota nem autorizar geração. */
    @Query("""UPDATE PostagemAgendada SET farmacaoPausada=1,
        detalhe='Farmação encerrada ou pausada. Selecione a fila e toque em Começar selecionadas.', atualizadoEm=:agora
        WHERE farmacaoSessao IS NOT NULL AND farmacaoManual=0 AND farmacaoPausada=0
        AND (:sessaoAtiva IS NULL OR farmacaoSessao<>:sessaoAtiva)
        AND estado IN ('PENDENTE','PREPARANDO','AGUARDANDO_FLOW','MONTANDO_FLOW','IMPORTANDO_VIDEO')""")
    suspend fun pausarFarmacaoOrfa(sessaoAtiva: Long?, agora: Long): Int
    @Query("SELECT * FROM PostagemAgendada WHERE farmacaoSessao=:sessao ORDER BY id")
    suspend fun itensFarmacao(sessao: Long): List<PostagemAgendada>
    @Query("""SELECT Produto.* FROM Produto INNER JOIN PostagemAgendada ON Produto.id=PostagemAgendada.produtoId
        WHERE PostagemAgendada.farmacaoSessao=:sessao ORDER BY PostagemAgendada.id""")
    suspend fun produtosFarmacao(sessao: Long): List<Produto>
    /** Itens que a Farmação ainda não começou a produzir vão para espera prontos para preparo manual. */
    @Query("""UPDATE PostagemAgendada SET estado='AGUARDANDO_INICIO', farmacaoManual=1, farmacaoPausada=0,
        detalhe='Separado pela Farmação · pronto para preparar.', atualizadoEm=:agora
        WHERE farmacaoSessao=:sessao AND farmacaoManual=0 AND estado='PENDENTE'""")
    suspend fun liberarPendentesFarmacaoParaEspera(sessao: Long, agora: Long): Int
    @Query("""UPDATE PostagemAgendada SET farmacaoPausada=1, atualizadoEm=:agora
        WHERE farmacaoSessao=:sessao AND farmacaoManual=0 AND estado IN ('PENDENTE','PREPARANDO','AGUARDANDO_FLOW','MONTANDO_FLOW','IMPORTANDO_VIDEO')""")
    suspend fun pausarFarmacao(sessao: Long, agora: Long): Int
    @Query("UPDATE PostagemAgendada SET farmacaoPausada=0, atualizadoEm=:agora WHERE farmacaoSessao=:sessao AND farmacaoManual=0 AND farmacaoPausada=1")
    suspend fun retomarFarmacao(sessao: Long, agora: Long): Int
    @Query("UPDATE PostagemAgendada SET farmacaoPausada=0, farmacaoManual=1, atualizadoEm=:agora WHERE id=:id AND farmacaoPausada=1")
    suspend fun liberarItemFarmacao(id: Long, agora: Long): Int
    /** Aguardando conferencia do operador. Nada aqui entra na grade. */
    @Query("""SELECT * FROM PostagemAgendada WHERE estado='PRONTO'
        AND NOT EXISTS(SELECT 1 FROM PostagemAgendada d WHERE d.origemPostagemId=PostagemAgendada.id
            AND d.candidatoOrigemId IS NOT NULL AND d.videoSha256=PostagemAgendada.videoSha256 AND d.estado NOT IN ('CANCELADO','DESCARTADO'))
        ORDER BY atualizadoEm""")
    fun paraConferir(): Flow<List<PostagemAgendada>>

    /** Somente o que o operador aprovou pode receber horario. */
    @Query("SELECT * FROM PostagemAgendada WHERE estado = 'APROVADO' AND lotePublicacaoId IS NULL AND somenteLote=0 ORDER BY id")
    suspend fun aprovados(): List<PostagemAgendada>
    @Query("SELECT * FROM PostagemAgendada WHERE estado = 'AGENDADO' AND lotePublicacaoId IS NULL AND somenteLote=0 ORDER BY horario LIMIT 1")
    suspend fun proximo(): PostagemAgendada?

    /** Tela Agenda: o que já tem horário, o que está postando agora e o que aguarda horário. */
    @Query("""SELECT * FROM PostagemAgendada
        WHERE (somenteLote=0 AND estado IN ('AGENDADO','EXECUTANDO','AGUARDA_DESBLOQUEIO','APROVADO'))
           OR (estado = 'PUBLICADO' AND horario >= :desde)
        ORDER BY horario IS NULL, horario, id""")
    suspend fun agenda(desde: Long): List<PostagemAgendada>

    /** Botão Cancelar: tudo que está em produção ou na fila volta a esperar o operador. */
    @Query("SELECT id FROM PostagemAgendada WHERE farmacaoPausada=0 AND estado IN ('PENDENTE','PREPARANDO','AGUARDANDO_FLOW','MONTANDO_FLOW')")
    suspend fun idsNaFilaDeProducao(): List<Long>
    @Query("""UPDATE PostagemAgendada SET estado = 'AGUARDANDO_INICIO',
        detalhe = 'Fila cancelada. Toque em Começar para produzir.', atualizadoEm = :agora
        WHERE farmacaoPausada=0 AND estado IN ('PENDENTE','PREPARANDO','AGUARDANDO_FLOW','MONTANDO_FLOW')""")
    suspend fun cancelarFilaDeProducao(agora: Long): Int

    /** Tela Agenda: o operador muda o horário de um vídeo já agendado. */
    @Query("UPDATE PostagemAgendada SET horario = :horario, atualizadoEm = :agora WHERE id = :id AND estado = 'AGENDADO'")
    suspend fun moverHorario(id: Long, horario: Long, agora: Long): Int

    /**
     * Itens que ficaram esperando o desbloqueio, do mais antigo para o mais novo.
     *
     * `AGUARDA_DESBLOQUEIO` nao estava em nenhuma consulta de retomada: o alarme
     * movia o item para esse estado quando a tela estava bloqueada e
     * [proximo] so enxerga `AGENDADO`, entao o horario passava e a postagem
     * ficava presa para sempre, sem aviso.
     */
    @Query("SELECT * FROM PostagemAgendada WHERE estado = 'AGUARDA_DESBLOQUEIO' ORDER BY horario")
    suspend fun aguardandoDesbloqueio(): List<PostagemAgendada>

    /** Devolve o item bloqueado para a grade para o alarme avalia-lo de novo. */
    @Query("""
        UPDATE PostagemAgendada SET estado = CASE WHEN horario IS NULL THEN 'PRONTO' ELSE 'AGENDADO' END,
        aprovadaEm = CASE WHEN horario IS NULL THEN NULL ELSE aprovadaEm END,
        detalhe = :detalhe, atualizadoEm = :agora
        WHERE id = :id AND estado = 'AGUARDA_DESBLOQUEIO'
    """)
    suspend fun retomarAguardaDesbloqueio(id: Long, detalhe: String?, agora: Long): Int
    @Query("SELECT horario FROM PostagemAgendada WHERE horario >= :inicio AND horario < :fim")
    suspend fun horariosOcupados(inicio: Long, fim: Long): List<Long>

    /**
     * Contagem por dia para o resumo permanente.
     *
     * "Planejado" e o que tem horario reservado e ainda nao foi publicado nem
     * descartado. Estados terminais ficam de fora para o numero nao inflar.
     */
    @Query("""
        SELECT COUNT(*) FROM PostagemAgendada
        WHERE horario >= :inicio AND horario < :fim
          AND estado NOT IN ('PUBLICADO','DESCARTADO','CANCELADO','ERRO')
    """)
    suspend fun planejadosNoIntervalo(inicio: Long, fim: Long): Int

    @Query("""
        SELECT COUNT(*) FROM PostagemAgendada
        WHERE horario >= :inicio AND horario < :fim
          AND estado NOT IN ('PUBLICADO','DESCARTADO','CANCELADO','ERRO')
          AND horario >= :agora
    """)
    suspend fun pendentesNoIntervalo(inicio: Long, fim: Long, agora: Long): Int

    @Query("SELECT COUNT(*) FROM PostagemAgendada WHERE estado = 'PRONTO'")
    suspend fun contarParaConferir(): Int

    /**
     * Publicacoes efetivamente concluidas dentro da janela do dia.
     *
     * A grade tem 15 horarios, mas `Publicar Imediatamente` executa fora dela e
     * nao consumia horario nenhum: o operador podia publicar 15 pela grade mais
     * um numero ilimitado de imediatas no mesmo dia.
     */
    @Query("""
        SELECT COUNT(*) FROM PostagemAgendada
        WHERE estado = 'PUBLICADO' AND publicadaEm >= :inicio AND publicadaEm < :fim
    """)
    suspend fun publicadosNoIntervalo(inicio: Long, fim: Long): Int

    /** Aprovados que ainda nao conseguiram horario na grade. */
    @Query("SELECT COUNT(*) FROM PostagemAgendada WHERE estado = 'APROVADO' AND somenteLote=0 AND lotePublicacaoId IS NULL")
    suspend fun contarAprovadosSemHorario(): Int
    @Query("SELECT COUNT(*) FROM PostagemAgendada WHERE publicadaEm >= :inicio AND publicadaEm < :fim")
    suspend fun totalPublicado(inicio: Long, fim: Long): Int
    @Query("SELECT COUNT(*) FROM PostagemAgendada WHERE videoSha256 = :sha AND id <> :id AND origemPostagemId IS NULL AND estado NOT IN ('CANCELADO','DESCARTADO')")
    suspend fun duplicados(sha: String, id: Long): Int

    @Query("""
        UPDATE PostagemAgendada SET estado = :proximo, detalhe = :detalhe, atualizadoEm = :agora
        WHERE id = :id AND estado = :anterior
    """)
    suspend fun mudarEstado(id: Long, anterior: String, proximo: String, detalhe: String?, agora: Long): Int

    @Query("""
        UPDATE PostagemAgendada SET estado = 'PREPARANDO', tentativa = tentativa + 1, atualizadoEm = :agora
        WHERE id = :id AND farmacaoPausada=0 AND estado IN ('PENDENTE','PREPARANDO')
    """)
    suspend fun iniciarPreparacao(id: Long, agora: Long): Int

    @Query("""
        UPDATE PostagemAgendada SET estado = 'PRONTO', videoUri = :uri, videoSha256 = :sha, roteiro = :roteiro,
        legenda = :legenda, fotosBase = :fotosBase, validacaoLocal=:validacaoLocal, aprovacaoLocalAutomatica=0, detalhe = NULL, atualizadoEm = :agora
        WHERE id = :id AND farmacaoPausada=0 AND estado = 'PREPARANDO'
    """)
    suspend fun salvarVideo(id: Long, uri: String, sha: String, roteiro: String, legenda: String,
                            fotosBase: String?, agora: Long, validacaoLocal: String? = null): Int

    @Query("""
        UPDATE PostagemAgendada SET estado='AGUARDANDO_FLOW', roteiro=:roteiro, legenda=:legenda,
        fotosBase=:fotos, videoUri=NULL, videoSha256=NULL, validacaoLocal=NULL, aprovacaoLocalAutomatica=0, horario=NULL, aprovadaEm=NULL,
        detalhe='Aguardando celular desbloqueado para gerar as cenas automaticamente no Flow.', atualizadoEm=:agora
        WHERE id=:id AND farmacaoPausada=0 AND estado='PREPARANDO'
    """)
    suspend fun aguardarFlow(id: Long, roteiro: String, legenda: String, fotos: String, agora: Long): Int

    @Query("""
        UPDATE PostagemAgendada SET estado='PRONTO', videoUri=:uri, videoSha256=:sha,
        validacaoLocal=:validacaoLocal, aprovacaoLocalAutomatica=0, detalhe=:detalhe, aprovadaEm=NULL, horario=NULL, atualizadoEm=:agora
        WHERE id=:id AND farmacaoPausada=0 AND estado='MONTANDO_FLOW'
    """)
    suspend fun salvarMontagemFlow(id: Long, uri: String, sha: String, agora: Long, detalhe: String? = null, validacaoLocal: String? = null): Int

    @Query("""
        UPDATE PostagemAgendada SET estado='PRONTO', videoUri=:uri, videoSha256=:sha,
        detalhe=:detalhe, validacaoLocal=NULL, aprovacaoLocalAutomatica=0,
        aprovadaEm=NULL, horario=NULL, publicacaoObservada=NULL, atualizadoEm=:agora
        WHERE id=:id AND estado='IMPORTANDO_VIDEO'
    """)
    suspend fun salvarVideoImportado(id: Long, uri: String, sha: String, agora: Long,
        detalhe: String = "Vídeo importado e finalizado com foto do produto. Confira antes de aprovar."): Int

    @Query("""UPDATE PostagemAgendada SET estado='PRONTO', videoUri=:uri, videoSha256=:sha,
        roteiro=:roteiro, legenda=:legenda, detalhe=:detalhe, validacaoLocal=NULL, aprovacaoLocalAutomatica=0, aprovadaEm=NULL, horario=NULL,
        publicacaoObservada=NULL, atualizadoEm=:agora
        WHERE id=:id AND estado='IMPORTANDO_VIDEO' AND videoUri=:uriAnterior AND roteiro=:roteiroAnterior""")
    suspend fun salvarNarracaoCorrigida(id: Long, uriAnterior: String, roteiroAnterior: String,
        uri: String, sha: String, roteiro: String, legenda: String, detalhe: String, agora: Long): Int

    @Query("""
        UPDATE PostagemAgendada SET estado='PRONTO', horario=NULL, aprovadaEm=NULL,
        detalhe=:detalhe, atualizadoEm=:agora WHERE id=:id AND estado='IMPORTANDO_VIDEO'
    """)
    suspend fun falharRemontagemVoz(id: Long, detalhe: String, agora: Long): Int

    /** Troca o vídeo ativo da postagem por outro candidato gerado (Gemini, Flow, Local ou importado). */
    @Query("""
        UPDATE PostagemAgendada SET
            estado = CASE WHEN estado = 'ERRO' THEN 'PRONTO' ELSE estado END,
            videoUri = :uri, videoSha256 = :sha, validacaoLocal=NULL, detalhe = :detalhe, atualizadoEm = :agora
        WHERE id = :id AND estado IN ('PRONTO','APROVADO','AGENDADO','AGUARDA_DESBLOQUEIO','CONFERIR_PUBLICACAO','ERRO')
    """)
    suspend fun atualizarVideoEscolhido(id: Long, uri: String, sha: String, detalhe: String?, agora: Long): Int

    @Query("""
        UPDATE PostagemAgendada SET estado = 'AGENDADO', horario = :horario, atualizadoEm = :agora
        WHERE id = :id AND estado = 'APROVADO' AND lotePublicacaoId IS NULL AND somenteLote=0
    """)
    suspend fun agendar(id: Long, horario: Long, agora: Long): Int

    @Query("""UPDATE PostagemAgendada SET lotePublicacaoId=:lote, estado='APROVADO', horario=NULL,
        detalhe='Reservado para postagem em massa.', atualizadoEm=:agora
        WHERE id=:id AND lotePublicacaoId IS NULL AND estado IN ('APROVADO','AGENDADO')
        AND aprovadaEm IS NOT NULL AND videoUri IS NOT NULL AND videoUri<>''""")
    suspend fun reservarParaLote(id: Long, lote: Long, agora: Long): Int
    @Query("""UPDATE PostagemAgendada SET estado='EXECUTANDO', detalhe='Executando postagem em massa.', atualizadoEm=:agora
        WHERE id=:id AND lotePublicacaoId=:lote AND estado IN ('APROVADO','AGENDADO')
        AND aprovadaEm IS NOT NULL AND videoUri IS NOT NULL AND videoUri<>''""")
    suspend fun iniciarPublicacaoLote(id: Long, lote: Long, agora: Long): Int
    @Query("""UPDATE PostagemAgendada SET lotePublicacaoId=:lote, estado='APROVADO', horario=NULL,
        aprovadaEm=:agora, aprovacaoLocalAutomatica=1,
        detalhe='Local validado: postagem sem conferência autorizada no lote.', atualizadoEm=:agora
        WHERE id=:id AND lotePublicacaoId IS NULL AND estado='PRONTO' AND validacaoLocal=:prova
        AND videoUri IS NOT NULL AND videoUri<>''""")
    suspend fun reservarLocalParaLote(id: Long, lote: Long, agora: Long, prova: String): Int
    @Query("""UPDATE PostagemAgendada SET lotePublicacaoId=NULL,
        estado=CASE WHEN aprovacaoLocalAutomatica=1 AND estado='APROVADO' THEN 'PRONTO' ELSE estado END,
        aprovadaEm=CASE WHEN aprovacaoLocalAutomatica=1 AND estado='APROVADO' THEN NULL ELSE aprovadaEm END,
        aprovacaoLocalAutomatica=CASE WHEN estado='APROVADO' THEN 0 ELSE aprovacaoLocalAutomatica END,
        atualizadoEm=:agora WHERE lotePublicacaoId=:lote AND estado<>'EXECUTANDO'""")
    suspend fun liberarLote(lote: Long, agora: Long): Int
    @Query("""SELECT * FROM PostagemAgendada WHERE lotePublicacaoId IS NULL AND videoUri IS NOT NULL AND videoUri<>''
        AND NOT EXISTS(SELECT 1 FROM PostagemAgendada d WHERE d.origemPostagemId=PostagemAgendada.id
            AND d.candidatoOrigemId IS NOT NULL AND d.videoSha256=PostagemAgendada.videoSha256 AND d.estado NOT IN ('CANCELADO','DESCARTADO'))
        AND ((estado IN ('APROVADO','AGENDADO') AND aprovadaEm IS NOT NULL)
            OR (:permitirLocais=1 AND estado='PRONTO' AND validacaoLocal IS NOT NULL))
        ORDER BY horario IS NULL, horario, id""")
    suspend fun candidatosLote(permitirLocais: Boolean = false): List<PostagemAgendada>

    /** Conferencia: PRONTO -> APROVADO. */
    @Query("""
        UPDATE PostagemAgendada SET estado = 'APROVADO', aprovadaEm = :agora, publicacaoObservada = NULL, aprovacaoLocalAutomatica=0,
        detalhe = NULL, atualizadoEm = :agora WHERE id = :id AND estado = 'PRONTO'
    """)
    suspend fun aprovar(id: Long, agora: Long): Int

    /** A confirmação humana de publicar agora aprova e reserva sem passar pela grade. */
    @Query("""
        UPDATE PostagemAgendada SET estado='EXECUTANDO', aprovadaEm=:agora, horario=NULL,
        publicacaoObservada=NULL, detalhe='Executando a macro de publicação.', atualizadoEm=:agora
        WHERE id=:id AND estado IN ('PRONTO','AGENDADO') AND videoUri IS NOT NULL AND videoUri<>''
    """)
    suspend fun aprovarEIniciarPublicacao(id: Long, agora: Long): Int

    /**
     * Devolve para PRONTO um item aprovado que nao chegou a executar.
     *
     * Usado quando a publicacao imediata perde a corrida: o item foi aprovado
     * pelo caminho `APROVADO/AGENDADO` de [Publicacao.reservar] e depois falhou.
     * Sem isso, `aprovadaEm` continuava gravado e o item voltava para a grade
     * como se ja tivesse sido aprovado antes, pulando a conferencia humana.
     */
    @Query("""
        UPDATE PostagemAgendada SET estado='PRONTO', aprovadaEm=NULL, horario=NULL,
        detalhe=:detalhe, atualizadoEm=:agora WHERE id=:id AND estado='EXECUTANDO'
    """)
    suspend fun devolverParaConferencia(id: Long, detalhe: String?, agora: Long): Int

    /** Reprovacao: libera a postagem (em conferencia ou ja na grade) para descarte ou nova producao. */
    @Query("""
        UPDATE PostagemAgendada SET estado = 'DESCARTADO', horario = NULL, aprovadaEm = NULL,
        detalhe = :motivo, atualizadoEm = :agora
        WHERE id = :id AND estado IN ('PRONTO','APROVADO','AGENDADO','AGUARDA_DESBLOQUEIO')
    """)
    suspend fun descartar(id: Long, motivo: String?, agora: Long): Int

    /** Libera o par (lojaId, itemId) quando o anuncio foi removido ou descartado, permitindo reenvio por outro link curto. */
    @Query("""UPDATE Produto SET lojaId = NULL, itemId = NULL WHERE id = :produtoId
        AND NOT EXISTS(SELECT 1 FROM PostagemAgendada WHERE produtoId=:produtoId AND estado NOT IN ('CANCELADO','DESCARTADO'))""")
    suspend fun liberarParProduto(produtoId: Long): Int

    /** Troca a fotografia de base sem refazer a extracao do anuncio. */
    @Query("UPDATE PostagemAgendada SET fotosBase = :json, atualizadoEm = :agora WHERE id = :id")
    suspend fun trocarFotosBase(id: Long, json: String, agora: Long): Int

    @Query("""
        UPDATE PostagemAgendada SET estado='PENDENTE', metodoGeracao=:metodo, fotosBase=:fotos,
        horario=NULL, videoUri=NULL, videoSha256=NULL, roteiro=NULL, legenda=NULL, aprovadaEm=NULL,
        publicadaEm=NULL, publicacaoObservada=NULL, detalhe='Novo vídeo solicitado pelo operador.', atualizadoEm=:agora
        WHERE id=:id AND estado IN ('PRONTO','APROVADO','AGENDADO','AGUARDA_DESBLOQUEIO','ERRO')
    """)
    suspend fun refazerVideo(id: Long, metodo: String?, fotos: String, agora: Long): Int

    @Query("UPDATE PostagemAgendada SET metodoGeracao=:metodo WHERE id=:id AND estado='AGUARDANDO_FLOW'")
    suspend fun definirMetodoGeracao(id: Long, metodo: String?): Int

    /**
     * Fecha a publicacao.
     *
     * `EXECUTANDO` faz parte da lista de estados de origem. Sem ele o caminho
     * automatico ([Publicacao.resolver] com `manual = false`) atualizava zero
     * linhas: o estado permanecia `EXECUTANDO` para sempre, `publicadaEm` ficava
     * nulo, a postagem sumia do resumo da agenda e o botao da lixeira ficava
     * desabilitado. O item so saia desse limbo com uma operacao manual.
     */
    @Query("""
        UPDATE PostagemAgendada SET estado = 'PUBLICADO', publicadaEm = :agora, publicacaoObservada = :observado,
        detalhe = :detalhe, atualizadoEm = :agora WHERE id = :id AND estado IN ('CONFERIR_PUBLICACAO','APROVADO','AGENDADO','EXECUTANDO')
    """)
    suspend fun registrarPublicacao(id: Long, observado: Boolean, detalhe: String?, agora: Long): Int

    @Query("UPDATE PostagemAgendada SET horario = NULL, atualizadoEm = :agora WHERE id = :id")
    suspend fun limparHorario(id: Long, agora: Long): Int

    @Query("""
        UPDATE PostagemAgendada SET estado = 'APROVADO', horario = NULL,
        detalhe = :detalhe, atualizadoEm = :agora
        WHERE estado = 'AGENDADO'
    """)
    suspend fun liberarAgendadosParaRedistribuir(detalhe: String?, agora: Long): Int

    @Query("""
        UPDATE PostagemAgendada SET estado = 'APROVADO', horario = NULL,
        detalhe = :detalhe, atualizadoEm = :agora
        WHERE estado = 'AGENDADO' AND horario <= :fimHoje
    """)
    suspend fun liberarAgendadosAte(fimHoje: Long, detalhe: String?, agora: Long): Int

    @Query("UPDATE PostagemAgendada SET produtoId = :produtoId, atualizadoEm = :agora WHERE id = :id")
    suspend fun apontarPostagemParaProduto(id: Long, produtoId: Long, agora: Long): Int

    @Query("UPDATE PostagemAgendada SET confirmacaoManual = :manual, atualizadoEm = :agora WHERE id = :id")
    suspend fun atualizarConfirmacaoManual(id: Long, manual: Boolean, agora: Long): Int

    /**
     * "Ainda nao postei" na conferencia: volta para pendente, nunca para PUBLICADO.
     *
     * A tela chamava `registrarPublicacao(id, false, ...)`, que grava
     * `estado = 'PUBLICADO'` e `publicadaEm`: a negativa do operador consumia o
     * horario da grade e inflava a contagem diaria. Zero linhas significa que a
     * postagem saiu de CONFERIR_PUBLICACAO por outro caminho, e a tela avisa.
     */
    @Query("""
        UPDATE PostagemAgendada SET estado = 'CONFERIR_PUBLICACAO', publicacaoObservada = 0,
        detalhe = :detalhe, atualizadoEm = :agora WHERE id = :id AND estado = 'CONFERIR_PUBLICACAO'
    """)
    suspend fun marcarAindaNaoPostei(id: Long, detalhe: String?, agora: Long): Int

    @Query("""
        UPDATE PostagemAgendada SET estado = 'CONFERIR_PUBLICACAO', detalhe = :detalhe,
        publicacaoObservada = :observado, atualizadoEm = :agora WHERE id = :id AND estado <> 'CANCELADO'
    """)
    suspend fun marcarConferirPublicacao(id: Long, observado: Boolean, detalhe: String?, agora: Long): Int

    @Query("""
        UPDATE PostagemAgendada SET estado = 'PENDENTE', horario = NULL, videoUri = NULL,
        videoSha256 = NULL, roteiro = NULL, legenda = NULL, fotosBase = NULL,
        aprovadaEm = NULL, confirmacaoManual = 1, publicacaoObservada = NULL,
        detalhe = :detalhe, atualizadoEm = :agora WHERE id = :id
    """)
    suspend fun reiniciarParaTeste(id: Long, detalhe: String?, agora: Long): Int

    @Query("UPDATE PostagemAgendada SET estado = 'CONFERIR_PUBLICACAO', detalhe = :motivo WHERE estado = 'EXECUTANDO'")
    suspend fun recuperarExecucoesInterrompidas(motivo: String): Int

    @Query("SELECT * FROM ConfiguracaoApp WHERE id = 1") suspend fun config(): ConfiguracaoApp?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun salvarConfig(config: ConfiguracaoApp)
    @Query("SELECT * FROM Macro ORDER BY nome") fun macros(): Flow<List<Macro>>
    @Query("SELECT * FROM Macro WHERE id = :id") suspend fun macro(id: Long): Macro?
    @Query("SELECT * FROM Macro WHERE nome = :nome LIMIT 1") suspend fun macroPorNome(nome: String): Macro?
    @Query("SELECT * FROM Macro WHERE nome = :nome AND pacote = :pacote LIMIT 1")
    suspend fun macroPorNomeEPacote(nome: String, pacote: String): Macro?
    @Query("SELECT * FROM PassoMacro WHERE macroId = :id ORDER BY ordem") suspend fun passos(id: Long): List<PassoMacro>
    @Insert suspend fun inserirMacro(macro: Macro): Long
    @Update suspend fun atualizarMacro(macro: Macro)
    @Query("DELETE FROM PassoMacro WHERE macroId = :id") suspend fun apagarPassos(id: Long)
    @Insert suspend fun inserirPassos(passos: List<PassoMacro>)
    @Query("DELETE FROM Macro WHERE id = :id") suspend fun apagarMacro(id: Long)
}

@Database(entities = [Produto::class, PostagemAgendada::class, Macro::class, PassoMacro::class, ConfiguracaoApp::class, CicloNoturno::class, ConversaoShopee::class],
    version = 11, exportSchema = true)
abstract class FabricaDb : RoomDatabase() {
    abstract fun dao(): FabricaDao

    /** Registra a extracao ou encerra a copia sem modificar a postagem original ativa. */
    internal suspend fun registrarProdutoExtraido(postagemId: Long, extraido: Produto, agora: Long): Boolean = withTransaction {
        val dao = dao()
        val existente = if (!extraido.lojaId.isNullOrBlank() && !extraido.itemId.isNullOrBlank())
            dao.produtoPeloPar(extraido.lojaId, extraido.itemId) else null
        if (existente != null && existente.id != extraido.id) {
            val original = dao.postagemDoProduto(existente.id)
            val originalInativo = original == null || original.estado in setOf(Estado.CANCELADO.name, Estado.DESCARTADO.name)
            if (originalInativo && dao.liberarParProduto(existente.id) == 1) {
                // Produto anterior foi removido ou descartado pelo operador: libera o par (lojaId, itemId)
                // para que o reenvio (mesmo com outro link curto da Shopee) nao seja bloqueado como duplicado.
                dao.atualizarProduto(extraido)
                true
            } else {
                val detalhe = "Anúncio já cadastrado no produto #${existente.id}; produção duplicada interrompida."
                dao.mudarEstado(postagemId, Estado.PREPARANDO.name, Estado.CANCELADO.name, detalhe, agora)
                false
            }
        } else {
            dao.atualizarProduto(extraido)
            true
        }
    }

    suspend fun receber(origem: String, titulo: String? = null, aguardarInicio: Boolean = false): PostagemAgendada = withTransaction {
        val dao = dao()
        val inserido = dao.inserirProduto(Produto(origem = origem, titulo = titulo))
        val produtoId = if (inserido > 0) inserido else requireNotNull(dao.produtoPelaOrigem(origem)).id
        if (titulo != null && inserido <= 0) {
            val p = dao.produto(produtoId)
            if (p != null && p.titulo.isNullOrBlank()) {
                dao.atualizarProduto(p.copy(titulo = titulo))
            }
        }
        val estadoInicial = if (aguardarInicio) Estado.AGUARDANDO_INICIO.name else Estado.PENDENTE.name
        if (dao.postagemDoProduto(produtoId) == null)
            dao.inserirPostagem(PostagemAgendada(produtoId = produtoId, estado = estadoInicial))
        val atual = requireNotNull(dao.postagemDoProduto(produtoId))
        // Estado terminal volta à espera ou à fila autorizada, conforme a ação de entrada. A versao anterior tratava apenas
        // CANCELADO e ERRO: depois de "Descartar o video e o anuncio", o
        // regenerar chamava db.receber(origem), o indice unico de origem
        // devolvia o MESMO item DESCARTADO e a producao nunca comecava — a tela
        // dizia "Gerando novo video" e nada acontecia. Reprovar e regenerar nao
        // pode deixar o anuncio preso em DESCARTADO.
        dao.receberNovamente(atual.id, System.currentTimeMillis(), estadoInicial)
        requireNotNull(dao.postagemDoProduto(produtoId))
    }

    internal suspend fun receberFarmacao(sessao: Long, candidato: CandidatoFarmacao, cfg: ConfigFarmacao,
        agora: Long, modoNoturno: Boolean = false, verificar: () -> Unit = {}): PostagemAgendada? = withTransaction {
        verificar()
        val dao = dao(); val p = candidato.produto
        val loja = requireNotNull(p.lojaId); val item = requireNotNull(p.itemId)
        if (dao.produtoPeloPar(loja, item) != null || dao.produtoPelaOrigem(p.origem) != null ||
            p.urlCanonica?.let { dao.produtoPelaCanonica(it) } != null) return@withTransaction null
        val contagem = dao.itensFarmacao(sessao).groupingBy { it.farmacaoTipo.orEmpty() }.eachCount()
        if (cfg.quantidadeAtingida(contagem) || !cfg.aceita(candidato.tipo, contagem)) return@withTransaction null
        val produtoId = dao.inserirProduto(p.copy(id = 0, recebidoEm = agora))
        if (produtoId <= 0) return@withTransaction null
        verificar()
        val id = dao.inserirPostagem(PostagemAgendada(produtoId = produtoId,
            estado = if (cfg.gerarVideos) Estado.PENDENTE.name else Estado.AGUARDANDO_INICIO.name,
            metodoGeracao = MetodoGeracao.especifico(cfg.metodo), farmacaoSessao = sessao, modoNoturno = modoNoturno,
            farmacaoTipo = candidato.tipo.name, detalhe = "Farmação · ${candidato.score.toInt()} pontos · ${candidato.motivo}", atualizadoEm = agora))
        check(id > 0) { "Não foi possível reservar o produto selecionado." }
        requireNotNull(dao.postagem(id))
    }

    /**
     * Ao parar a Farmação, salva na fila de espera (`AGUARDANDO_INICIO`) os candidatos que
     * já tinham sido separados na lista da sessão, prontos para o operador preparar depois
     * sem precisar rodar a busca novamente.
     */
    internal suspend fun salvarSeparadosFarmacaoParaPreparo(
        sessao: Long,
        candidatos: List<CandidatoFarmacao>,
        cfg: ConfigFarmacao,
        agora: Long,
        modoNoturno: Boolean = false,
        tetoSemMeta: Int = 20,
    ): Int = withTransaction {
        if (candidatos.isEmpty()) return@withTransaction 0
        val dao = dao()
        val contagem = dao.itensFarmacao(sessao).groupingBy { it.farmacaoTipo.orEmpty() }.eachCount().toMutableMap()
        val semMetaQuantidade = cfg.maxProdutos == null && cfg.porTipo.isEmpty()
        var salvos = 0
        for (candidato in candidatos) {
            if (cfg.quantidadeAtingida(contagem)) break
            if (semMetaQuantidade && salvos >= tetoSemMeta) break
            if (!cfg.aceita(candidato.tipo, contagem)) continue
            val p = candidato.produto
            val loja = p.lojaId?.takeIf { it.isNotBlank() } ?: continue
            val item = p.itemId?.takeIf { it.isNotBlank() } ?: continue
            if (dao.produtoPeloPar(loja, item) != null || dao.produtoPelaOrigem(p.origem) != null ||
                p.urlCanonica?.let { dao.produtoPelaCanonica(it) } != null) continue
            val produtoId = dao.inserirProduto(p.copy(id = 0, recebidoEm = agora))
            if (produtoId <= 0) continue
            val id = dao.inserirPostagem(
                PostagemAgendada(
                    produtoId = produtoId,
                    estado = Estado.AGUARDANDO_INICIO.name,
                    metodoGeracao = MetodoGeracao.especifico(cfg.metodo),
                    farmacaoSessao = sessao,
                    farmacaoManual = true,
                    farmacaoPausada = false,
                    modoNoturno = modoNoturno,
                    farmacaoTipo = candidato.tipo.name,
                    detalhe = "Separado pela Farmação (${candidato.score.toInt()} pts) · pronto para preparar.",
                    atualizadoEm = agora,
                ),
            )
            if (id > 0) {
                contagem[candidato.tipo.name] = (contagem[candidato.tipo.name] ?: 0) + 1
                salvos++
            }
        }
        salvos
    }

    suspend fun salvarMacro(macro: Macro, passos: List<PassoMacro>): Long = withTransaction {
        require(passos.isNotEmpty() && passos.size <= 100)
        val dao = dao()
        val id = if (macro.id == 0L) dao.inserirMacro(macro) else macro.id.also {
            dao.atualizarMacro(macro)
            dao.apagarPassos(it)
        }
        dao.inserirPassos(passos.mapIndexed { i, passo -> passo.copy(macroId = id, ordem = i) })
        id
    }

    /** Um slot recebe no máximo um anúncio novo; não ressuscita itens já vistos. */
    internal suspend fun receberNoturno(slot: Long, produto: Produto, metodo: String?, evidencia: String, agora: Long): PostagemAgendada? = withTransaction {
        val dao = dao()
        if (dao.cicloNoturno(slot)?.resultado != "BUSCANDO") return@withTransaction null
        val loja = requireNotNull(produto.lojaId); val item = requireNotNull(produto.itemId)
        if (dao.produtoPeloPar(loja, item) != null || dao.produtoPelaOrigem(produto.origem) != null ||
            dao.produtoPelaCanonica(requireNotNull(produto.urlCanonica)) != null) return@withTransaction null
        val produtoId = dao.inserirProduto(produto.copy(id = 0))
        if (produtoId <= 0) return@withTransaction null
        val id = dao.inserirPostagem(PostagemAgendada(produtoId = produtoId, metodoGeracao = MetodoGeracao.especifico(metodo), modoNoturno = true))
        check(id > 0)
        check(dao.concluirCiclo(slot, "NA_FILA", id, evidencia, "Selecionado para preparar; aguarda sua conferência.", agora) == 1)
        requireNotNull(dao.postagem(id))
    }

    companion object {
        @Volatile private var instancia: FabricaDb? = null

        /**
         * Acrescenta as colunas da conferencia sem destruir a fila existente.
         * Postagens que ja estavam PRONTO continuam aguardando aprovacao explicita:
         * a versao anterior agendava direto, entao a grade antiga e preservada como esta.
         */
        internal val MIGRACAO_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE PostagemAgendada ADD COLUMN fotosBase TEXT")
                db.execSQL("ALTER TABLE PostagemAgendada ADD COLUMN aprovadaEm INTEGER")
                db.execSQL("ALTER TABLE PostagemAgendada ADD COLUMN confirmacaoManual INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE PostagemAgendada ADD COLUMN publicacaoObservada INTEGER")
            }
        }

        internal val MIGRACAO_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE PostagemAgendada ADD COLUMN metodoGeracao TEXT")
            }
        }

        internal val MIGRACAO_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE PostagemAgendada ADD COLUMN modoNoturno INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE TABLE IF NOT EXISTS CicloNoturno (slot INTEGER NOT NULL, resultado TEXT NOT NULL, postagemId INTEGER, evidencia TEXT, detalhe TEXT, atualizadoEm INTEGER NOT NULL, PRIMARY KEY(slot))")
            }
        }

        internal val MIGRACAO_4_5 = object : androidx.room.migration.Migration(4, 5) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                for (coluna in listOf("descricao", "nomeLoja", "tipoLoja", "categoriasJson", "linkAfiliado"))
                    db.execSQL("ALTER TABLE Produto ADD COLUMN $coluna TEXT")
                for (coluna in listOf("precoMin", "precoMax", "comissaoPct", "comissaoLojaPct", "comissaoShopeePct", "comissaoValor", "nota"))
                    db.execSQL("ALTER TABLE Produto ADD COLUMN $coluna REAL")
                for (coluna in listOf("descontoPct", "vendas", "ofertaExpiraEm", "dadosApiAtualizadosEm"))
                    db.execSQL("ALTER TABLE Produto ADD COLUMN $coluna INTEGER")
                db.execSQL("CREATE TABLE IF NOT EXISTS ConversaoShopee (conversionId TEXT NOT NULL, itemId TEXT NOT NULL, orderId TEXT NOT NULL, itemName TEXT NOT NULL, itemCommission REAL NOT NULL, totalCommission REAL NOT NULL, conversionStatus TEXT NOT NULL, purchaseTime INTEGER NOT NULL, sincronizadoEm INTEGER NOT NULL, PRIMARY KEY(conversionId, itemId))")
            }
        }

        internal val MIGRACAO_5_6 = object : androidx.room.migration.Migration(5, 6) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE ConversaoShopee ADD COLUMN utmContent TEXT")
                db.execSQL("ALTER TABLE ConversaoShopee ADD COLUMN buyerType TEXT")
                db.execSQL("ALTER TABLE ConversaoShopee ADD COLUMN qty INTEGER")
                db.execSQL("ALTER TABLE ConversaoShopee ADD COLUMN itemPrice REAL")
            }
        }

        internal val MIGRACAO_6_7 = object : androidx.room.migration.Migration(6, 7) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE PostagemAgendada ADD COLUMN farmacaoSessao INTEGER")
                db.execSQL("ALTER TABLE PostagemAgendada ADD COLUMN farmacaoTipo TEXT")
                db.execSQL("ALTER TABLE PostagemAgendada ADD COLUMN farmacaoPausada INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE PostagemAgendada ADD COLUMN farmacaoManual INTEGER NOT NULL DEFAULT 0")
            }
        }

        internal val MIGRACAO_7_8 = object : androidx.room.migration.Migration(7, 8) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE PostagemAgendada ADD COLUMN retomarPacote INTEGER NOT NULL DEFAULT 0")
            }
        }

        internal val MIGRACAO_8_9 = object : androidx.room.migration.Migration(8, 9) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE PostagemAgendada ADD COLUMN lotePublicacaoId INTEGER")
            }
        }

        internal val MIGRACAO_10_11 = object : androidx.room.migration.Migration(10, 11) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE PostagemAgendada ADD COLUMN ordemFila INTEGER")
            }
        }

        internal val MIGRACAO_9_10 = object : androidx.room.migration.Migration(9, 10) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE PostagemAgendada ADD COLUMN validacaoLocal TEXT")
                db.execSQL("ALTER TABLE PostagemAgendada ADD COLUMN aprovacaoLocalAutomatica INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE PostagemAgendada ADD COLUMN origemPostagemId INTEGER")
                db.execSQL("ALTER TABLE PostagemAgendada ADD COLUMN candidatoOrigemId TEXT")
                db.execSQL("ALTER TABLE PostagemAgendada ADD COLUMN rotuloVersao TEXT")
                db.execSQL("ALTER TABLE PostagemAgendada ADD COLUMN somenteLote INTEGER NOT NULL DEFAULT 0")
                db.execSQL("DROP INDEX IF EXISTS index_PostagemAgendada_produtoId")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_PostagemAgendada_produtoId ON PostagemAgendada(produtoId)")
            }
        }

        fun obter(context: Context): FabricaDb = instancia ?: synchronized(this) {
            instancia ?: Room.databaseBuilder(context.applicationContext, FabricaDb::class.java, "fabrica-autonoma.db")
                .addMigrations(MIGRACAO_1_2, MIGRACAO_2_3, MIGRACAO_3_4, MIGRACAO_4_5, MIGRACAO_5_6, MIGRACAO_6_7, MIGRACAO_7_8, MIGRACAO_8_9, MIGRACAO_9_10, MIGRACAO_10_11)
                .build().also { instancia = it }
        }
    }
}
