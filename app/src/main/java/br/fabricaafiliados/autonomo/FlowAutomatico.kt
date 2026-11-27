package br.fabricaafiliados.autonomo

import android.net.Uri
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File

/** Orquestra o Flow no mesmo executor que controla a Shopee, sem disputa pela tela. */
internal object FlowAutomatico {
    suspend fun executar(svc: ShopeeAutoPosterService, id: Long) {
        VolumeAutomacao.zerar(svc)
        val pacote = FlowRepositorio.carregar(svc, id) ?: error("Pacote Flow indisponível.")
        val dao = FabricaDb.obter(svc).dao()
        suspend fun conferir() {
            check(dao.postagem(id)?.estado == Estado.AGUARDANDO_FLOW.name) { "A postagem saiu da geração do Flow." }
            val atual = FlowAutoStore.obter(svc, id) ?: error("Sessão indisponível.")
            atual.conferirVersao(pacote.versao)
            check(!atual.cancelada) { "Postagem removida da fila." }
        }
        var sessao = withContext(Dispatchers.IO) {
            if (FlowAutoStore.obter(svc, id) == null) check((0..1).none { FlowRepositorio.clipe(svc, id, it).isFile }) {
                "Há clipes do modo anterior sem recibos de geração. Monte os clipes já importados ou prepare outro pacote."
            }
            FlowAutoStore.iniciar(svc, pacote)
        }
        try {
            conferir()
            dao.mudarEstado(id, Estado.AGUARDANDO_FLOW.name, Estado.AGUARDANDO_FLOW.name,
                "Geração automática das cenas no Google Flow em andamento.", System.currentTimeMillis())
            sessao = FlowAutoStore.alterar(svc, id, pacote.versao) { atual ->
                val s = atual.copy(ultimoErro = null)
                s.proximaCena?.let { s.atualizar(it.copy(ultimoErro = null)) } ?: s
            }
            val item = dao.postagem(id) ?: error("Postagem indisponível.")
            val foto = withContext(Dispatchers.IO) {
                ReferenciasGemini.paraFlow(svc, id, FotosBase.Conjunto.de(item.fotosBase), pacote.referenciasMultiplas)
            }
            val (uri, hash) = withContext(Dispatchers.IO) {
                FlowRepositorio.exportarFoto(svc, id, foto) to VideoRenderEngine(svc).hash(foto)
            }
            check(sessao.referenciaSha256 == null || sessao.referenciaSha256 == hash) { "A foto da sessão mudou." }
            sessao = FlowAutoStore.alterar(svc, id, pacote.versao) { it.copy(referenciaUri = uri.toString(), referenciaSha256 = hash) }
            val nome = "FAB-FLOW-$id-${hash.take(12)}.${foto.extension}"
            val ui = FlowInterface(svc)
            svc.atualizarPopupTrabalho("Iniciando Google Flow…", "NÃO MEXA · Operando Flow")
            while (!sessao.concluida) {
                conferir()
                val cena = sessao.proximaCena ?: error("Sessão cancelada.")
                val rotuloCena = "Cena ${cena.indice + 1}/${sessao.cenas.size}"
                FabricaLog.i("FlowAuto", "Anúncio $id, cena ${cena.indice + 1}: ${cena.fase}")
                when (cena.proximaAcao) {
                    AcaoCenaFlow.PREPARAR_INTERFACE -> {
                        svc.atualizarPopupTrabalho("$rotuloCena · Abrindo projeto…")
                        ui.projeto(cena.projeto)
                        val recursos = ui.nos().filter { it.clickable && it.contentDesc.endsWith(", 1 item") }
                        if (recursos.isEmpty()) {
                            svc.atualizarPopupTrabalho("$rotuloCena · Anexando foto…")
                            ui.anexar(nome)
                        } else {
                            check(recursos.size == 1) { "O projeto contém recursos inesperados; não será gerado novamente." }
                        }
                        svc.atualizarPopupTrabalho("$rotuloCena · Preenchendo prompt…")
                        ui.prepararGeracao(pacote.prompts[cena.indice])
                        conferir()
                        // Intenção durável ANTES do toque que pode consumir créditos.
                        sessao = FlowAutoStore.alterar(svc, id, pacote.versao) { it.atualizar(it.cenas[cena.indice].armarEnvio(System.currentTimeMillis())) }
                        svc.atualizarPopupTrabalho("$rotuloCena · Iniciando geração…")
                        ui.gerar(pacote.prompts[cena.indice])
                    }
                    AcaoCenaFlow.OBSERVAR_GERACAO -> {
                        // O recibo é observado na interface. Nunca repete Gerar após uma interrupção.
                        svc.atualizarPopupTrabalho("$rotuloCena · Gerando vídeo no Flow…")
                        aguardarResultado(svc, ui, id, pacote, cena, ::conferir)
                        sessao = FlowAutoStore.obter(svc, id)!!
                    }
                    AcaoCenaFlow.REPETIR_FALHA_CONFIRMADA -> {
                        svc.atualizarPopupTrabalho("$rotuloCena · Preparando nova tentativa…")
                        delay(5_000)
                        conferir()
                        sessao = FlowAutoStore.alterar(svc, id, pacote.versao) { it.atualizar(it.cenas[cena.indice].repetirFalhaConfirmada()) }
                    }
                    AcaoCenaFlow.BAIXAR_RESULTADO -> {
                        svc.atualizarPopupTrabalho("$rotuloCena · Abrindo download…")
                        ui.menuDownload(cena)
                        sessao = FlowAutoStore.alterar(svc, id, pacote.versao) { it.atualizar(it.cenas[cena.indice].copy(fase = FaseCenaFlow.OPCOES_DOWNLOAD)) }
                        ui.baixar()
                    }
                    AcaoCenaFlow.CONFIRMAR_DOWNLOAD -> {
                        svc.atualizarPopupTrabalho("$rotuloCena · Confirmando 720p…")
                        ui.opcoesDownload(cena)
                        conferir()
                        val baseline = withContext(Dispatchers.IO) { FlowDownloads.listar(svc).map { it.id }.toSet() }
                        sessao = FlowAutoStore.alterar(svc, id, pacote.versao) { it.atualizar(it.cenas[cena.indice].armarDownload(System.currentTimeMillis(), baseline)) }
                        ui.baixar()
                    }
                    AcaoCenaFlow.OBSERVAR_DOWNLOAD -> {
                        svc.atualizarPopupTrabalho("$rotuloCena · Baixando clipe…")
                        var encontrado: VideoBaixadoFlow? = null
                        for (tentativa in 0 until 100) {
                            conferir()
                            encontrado = withContext(Dispatchers.IO) { FlowDownloads.candidato(svc, cena) }
                            if (encontrado != null) break
                            delay(3_000)
                        }
                        val video = encontrado ?: error("Download não confirmado. A sessão foi preservada; o botão Baixar não será repetido.")
                        sessao = FlowAutoStore.alterar(svc, id, pacote.versao) { it.atualizar(it.cenas[cena.indice].observarDownload(video.uri.toString(), video.id)) }
                    }
                    AcaoCenaFlow.IMPORTAR -> {
                        svc.atualizarPopupTrabalho("$rotuloCena · Validando clipe…")
                        conferir()
                        FlowRepositorio.importar(svc, pacote, cena.indice, Uri.parse(cena.videoUri))
                        val hashClipe = withContext(Dispatchers.IO) {
                            val clipe = FlowRepositorio.clipe(svc, id, cena.indice)
                            // Aceita tanto 6s quanto 8s do Veo no Flow; a montagem final entrega 2 clipes de 6s.
                            VideoRenderEngine.validarClipeFlow(clipe, duracaoMinUs = 5_500_000L, duracaoMaxUs = 8_500_000L)
                            VideoRenderEngine(svc).hash(clipe)
                        }
                        withContext(Dispatchers.IO) {
                            LimpezaArmazenamento.removerDownloadTemporarioFlow(svc, cena.videoUri)
                        }
                        sessao = FlowAutoStore.alterar(svc, id, pacote.versao) { it.atualizar(it.cenas[cena.indice].concluir(hashClipe)) }
                    }
                    AcaoCenaFlow.NENHUMA -> error("A sessão não possui uma cena pendente válida.")
                }
            }
            conferir()
            withContext(Dispatchers.IO) {
                sessao.cenas.forEach { c ->
                    val clipe = FlowRepositorio.clipe(svc, id, c.indice)
                    check(clipe.isFile && VideoRenderEngine(svc).hash(clipe) == c.sha256) { "Um clipe validado da sessão foi alterado ou removido." }
                }
                FlowRepositorio.limparFotoReferencia(svc, id)
            }
            svc.atualizarPopupTrabalho("Iniciando montagem final (2×6s)…")
            FlowRepositorio.montar(svc, id)
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            runCatching {
                FlowAutoStore.alterar(svc, id, pacote.versao) { s ->
                    val mensagem = e.message?.takeIf { it.isNotBlank() } ?: "Falha no Flow."
                    (s.proximaCena?.let { s.atualizar(it.copy(ultimoErro = mensagem)) } ?: s).copy(ultimoErro = mensagem)
                }
            }
            dao.mudarEstado(id, Estado.AGUARDANDO_FLOW.name, Estado.AGUARDANDO_FLOW.name,
                (e.message ?: "Falha no Flow.").take(800), System.currentTimeMillis())
            throw e
        }
    }
    private suspend fun aguardarResultado(svc: ShopeeAutoPosterService, ui: FlowInterface, id: Long, pacote: PacoteFlow, cena: CenaFlowAuto, conferir: suspend () -> Unit) {
        if (cena.fase == FaseCenaFlow.GERANDO && cena.resultado != null) {
            FlowAutoStore.alterar(svc, id, pacote.versao) { s -> s.atualizar(s.cenas[cena.indice].copy(resultado = null)) }
        }
        ui.projeto(cena.projeto, criarSeAusente = false)
        ui.videos()
        var ticksOcioso = 0
        repeat(80) {
            conferir()
            if (it % 5 == 0) {
                svc.atualizarPopupTrabalho("Cena ${cena.indice + 1}/2 · Aguardando Flow (${it * 3}s/240s)…")
            }
            val nos = ui.nos()
            val recursosVideo = nos.filter { n -> n.clickable && (n.contentDesc.endsWith(", 1 item") || n.contentDesc.contains("Gerando…") || n.contentDesc.contains("Falhou. Você vai receber um reembolso por esta geração.")) }
            check(recursosVideo.size <= 1) { "Há mais de uma geração ou resultado no projeto desta cena." }
            val falhaReembolsada = nos.filter { it.clickable && it.contentDesc.contains("Falhou. Você vai receber um reembolso por esta geração.") }
            if (falhaReembolsada.size == 1) {
                val detalhe = nos.firstOrNull { it.contentDesc.startsWith("Falha na geração.") }?.contentDesc
                val credito = nos.firstOrNull { it.contentDesc.contains("créditos do Google Flow estão acabando", true) }?.contentDesc
                val motivo = listOfNotNull(falhaReembolsada.single().contentDesc, detalhe, credito).joinToString("\n")
                FlowAutoStore.alterar(svc, id, pacote.versao) { s -> s.atualizar(s.cenas[cena.indice].confirmarFalha(motivo, System.currentTimeMillis())) }
                return
            }
            val erro = nos.firstOrNull { it.contentDesc.contains("Falha na geração", true) || it.contentDesc.contains("Não foi possível gerar", true) }
            check(erro == null) { "O Google Flow informou: ${erro?.contentDesc}" }
            val gerando = nos.filter { n -> n.clickable && n.contentDesc.contains("Gerando…") }
            check(gerando.size <= 1) { "Há mais de uma geração no projeto desta cena." }
            if (gerando.size == 1) {
                ticksOcioso = 0
                FlowAutoStore.alterar(svc, id, pacote.versao) { s ->
                    val c = s.cenas[cena.indice]
                    // O título provisório pode começar como "1%" e mudar durante a geração.
                    // A identidade final só é gravada após haver um único vídeo concluído no projeto.
                    s.atualizar(c.observarEnvio(System.currentTimeMillis()).copy(resultado = null))
                }
            } else {
                val resultados = nos.filter { n -> n.clickable && n.contentDesc.endsWith(", 1 item") }
                check(resultados.size <= 1) { "Há resultados ambíguos no projeto desta cena." }
                if (resultados.size == 1) {
                    val titulo = resultados.single().contentDesc.removeSuffix(", 1 item")
                    FlowAutoStore.alterar(svc, id, pacote.versao) { s -> s.atualizar(s.cenas[cena.indice].observarResultado(titulo)) }
                    return
                }
                ticksOcioso += 1
                if (ticksOcioso >= 20) {
                    error("Google Flow ficou 60s ocioso sem gerar nem retornar resultado; sessão preservada sem repetir Gerar.")
                }
            }
            if (it % 10 == 0) FabricaLog.i("FlowAuto", "Aguardando resultado da cena ${cena.indice + 1} no projeto ${cena.projeto} (${it * 3}s/240s).")
            delay(3_000)
        }
        error("A geração não foi confirmada após 240s. A sessão foi preservada e Gerar não será repetido.")
    }
}
