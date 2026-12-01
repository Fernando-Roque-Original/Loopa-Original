package br.fabricaafiliados.autonomo

import android.content.Context
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Cada versão/repetição tem seu próprio estado e fotos; nunca recicla o histórico de um post. */
internal object PostsDerivados {
    internal suspend fun copiar(c: Context, db: FabricaDb, fonte: PostagemAgendada,
                                uri: String = requireNotNull(fonte.videoUri), sha: String = requireNotNull(fonte.videoSha256),
                                rotulo: String, candidatoId: String? = null, aprovar: Boolean = false,
                                agora: Long = System.currentTimeMillis()): PostagemAgendada = db.withTransaction {
        val dao = db.dao()
        val id = dao.inserirPostagem(PostagemAgendada(produtoId = fonte.produtoId,
            estado = if (aprovar) Estado.APROVADO.name else Estado.PRONTO.name,
            videoUri = uri, videoSha256 = sha, roteiro = fonte.roteiro, legenda = fonte.legenda,
            aprovadaEm = if (aprovar) agora else null, confirmacaoManual = fonte.confirmacaoManual,
            origemPostagemId = fonte.origemPostagemId ?: fonte.id, candidatoOrigemId = candidatoId,
            rotuloVersao = rotulo, somenteLote = true, detalhe = rotulo, atualizadoEm = agora))
        check(id > 0)
        try {
        val fotos = FotosBase.Conjunto.de(fonte.fotosBase)
        val caminhos = (fotos.aprovadas + fotos.usadas).distinct().filter(FotosBase::existe)
        check(caminhos.isNotEmpty()) { "As fotos deste vídeo não estão mais disponíveis. Remonte o vídeo antes de criar outro post." }
        val pasta = FotosBase.pasta(c, id)
        val mapa = caminhos.mapIndexed { i, caminho ->
            caminho to File(pasta, "base-$i.${File(caminho).extension.ifBlank { "jpg" }}").also { File(caminho).copyTo(it, overwrite = true) }.absolutePath
        }.toMap()
        val json = FotosBase.Conjunto(caminhos.map { mapa.getValue(it) },
            fotos.usadas.mapNotNull(mapa::get).ifEmpty { caminhos.take(3).map(mapa::getValue) }).toJson()
        val copia = requireNotNull(dao.postagem(id)).copy(fotosBase = json)
        val completa = copia.copy(validacaoLocal = LiberacaoLocal.copiarEvidencia(fonte, copia))
        dao.atualizarPostagem(completa)
        return@withTransaction completa
        } catch (e: Exception) { FotosBase.limpar(c, id); throw e }
    }

    suspend fun prepararAtual(c: Context, id: Long): Long = withContext(Dispatchers.IO) {
        check(ShopeeAutoPosterService.instancia?.estaOcupado() != true) { "Aguarde a automação terminar." }
        val db = FabricaDb.obter(c)
        db.withTransaction {
            val fonte = requireNotNull(db.dao().postagem(id))
            check(fonte.lotePublicacaoId == null && fonte.estado != Estado.EXECUTANDO.name) { "Este vídeo já está em um lote ou em execução." }
            copiar(c, db, fonte, rotulo = "${fonte.rotuloVersao ?: "Vídeo ${fonte.id}"} · novo post", aprovar = true).id
        }
    }

    suspend fun criarVersoes(c: Context, origemId: Long, candidatosIds: List<String>, aprovar: Boolean): List<Long> = withContext(Dispatchers.IO) {
        require(candidatosIds.isNotEmpty()) { "Selecione as versões que quer postar." }
        val db = FabricaDb.obter(c)
        val fonte = requireNotNull(db.dao().postagem(origemId))
        if (aprovar) {
            check(ShopeeAutoPosterService.instancia?.estaOcupado() != true) { "Aguarde a automação terminar." }
            check(fonte.lotePublicacaoId == null && fonte.estado != Estado.EXECUTANDO.name) { "Aguarde o lote atual antes de preparar outras versões." }
        }
        val candidatos = CandidatosVideo.listar(c, origemId).associateBy { it.id }
        val exportados = mutableListOf<android.net.Uri>(); val criados = mutableListOf<Long>()
        try {
            db.withTransaction {
                val resultado = candidatosIds.distinct().map { cid ->
                    val cand = requireNotNull(candidatos[cid]) { "Versão indisponível. Atualize a conferência." }
                    val existente = if (aprovar) db.dao().versaoParaConferir(origemId, cid) else db.dao().postDoCandidato(origemId, cid)
                    if (existente != null) {
                        if (aprovar) check(db.dao().aprovar(existente.id, System.currentTimeMillis()) == 1)
                        existente.id
                    } else {
                        val arquivo = File(cand.arquivo)
                        val render = VideoRenderEngine(c)
                        check(render.hash(arquivo) == cand.sha256) { "A versão foi alterada. Confira novamente." }
                        val uri = render.exportar(arquivo, "FAB-$origemId-VERSAO-${System.nanoTime()}.mp4").also(exportados::add)
                        copiar(c, db, fonte, uri.toString(), cand.sha256, cand.rotulo, cid, aprovar).id.also(criados::add)
                    }
                }
                if (aprovar && candidatosIds.any { candidatos[it]?.sha256 == fonte.videoSha256 } &&
                    fonte.estado in setOf(Estado.APROVADO.name, Estado.AGENDADO.name)) {
                    db.dao().atualizarPostagem(fonte.copy(estado = Estado.PRONTO.name, horario = null, aprovadaEm = null,
                        aprovacaoLocalAutomatica = false, detalhe = "Versões transferidas para posts separados no lote."))
                }
                resultado
            }
        } catch (e: Exception) {
            exportados.forEach { runCatching { c.contentResolver.delete(it, null, null) } }
            criados.forEach { FotosBase.limpar(c, it) }
            throw e
        }
    }
}
