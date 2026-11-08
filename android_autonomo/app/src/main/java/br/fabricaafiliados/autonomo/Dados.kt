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
)

enum class Estado {
    PENDENTE, PREPARANDO, PRONTO, AGENDADO, EXECUTANDO, AGUARDA_DESBLOQUEIO,
    CONFERIR_PUBLICACAO, PUBLICADO, ERRO, CANCELADO
}

@Entity(
    foreignKeys = [ForeignKey(entity = Produto::class, parentColumns = ["id"], childColumns = ["produtoId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("produtoId", unique = true), Index("horario", unique = true), Index(value = ["estado", "horario"])],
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
)

@Entity(indices = [Index(value = ["nome", "pacote"], unique = true)])
data class Macro(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val nome: String,
    val pacote: String,
    val atualizadoEm: Long = System.currentTimeMillis(),
)

enum class TipoPasso { CLICK_COORD, CLICK_NODE_TEXT, CLICK_NODE_ID, TYPE_TEXT, SWIPE, DELAY }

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
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun inserirProduto(produto: Produto): Long
    @Query("SELECT * FROM Produto WHERE origem = :origem") suspend fun produtoPelaOrigem(origem: String): Produto?
    @Query("SELECT * FROM Produto WHERE id = :id") suspend fun produto(id: Long): Produto?
    @Update suspend fun atualizarProduto(produto: Produto)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun inserirPostagem(postagem: PostagemAgendada): Long
    @Query("SELECT * FROM PostagemAgendada WHERE id = :id") suspend fun postagem(id: Long): PostagemAgendada?
    @Query("SELECT * FROM PostagemAgendada WHERE produtoId = :id") suspend fun postagemDoProduto(id: Long): PostagemAgendada?
    @Query("SELECT * FROM PostagemAgendada ORDER BY id DESC") fun fila(): Flow<List<PostagemAgendada>>
    @Query("SELECT * FROM PostagemAgendada WHERE estado IN ('PENDENTE','PREPARANDO') ORDER BY id")
    suspend fun paraPreparar(): List<PostagemAgendada>
    @Query("SELECT * FROM PostagemAgendada WHERE estado = 'PRONTO' ORDER BY id")
    suspend fun prontos(): List<PostagemAgendada>
    @Query("SELECT * FROM PostagemAgendada WHERE estado = 'AGENDADO' ORDER BY horario LIMIT 1")
    suspend fun proximo(): PostagemAgendada?
    @Query("SELECT horario FROM PostagemAgendada WHERE horario >= :inicio AND horario < :fim")
    suspend fun horariosOcupados(inicio: Long, fim: Long): List<Long>
    @Query("SELECT COUNT(*) FROM PostagemAgendada WHERE publicadaEm >= :inicio AND publicadaEm < :fim")
    suspend fun totalPublicado(inicio: Long, fim: Long): Int
    @Query("SELECT COUNT(*) FROM PostagemAgendada WHERE videoSha256 = :sha AND id <> :id AND estado <> 'CANCELADO'")
    suspend fun duplicados(sha: String, id: Long): Int

    @Query("""
        UPDATE PostagemAgendada SET estado = :proximo, detalhe = :detalhe, atualizadoEm = :agora
        WHERE id = :id AND estado = :anterior
    """)
    suspend fun mudarEstado(id: Long, anterior: String, proximo: String, detalhe: String?, agora: Long): Int

    @Query("""
        UPDATE PostagemAgendada SET estado = 'PREPARANDO', tentativa = tentativa + 1, atualizadoEm = :agora
        WHERE id = :id AND estado IN ('PENDENTE','PREPARANDO')
    """)
    suspend fun iniciarPreparacao(id: Long, agora: Long): Int

    @Query("""
        UPDATE PostagemAgendada SET estado = 'PRONTO', videoUri = :uri, videoSha256 = :sha, roteiro = :roteiro,
        legenda = :legenda, detalhe = NULL, atualizadoEm = :agora WHERE id = :id AND estado = 'PREPARANDO'
    """)
    suspend fun salvarVideo(id: Long, uri: String, sha: String, roteiro: String, legenda: String, agora: Long): Int

    @Query("""
        UPDATE PostagemAgendada SET estado = 'AGENDADO', horario = :horario, atualizadoEm = :agora
        WHERE id = :id AND estado = 'PRONTO'
    """)
    suspend fun agendar(id: Long, horario: Long, agora: Long): Int

    @Query("""
        UPDATE PostagemAgendada SET estado = 'PUBLICADO', publicadaEm = :agora, atualizadoEm = :agora
        WHERE id = :id AND estado = 'CONFERIR_PUBLICACAO'
    """)
    suspend fun confirmarPublicacao(id: Long, agora: Long): Int

    @Query("UPDATE PostagemAgendada SET estado = 'CONFERIR_PUBLICACAO', detalhe = :motivo WHERE estado = 'EXECUTANDO'")
    suspend fun recuperarExecucoesInterrompidas(motivo: String): Int

    @Query("SELECT * FROM ConfiguracaoApp WHERE id = 1") suspend fun config(): ConfiguracaoApp?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun salvarConfig(config: ConfiguracaoApp)
    @Query("SELECT * FROM Macro ORDER BY nome") fun macros(): Flow<List<Macro>>
    @Query("SELECT * FROM Macro WHERE id = :id") suspend fun macro(id: Long): Macro?
    @Query("SELECT * FROM PassoMacro WHERE macroId = :id ORDER BY ordem") suspend fun passos(id: Long): List<PassoMacro>
    @Insert suspend fun inserirMacro(macro: Macro): Long
    @Update suspend fun atualizarMacro(macro: Macro)
    @Query("DELETE FROM PassoMacro WHERE macroId = :id") suspend fun apagarPassos(id: Long)
    @Insert suspend fun inserirPassos(passos: List<PassoMacro>)
    @Query("DELETE FROM Macro WHERE id = :id") suspend fun apagarMacro(id: Long)
}

@Database(entities = [Produto::class, PostagemAgendada::class, Macro::class, PassoMacro::class, ConfiguracaoApp::class],
    version = 1, exportSchema = true)
abstract class FabricaDb : RoomDatabase() {
    abstract fun dao(): FabricaDao

    suspend fun receber(origem: String): PostagemAgendada = withTransaction {
        val dao = dao()
        val inserido = dao.inserirProduto(Produto(origem = origem))
        val produtoId = if (inserido > 0) inserido else requireNotNull(dao.produtoPelaOrigem(origem)).id
        dao.inserirPostagem(PostagemAgendada(produtoId = produtoId))
        requireNotNull(dao.postagemDoProduto(produtoId))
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

    companion object {
        @Volatile private var instancia: FabricaDb? = null

        fun obter(context: Context): FabricaDb = instancia ?: synchronized(this) {
            instancia ?: Room.databaseBuilder(context.applicationContext, FabricaDb::class.java, "fabrica-autonoma.db")
                .build().also { instancia = it }
        }
    }
}
