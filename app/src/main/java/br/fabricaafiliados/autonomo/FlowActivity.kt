package br.fabricaafiliados.autonomo

import android.content.Intent
import android.os.Bundle
import android.widget.LinearLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Acompanhamento da geração autônoma. A decisão humana acontece na conferência final. */
class FlowActivity : Tela() {
    private var id = 0L
    private lateinit var raiz: LinearLayout
    private var acompanhamento: Job? = null
    private var assinatura = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        id = intent.getLongExtra("id", 0)
        raiz = layout("Geração de vídeo no celular", "Geração automática → montagem → sua aprovação")
    }
    override fun onResume() {
        super.onResume()
        assinatura = ""
        acompanhamento = tarefas.launch { while (true) { desenhar(); delay(1_500) } }
    }
    override fun onPause() { acompanhamento?.cancel(); super.onPause() }

    private suspend fun desenhar() {
        val item = db.dao().postagem(id)
        if (item == null || item.estado == Estado.CANCELADO.name) { aviso("Postagem removida."); finish(); return }
        val produto = db.dao().produto(item.produtoId)
        val pacoteAtual = FlowRepositorio.carregar(this, id)
        val localGemini = pacoteAtual?.motor == OrdemGeracao.MOTOR_LOCAL_GEMINI
        val gemini = OrdemGeracao.usaGemini(pacoteAtual?.motor.orEmpty()) || pacoteAtual?.storyboard?.video == GeradorStoryboard.GEMINI
        val local = pacoteAtual?.motor == "local"
        val nomeMotor = OrdemGeracao.nome(pacoteAtual?.motor ?: "flow")
        val registro = withContext(Dispatchers.IO) { runCatching { FlowAutoStore.obter(this@FlowActivity, id) } }
        val sessao = registro.getOrNull()
        val executando = ShopeeAutoPosterService.instancia?.flowEmExecucao(id) == true
        val imagemStoryboard = pacoteAtual?.takeIf { it.storyboard != null }?.let { p ->
            withContext(Dispatchers.IO) { runCatching { StoryboardStore.obter(this@FlowActivity, p) } }
        }
        val nova = "$imagemStoryboard:${item.estado}:${item.detalhe}:$sessao:$executando:${registro.exceptionOrNull()?.message}"
        if (nova == assinatura) return
        assinatura = nova
        raiz.removeAllViews()
        raiz.tituloSecao(produto?.titulo ?: "Anúncio #$id")
        val qtdCenas = pacoteAtual?.prompts?.size ?: 2
        val flowComercial = pacoteAtual?.modoComercialStoryboard == true
        raiz.textoMuted(when {
            pacoteAtual?.storyboard != null -> "Storyboard · ${pacoteAtual.storyboard.resumo} · 1 imagem 2×3 → $qtdCenas ${if (qtdCenas == 1) "vídeo" else "trechos de vídeo"} · 9:16"
            localGemini -> "$nomeMotor · fotos reais do anúncio percorrendo no fundo + voz do Gemini"
            gemini -> "$nomeMotor · 1 vídeo de 10 segundos · 9:16"
            local -> "$nomeMotor · Motion design local (fotos reais) com voz e legendas"
            flowComercial -> "🎬 Flow Comercial · Storyboard 2×3 (6 cenas) → 1 vídeo fluido multi-cena · 9:16"
            else -> "🎞 Flow Clássico · $qtdCenas cenas de 6 segundos · 9:16 (1 foto real por cena)"
        })
        if (!gemini && !local && pacoteAtual?.storyboard == null) {
            val comercialPadrao = Configuracoes.flowComercialStoryboard(this)
            raiz.botaoSecundario(
                if (comercialPadrao) "🎬 Padrão Flow: Comercial (1 imagem Storyboard → 3 trechos) · tocar p/ mudar"
                else "🎞 Padrão Flow: Clássico (2–3 cenas separadas) · tocar p/ mudar"
            ) {
                val novo = !Configuracoes.flowComercialStoryboard(this)
                Configuracoes.definirFlowComercialStoryboard(this, novo)
                assinatura = ""
                aviso(if (novo) "Próximos pacotes Flow usarão modo Comercial (Storyboard 2×3)." else "Próximos pacotes Flow usarão modo Clássico.")
            }
        }
        if (gemini && pacoteAtual?.vozNoGemini == true) {
            raiz.textoMuted(if (localGemini) "A voz gerada pelo Gemini será aplicada na montagem local." else "Voz gerada pelo próprio Gemini, preservada no vídeo final.")
        }
        CotaGemini.resumoEspera(this)?.let { espera ->
            raiz.badge("⏳ $espera", COR_AMBER_TEXTO, COR_AMBER_FUNDO)
        }
        if (item.estado == Estado.PRONTO.name) {
            raiz.texto("Vídeo pronto. Assista e aprove antes de agendar.")
            raiz.botaoPrimario("Conferir vídeo") { startActivity(Intent(this, ConferenciaActivity::class.java).putExtra("id", id)); finish() }
            return
        }
        if (item.estado == Estado.MONTANDO_FLOW.name) { raiz.texto("Montando o vídeo com voz e legendas. Você receberá um aviso ao concluir."); return }
        if (item.estado != Estado.AGUARDANDO_FLOW.name && !(item.estado == Estado.ERRO.name && pacoteAtual != null)) {
            raiz.texto("Aguarde a preparação do anúncio.")
            return
        }
        val jaTemClipePronto = !local && sessao?.concluida == true && FlowRepositorio.completos(this, id)
        raiz.texto(if (local) "Montando o vídeo com motion design local, fotos do produto, voz e legendas."
            else if (jaTemClipePronto) "O vídeo do $nomeMotor já foi baixado e está preservado. Toque abaixo para montar a versão final."
            else if (executando) "O app está operando o $nomeMotor. Deixe o celular desbloqueado e aguarde."
            else if (pacoteAtual?.storyboard != null) "O app salva uma única imagem do Storyboard e usa a mesma imagem para gerar $qtdCenas ${if (qtdCenas == 1) "vídeo" else "trechos"} no ${pacoteAtual.storyboard.video.titulo}. A imagem pronta será reaproveitada ao retomar."
            else "O app anexa a foto, gera e baixa ${if (gemini) "um vídeo de 10s no Gemini" else "$qtdCenas cenas de 6s no Flow"} e monta o vídeo final. Deixe o celular desbloqueado e a conta conectada.")
        pacoteAtual?.ordem?.takeIf { it.isNotEmpty() }?.let { ordem ->
            raiz.textoMuted("Ordem deste vídeo: " + ordem.joinToString(" → ", transform = OrdemGeracao::nome))
        }
        pacoteAtual?.indisponiveis?.forEach { raiz.textoMuted(it) }
        imagemStoryboard?.let { leitura ->
            val status = leitura.getOrNull()?.fase?.let { fase -> when (fase) {
                FaseImagemStoryboard.PREPARAR -> "aguardando preparação"
                FaseImagemStoryboard.ENVIO_ARMADO -> "pedido enviado; aguardando resultado"
                FaseImagemStoryboard.RESULTADO -> "gerada; aguardando download"
                FaseImagemStoryboard.OPCOES_DOWNLOAD -> "confirmando download no tamanho original"
                FaseImagemStoryboard.BAIXANDO -> "download em andamento"
                FaseImagemStoryboard.PRONTA -> "salva e preservada para o vídeo"
                FaseImagemStoryboard.FALHOU_CONFIRMADO -> "falha confirmada; prepare uma nova imagem após verificar o Flow"
            } } ?: leitura.exceptionOrNull()?.message.orEmpty()
            raiz.textoMuted("Etapa 1/2 · Imagem: $status")
            raiz.textoMuted("Etapa 2/2 · Vídeo: ${pacoteAtual?.storyboard?.video?.titulo}")
        }
        sessao?.cenas?.takeUnless { local }?.forEach { cena ->
            val card = raiz.card()
            card.tituloSecao("Cena ${cena.indice + 1} de ${sessao.cenas.size}")
            card.texto(when (cena.fase) {
                FaseCenaFlow.PREPARAR -> "Preparando foto e vídeo"
                FaseCenaFlow.ENVIO_ARMADO, FaseCenaFlow.GERANDO -> "Acompanhando a geração no $nomeMotor"
                FaseCenaFlow.FALHOU_CONFIRMADO -> if (cena.falhas.isEmpty() && cena.ultimoErro == null)
                    "O Flow confirmou falha. Uma tentativa adicional está disponível."
                else "O Flow confirmou falha. A geração está parada."
                FaseCenaFlow.RESULTADO, FaseCenaFlow.OPCOES_DOWNLOAD, FaseCenaFlow.BAIXANDO -> "Baixando o resultado"
                FaseCenaFlow.IMPORTANDO -> "Validando o clipe"
                FaseCenaFlow.CONCLUIDA -> "Clipe pronto"
                FaseCenaFlow.CANCELADA -> "Cancelada"
            })
            cena.ultimoErro?.let { card.texto(it) }
            cena.falhaConfirmada?.let { falha ->
                card.texto("Mensagem do Google: ${falha.motivo}")
                card.textoMuted("O Google não informou a causa específica. Confira créditos, avisos e disponibilidade no Flow; falha não significa necessariamente falta de créditos.")
            }
        }
        if (sessao?.proximaCena == null) sessao?.ultimoErro?.let { raiz.texto(it) }
        registro.exceptionOrNull()?.let { raiz.texto(it.message.orEmpty()) }
        if (!item.detalhe.isNullOrBlank()) raiz.textoMuted(item.detalhe)
        PausaFlow.resumo(this)?.let { raiz.texto(it) }
        imagemStoryboard?.getOrNull()?.falha?.let { raiz.texto("Mensagem do Flow: $it") }
        if (!executando && item.estado == Estado.ERRO.name &&
            imagemStoryboard?.getOrNull()?.permiteNovaImagem == true &&
            sessao?.cenas?.let(OrdemGeracao::podeAlternar) == true) {
            raiz.botaoSecundario("Preparar nova imagem do Storyboard") {
                android.app.AlertDialog.Builder(this)
                    .setMessage("Pedir outra imagem mantendo o roteiro e as fotos? O resultado anterior será preservado. A nova geração pode consumir cota; ela começa somente ao tocar em Iniciar ou retomar.")
                    .setNegativeButton("Cancelar", null)
                    .setPositiveButton("Preparar nova imagem") { _, _ -> tarefas.launch {
                        runCatching { withContext(Dispatchers.IO) { OrdemGeracao.prepararNovaImagemStoryboard(this@FlowActivity, id) } }
                            .onSuccess { aviso("Nova imagem preparada. Toque em Iniciar ou retomar."); assinatura = "" }
                            .onFailure { aviso(it.message.orEmpty()) }
                    } }.show()
            }
        }
        val esgotouTentativas = sessao?.proximaCena?.let {
            it.fase == FaseCenaFlow.FALHOU_CONFIRMADO && it.falhas.isNotEmpty()
        } == true
        if (esgotouTentativas) raiz.botaoSecundario("Abrir Google Flow para verificar") {
            val abrir = packageManager.getLaunchIntentForPackage(if (gemini) "com.google.android.apps.bard" else FlowRepositorio.PACOTE_GOOGLE)
            if (abrir == null) aviso("Google Flow não está instalado.") else startActivity(abrir)
        }
        if (esgotouTentativas && !executando) raiz.botaoSecundario("Preparar nova tentativa após verificar o Flow") {
            android.app.AlertDialog.Builder(this)
                .setMessage("Uma nova tentativa pode consumir créditos do Google Flow. Verifique o saldo e os avisos do Google antes de continuar.")
                .setNegativeButton("Cancelar", null)
                .setPositiveButton("Preparar") { _, _ ->
                    tarefas.launch {
                        runCatching {
                            withContext(Dispatchers.IO) {
                                val pacote = FlowRepositorio.carregar(this@FlowActivity, id) ?: error("Pacote indisponível.")
                                FlowAutoStore.alterar(this@FlowActivity, id, pacote.versao) { atual ->
                                    val cena = requireNotNull(atual.proximaCena)
                                    atual.atualizar(cena.novaTentativaAutorizada()).copy(ultimoErro = "Tentativa preparada; aguardando você iniciar.")
                                }
                            }
                        }.onSuccess { aviso("Tentativa preparada. Toque em iniciar para gerar.") }
                            .onFailure { aviso(it.message.orEmpty()) }
                    }
                }.show()
        }
        if (!executando) {
            raiz.botaoPrimario(
                when {
                    local -> "🎬 Iniciar montagem local agora"
                    jaTemClipePronto -> "🎬 Montar vídeo já gerado agora"
                    else -> "▶ Iniciar ou retomar geração automática"
                }
            ) {
                if (!exigirModoTrabalho()) return@botaoPrimario
                tarefas.launch {
                    try {
                        val (pacoteAtualizado, clipePronto) = withContext(Dispatchers.IO) {
                            val dao = db.dao()
                            if (dao.postagem(id)?.estado == Estado.ERRO.name) {
                                check(dao.producoesAtivas() == 0) {
                                    "Outro vídeo está sendo produzido agora. Aguarde terminar para retomar este."
                                }
                                check(dao.mudarEstado(id, Estado.ERRO.name, Estado.AGUARDANDO_FLOW.name,
                                    "Retomando geração do vídeo…", System.currentTimeMillis()) == 1) {
                                    "Não foi possível retomar esta postagem."
                                }
                            }
                            val sincronizado = OrdemGeracao.sincronizarComPreferencia(
                                this@FlowActivity,
                                dao,
                                id,
                                permitirComErro = true,
                            ) ?: FlowRepositorio.carregar(this@FlowActivity, id)
                                ?: error("Pacote indisponível.")
                            val s = FlowAutoStore.obter(this@FlowActivity, id)
                            val limpa = if (s != null && s.versaoPacote == sincronizado.versao && !s.cancelada) {
                                FlowAutoStore.alterar(this@FlowActivity, id, sincronizado.versao) { atual ->
                                    val semErroCena = atual.proximaCena?.let { atual.atualizar(it.copy(ultimoErro = null)) } ?: atual
                                    semErroCena.copy(ultimoErro = null)
                                }
                            } else s
                            sincronizado to (limpa?.concluida == true && FlowRepositorio.completos(this@FlowActivity, id))
                        }
                        if (pacoteAtualizado.motor == "local" || clipePronto) {
                            FlowRepositorio.montar(this@FlowActivity, id)
                            aviso(if (pacoteAtualizado.motor == "local") "Montagem local iniciada." else "Montagem do vídeo iniciada.")
                            return@launch
                        }
                        val svc = ShopeeAutoPosterService.instancia ?: error("Ative a acessibilidade da Fábrica nas configurações do Android.")
                        check(!svc.estaOcupado()) { "O celular está executando outra tarefa. Aguarde." }
                        check(svc.iniciarFlow(id)) { "Desbloqueie o celular e aguarde a tarefa atual." }
                        aviso("Geração iniciada no ${OrdemGeracao.nome(pacoteAtualizado.motor)}.")
                    } catch (e: Exception) { aviso(e.message.orEmpty()) }
                }
            }

            if (pacoteAtual?.storyboard != null && imagemStoryboard?.getOrNull()?.fase == FaseImagemStoryboard.PRONTA) {
                raiz.botaoSecundario("Trocar gerador do vídeo · manter imagem") {
                    val atual = pacoteAtual.storyboard.video
                    val alvo = GeradorStoryboard.entries.single { it != atual }
                    android.app.AlertDialog.Builder(this)
                        .setTitle("Vídeo no ${alvo.titulo}")
                        .setMessage("Manter a imagem já salva e preparar o vídeo no ${alvo.titulo}?")
                        .setNegativeButton("Cancelar", null)
                        .setPositiveButton("Manter imagem e trocar") { _, _ ->
                            tarefas.launch {
                                runCatching { withContext(Dispatchers.IO) { OrdemGeracao.trocarVideoStoryboard(this@FlowActivity, id, alvo) } }
                                    .onSuccess { assinatura = ""; desenhar() }
                                    .onFailure { aviso(it.message.orEmpty()) }
                            }
                        }.show()
                }
            }
            raiz.botaoSecundario("🔄 Trocar gerador deste vídeo") {
                val opcoes = listOf(OrdemGeracao.MOTOR_STORYBOARD) + FlowRepositorio.ordem(this)
                android.app.AlertDialog.Builder(this)
                    .setTitle("Escolher gerador para este vídeo")
                    .setItems(opcoes.map(OrdemGeracao::nome).toTypedArray()) { _, idx ->
                        val escolhido = opcoes[idx]
                        fun aplicarTroca() {
                            tarefas.launch {
                                try {
                                    val novo = withContext(Dispatchers.IO) {
                                        OrdemGeracao.sincronizarComPreferencia(
                                            this@FlowActivity,
                                            db.dao(),
                                            id,
                                            forcarMotor = escolhido,
                                            permitirComErro = true,
                                        ) ?: run {
                                            // Troca explícita autorizada pelo operador mesmo se havia envio anterior preso.
                                            val dao = db.dao()
                                            val atual = dao.postagem(id) ?: error("Postagem indisponível.")
                                            val prod = dao.produto(atual.produtoId)
                                            val pac = FlowRepositorio.carregar(this@FlowActivity, id) ?: error("Pacote indisponível.")
                                            val ordem = listOf(escolhido)
                                            check(dao.definirMetodoGeracao(id, escolhido) == 1)
                                            FlowRepositorio.arquivarTentativa(this@FlowActivity, pac)
                                            val qtdCenasFlow = ReferenciasGemini.selecionar(FotosBase.Conjunto.de(atual.fotosBase)).size.coerceIn(2, 3)
                                            FlowRepositorio.preparar(
                                                this@FlowActivity,
                                                id,
                                                prod?.titulo.orEmpty(),
                                                ConteudoUgc(
                                                    atual.roteiro.orEmpty(),
                                                    atual.legenda.orEmpty(),
                                                    pac.visual.ifBlank { "Hands demonstrating the referenced product." },
                                                    pac.direcaoVoz.ifBlank { "Voz PT-BR, tom ágil, comercial e persuasivo" },
                                                ),
                                                escolhido,
                                                ordem,
                                                emptyList(),
                                                quantidadeCenasFlow = qtdCenasFlow,
                                                nivelCriatividade = pac.nivelCriatividade, roupaComModelo = pac.roupaComModelo,
                                            ).also { FlowAutoStore.iniciar(this@FlowActivity, it) }
                                        }
                                    }
                                    assinatura = ""
                                    desenhar()
                                    aviso("Gerador trocado para ${OrdemGeracao.nome(novo.motor)}.")
                                } catch (e: Exception) { aviso(e.message.orEmpty()) }
                            }
                        }
                        val precisaConfirmar = sessao != null && !OrdemGeracao.podeAlternar(sessao.cenas)
                        if (precisaConfirmar) {
                            android.app.AlertDialog.Builder(this)
                                .setTitle("Trocar para ${OrdemGeracao.nome(escolhido)}?")
                                .setMessage("Havia uma tentativa anterior em andamento no ${OrdemGeracao.nome(pacoteAtual?.motor ?: "flow")}. Confirmar troca para ${OrdemGeracao.nome(escolhido)}?")
                                .setNegativeButton("Cancelar", null)
                                .setPositiveButton("Trocar") { _, _ -> aplicarTroca() }
                                .show()
                        } else {
                            aplicarTroca()
                        }
                    }
                    .setNegativeButton("Cancelar", null)
                    .show()
            }
        }
        raiz.botaoSecundario("👁️ Analisar anúncio e roteiro") {
            startActivity(Intent(this, ConferenciaActivity::class.java).putExtra("id", id))
        }
        if (sessao == null && FlowRepositorio.completos(this, id)) raiz.botaoSecundario("Montar clipes já importados") {
            FlowRepositorio.montar(this, id); aviso("Montagem iniciada.")
        }
        raiz.textoMuted("Para cancelar, use a lixeira na fila de postagens. O vídeo final aguardará sua aprovação.")
    }
}
