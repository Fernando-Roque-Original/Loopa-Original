package br.fabricaafiliados.autonomo

import android.content.Context
import android.os.SystemClock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

internal data class ResultadoLimpezaFlow(
    val projetosExcluidos: Int,
    val contasLimpas: Int,
    val sessoesLocaisLimpas: Int,
)

/** Seletores puros (testáveis em JVM) para excluir projetos acumulados na tela inicial do Google Flow. */
internal object MonitorLimpezaFlow {
    private fun rotulo(n: CandidatoNo): String = n.contentDesc.ifBlank { n.texto }.trim()

    fun ehListaVazia(nos: List<CandidatoNo>): Boolean = nos.any { n ->
        val r = RecusaGeracao.normalizar(rotulo(n))
        n.visible && (
            r.contains("nenhum projeto foi encontrado") ||
                r.contains("no projects found") ||
                r.contains("voce ainda nao tem projetos") ||
                r.contains("you don't have any projects")
            )
    }

    fun ehCartaoProjeto(n: CandidatoNo): Boolean {
        if (!n.visible || !n.caixa.valida) return false
        val r = rotulo(n)
        return r.startsWith("O título do projeto é ", true) ||
            r.startsWith("Project title is ", true)
    }

    fun cartoesProjeto(nos: List<CandidatoNo>): List<CandidatoNo> =
        nos.filter(::ehCartaoProjeto).sortedBy { it.caixa.top }

    fun ehTelaInicial(nos: List<CandidatoNo>): Boolean = nos.any { n ->
        n.visible && (
            (n.clickable && n.contentDesc.equals("Novo", true)) ||
                (n.clickable && n.contentDesc.equals("New", true)) ||
                n.contentDesc.equals("Google Flow", true) ||
                n.contentDesc.equals("Projetos", true) ||
                n.contentDesc.equals("Projects", true)
            )
    }

    /** Encontra o botão "Mais opções" alinhado verticalmente ao primeiro cartão de projeto visível. */
    fun maisOpcoesDoProjeto(nos: List<CandidatoNo>, alturaTela: Int = 2340): Pair<CandidatoNo, CandidatoNo>? {
        val cartoes = cartoesProjeto(nos)
        if (cartoes.isEmpty()) return null
        val botoesMenu = nos.filter { n ->
            n.visible && n.enabled && n.clickable && (
                n.contentDesc.equals("Mais opções", true) ||
                    n.contentDesc.equals("More options", true)
                ) && n.caixa.top >= 220
        }
        if (botoesMenu.isEmpty()) return null
        // Prefere cartões totalmente visíveis acima da borda inferior da tela.
        val ordenados = cartoes.sortedBy { if (it.caixa.bottom <= alturaTela - 24) 0 else 1 }
        for (cartao in ordenados) {
            val toleranciaY = (cartao.caixa.height / 2).coerceAtLeast(60) + 40
            val menu = botoesMenu
                .filter { abs(it.caixa.centerY - cartao.caixa.centerY) <= toleranciaY }
                .minByOrNull { abs(it.caixa.centerY - cartao.caixa.centerY) }
            if (menu != null) return cartao to menu
        }
        return null
    }

    fun ehMenuOpcoesProjeto(nos: List<CandidatoNo>): Boolean = nos.any { n ->
        n.visible && (
            n.contentDesc.equals("Dispensar menu", true) ||
                n.contentDesc.equals("Dismiss menu", true) ||
                n.contentDesc.equals("Renomear", true) ||
                n.contentDesc.equals("Rename", true)
            )
    } && botaoExcluir(nos) != null

    fun ehDialogoExcluirProjeto(nos: List<CandidatoNo>): Boolean = nos.any { n ->
        val r = RecusaGeracao.normalizar(rotulo(n))
        n.visible && (
            r == "excluir projeto" ||
                r == "delete project" ||
                r.contains("excluir permanentemente o projeto") ||
                r.contains("permanently delete the project")
            )
    }

    fun botaoExcluir(nos: List<CandidatoNo>): CandidatoNo? = nos.firstOrNull { n ->
        n.visible && n.enabled && n.clickable && (
            n.contentDesc.equals("Excluir", true) ||
                n.contentDesc.equals("Delete", true) ||
                n.texto.equals("Excluir", true) ||
                n.texto.equals("Delete", true)
            )
    }
}

/**
 * Macro dedicada para limpar todos os projetos acumulados no Google Flow (conta atual ou todas),
 * além de remover caches locais obsoletos de `files/flow/<id>`.
 */
internal object LimpezaFlow {
    private const val LIMITE_POR_CONTA = 300

    suspend fun executar(
        svc: ShopeeAutoPosterService,
        todasContas: Boolean = false,
        maxExclusoes: Int = LIMITE_POR_CONTA,
        progresso: suspend (String) -> Unit = {},
    ): ResultadoLimpezaFlow {
        check(svc.telaLivre()) { "Desbloqueie o celular antes de limpar o Google Flow." }
        VolumeAutomacao.zerar(svc)
        val ui = FlowInterface(svc, FlowRepositorio.PACOTE_GOOGLE)
        var totalExcluidos = 0
        var contasLimpas = 0
        val contasVisitadas = mutableSetOf<String>()
        val maxContas = if (todasContas) 6 else 1

        for (cicloConta in 0 until maxContas) {
            currentCoroutineContext().ensureActive()
            check(svc.telaLivre()) { "Celular bloqueado durante a limpeza do Flow." }

            garantirHomeFlow(svc, ui, progresso)
            val restante = (maxExclusoes - totalExcluidos).coerceAtLeast(0)
            if (restante == 0) break
            val excluidosConta = limparContaAtual(svc, ui, totalExcluidos, restante, progresso)
            totalExcluidos += excluidosConta
            contasLimpas++

            if (!todasContas || totalExcluidos >= maxExclusoes) break

            val contaAtual = identificarContaAtual(ui)
            if (contaAtual != null) contasVisitadas += contaAtual
            val msgConta = "Conta limpa ($excluidosConta removidos). Verificando próxima conta no Flow…"
            progresso(msgConta)
            svc.atualizarPopupTrabalho(msgConta)
            val trocou = runCatching { trocarParaProximaContaLimpeza(ui, contasVisitadas) }.getOrDefault(false)
            if (!trocou) break
        }

        val sessoesLimpas = withContext(Dispatchers.IO) { limparSessoesLocaisInativas(svc) }
        FabricaLog.i(
            "LimpezaFlow",
            "Concluída: $totalExcluidos projeto(s) excluído(s) em $contasLimpas conta(s), $sessoesLimpas cache(s) local(is) limpo(s).",
        )
        return ResultadoLimpezaFlow(totalExcluidos, contasLimpas, sessoesLimpas)
    }

    private suspend fun garantirHomeFlow(
        svc: ShopeeAutoPosterService,
        ui: FlowInterface,
        progresso: suspend (String) -> Unit,
    ) {
        progresso("Abrindo Google Flow…")
        svc.atualizarPopupTrabalho("Abrindo Google Flow…")
        ui.garantirAppAberto(
            pacoteAlvo = FlowRepositorio.PACOTE_GOOGLE,
            pacoteLancador = FlowRepositorio.PACOTE_GOOGLE,
            timeoutMs = 38_000L,
            mensagem = "O Google Flow não abriu a tempo. Verifique se está instalado e logado.",
        ) { lista ->
            MonitorLimpezaFlow.ehTelaInicial(lista) ||
                lista.any {
                    it.contentDesc.equals("Fechar", true) ||
                        it.contentDesc.equals("Close", true) ||
                        it.contentDesc.equals("Voltar", true) ||
                        it.contentDesc.equals("Back", true) ||
                        it.contentDesc.equals("Mais opções", true) ||
                        it.contentDesc.equals("More options", true) ||
                        it.contentDesc.equals("Dispensar", true) ||
                        it.contentDesc.equals("Dismiss", true) ||
                        it.contentDesc.equals("Criar", true) ||
                        it.contentDesc.equals("Editar", true)
                }
        }
        repeat(8) {
            currentCoroutineContext().ensureActive()
            val lista = ui.nos()
            val dispensar = lista.firstOrNull {
                it.clickable && (
                    it.contentDesc.equals("Dispensar", true) ||
                        it.contentDesc.equals("Dismiss", true) ||
                        it.contentDesc.equals("Dispensar menu", true) ||
                        it.contentDesc.equals("Dismiss menu", true)
                    )
            }
            if (dispensar != null) {
                ui.tocar(dispensar)
                return@repeat
            }
            if (MonitorLimpezaFlow.ehDialogoExcluirProjeto(lista)) {
                lista.firstOrNull {
                    it.clickable && (it.contentDesc.equals("Cancelar", true) || it.contentDesc.equals("Cancel", true))
                }?.let { ui.tocar(it) } ?: ui.voltar()
                return@repeat
            }
            if (MonitorLimpezaFlow.ehTelaInicial(lista) && lista.any {
                    it.clickable && (it.contentDesc.equals("Novo", true) || it.contentDesc.equals("New", true))
                }
            ) {
                return
            }
            val fechar = lista.firstOrNull {
                it.clickable && (
                    it.contentDesc.equals("Fechar", true) ||
                        it.contentDesc.equals("Close", true) ||
                        it.contentDesc.equals("Voltar", true) ||
                        it.contentDesc.equals("Back", true) ||
                        it.contentDesc.equals("Navegar para cima", true) ||
                        it.contentDesc.equals("Navigate up", true)
                    )
            }
            if (fechar != null) {
                ui.tocar(fechar)
            } else if (MonitorLimpezaFlow.ehTelaInicial(lista)) {
                ui.rolarContainerVertical(FlowRepositorio.PACOTE_GOOGLE, paraFrente = false, duracaoMs = 380L)
            } else {
                ui.voltar()
            }
        }
    }

    private suspend fun limparContaAtual(
        svc: ShopeeAutoPosterService,
        ui: FlowInterface,
        jaExcluidos: Int,
        limite: Int,
        progresso: suspend (String) -> Unit,
    ): Int {
        // Aguarda até 5s para os cartões ou estado vazio carregarem na abertura a frio.
        val fimCarga = SystemClock.elapsedRealtime() + 5_000L
        while (SystemClock.elapsedRealtime() < fimCarga) {
            currentCoroutineContext().ensureActive()
            val nos = ui.todosNos()
            if (MonitorLimpezaFlow.ehListaVazia(nos) || MonitorLimpezaFlow.cartoesProjeto(nos).isNotEmpty()) break
            PausaAcao.retryCurto()
        }

        val alturaTela = svc.tamanhoTela().y
        var excluidos = 0
        var tentativasVazias = 0

        for (iter in 0 until limite) {
            currentCoroutineContext().ensureActive()
            check(svc.telaLivre()) { "Celular bloqueado durante a limpeza do Flow." }
            if (svc.raizAlvo(FlowRepositorio.PACOTE_GOOGLE) == null) {
                garantirHomeFlow(svc, ui, progresso)
            }

            val nos = ui.nos()
            val dispensar = nos.firstOrNull {
                it.clickable && (
                    it.contentDesc.equals("Dispensar", true) ||
                        it.contentDesc.equals("Dismiss", true) ||
                        it.contentDesc.equals("Dispensar menu", true) ||
                        it.contentDesc.equals("Dismiss menu", true)
                    )
            }
            if (dispensar != null) {
                ui.tocar(dispensar)
                continue
            }

            if (MonitorLimpezaFlow.ehListaVazia(ui.todosNos())) break

            val alvo = MonitorLimpezaFlow.maisOpcoesDoProjeto(nos, alturaTela)
            if (alvo == null) {
                tentativasVazias++
                if (tentativasVazias <= 2) {
                    ui.rolarContainerVertical(FlowRepositorio.PACOTE_GOOGLE, paraFrente = tentativasVazias == 1, duracaoMs = 400L)
                    PausaAcao.retryCurto()
                    continue
                }
                if (MonitorLimpezaFlow.cartoesProjeto(ui.todosNos()).isEmpty()) break
                error("Não foi possível localizar o menu 'Mais opções' do projeto no Flow.")
            }
            tentativasVazias = 0
            val (cartao, botaoMenu) = alvo
            val tituloAlvo = cartao.contentDesc
            val msg = "Excluindo projeto ${jaExcluidos + excluidos + 1} do Google Flow…"
            progresso(msg)
            svc.atualizarPopupTrabalho(msg)

            ui.tocar(botaoMenu)
            val opcaoExcluir = ui.esperar("Opção 'Excluir' não apareceu no menu do projeto no Flow.", 10_000L) {
                MonitorLimpezaFlow.botaoExcluir(listOf(it)) != null
            }
            ui.tocar(opcaoExcluir)

            ui.esperar("Diálogo 'Excluir projeto' não abriu no Flow.", 10_000L) {
                MonitorLimpezaFlow.ehDialogoExcluirProjeto(listOf(it))
            }
            val confirmar = ui.esperar("Botão 'Excluir' não encontrado no diálogo do Flow.", 10_000L) {
                MonitorLimpezaFlow.botaoExcluir(listOf(it)) != null
            }
            ui.tocar(confirmar)

            // Aguarda o diálogo fechar e o projeto sumir da lista antes do próximo.
            val fimExclusao = SystemClock.elapsedRealtime() + 12_000L
            while (SystemClock.elapsedRealtime() < fimExclusao) {
                currentCoroutineContext().ensureActive()
                val atuais = ui.todosNos()
                val dialogoAberto = MonitorLimpezaFlow.ehDialogoExcluirProjeto(atuais)
                val aindaExiste = atuais.any { it.contentDesc == tituloAlvo }
                if (!dialogoAberto && !aindaExiste) break
                PausaAcao.retryCurto()
            }
            excluidos++
            PausaAcao.retryCurto()
        }
        return excluidos
    }

    private suspend fun identificarContaAtual(ui: FlowInterface): String? {
        val perfil = ui.nos().firstOrNull {
            it.clickable && (it.contentDesc.startsWith("Perfil,", true) || it.contentDesc.startsWith("Profile,", true))
        } ?: return null
        ui.tocar(perfil)
        ui.esperar("Tela de conta do Flow não abriu.", 12_000) {
            it.contentDesc.equals("Conta", true) ||
                it.contentDesc.equals("Account", true) ||
                it.contentDesc.equals("Sair", true) ||
                it.contentDesc.equals("Sign out", true)
        }
        val email = RotacaoContasFlow.emailContaAtiva(ui.nos())
        ui.voltar()
        return email?.let(RotacaoContasFlow::chave)
    }

    private suspend fun trocarParaProximaContaLimpeza(ui: FlowInterface, jaLimpas: Set<String>): Boolean {
        val perfil = ui.nos().firstOrNull {
            it.clickable && (it.contentDesc.startsWith("Perfil,", true) || it.contentDesc.startsWith("Profile,", true))
        } ?: return false
        ui.tocar(perfil)
        ui.esperar("Tela de conta do Flow não abriu.", 12_000) {
            it.contentDesc.equals("Conta", true) ||
                it.contentDesc.equals("Account", true) ||
                it.contentDesc.equals("Sair", true) ||
                it.contentDesc.equals("Sign out", true)
        }
        var sair = ui.nos().firstOrNull {
            it.clickable && (it.contentDesc.equals("Sair", true) || it.contentDesc.equals("Sign out", true))
        }
        var rolagens = 0
        while (sair == null && rolagens < 6) {
            ui.rolarContainerVertical(FlowRepositorio.PACOTE_GOOGLE, paraFrente = true, duracaoMs = 380L)
            sair = ui.nos().firstOrNull {
                it.clickable && (it.contentDesc.equals("Sair", true) || it.contentDesc.equals("Sign out", true))
            }
            rolagens++
        }
        if (sair == null) {
            ui.voltar()
            return false
        }
        ui.tocar(sair)
        ui.esperar("Tela de login do Flow não abriu após Sair.", 20_000) {
            it.contentDesc.equals("Criar com o Google Flow", true) ||
                it.contentDesc.equals("Create with Google Flow", true) ||
                it.contentDesc.contains("Menu de contas", true) ||
                it.contentDesc.contains("Account menu", true)
        }
        ui.nos().firstOrNull {
            it.clickable && (
                it.contentDesc.equals("Criar com o Google Flow", true) ||
                    it.contentDesc.equals("Create with Google Flow", true)
                )
        }?.let {
            ui.tocar(it)
            ui.esperar("Menu de contas do Flow não apareceu.", 15_000) { n ->
                n.contentDesc.contains("Menu de contas", true) || n.contentDesc.contains("Account menu", true)
            }
        }
        ui.nos().firstOrNull {
            it.clickable && (
                it.contentDesc.contains("Menu de contas fechado", true) ||
                    it.contentDesc.contains("Account menu collapsed", true) ||
                    it.contentDesc.contains("Account menu closed", true)
                )
        }?.let {
            ui.tocar(it)
            ui.esperar("Lista de contas do Flow não abriu.", 15_000) { n ->
                n.contentDesc.startsWith("Usar ", true) || n.contentDesc.startsWith("Use ", true)
            }
        }
        val opcoes = RotacaoContasFlow.extrairOpcoes(ui.nos())
        val proxima = opcoes.firstOrNull { it.chave !in jaLimpas }
        val escolhida = proxima ?: opcoes.firstOrNull() ?: return false
        val noConta = ui.nos().firstOrNull { it.clickable && it.contentDesc == escolhida.descricao } ?: return false
        ui.tocar(noConta)
        val continuar = ui.esperar("Botão Continuar não apareceu no Flow.", 15_000) {
            it.clickable && (
                it.contentDesc.startsWith("Continuar como ", true) ||
                    it.contentDesc.startsWith("Continue as ", true)
                )
        }
        ui.tocar(continuar)
        val fim = SystemClock.elapsedRealtime() + 25_000L
        while (SystemClock.elapsedRealtime() < fim) {
            val atuais = ui.nos()
            if (atuais.any {
                    it.contentDesc.contains("labs.google/fx", true) ||
                        it.contentDesc.contains("Conheça e molde ferramentas de IA", true)
                }
            ) {
                return false
            }
            if (MonitorLimpezaFlow.ehTelaInicial(atuais)) return proxima != null
            PausaAcao.aguardar(450L, 950L)
        }
        return false
    }

    /**
     * Remove pastas de sessões locais do Flow (`files/flow/<id>`) pertencentes a postagens
     * que não estão mais em produção ativa nem aguardando conferência.
     */
    suspend fun limparSessoesLocaisInativas(c: Context): Int = withContext(Dispatchers.IO) {
        val pastaFlow = File(c.filesDir, "flow")
        if (!pastaFlow.isDirectory) return@withContext 0
        val estadosProtegidos = setOf(
            Estado.PREPARANDO.name,
            Estado.AGUARDANDO_FLOW.name,
            Estado.MONTANDO_FLOW.name,
            Estado.PRONTO.name,
        )
        val ativos = runCatching {
            FabricaDb.obter(c).dao().todasPostagens()
                .filter { it.estado in estadosProtegidos }
                .map { it.id.toString() }
                .toSet()
        }.getOrDefault(emptySet())
        var removidas = 0
        pastaFlow.listFiles()?.filter(File::isDirectory)?.forEach { dir ->
            if (dir.name !in ativos && dir.deleteRecursively()) removidas++
        }
        removidas
    }
}
