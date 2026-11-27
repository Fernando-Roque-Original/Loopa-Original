package br.fabricaafiliados.autonomo

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException

internal object ConformidadePublicacao {
    fun motivo(roteiro: String, legenda: String, p: Produto): String? = runCatching {
        SanitizadorComercial.exigirSeguro(roteiro)
        SanitizadorComercial.exigirSeguro(legenda)
        FiltroRelevanciaProduto.avaliar(p).quantidade?.let {
            FiltroRelevanciaProduto.validarQuantidade(roteiro, it)
            FiltroRelevanciaProduto.validarQuantidade(legenda, it)
        }
    }.exceptionOrNull()?.message
}

internal object GuardaPublicacaoShopee {
    suspend fun conferir(c: Context, db: FabricaDb, item: PostagemAgendada, p: Produto): Boolean = withContext(Dispatchers.IO) {
        var motivo = ConformidadePublicacao.motivo(item.roteiro.orEmpty(), item.legenda.orEmpty(), p)
        if (motivo == null && ConfigShopeeApi.ativa(c)) {
            try {
                val api = requireNotNull(ConfigShopeeApi.cliente(c))
                require(!p.itemId.isNullOrBlank() && !p.lojaId.isNullOrBlank()) { "Identidade do anúncio não confirmada." }
                val oferta = api.ofertas(itemId = p.itemId, shopId = p.lojaId, limit = 1, fresco = true)
                    .firstOrNull { it.itemId == p.itemId && it.shopId == p.lojaId }
                if (ConfigShopeeApi.ativa(c)) {
                    motivo = GuardaOfertaShopee.avaliar(oferta, System.currentTimeMillis(), ConfigShopeeApi.piso(c))
                    // Salva métricas sem sobrescrever descrição/fotos que outro fluxo acabou de atualizar.
                    oferta?.let { db.dao().produto(p.id)?.let { atual -> db.dao().atualizarProduto(it.aplicar(atual, System.currentTimeMillis())) } }
                    // Capa oficial apenas para comparar o vínculo; não contorna a triagem do vídeo.
                    if (motivo == null) oferta?.imagem?.let { url ->
                        runCatching {
                            val foto = ExtratorShopee.baixarImagem(url)
                            val destino = java.io.File(FotosBase.pasta(c, item.id), "capa-catalogo")
                            val temporario = java.io.File(destino.parentFile, "capa-catalogo.tmp")
                            temporario.writeBytes(foto.first)
                            check(temporario.renameTo(destino)) { "Não foi possível guardar a capa oficial." }
                        }.onFailure { FabricaLog.w("Publicacao", "Capa oficial indisponível; mantidas as referências aprovadas.") }
                    }
                }
            } catch (e: CancellationException) { throw e
            } catch (e: Exception) {
                FabricaLog.w("Publicacao", "Validação Shopee indisponível; item voltará à conferência sem executar macro.")
                motivo = if (!ConfigShopeeApi.ativa(c)) null else if (e is ErroShopeeApi && e.transitorio) GuardaOfertaShopee.falhaRede()
                    else "Não foi possível confirmar a oferta Shopee. Teste a conexão e confira o anúncio."
            }
        }
        if (motivo == null && !item.videoUri.isNullOrBlank()) {
            val verif = VerificadorVideoProduto.conferirPostagemAntesDePublicar(c, item, p, permitirIa = true)
            if (!verif.aprovado) {
                FabricaLog.w("GuardaPublicacao", "Postagem ${item.id} bloqueada antes de publicar (${verif.metodo}): ${verif.motivo}")
                motivo = "Conferência Produto×Vídeo bloqueou a publicação (${verif.metodo}): ${verif.motivo}"
            } else {
                FabricaLog.i("GuardaPublicacao", "Postagem ${item.id} conferida Produto×Vídeo (${verif.metodo}): ${verif.motivo}")
            }
        }
        if (motivo == null) return@withContext true
        val alterou = db.dao().devolverPorOferta(item.id, item.estado, requireNotNull(motivo), System.currentTimeMillis())
        if (alterou == 1) {
            FilaLocal.notificar(c, requireNotNull(motivo))
            FilaLocal.atualizarAlarme(c)
            ResumoAgenda.atualizar(c)
        }
        false
    }
}
